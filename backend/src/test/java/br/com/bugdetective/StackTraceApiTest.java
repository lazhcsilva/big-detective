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
class StackTraceApiTest {
    private static final String API = "/api/v1/investigations";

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

    private UUID setupInvestigation() {
        UUID version = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO project(id, name) VALUES (?, 'ERP') ON CONFLICT DO NOTHING", project);
        jdbc.update("INSERT INTO project_version(id, project_id, revision) VALUES (?, ?, ?)",
                version, project, version.toString());
        jdbc.update("INSERT INTO investigation(id, project_version_id, title, description) VALUES (?, ?, 'Erro', 'Teste')",
                id, version);
        return id;
    }

    private String base(UUID id) {
        return API + "/" + id + "/stack-traces";
    }

    private ResultActions send(UUID id, String text) throws Exception {
        return mvc.perform(post(base(id)).with(csrf()).contentType(MediaType.TEXT_PLAIN)
                .content(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test
    void preservesFormatAndScopesDetail() throws Exception {
        var id = setupInvestigation();
        String text = "Exceção\r\n\tat app.A$B.run(A.java:2)\n\nCaused by: C:\\local\n";
        mvc.perform(get(base(id))).andExpect(jsonPath("$.total").value(0));
        String location = send(id, text).andExpect(status().isCreated())
                .andExpect(jsonPath("$.redacted").value(false)).andExpect(jsonPath("$.content").doesNotExist())
                .andReturn().getResponse().getHeader("Location");
        send(id, "Outro erro").andExpect(status().isCreated());
        mvc.perform(get(base(id)).param("size", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].content").doesNotExist());
        mvc.perform(get(location)).andExpect(status().isOk()).andExpect(jsonPath("$.content").value(text))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get(location.replace(id.toString(), setupInvestigation().toString())))
                .andExpect(status().isNotFound());
    }

    @Test
    void masksBeforeStorage() throws Exception {
        var id = setupInvestigation();
        String text = "Erro\nAuthorization: Bearer exemplo\r\npassword=exemplo\nhttps://user:exemplo@host\n\tat app.run";
        send(id, text).andExpect(status().isCreated()).andExpect(jsonPath("$.redacted").value(true));
        assertThat(jdbc.queryForObject("SELECT content FROM stack_trace WHERE investigation_id = ?", String.class, id))
                .isEqualTo("Erro\n***\r\n***\n***\n\tat app.run");
    }

    @Test
    void boundsUtf8AndRejectsInvalidData() throws Exception {
        var id = setupInvestigation();
        String limit = "á".repeat(131072);
        send(id, limit).andExpect(status().isCreated());
        send(id, limit + "x").andExpect(status().isPayloadTooLarge());
        send(id, "\n  ").andExpect(status().isUnprocessableEntity());
        send(id, "abc\0").andExpect(status().isUnprocessableEntity());
        send(id, "-----BEGIN PRIVATE KEY-----").andExpect(status().isUnprocessableEntity());
        mvc.perform(post(base(id)).with(csrf()).contentType(MediaType.TEXT_PLAIN).content(new byte[]{-1}))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get(base(id))).andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void enforcesVisibilityAndCsrf() throws Exception {
        var id = setupInvestigation();
        mvc.perform(post(base(id)).contentType(MediaType.TEXT_PLAIN).content("Erro")).andExpect(status().isForbidden());
        send(UUID.randomUUID(), "Erro").andExpect(status().isNotFound());
        var url = send(id, "Erro").andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        for (String state : new String[]{"COMPLETED", "CANCELLED"}) {
            jdbc.update("UPDATE investigation SET status = ? WHERE id = ?", state, id);
            send(id, "Erro").andExpect(status().isUnprocessableEntity());
            mvc.perform(get(url)).andExpect(status().isOk());
        }
        jdbc.update("UPDATE investigation SET archived_at = now() WHERE id = ?", id);
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(get(base(id))).andExpect(status().isNotFound());
        send(id, "Erro").andExpect(status().isNotFound());
    }

    @Test
    void archivedProjectIsReadOnly() throws Exception {
        var id = setupInvestigation();
        jdbc.update("UPDATE project SET archived_at = now() WHERE id = ?", project);
        send(id, "Erro").andExpect(status().isUnprocessableEntity());
        mvc.perform(get(base(id))).andExpect(status().isOk());
    }
}
