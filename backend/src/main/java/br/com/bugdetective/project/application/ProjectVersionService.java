package br.com.bugdetective.project.application;

import br.com.bugdetective.project.domain.model.Project;
import br.com.bugdetective.project.domain.model.ProjectVersion;
import br.com.bugdetective.shared.exception.BusinessException;
import br.com.bugdetective.shared.exception.ConflictException;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class ProjectVersionService {
    private final ProjectRepository projects;
    private final ProjectVersionRepository versions;
    private final RevisionReader reader;
    private final SourceDirectory directories;

    public ProjectVersionService(ProjectRepository projects, ProjectVersionRepository versions,
                                 RevisionReader reader, SourceDirectory directories) {
        this.projects = projects;
        this.versions = versions;
        this.reader = reader;
        this.directories = directories;
    }

    @Transactional
    public ProjectVersion register(UUID projectId, String revision, String branch) {
        projects.lockActive(projectId).orElseThrow(ProjectVersionService::missing);
        return insert(projectId, revision.strip(), branch == null || branch.isBlank() ? null : branch.strip());
    }

    @Transactional
    public ProjectVersion registerHead(UUID projectId) {
        Project project = projects.lockActive(projectId).orElseThrow(ProjectVersionService::missing);
        if (project.sourcePath() == null) {
            throw new BusinessException("Cadastre o diretório do projeto antes de consultar o Git.");
        }
        var head = reader.read(directories.validate(project.sourcePath()));
        return insert(projectId, head.revision(), head.branch());
    }

    private ProjectVersion insert(UUID projectId, String revision, String branch) {
        if (versions.exists(projectId, revision)) {
            throw new ConflictException("Revisão já cadastrada neste projeto.");
        }
        return versions.save(new ProjectVersion(UUID.randomUUID(), projectId, revision, branch,
                Instant.now().truncatedTo(ChronoUnit.MICROS)));
    }

    public ProjectVersion get(UUID projectId, UUID id) {
        projects.findActive(projectId).orElseThrow(ProjectVersionService::missing);
        return versions.find(projectId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Versão não encontrada."));
    }

    public ProjectVersionRepository.Result list(UUID projectId, int page, int size) {
        projects.findActive(projectId).orElseThrow(ProjectVersionService::missing);
        return versions.list(projectId, page, size);
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Projeto não encontrado.");
    }
}
