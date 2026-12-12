package br.com.bugdetective.investigation.infrastructure.persistence;

import br.com.bugdetective.investigation.application.InvestigationRepository;
import br.com.bugdetective.investigation.domain.model.Investigation;
import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
class InvestigationPersistenceAdapter implements InvestigationRepository {
    private final InvestigationJpaRepository repository;
    private final InvestigationMapper mapper;

    InvestigationPersistenceAdapter(InvestigationJpaRepository repository, InvestigationMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    public Optional<UUID> projectOf(UUID versionId) {
        return repository.projectOf(versionId);
    }

    public Investigation save(Investigation model) {
        return mapper.toDomain(repository.save(mapper.toEntity(model)));
    }

    public Optional<Investigation> find(UUID id) {
        return repository.findByIdAndArchivedAtIsNull(id).map(mapper::toDomain);
    }

    public Optional<Investigation> lock(UUID id) {
        return repository.findLockedByIdAndArchivedAtIsNull(id).map(mapper::toDomain);
    }

    public void archive(UUID id, Instant now) {
        repository.archive(id, now);
    }

    public Optional<Context> context(UUID id) {
        return repository.context(id).map(row -> new Context(row.getProjectId(), row.getProjectName(),
                row.getRevision(), row.getBranch(), row.getArchived()));
    }

    public Result search(UUID projectId, UUID versionId, InvestigationStatus status, String title, int page, int size) {
        var rows = repository.search(projectId, versionId, status, title, PageRequest.of(page, size));
        return new Result(rows.map(mapper::toDomain).getContent(), rows.getTotalElements());
    }
}
