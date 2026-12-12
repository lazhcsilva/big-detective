package br.com.bugdetective.investigation.application;

import br.com.bugdetective.investigation.domain.model.Investigation;
import br.com.bugdetective.investigation.domain.model.InvestigationStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvestigationRepository {
    Optional<UUID> projectOf(UUID versionId);
    Investigation save(Investigation model);
    Optional<Investigation> find(UUID id);
    Optional<Investigation> lock(UUID id);
    void archive(UUID id, Instant now);
    record Context(UUID projectId, String projectName, String revision, String branch, boolean archived) {}
    Optional<Context> context(UUID id);
    Result search(UUID projectId, UUID versionId, InvestigationStatus status, String title, int page, int size);

    record Result(List<Investigation> items, long total) {}
}
