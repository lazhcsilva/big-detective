package br.com.bugdetective;

import br.com.bugdetective.investigation.application.InvestigationService;
import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import br.com.bugdetective.project.application.ProjectService;
import br.com.bugdetective.shared.exception.BusinessException;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import br.com.bugdetective.stacktrace.application.FrameInspectionService;
import br.com.bugdetective.stacktrace.application.StackTraceAnalysisService;
import br.com.bugdetective.stacktrace.application.StackTraceService;
import br.com.bugdetective.stacktrace.domain.model.AnalysisStatus;
import br.com.bugdetective.stacktrace.domain.model.SavedAnalysis;
import br.com.bugdetective.stacktrace.domain.parser.JavaStackTraceParser;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers
class AnalysisPersistenceTest {
    @Container
    static final PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17-alpine");
    private static final UUID PROJECT = UUID.randomUUID();

    @DynamicPropertySource
    static void setup(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", db::getJdbcUrl);
        properties.add("spring.datasource.username", db::getUsername);
        properties.add("spring.datasource.password", db::getPassword);
        properties.add("bugdetective.classification.projects." + PROJECT + "[0]", () -> "com.loja");
    }

    @Autowired StackTraceAnalysisService service;
    @Autowired StackTraceService traces;
    @Autowired FrameInspectionService inspections;
    @Autowired InvestigationService investigations;
    @Autowired ProjectService projects;
    @Autowired JdbcTemplate jdbc;
    private UUID project;
    private final UUID investigation = UUID.randomUUID();
    private final UUID version = UUID.randomUUID();

    @BeforeEach
    void seed() {
        project = UUID.randomUUID();
        jdbc.update("INSERT INTO project(id, name) VALUES (?, 'ERP')", project);
        jdbc.update("INSERT INTO project_version(id, project_id, revision) VALUES (?, ?, 'v1')", version, project);
        jdbc.update("INSERT INTO investigation(id, project_version_id, title, description) VALUES (?, ?, 'Erro', 'Teste')",
                investigation, version);
    }

