package br.com.bugdetective.investigation.application;

import br.com.bugdetective.investigation.domain.model.Investigation;
import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import br.com.bugdetective.project.application.ProjectRepository;
import br.com.bugdetective.shared.exception.BusinessException;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class InvestigationService {
    private final InvestigationRepository investigations;
    private final ProjectRepository projects;

    public InvestigationService(InvestigationRepository investigations, ProjectRepository projects) {
        this.investigations = investigations;
        this.projects = projects;
    }

    @Transactional
    public Investigation create(UUID versionId, String title, String description, String expected, String observed) {
        requireActiveProject(versionId);
        Instant now = now();
        return investigations.save(new Investigation(UUID.randomUUID(), versionId, title.strip(), description,
                expected, observed, InvestigationStatus.CREATED, now, now));
    }

    public Investigation get(UUID id) {
        return investigations.find(id).orElseThrow(InvestigationService::missing);
    }

    public InvestigationRepository.Context context(UUID id) {
        return investigations.context(id).orElseThrow(InvestigationService::missing);
    }

    public InvestigationRepository.Result search(UUID projectId, UUID versionId, InvestigationStatus status, String title,
                                                 int page, int size) {
        return investigations.search(projectId, versionId, status, title, page, size);
    }

    @Transactional
    public Investigation update(UUID id, String title, String description, String expected, String observed) {
        return investigations.save(writable(id).edit(title.strip(), description, expected, observed, now()));
    }

    @Transactional
    public Investigation transition(UUID id, InvestigationStatus next) {
        return investigations.save(writable(id).transition(next, now()));
    }

    @Transactional
    public void archive(UUID id) {
        writable(id);
        investigations.archive(id, now());
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void requireOpenForAttachment(UUID id) {
        var investigation = writable(id);
        if (investigation.status() == InvestigationStatus.COMPLETED
                || investigation.status() == InvestigationStatus.CANCELLED) {
            throw new BusinessException("Investigações encerradas não aceitam novos anexos.");
        }
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Investigation requireOpenForAnalysis(UUID id) {
        var current = writable(id);
        if (current.status() == InvestigationStatus.COMPLETED || current.status() == InvestigationStatus.CANCELLED) {
            throw new BusinessException("Investigações encerradas não aceitam novas análises.");
        }
        return current;
    }

    private Investigation writable(UUID id) {
        var current = investigations.lock(id).orElseThrow(InvestigationService::missing);
        requireActiveProject(current.projectVersionId());
        return current;
    }

    private void requireActiveProject(UUID versionId) {
        var projectId = investigations.projectOf(versionId)
                .orElseThrow(() -> new ResourceNotFoundException("Versão não encontrada."));
        if (projects.lockActive(projectId).isEmpty()) {
            throw new BusinessException("O projeto está arquivado. O histórico permite apenas consultas.");
        }
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Investigação não encontrada.");
    }
}
