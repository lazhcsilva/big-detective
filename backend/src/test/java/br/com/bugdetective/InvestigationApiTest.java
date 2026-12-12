package br.com.bugdetective;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class InvestigationApiTest {
    private static final String API = "/api/v1/investigations";
    private static final String BODY = """
            {"projectVersionId":"%s","title":"Falha","description":"Erro ao salvar",
             "expectedBehavior":"Salvar","observedBehavior":"Exceção"}
            """;

    @Container
    static final PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", db::getJdbcUrl);
        properties.add("spring.datasource.username", db::getUsername);
        properties.add("spring.datasource.password", db::getPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    private final UUID project = UUID.randomUUID();

    private UUID setupVersion() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO project(id, name) VALUES (?, 'ERP')", project);
        jdbc.update("INSERT INTO project_version(id, project_id, revision) VALUES (?, ?, 'v1')", id, project);
        return id;
    }

    private ResultActions submit(UUID version) throws Exception {
        return mvc.perform(post(API).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY.formatted(version)));
    }

    private String create(UUID version) throws Exception {
        return submit(version).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.projectVersionId").value(version.toString()))
                .andReturn().getResponse().getHeader("Location");
    }

    private ResultActions change(String url, String next) throws Exception {
        return mvc.perform(patch(url + "/status").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + next + "\"}"));
    }

    @Test
    void editsAndCompletesWithoutChangingVersion() throws Exception {
        var version = setupVersion();
        String url = create(version);
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.expectedBehavior").value("Salvar"));
        var body = BODY.formatted(UUID.randomUUID()).replace("Falha", "Cadastro");
        mvc.perform(put(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Cadastro"))
                .andExpect(jsonPath("$.projectVersionId").value(version.toString()));
        change(url, "COMPLETED").andExpect(status().isUnprocessableEntity());
        change(url, "IN_PROGRESS").andExpect(status().isOk());
        change(url, "COMPLETED").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        change(url, "CANCELLED").andExpect(status().isUnprocessableEntity());
        mvc.perform(put(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void filtersHistoryAndPaginates() throws Exception {
        var version = setupVersion();
        String first = create(version);
        change(first, "IN_PROGRESS").andExpect(status().isOk());
        change(first, "CANCELLED").andExpect(status().isOk());
        create(version);
        mvc.perform(get(API).param("projectId", project.toString()).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].status").value("CREATED"));
        mvc.perform(get(API).param("projectVersionId", version.toString()).param("status", "CANCELLED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get(API).param("projectVersionId", version.toString()).param("projectId", UUID.randomUUID().toString()))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void preservesArchivedRow() throws Exception {
        UUID version = setupVersion();
        String url = create(version);
        change(url, "CANCELLED").andExpect(status().isOk());
        change(url, "IN_PROGRESS").andExpect(status().isUnprocessableEntity());
        mvc.perform(delete(url).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(get(API).param("projectId", project.toString())).andExpect(jsonPath("$.total").value(0));
        assertThat(jdbc.queryForObject("SELECT archived_at IS NOT NULL FROM investigation WHERE project_version_id = ?",
                Boolean.class, version)).isTrue();
    }

    @Test
    void archivedProjectIsReadOnly() throws Exception {
        var version = setupVersion();
        String url = create(version);
        jdbc.update("UPDATE project SET archived_at = now() WHERE id = ?", project);
        mvc.perform(get(url)).andExpect(status().isOk());
        submit(version).andExpect(status().isUnprocessableEntity());
        change(url, "IN_PROGRESS").andExpect(status().isUnprocessableEntity());
        mvc.perform(delete(url).with(csrf())).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void validatesInputAndCsrf() throws Exception {
        submit(UUID.randomUUID()).andExpect(status().isNotFound());
        mvc.perform(post(API)).andExpect(status().isForbidden());
        mvc.perform(post(API).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isArray());
        mvc.perform(get(API).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get(API).param("status", "INVALID")).andExpect(status().isBadRequest());
        mvc.perform(patch(API + "/" + UUID.randomUUID() + "/status")).andExpect(status().isForbidden());
    }

    @Test
    void exposesContextAndFiltersTitlesBeforePagination() throws Exception {
        var version = setupVersion();
        String url = create(version);
        jdbc.update("UPDATE investigation SET title = 'Alíquota 5%' WHERE project_version_id = ?", version);
        create(version);
        mvc.perform(get(API).param("title", "QUOTA 5%").param("size", "1").param("projectId", project.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Alíquota 5%"));
        mvc.perform(get(url + "/context")).andExpect(status().isOk())
                .andExpect(jsonPath("$.projectName").value("ERP")).andExpect(jsonPath("$.revision").value("v1"))
                .andExpect(jsonPath("$.archived").value(false));
        jdbc.update("UPDATE project SET archived_at = now() WHERE id = ?", project);
        mvc.perform(get(url + "/context")).andExpect(jsonPath("$.archived").value(true));
        jdbc.update("UPDATE investigation SET archived_at = now() WHERE project_version_id = ?", version);
        mvc.perform(get(url + "/context")).andExpect(status().isNotFound());
    }
}