    @Test
    void upgradesV4WithoutChangingExistingAttachments() {
        var legacy = Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
                .schemas("legacy_trace");
        legacy.target("4").load().migrate();
        UUID trace = UUID.randomUUID();
        jdbc.update("INSERT INTO legacy_trace.project(id, name) VALUES (?, 'Legado')", project);
        jdbc.update("INSERT INTO legacy_trace.project_version(id, project_id, revision) VALUES (?, ?, 'v1')",
                version, project);
        jdbc.update("""
                INSERT INTO legacy_trace.investigation(id, project_version_id, title, description)
                VALUES (?, ?, 'Erro', 'Teste')
                """, investigation, version);
        jdbc.update("""
                INSERT INTO legacy_trace.stack_trace(id, investigation_id, content, redacted, created_at)
                VALUES (?, ?, ?, true, now())
                """, trace, investigation, "Error\r\n***");
        legacy.target("5").load().migrate();
        UUID analysis = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO legacy_trace.stack_trace_analysis(id, stack_trace_id, project_version_id, request_id,
                    revision, parser_version, application_packages, created_at, status, exception_count, frame_count, warning_count)
                VALUES (?, ?, ?, ?, 'v1', '1.0.0', 'com.loja', now(), 'PARTIAL', 1, 0, 1)
                """, analysis, trace, version, trace);
        var upgrade = legacy.target("6").load();
        assertThat(upgrade.migrate().migrationsExecuted).isEqualTo(1);
        assertThat(upgrade.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForObject("SELECT application_packages FROM legacy_trace.project WHERE id = ?",
                String.class, project)).isNull();
        assertThat(jdbc.queryForObject("SELECT application_packages FROM legacy_trace.stack_trace_analysis WHERE id = ?",
                String.class, analysis)).isEqualTo("com.loja");
        assertThat(jdbc.queryForObject("SELECT content FROM legacy_trace.stack_trace WHERE id = ? AND redacted",
                String.class, trace)).isEqualTo("Error\r\n***");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM legacy_trace.stack_trace_analysis WHERE stack_trace_id = ?",
                Long.class, trace)).isOne();
    }

    @Test
    void restoresCompleteStructureAndAllAssessmentsFromStoredTrace() {
        jdbc.update("INSERT INTO project(id, name) VALUES (?, 'Loja')", PROJECT);
        jdbc.update("UPDATE project_version SET project_id = ? WHERE id = ?", PROJECT, version);
        String text = """
                Error: mensagem
                    at com.loja.Pedido.salvar(Pedido.java:5)
                    at java.base/java.lang.Thread.start0(Native Method)
                    Suppressed: IOException
                        ... 1 more
                Caused by: IllegalArgumentException: erro
                segunda linha
                    at com.loja.Item.validar(Unknown Source)
                    ... 2 more
                """;
        var trace = traces.add(investigation, text).id();
        var created = service.analyze(investigation, trace);
        var saved = service.get(investigation, trace, created.id());
        assertThat(saved.analysis()).isEqualTo(new JavaStackTraceParser().parse(text));
        assertThat(saved.assessments()).isEqualTo(inspections.inspect(investigation, trace));
        assertThat(saved.summary().projectVersionId()).isEqualTo(version);
        assertThat(saved.summary().revision()).isEqualTo("v1");
        assertThat(saved.summary().applicationPackages()).containsExactly("com.loja");
        assertThat(saved.summary().status()).isEqualTo(AnalysisStatus.COMPLETE);
        assertThat(saved.summary().exceptionCount()).isEqualTo(3);
        assertThat(saved.summary().frameCount()).isEqualTo(6);
        assertThat(saved.toString()).doesNotContain("mensagem", "com.loja");
        assertThat(service.list(investigation, trace, 0, 10).items()).containsExactly(saved.summary());
    }

    @Test
    void preservesWarningsAndNeverCopiesUnmaskedInput() {
        UUID trace = traces.add(investigation, "Error: exemplo\nsenha=valor-ficticio\n at quebrado").id();
        var saved = service.get(investigation, trace, service.analyze(investigation, trace).id());
        assertThat(saved.analysis()).isEqualTo(new JavaStackTraceParser().parse("Error: exemplo\n***\n at quebrado"));
        assertThat(saved.summary().status()).isEqualTo(AnalysisStatus.PARTIAL);
        assertThat(saved.summary().warningCount()).isEqualTo(2);
        assertThat(saved.assessments()).isEmpty();
        assertThat(saved.analysis().exceptions().getFirst().message()).isEqualTo("exemplo");
    }

    @Test
    void reprocessesOnlyWithNewKeyAndPaginatesHistory() {
        UUID trace = traces.add(investigation, "texto sem estrutura").id();
        var first = service.analyze(investigation, trace);
        assertThat(first.created()).isTrue();
        assertThat(service.analyze(investigation, trace)).isEqualTo(new StackTraceAnalysisService.Submission(first.id(), false));
        var request = UUID.randomUUID();
        var second = service.analyze(investigation, trace, request);
        assertThat(second.created()).isTrue();
        assertThat(service.analyze(investigation, trace, request).id()).isEqualTo(second.id());
        var page = service.list(investigation, trace, 0, 1);
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(SavedAnalysis.Summary::id).containsExactly(second.id());
        assertThat(service.list(investigation, trace, 1, 1).items().getFirst().id()).isEqualTo(first.id());
        var saved = service.get(investigation, trace, first.id());
        assertThat(saved.analysis().status()).isEqualTo(AnalysisStatus.UNRECOGNIZED);
        assertThat(saved.summary().applicationPackages()).isEmpty();
        assertThatThrownBy(() -> service.list(investigation, trace, 0, 101)).isInstanceOf(BusinessException.class);
    }

    @Test
    void scopesHistoryAndBlocksWritesAfterCompletion() {
        UUID trace = traces.add(investigation, "Error").id();
        UUID another = traces.add(investigation, "RuntimeException").id();
        UUID id = service.analyze(investigation, trace).id();
        UUID other = investigations.create(version, "Outro", "Teste", null, null).id();
        assertThatThrownBy(() -> service.get(investigation, another, id)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.analyze(other, trace)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.list(other, trace, 0, 1)).isInstanceOf(ResourceNotFoundException.class);
        investigations.transition(investigation, InvestigationStatus.IN_PROGRESS);
        investigations.transition(investigation, InvestigationStatus.COMPLETED);
        assertThatThrownBy(() -> service.analyze(investigation, trace, UUID.randomUUID()))
                .isInstanceOf(BusinessException.class);
        assertThat(service.get(investigation, trace, id).summary().id()).isEqualTo(id);
        investigations.archive(investigation);
        assertThatThrownBy(() -> service.get(investigation, trace, id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void archivedProjectAllowsHistoryOnly() {
        UUID trace = traces.add(investigation, "Error").id();
        var saved = service.analyze(investigation, trace);
        projects.archive(project);
        assertThatThrownBy(() -> service.analyze(investigation, trace, UUID.randomUUID()))
                .isInstanceOf(BusinessException.class);
        assertThat(service.get(investigation, trace, saved.id()).summary().id()).isEqualTo(saved.id());
    }

    @Test
    void serializesDuplicateRequestsAndWritesMultipleBatches() throws Exception {
        UUID trace = traces.add(investigation, "Error\n" + " at com.loja.App.run(App.java:3)\n".repeat(257)).id();
        var start = new CyclicBarrier(2);
        Callable<StackTraceAnalysisService.Submission> job = () -> {
            start.await(10, TimeUnit.SECONDS);
            return service.analyze(investigation, trace);
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(job);
            var b = pool.submit(job);
            var results = List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
            assertThat(results).extracting(StackTraceAnalysisService.Submission::created)
                    .containsExactlyInAnyOrder(true, false);
            assertThat(results.getFirst().id()).isEqualTo(results.getLast().id());
            assertThat(service.list(investigation, trace, 0, 10).total()).isOne();
            assertThat(service.get(investigation, trace, results.getFirst().id()).assessments()).hasSize(257);
        }
    }

    @Test
    void rollsBackEntireSnapshotWhenLastBatchFails() {
        UUID trace = traces.add(investigation, "Error\n at App.run(App.java:1)\n***").id();
        jdbc.execute("ALTER TABLE parsing_warning ADD CONSTRAINT fixture_failure CHECK (ordinal < 1) NOT VALID");
        try {
            assertThatThrownBy(() -> service.analyze(investigation, trace)).isInstanceOf(DataIntegrityViolationException.class);
            assertThat(service.list(investigation, trace, 0, 10).total()).isZero();
        } finally {
            jdbc.execute("ALTER TABLE parsing_warning DROP CONSTRAINT fixture_failure");
        }
        assertThat(service.analyze(investigation, trace).created()).isTrue();
    }
}
