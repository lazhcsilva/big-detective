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
    Result search(UUID projectId, UUID versionId, InvestigationStatus status, int page, int size);

    record Result(List<Investigation> items, long total) {}
}
