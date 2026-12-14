package br.com.bugdetective.stacktrace;

import br.com.bugdetective.investigation.application.InvestigationRepository;
import br.com.bugdetective.investigation.application.InvestigationService;
import br.com.bugdetective.project.application.ProjectService;
import br.com.bugdetective.project.domain.model.Project;
import br.com.bugdetective.project.infrastructure.filesystem.LocalSourceDirectory;
import br.com.bugdetective.sourcecode.domain.SourceStatus;
import br.com.bugdetective.sourcecode.infrastructure.LocalSourceLookup;
import br.com.bugdetective.stacktrace.application.FrameInspectionService;
import br.com.bugdetective.stacktrace.application.ProjectFrameClassifiers;
import br.com.bugdetective.stacktrace.application.StackTraceService;
import br.com.bugdetective.stacktrace.domain.model.FrameAssessment;
import br.com.bugdetective.stacktrace.domain.model.FrameRelevance;
import br.com.bugdetective.stacktrace.domain.model.StackTrace;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FrameInspectionServiceTest {
    @TempDir Path root;
    private final UUID projectId = UUID.randomUUID();
    private final UUID investigation = UUID.randomUUID();
    private final UUID traceId = UUID.randomUUID();
    private final InvestigationService investigations = mock(InvestigationService.class);
    private final ProjectService projects = mock(ProjectService.class);
    private final StackTraceService traces = mock(StackTraceService.class);

    private FrameInspectionService service(String text, String revision) {
        when(traces.get(investigation, traceId)).thenReturn(StackTrace.capture(investigation, text));
        when(investigations.context(investigation)).thenReturn(
                new InvestigationRepository.Context(projectId, "Teste", revision, null, false));
        when(projects.get(projectId)).thenReturn(project(root));
        return new FrameInspectionService(investigations, projects, traces,
                new ProjectFrameClassifiers(Map.of(projectId, List.of("com.loja"))),
                new LocalSourceLookup(new LocalSourceDirectory(root.toString())));
    }

    private Project project(Path path) {
        return new Project(projectId, "Teste", null, path.toString(), Instant.EPOCH, Instant.EPOCH, null);
    }

    private String legacyTrace(String fixture) throws Exception {
        try (var stream = getClass().getResourceAsStream("/legacy-java/" + fixture + ".txt")) {
            return new String(java.util.Objects.requireNonNull(stream).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @ParameterizedTest(name = "{0} / {3} / cabeçalho {1} / posição {2}")
    @CsvSource({
            "java8-jsf,6,1,web,PedidoBean,confirmar",
            "ejb-hibernate,1,2,web,PedidoBean,confirmar",
            "ejb-hibernate,4,1,negocio,PedidoService,salvar",
            "ejb-hibernate,8,2,dados,PedidoDAO,inserir",
            "ejb-hibernate,12,2,dados,PedidoDAO,inserir",
            "eclipse,2,1,dados,PedidoDAO,inserir",
            "intellij,1,1,dados,PedidoDAO,inserir"
    })
    void legacyGitReferencesFollowSelectedRevision(String fixture, int header, int position, String module,
                                                    String type, String method) throws Exception {
        String trace = legacyTrace(fixture);
        String path = type.equals("PedidoDAO") ? "src/com/loja/" : "src/main/java/com/loja/";
        String relative = module + "/" + path + type + ".java";
        String content = "package com.loja;\nclass " + type + " {\n    void " + method + "() {}\n}\n";
        Path original = root.resolve(relative);
        Files.createDirectories(original.getParent());
        Files.writeString(original, content);
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            String first = revision(git);
            Path duplicate = root.resolve("outro/src/com/loja/" + type + ".java");
            Files.createDirectories(duplicate.getParent());
            Files.writeString(duplicate, content);
            String second = revision(git);
            Files.writeString(original, "rascunho local");

            var selected = service(trace, first);
            var file = selected.read(investigation, traceId, header, position).orElseThrow();
            assertThat(file.relativePath()).isEqualTo(relative);
            assertThat(file.content()).isEqualTo(content);
            var ambiguous = service(trace, second);
            var matches = ambiguous.inspect(investigation, traceId).stream()
                    .filter(item -> item.classified().frame().simpleClassName().equals(type)).toList();
            assertThat(matches).isNotEmpty().allMatch(item -> item.sourceStatus() == SourceStatus.AMBIGUOUS);
            assertThat(ambiguous.read(investigation, traceId, header, position)).isEmpty();
        }
    }

    private String revision(Git git) throws Exception {
        git.add().addFilepattern(".").call();
        return git.commit().setMessage("fixture").setAuthor("Test", "test@example.org")
                .setCommitter("Test", "test@example.org").call().name();
    }

    @ParameterizedTest
    @CsvSource({"eclipse,2,UNAVAILABLE,UNAVAILABLE", "intellij,1,INVALID_LINE,INVALID_LINE"})
    void legacyIdeDoesNotExposeUnverifiedLines(String fixture, int header, SourceStatus missing, SourceStatus invalid)
            throws Exception {
        String trace = legacyTrace(fixture);
        Path sources = Files.createDirectories(root.resolve("web/src/com/loja"));
        Files.writeString(sources.resolve("PedidoService.java"), "package com.loja;\nclass PedidoService {}\n");
        Files.writeString(sources.resolve("PedidoBean.java"), "package com.loja;\nclass PedidoBean {\n void confirmar() {}\n}");
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            var inspector = service(trace, revision(git));
            assertThat(inspector.inspect(investigation, traceId)).extracting(FrameAssessment::sourceStatus)
                    .containsExactly(SourceStatus.NOT_FOUND, missing, invalid, SourceStatus.RESOLVED);
            for (int i = 1; i <= 3; i++) assertThat(inspector.read(investigation, traceId, header, i)).isEmpty();
            assertThat(inspector.read(investigation, traceId, header, 4)).isPresent();
        }
    }

    @Test
    void prioritizesVerifiedLineInDeepestCauseAndRechecksAccess(@TempDir Path outside) throws Exception {
        String path = "mod/src/main/java/com/loja/Pedido.java";
        String content = "package com.loja;\nclass Pedido { class Item {} }\n";
        Files.createDirectories(root.resolve(path).getParent());
        Files.writeString(root.resolve(path), content);
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            git.add().addFilepattern(".").call();
            String revision = git.commit().setMessage("sample").setAuthor("Test", "test@example.org")
                    .setCommitter("Test", "test@example.org").call().name();
            var service = service("""
                    Error
                        at com.loja.Pedido.run(Pedido.java:1)
                        at java.base/java.lang.Thread.run(Thread.java:42)
                    Caused by: IllegalStateException
                        at com.loja.Pedido$Item.check(Pedido.java:2)
                        at com.loja.Pedido.run(Pedido.java:3)
                        at externo.App.run(Unknown Source)
                        ... 2 more
                    """, revision);
            var result = service.inspect(investigation, traceId);
            assertThat(result).extracting(FrameAssessment::relevance).containsExactly(
                    FrameRelevance.MEDIUM, FrameRelevance.CONTEXTUAL, FrameRelevance.HIGH,
                    FrameRelevance.MEDIUM, FrameRelevance.LOW, FrameRelevance.LOW, FrameRelevance.CONTEXTUAL);
            assertThat(result.get(2).reasons()).containsExactly(FrameAssessment.Reason.APPLICATION,
                    FrameAssessment.Reason.DEEPEST_RECORDED, FrameAssessment.Reason.FIRST_FRAME,
                    FrameAssessment.Reason.VERIFIED_LINE);
            assertThat(result.get(2).relativePath()).isEqualTo(path);
            assertThat(result.get(3).sourceStatus()).isEqualTo(SourceStatus.INVALID_LINE);
            assertThat(result.get(5).reasons()).contains(FrameAssessment.Reason.RECONSTRUCTED);
            assertThat(service.read(investigation, traceId, 4, 1).orElseThrow().content()).isEqualTo(content);
            assertThat(service.read(investigation, traceId, 4, 2)).isEmpty();
            assertThat(service.read(investigation, traceId, 4, 99)).isEmpty();
            when(projects.get(projectId)).thenReturn(project(outside));
            assertThat(service.read(investigation, traceId, 4, 1)).isEmpty();
        }
    }

    @Test
    void neverHighlightsManualCandidatesOrMismatchedClassNames() throws Exception {
        Files.createDirectories(root.resolve("com/loja"));
        Files.writeString(root.resolve("com/loja/Pedido.java"), "class Pedido {}");
        var service = service("""
                Error
                    at com.loja.Pedido.run(Pedido.java:1)
                    at com.loja.Outro.run(Pedido.java:1)
                    at com.loja.App.run(App.xml:1)
                    at com.loja.App.run(Native Method)
                    at com.loja.App.run(App.java:1)
                """, "v1.0");
        assertThat(service.inspect(investigation, traceId)).extracting(FrameAssessment::sourceStatus)
                .containsExactly(SourceStatus.UNVERIFIED, SourceStatus.UNAVAILABLE, SourceStatus.UNAVAILABLE,
                        SourceStatus.UNAVAILABLE, SourceStatus.NOT_FOUND);
        assertThat(service.read(investigation, traceId, 1, 1)).isEmpty();
        when(investigations.context(investigation)).thenReturn(
                new InvestigationRepository.Context(projectId, "Teste", "v1.0", null, true));
        assertThat(service.inspect(investigation, traceId).getFirst().sourceStatus()).isEqualTo(SourceStatus.UNAVAILABLE);
    }
}
