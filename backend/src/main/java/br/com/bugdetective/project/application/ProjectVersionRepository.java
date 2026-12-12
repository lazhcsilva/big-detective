package br.com.bugdetective.project.application;

import br.com.bugdetective.project.domain.model.ProjectVersion;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectVersionRepository {
    ProjectVersion save(ProjectVersion version);
    boolean exists(UUID projectId, String revision);
    Optional<ProjectVersion> find(UUID projectId, UUID id);
    Result list(UUID projectId, int page, int size);

    record Result(List<ProjectVersion> items, long total) {}
}
