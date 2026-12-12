package br.com.bugdetective.project.infrastructure.persistence;

import br.com.bugdetective.project.application.ProjectVersionRepository;
import br.com.bugdetective.project.domain.model.ProjectVersion;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
class ProjectVersionPersistenceAdapter implements ProjectVersionRepository {
    private final ProjectVersionJpaRepository repository;
    private final ProjectVersionMapper mapper;

    ProjectVersionPersistenceAdapter(ProjectVersionJpaRepository repository, ProjectVersionMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    public ProjectVersion save(ProjectVersion version) {
        return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(version)));
    }

    public boolean exists(UUID projectId, String revision) {
        return repository.existsByProjectIdAndRevision(projectId, revision);
    }

    public Optional<ProjectVersion> find(UUID projectId, UUID id) {
        return repository.findByProjectIdAndId(projectId, id).map(mapper::toDomain);
    }

    public Result list(UUID projectId, int page, int size) {
        var request = PageRequest.of(page, size, Sort.by("createdAt", "id").descending());
        var result = repository.findByProjectId(projectId, request);
        return new Result(result.map(mapper::toDomain).getContent(), result.getTotalElements());
    }
}
