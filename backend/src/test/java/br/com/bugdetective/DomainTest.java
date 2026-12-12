package br.com.bugdetective;

import br.com.bugdetective.investigation.domain.model.Investigation;
import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import br.com.bugdetective.project.domain.model.Project;
import br.com.bugdetective.project.domain.model.ProjectVersion;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class DomainTest {
    private final Instant now = Instant.EPOCH;
    private final UUID id = UUID.randomUUID();

    @Test
    void archivesOnceAndPreservesOriginalProject() {
        var project = new Project(id, "x".repeat(160), null, null, now, now, null);
        var archived = project.archive(now.plusSeconds(1));
        assertThat(project.archivedAt()).isNull();
        assertThat(archived.archivedAt()).isEqualTo(now.plusSeconds(1));
        assertThat(archived.updatedAt()).isEqualTo(archived.archivedAt());
        assertThat(archived.archive(now.plusSeconds(2))).isSameAs(archived);
    }

    @Test
    void rejectsInvalidNamesAndPaths() {
        for (String name : new String[]{" ", "x".repeat(161)}) {
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new Project(id, name, null, null, now, now, null));
        }
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Project(id, "ERP", null, " ", now, now, null));
    }

    @Test
    void rejectsEmptyRevision() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProjectVersion(id, UUID.randomUUID(), " ", null, now));
    }

    @Test
    void rejectsInvalidInvestigation() {
        assertThatIllegalArgumentException().isThrownBy(() -> investigation("x".repeat(241), "Erro"));
        assertThatIllegalArgumentException().isThrownBy(() -> investigation("Erro", " "));
    }

    private Investigation investigation(String title, String description) {
        return new Investigation(id, UUID.randomUUID(), title, description,
                null, null, InvestigationStatus.CREATED, now, now);
    }
}
