package br.com.bugdetective.project.application;

import br.com.bugdetective.project.domain.model.Project;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
        return create(name, description, path, null);
    }

    @Transactional
    public Project create(String name, String description, String path, List<String> packages) {
        String source = directories.validate(path);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return projects.save(new Project(UUID.randomUUID(), name.strip(), description, source, now, now, null, packages));
    }

    public ProjectRepository.Result search(String name, int page, int size) {
        return projects.search(name.strip(), page, size);
    }

    public Project get(UUID id) {
        return projects.findActive(id).orElseThrow(ProjectService::missing);
    }

    @Transactional
    public Project update(UUID id, String name, String description, String path) {
        return update(id, name, description, path, null, false);
    }

    @Transactional
    public Project update(UUID id, String name, String description, String path,
                          List<String> packages, boolean inherit) {
        String source = directories.validate(path);
        Project current = projects.lockActive(id).orElseThrow(ProjectService::missing);
        var selected = inherit ? null : packages == null ? current.applicationPackages() : packages;
        return projects.save(new Project(id, name.strip(), description, source, current.createdAt(),
                Instant.now().truncatedTo(ChronoUnit.MICROS), null, selected));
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
