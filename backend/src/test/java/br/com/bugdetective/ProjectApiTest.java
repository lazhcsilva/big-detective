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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ProjectApiTest {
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

    private String input(String name, Path path) throws Exception {
        return json.writeValueAsString(Map.of("name", name, "sourcePath", path.toString(), "description", "Teste"));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void preservesNormalizesAndClearsProjectPackages() throws Exception {
        var input = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(input("Pacotes", root));
        input.putArray("applicationPackages").add(" com.loja ").add("com.loja").add("br.com.loja");
        var url = mvc.perform(post(API).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input.toString()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.inheritPackages").value(false))
                .andExpect(jsonPath("$.applicationPackages.length()").value(2)).andReturn().getResponse().getHeader("Location");
        mvc.perform(put(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input("Pacotes", root)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.applicationPackages[1]").value("com.loja"));
        for (String invalid : new String[]{"com.*", "a..b", "com.class", "a,b", "9invalid"}) {
            input.putArray("applicationPackages").add(invalid);
            mvc.perform(put(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input.toString()))
                    .andExpect(status().isUnprocessableEntity());
        }
        mvc.perform(get(url)).andExpect(jsonPath("$.applicationPackages.length()").value(2));
        input.putArray("applicationPackages");
        mvc.perform(put(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input.toString()))
                .andExpect(status().isOk());
        mvc.perform(get(url)).andExpect(jsonPath("$.applicationPackages").isEmpty())
                .andExpect(jsonPath("$.inheritPackages").value(false));
        input.put("inheritPackages", true);
        mvc.perform(put(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.inheritPackages").value(true));
    }

    @Test
    void lifecycleWithSessionToken() throws Exception {
        var directory = Files.createDirectory(root.resolve("erp"));
        var auth = mvc.perform(get("/api/v1/csrf")).andExpect(status().isOk()).andReturn();
        var token = json.readTree(auth.getResponse().getContentAsString());
        var session = (MockHttpSession) auth.getRequest().getSession(false);
        var created = mvc.perform(post(API).session(session)
                        .header(token.get("headerName").asText(), token.get("token").asText())
                        .contentType(MediaType.APPLICATION_JSON).content(input(" ERP ", directory)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("ERP"))
                .andReturn().getResponse();
        String url = created.getHeader("Location");
        UUID id = UUID.fromString(json.readTree(created.getContentAsString()).get("id").asText());
        assertThat(url).isEqualTo(API + "/" + id);
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.description").value("Teste"));
        mvc.perform(put(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input("Vendas", directory)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Vendas"));
        mvc.perform(get(API).param("name", "vend").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id.toString()));
        mvc.perform(get(API).param("name", "ERP")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(API).param("page", "1")).andExpect(jsonPath("$.items").isEmpty());
        jdbc.update("INSERT INTO project_version(id, project_id, revision) VALUES (?, ?, ?)",
                UUID.randomUUID(), id, "abc");
        mvc.perform(delete(url).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(get(API)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(put(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input("ERP", directory)))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT archived_at IS NOT NULL FROM project WHERE id = ?", Boolean.class, id))
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM project_version WHERE project_id = ?", Long.class, id))
                .isOne();
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        mvc.perform(post(API).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input(" ", root)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("name"));
        mvc.perform(get(API).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get(API).param("page", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get(API + "/invalid")).andExpect(status().isBadRequest());
    }

    @Test
    void blocksUnauthorizedDirectories(@TempDir Path outside) throws Exception {
        var link = Files.createSymbolicLink(root.resolve("external"), outside);
        for (var path : new Path[]{link, outside, root.resolve(".."), Path.of("relative"),
                root.resolve("missing"), Files.createFile(root.resolve("file"))}) {
            mvc.perform(post(API).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(input("ERP", path)))
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.status").value(422));
        }
    }

    @Test
    void keepsSecurityEnabled() throws Exception {
        mvc.perform(post(API).contentType(MediaType.APPLICATION_JSON).content(input("ERP", root)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/private")).andExpect(status().isForbidden());
    }
}
