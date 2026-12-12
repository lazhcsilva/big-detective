package br.com.bugdetective.project.application;

import br.com.bugdetective.project.domain.model.Project;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class ProjectService {
    private final ProjectRepository projects;
    private final SourceDirectory directories;

    public ProjectService(ProjectRepository projects, SourceDirectory directories) {
        this.projects = projects;
        this.directories = directories;
    }

    @Transactional
    public Project create(String name, String description, String path) {
        String source = directories.validate(path);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return projects.save(new Project(UUID.randomUUID(), name.strip(), description, source, now, now, null));
    }

    public ProjectRepository.Result search(String name, int page, int size) {
        return projects.search(name.strip(), page, size);
    }

    public Project get(UUID id) {
        return projects.findActive(id).orElseThrow(ProjectService::missing);
    }

    @Transactional
    public Project update(UUID id, String name, String description, String path) {
        String source = directories.validate(path);
        Project current = projects.lockActive(id).orElseThrow(ProjectService::missing);
        return projects.save(new Project(id, name.strip(), description, source, current.createdAt(),
                Instant.now().truncatedTo(ChronoUnit.MICROS), null));
    }

    @Transactional
    public void archive(UUID id) {
        Project current = projects.lockActive(id).orElseThrow(ProjectService::missing);
        projects.save(current.archive(Instant.now()));
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Projeto não encontrado.");
    }
}
