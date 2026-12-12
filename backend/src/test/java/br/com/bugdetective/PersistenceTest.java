package br.com.bugdetective;

import br.com.bugdetective.investigation.domain.model.Investigation;
import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import br.com.bugdetective.investigation.infrastructure.persistence.InvestigationJpaEntity;
import br.com.bugdetective.investigation.infrastructure.persistence.InvestigationMapper;
import br.com.bugdetective.project.domain.model.Project;
import br.com.bugdetective.project.domain.model.ProjectVersion;
import br.com.bugdetective.project.infrastructure.persistence.ProjectJpaEntity;
import br.com.bugdetective.project.infrastructure.persistence.ProjectMapper;
import br.com.bugdetective.project.infrastructure.persistence.ProjectVersionJpaEntity;
import br.com.bugdetective.project.infrastructure.persistence.ProjectVersionMapper;
import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
@Transactional
class PersistenceTest {
    @Container
    static final PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", db::getJdbcUrl);
        properties.add("spring.datasource.username", db::getUsername);
        properties.add("spring.datasource.password", db::getPassword);
    }

    @Test
    void upgradesExistingProjectFromV1() throws Exception {
        var config = Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
                .schemas("legacy");
        config.target("1").load().migrate();
        try (var connection = db.createConnection(""); var statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO legacy.project(id, name) VALUES (gen_random_uuid(), 'ERP')");
            config.target("2").load().migrate();
            try (var rows = statement.executeQuery("""
                    SELECT name, updated_at = created_at, archived_at IS NULL FROM legacy.project
                    """)) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo("ERP");
                assertThat(rows.getBoolean(2)).isTrue();
                assertThat(rows.getBoolean(3)).isTrue();
            }
        }
    }

    @Test
    void persistsAndRestoresModels(@Autowired EntityManager em, @Autowired ProjectMapper projects,
            @Autowired ProjectVersionMapper versions, @Autowired InvestigationMapper investigations) {
        var now = Instant.parse("2026-01-01T00:00:00Z");
        var project = new Project(UUID.randomUUID(), "ERP", "Vendas", "/erp", now, now, null);
        var version = new ProjectVersion(UUID.randomUUID(), project.id(), "abcdef", "main", now);
        var investigation = new Investigation(UUID.randomUUID(), version.id(), "Erro", "Falha ao salvar",
                "Salvar", "Exceção", InvestigationStatus.CREATED, now, now);
        em.persist(projects.toEntity(project));
        em.persist(versions.toEntity(version));
        em.persist(investigations.toEntity(investigation));
        em.flush();
        em.clear();

        assertThat(projects.toDomain(em.find(ProjectJpaEntity.class, project.id()))).isEqualTo(project);
        assertThat(versions.toDomain(em.find(ProjectVersionJpaEntity.class, version.id()))).isEqualTo(version);
        assertThat(investigations.toDomain(em.find(InvestigationJpaEntity.class, investigation.id())))
                .isEqualTo(investigation);
    }
}
