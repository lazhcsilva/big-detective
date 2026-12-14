package br.com.bugdetective;

import br.com.bugdetective.stacktrace.application.StackTraceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class StackTraceAnalysisApiTest {
    @Container
    static final PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17-alpine");
    @TempDir static Path root;
    private static final UUID PROJECT = UUID.randomUUID();
    private static final String API = "/api/v1/investigations/";
    private static final String PATH = "src/main/java/com/loja/Item.java";
    private static final String CODE = "package com.loja;\nclass Item {}\n";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", db::getJdbcUrl);
        registry.add("spring.datasource.username", db::getUsername);
        registry.add("spring.datasource.password", db::getPassword);
        registry.add("bugdetective.source-root", () -> root.toString());
        registry.add("bugdetective.classification.projects." + PROJECT + "[0]", () -> "com.loja");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StackTraceService traces;
    @Autowired ObjectMapper mapper;
    private final UUID investigation = UUID.randomUUID();
    private final UUID version = UUID.randomUUID();
    private String base;

    @BeforeEach
    void setup() {
        jdbc.update("INSERT INTO project(id, name) VALUES (?, 'Loja') ON CONFLICT DO NOTHING", PROJECT);
        jdbc.update("INSERT INTO project_version(id, project_id, revision) VALUES (?, ?, ?)",
                version, PROJECT, version.toString());
        jdbc.update("INSERT INTO investigation(id, project_version_id, title, description) VALUES (?, ?, 'Erro', 'Teste')",
                investigation, version);
        base = attach("""
                Error: falha
                    at java.lang.Thread.run(Thread.java:10)
                Caused by: exemplo.Falha: detalhe
                    at com.loja.Item.run(Item.java:2)
                    ... 1 more
                """);
    }

    private String attach(String content) {
        return API + investigation + "/stack-traces/" + traces.add(investigation, content).id() + "/analyses";
    }

    private String create(String url) throws Exception {
        return mvc.perform(post(url).with(csrf())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.created").value(true)).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getHeader("Location");
    }

    private String legacyAnalysis(String fixture) throws Exception {
        try (var stream = getClass().getResourceAsStream("/legacy-java/" + fixture + ".txt")) {
            return create(attach(new String(java.util.Objects.requireNonNull(stream).readAllBytes(), StandardCharsets.UTF_8)));
        }
    }

    @Test
    void legacyJava8FacesRetainsOnlyBusinessCallAfterFiltering() throws Exception {
        String detail = legacyAnalysis("java8-jsf");
        mvc.perform(get(detail)).andExpect(jsonPath("$.summary.status").value("COMPLETE"))
                .andExpect(jsonPath("$.deepestCauseLine").value(6))
                .andExpect(jsonPath("$.summary.frameCount").value(9));
        mvc.perform(get(detail + "/frames?category=APPLICATION")).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(5))
                .andExpect(jsonPath("$.items[0].traceLine").value(7));
        mvc.perform(get(detail + "/frames?hideFrameworks=true")).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[1].location").value("NATIVE"))
                .andExpect(jsonPath("$.items[2].category").value("JDK"));
    }

    @Test
    void legacyEjbTransactionPreservesCausesProxiesAndReconstructedFrames() throws Exception {
        String detail = legacyAnalysis("ejb-hibernate");
        mvc.perform(get(detail)).andExpect(jsonPath("$.summary.status").value("COMPLETE"))
                .andExpect(jsonPath("$.summary.exceptionCount").value(4))
                .andExpect(jsonPath("$.deepestCauseLine").value(12))
                .andExpect(jsonPath("$.exceptions[3].qualifiedName").value("java.sql.SQLIntegrityConstraintViolationException"));
        mvc.perform(get(detail + "/frames?category=GENERATED")).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].rule").value("WELD_PROXY"));
        mvc.perform(get(detail + "/frames?headerLine=12")).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[1].moduleName").value("deployment.loja.ear.dados.jar"))
                .andExpect(jsonPath("$.items[1].origin").value("RECONSTRUCTED"))
                .andExpect(jsonPath("$.items[1].markerLine").value(14))
                .andExpect(jsonPath("$.items[1].traceLine").value(10))
                .andExpect(jsonPath("$.items[2].traceLine").value(3));
    }

    @Test
    void legacyLongEclipseStackKeepsPhysicalLinesAndStopsAtNextThread() throws Exception {
        String detail = create(attach("Thread [worker-1] (Suspended)\r\n"
                + "org.jboss.invocation.InterceptorContext.proceed() line: 72\r\n".repeat(1000)
                + "com.loja.PedidoDAO.inserir(Pedido) line: 3\r\n"
                + "Thread [worker-2] (Suspended)\r\ncom.loja.Outra.executar() line: 1"));
        mvc.perform(get(detail)).andExpect(jsonPath("$.summary.status").value("PARTIAL"))
                .andExpect(jsonPath("$.summary.exceptionCount").value(0))
                .andExpect(jsonPath("$.warnings[1].code").value("MULTIPLE_THREADS"))
                .andExpect(jsonPath("$.warnings[1].traceLine").value(1003));
        mvc.perform(get(detail + "/frames?page=10&size=100")).andExpect(jsonPath("$.total").value(1001))
                .andExpect(jsonPath("$.items[0].traceLine").value(1002));
        mvc.perform(get(detail + "/frames?hideFrameworks=true")).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(1001));
    }

    @Test
    void interpretsAnAttachmentCreatedThroughHttp() throws Exception {
        String attachments = API + investigation + "/stack-traces";
        String location = mvc.perform(post(attachments).with(csrf()).contentType("text/plain")
                        .content("Error: pedido\n at exemplo.App.run(App.java:7)"))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        String detail = create(location + "/analyses");
        mvc.perform(get(detail)).andExpect(status().isOk()).andExpect(jsonPath("$.summary.status").value("COMPLETE"));
        mvc.perform(get(detail + "/frames")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].lineNumber").value(7));
    }

    @Test
    void createsUsingRealSessionTokenAndReprocessesOncePerKey() throws Exception {
        mvc.perform(post(base)).andExpect(status().isForbidden());
        var token = mvc.perform(get("/api/v1/csrf")).andExpect(status().isOk()).andReturn();
        var csrf = mapper.readTree(token.getResponse().getContentAsByteArray());
        var first = mvc.perform(post(base).session((MockHttpSession) token.getRequest().getSession())
                        .header(csrf.get("headerName").asText(), csrf.get("token").asText()))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        mvc.perform(post(base).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.created").value(false))
                .andExpect(header().string("Location", first));
        String key = UUID.randomUUID().toString();
        var second = mvc.perform(post(base).with(csrf()).header("Idempotency-Key", key))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        assertThat(second).isNotEqualTo(first);
        mvc.perform(post(base).with(csrf()).header("Idempotency-Key", key))
                .andExpect(status().isOk()).andExpect(header().string("Location", second));
        mvc.perform(get(base).param("size", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(second.substring(second.lastIndexOf('/') + 1)))
                .andExpect(jsonPath("$.items[0].requestId").doesNotExist())
                .andExpect(jsonPath("$.items[0].applicationPackages").doesNotExist());
    }

    @Test
    void returnsCauseAndStableFilteredFrames() throws Exception {
        var detail = create(base);
        mvc.perform(get(detail)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.summary.frameCount").value(3)).andExpect(jsonPath("$.deepestCauseLine").value(3))
                .andExpect(jsonPath("$.exceptions[1].parentLine").value(1))
                .andExpect(jsonPath("$.exceptions[1].message").value("detalhe"))
                .andExpect(jsonPath("$.exceptions[1].frames").doesNotExist());
        mvc.perform(get(detail + "/frames").param("category", "APPLICATION").param("headerLine", "3")
                        .param("relevance", "MEDIUM")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(2))
                .andExpect(jsonPath("$.items[0].rule").value("PROJECT_PACKAGE"));
        mvc.perform(get(detail + "/frames?category=JDK&size=1&page=1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].id").value(3))
                .andExpect(jsonPath("$.items[0].origin").value("RECONSTRUCTED"))
                .andExpect(jsonPath("$.items[0].markerLine").value(5));
        mvc.perform(get(detail + "/frames/1/source")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void exposesOnlyVerifiedSavedReferenceAndRechecksDirectory(@TempDir Path outside) throws Exception {
        Path project = Files.createDirectory(root.resolve("repo"));
        Path file = project.resolve(PATH);
        Files.createDirectories(file.getParent());
        Files.writeString(file, CODE);
        String revision;
        try (var git = Git.init().setDirectory(project.toFile()).call()) {
            git.add().addFilepattern(".").call();
            revision = git.commit().setMessage("fixture").setAuthor("Test", "test@example.org")
                    .setCommitter("Test", "test@example.org").call().name();
        }
        jdbc.update("UPDATE project SET source_path = ? WHERE id = ?", project.toString(), PROJECT);
        try {
            jdbc.update("UPDATE project_version SET revision = ? WHERE id = ?", revision, version);
            String detail = create(base);
            String source = detail + "/frames/2/source";
            mvc.perform(get(detail + "/frames?relevance=HIGH")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].id").value(2)).andExpect(jsonPath("$.items[0].sourceStatus").value("RESOLVED"))
                    .andExpect(jsonPath("$.items[0].content").doesNotExist());
            Files.writeString(file, "rascunho");
            mvc.perform(get(source)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.content").value(CODE)).andExpect(jsonPath("$.relativePath").value(PATH))
                    .andExpect(jsonPath("$.lineNumber").value(2)).andExpect(jsonPath("$.revision").value(revision))
                    .andExpect(content().string(not(containsString(root.toString()))));
            String projectUrl = "/api/v1/projects/" + PROJECT;
            var changes = mapper.createObjectNode().put("name", "Loja").put("sourcePath", project.toString());
            changes.putArray("applicationPackages").add("outro.pacote");
            mvc.perform(put(projectUrl).with(csrf()).contentType("application/json").content(changes.toString()))
                    .andExpect(status().isOk());
            mvc.perform(get(source)).andExpect(status().isUnprocessableEntity());
            String next = mvc.perform(post(base).with(csrf()).header("Idempotency-Key", UUID.randomUUID()))
                    .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
            mvc.perform(get(next + "/frames?category=APPLICATION")).andExpect(jsonPath("$.total").value(0));
            mvc.perform(get(detail + "/frames?category=APPLICATION")).andExpect(jsonPath("$.total").value(1));
            changes.remove("applicationPackages");
            changes.put("inheritPackages", true);
            mvc.perform(put(projectUrl).with(csrf()).contentType("application/json").content(changes.toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.applicationPackages[0]").value("com.loja"));
            mvc.perform(get(source)).andExpect(status().isOk());
            jdbc.update("UPDATE project SET source_path = ? WHERE id = ?", outside.toString(), PROJECT);
            mvc.perform(get(source)).andExpect(status().isUnprocessableEntity())
                    .andExpect(content().string(not(containsString(outside.toString()))));
        } finally {
            jdbc.update("UPDATE project SET source_path = NULL, application_packages = NULL WHERE id = ?", PROJECT);
        }
    }

    @Test
    void searchesBeforePaginationAndPreservesOriginalFrameIds() throws Exception {
        String detail = create(attach("Error\n at org.springframework.App.run(App.java:1)\n"
                + " at exemplo.App.save(App.java:2)\n at exemplo.App.run(App.java:3)"));
        mvc.perform(get(detail + "/frames?q=APP.RuN&hideFrameworks=true&size=1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(3));
        mvc.perform(get(detail + "/frames?q=run&size=1&page=1"))
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].id").value(3));
        mvc.perform(get(detail + "/frames").param("q", "x".repeat(161))).andExpect(status().isBadRequest());
    }

    @Test
    void validatesInputsAndDeniesUnlistedOperations() throws Exception {
        String detail = create(base);
        for (String query : new String[]{"size=101", "page=-1", "headerLine=0", "category=BAD", "relevance=BAD"}) {
            mvc.perform(get(detail + "/frames?" + query)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }
        mvc.perform(get(base + "?size=0")).andExpect(status().isBadRequest());
        mvc.perform(post(base).with(csrf()).header("Idempotency-Key", "bad")).andExpect(status().isBadRequest());
        mvc.perform(get(detail + "/frames/0/source")).andExpect(status().isBadRequest());
        mvc.perform(get(detail + "/frames/99/source")).andExpect(status().isNotFound());
        mvc.perform(delete(detail).with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    void isolatesHistoryAndHonorsClosedInvestigations() throws Exception {
        var detail = create(base);
        String wrong = detail.replace(base, attach("Error"));
        mvc.perform(get(wrong)).andExpect(status().isNotFound());
        mvc.perform(get(wrong + "/frames/2/source")).andExpect(status().isNotFound());
        mvc.perform(get(detail.replace(investigation.toString(), UUID.randomUUID().toString())))
                .andExpect(status().isNotFound());
        jdbc.update("UPDATE investigation SET status = 'COMPLETED' WHERE id = ?", investigation);
        mvc.perform(post(base).with(csrf())).andExpect(status().isUnprocessableEntity());
        mvc.perform(get(detail)).andExpect(status().isOk());
        jdbc.update("UPDATE investigation SET archived_at = now() WHERE id = ?", investigation);
        mvc.perform(get(detail)).andExpect(status().isNotFound());
    }

    @Test
    void preservesMaskingAndUnknownResults() throws Exception {
        var partial = create(attach("Error: falha\nsenha=exemplo-ficticio\n at truncado"));
        mvc.perform(get(partial)).andExpect(jsonPath("$.summary.status").value("PARTIAL"))
                .andExpect(jsonPath("$.warnings[0].code").value("MASKED_LINE"))
                .andExpect(content().string(not(containsString("exemplo-ficticio"))));
        var unknown = create(attach("sem estrutura"));
        mvc.perform(get(unknown)).andExpect(jsonPath("$.summary.status").value("UNRECOGNIZED"))
                .andExpect(jsonPath("$.exceptions").isEmpty()).andExpect(jsonPath("$.deepestCauseLine").doesNotExist());
    }

    @Test
    void publishesFiveOperationsAndCsrfHeader() throws Exception {
        var response = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        var paths = mapper.readTree(response.getResponse().getContentAsByteArray()).get("paths");
        String path = API + "{investigationId}/stack-traces/{stackTraceId}/analyses";
        var post = paths.required(path).required("post");
        assertThat(post.required("parameters").toString()).contains("X-CSRF-TOKEN", "Idempotency-Key");
        assertThat(post.required("responses").required("201").required("content").toString()).contains("Submission");
        for (String suffix : new String[]{"", "/{analysisId}", "/{analysisId}/frames",
                "/{analysisId}/frames/{frameId}/source"}) {
            var ok = paths.required(path + suffix).required("get").required("responses").required("200");
            assertThat(ok.required("content").toString()).contains("schema");
        }
    }
}
