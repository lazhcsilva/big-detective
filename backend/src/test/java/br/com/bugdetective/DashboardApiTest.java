package br.com.bugdetective;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class DashboardApiTest {
    private static final String API = "/api/v1/dashboard";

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

    @Test
    @org.springframework.transaction.annotation.Transactional
    void emptyDashboard() throws Exception {
        mvc.perform(get(API)).andExpect(status().isOk())
                .andExpect(jsonPath("$.activeProjects").value(0))
                .andExpect(jsonPath("$.investigations.created").value(0))
                .andExpect(jsonPath("$.recent").isEmpty());
        mvc.perform(post(API).with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void countsVisibleHistoryIndependentlyOfRecentLimit() throws Exception {
        var project = UUID.randomUUID();
        var version = UUID.randomUUID();
        jdbc.update("INSERT INTO project(id,name) VALUES (?, 'ERP'), (gen_random_uuid(), 'Loja')", project);
        jdbc.update("INSERT INTO project_version(id,project_id,revision) VALUES (?,?,'v1')", version, project);
        var states = new String[]{"CREATED","IN_PROGRESS","COMPLETED","CANCELLED","CREATED","COMPLETED","CANCELLED"};
        for (int n = 0; n < states.length; n++) {
            jdbc.update("""
                    INSERT INTO investigation(id,project_version_id,title,description,status,created_at)
                    VALUES (gen_random_uuid(), ?, ?, 'Restrito', ?, now() + ? * interval '1 minute')
                    """, version, "Caso " + n, states[n], n);
        }
        jdbc.update("UPDATE investigation SET archived_at = now() WHERE title = 'Caso 6' AND project_version_id = ?", version);
        jdbc.update("UPDATE project SET archived_at = now() WHERE id = ?", project);
        mvc.perform(get(API)).andExpect(status().isOk())
                .andExpect(jsonPath("$.activeProjects").value(1))
                .andExpect(jsonPath("$.investigations.created").value(2))
                .andExpect(jsonPath("$.investigations.inProgress").value(1))
                .andExpect(jsonPath("$.investigations.completed").value(2))
                .andExpect(jsonPath("$.investigations.cancelled").value(1))
                .andExpect(jsonPath("$.recent.length()").value(5))
                .andExpect(jsonPath("$.recent[0].title").value("Caso 5"))
                .andExpect(jsonPath("$.recent[4].title").value("Caso 1"))
                .andExpect(jsonPath("$.recent[0].projectName").value("ERP"))
                .andExpect(jsonPath("$.recent[0].description").doesNotExist());
    }
}
