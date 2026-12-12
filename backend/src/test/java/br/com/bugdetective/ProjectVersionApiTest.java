package br.com.bugdetective;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ProjectVersionApiTest {
    private static final String API = "/api/v1/projects";
    @Container
    static final PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17-alpine");
    @TempDir
    static Path root;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", db::getJdbcUrl);
        properties.add("spring.datasource.username", db::getUsername);
        properties.add("spring.datasource.password", db::getPassword);
        properties.add("bugdetective.source-root", root::toString);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    private String versions(Path directory) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO project(id, name, source_path) VALUES (?, ?, ?)", id, "ERP", directory.toString());
        return API + "/" + id + "/versions";
    }

    private org.springframework.test.web.servlet.ResultActions register(String url, String revision) throws Exception {
        return mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(java.util.Map.of("revision", revision, "branch", " release "))));
    }

    @Test
    void scopesVersionsToEachProject() throws Exception {
        String first = versions(root);
        String second = versions(root);
        var response = register(first, " v1 ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision").value("v1"))
                .andExpect(jsonPath("$.branch").value("release")).andReturn().getResponse();
        String url = response.getHeader("Location");
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value("v1"));
        mvc.perform(get(url.replace(first, second))).andExpect(status().isNotFound());
        register(first, "v1").andExpect(status().isConflict());
        register(second, "v1").andExpect(status().isCreated());
        register(first, "v2").andExpect(status().isCreated());
        mvc.perform(get(first).param("size", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].revision").value("v2"));
        mvc.perform(get(first).param("size", "0")).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsInvalidAndArchivedProjects() throws Exception {
        String url = versions(root);
        register(url, "   ").andExpect(status().isBadRequest());
        register(API + "/" + UUID.randomUUID() + "/versions", "v1").andExpect(status().isNotFound());
        mvc.perform(post(url + "/git").with(csrf())).andExpect(status().isUnprocessableEntity());
        mvc.perform(post(url)).andExpect(status().isForbidden());
        mvc.perform(post(url + "/git")).andExpect(status().isForbidden());
        mvc.perform(delete(url.replace("/versions", "")).with(csrf())).andExpect(status().isNoContent());
        register(url, "v1").andExpect(status().isNotFound());
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(post(url + "/git").with(csrf())).andExpect(status().isNotFound());
    }

    @Test
    void readsLocalRefsAndDetachedHead() throws Exception {
        Path project = Files.createDirectory(root.resolve("repo"));
        Path git = project.resolve(".git");
        Files.createDirectories(git.resolve("refs/heads"));
        Path head = Files.writeString(git.resolve("HEAD"), "ref: refs/heads/main\n");
        Path branch = Files.writeString(git.resolve("refs/heads/main"), "a".repeat(40) + "\n");
        String url = versions(project) + "/git";
        mvc.perform(post(url).with(csrf())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision").value("a".repeat(40))).andExpect(jsonPath("$.branch").value("main"));
        Files.delete(branch);
        Files.writeString(git.resolve("packed-refs"), "a".repeat(40) + " refs/heads/main\n");
        mvc.perform(post(url).with(csrf())).andExpect(status().isConflict());
        Files.writeString(head, "b".repeat(40));
        mvc.perform(post(url).with(csrf())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.revision").value("b".repeat(40))).andExpect(jsonPath("$.branch").isEmpty());
    }

    @Test
    void rejectsExternalGitDirectory(@TempDir Path outside) throws Exception {
        Path project = Files.createDirectory(root.resolve("linked"));
        Files.writeString(outside.resolve("HEAD"), "c".repeat(40));
        Files.createSymbolicLink(project.resolve(".git"), outside);
        mvc.perform(post(versions(project) + "/git").with(csrf())).andExpect(status().isUnprocessableEntity());
        mvc.perform(post(versions(outside) + "/git").with(csrf())).andExpect(status().isUnprocessableEntity());
    }
}
