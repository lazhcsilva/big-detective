package br.com.bugdetective.project.infrastructure.persistence;

import br.com.bugdetective.project.application.ProjectRepository;
import br.com.bugdetective.project.domain.model.Project;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
class ProjectPersistenceAdapter implements ProjectRepository {
    private final ProjectJpaRepository repository;
    private final ProjectMapper mapper;

    ProjectPersistenceAdapter(ProjectJpaRepository repository, ProjectMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    public Project save(Project project) {
        return mapper.toDomain(repository.save(mapper.toEntity(project)));
    }

    public Optional<Project> findActive(UUID id) {
        return repository.findByIdAndArchivedAtIsNull(id).map(mapper::toDomain);
    }

    public Optional<Project> lockActive(UUID id) {
        return repository.findLockedByIdAndArchivedAtIsNull(id).map(mapper::toDomain);
    }

    public Result search(String name, int page, int size) {
        var request = PageRequest.of(page, size, Sort.by("name", "id"));
        var result = repository.findByArchivedAtIsNullAndNameContainingIgnoreCase(name, request);
        return new Result(result.map(mapper::toDomain).getContent(), result.getTotalElements(), page, size);
    }
}
