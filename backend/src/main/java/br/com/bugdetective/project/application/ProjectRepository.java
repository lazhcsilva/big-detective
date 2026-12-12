package br.com.bugdetective.project.application;

import br.com.bugdetective.project.domain.model.Project;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository {
    Project save(Project project);
    Optional<Project> findActive(UUID id);
    Optional<Project> lockActive(UUID id);
    Result search(String name, int page, int size);

    record Result(List<Project> items, long total, int page, int size) {}
}
