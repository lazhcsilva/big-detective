package br.com.bugdetective.investigation.domain.model;

import br.com.bugdetective.shared.exception.BusinessException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Investigation(
        UUID id,
        UUID projectVersionId,
        String title,
        String description,
        String expectedBehavior,
        String observedBehavior,
        InvestigationStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public Investigation {
        Objects.requireNonNull(id);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(projectVersionId);
        Objects.requireNonNull(status);
        Objects.requireNonNull(updatedAt);
        if (title == null || title.isBlank() || title.length() > 240) {
            throw new BusinessException("Título obrigatório com até 240 caracteres");
        }
        if (description == null || description.isBlank()) {
            throw new BusinessException("Descrição obrigatória");
        }
    }

    public Investigation edit(String title, String description, String expected, String observed, Instant now) {
        if (status == InvestigationStatus.COMPLETED || status == InvestigationStatus.CANCELLED) {
            throw new BusinessException("Investigações encerradas não podem ser editadas.");
        }
        return new Investigation(id, projectVersionId, title, description, expected, observed, status, createdAt, now);
    }

    public Investigation transition(InvestigationStatus next, Instant now) {
        boolean allowed = switch (status) {
            case CREATED -> next == InvestigationStatus.IN_PROGRESS || next == InvestigationStatus.CANCELLED;
            case IN_PROGRESS -> next == InvestigationStatus.COMPLETED || next == InvestigationStatus.CANCELLED;
            case COMPLETED, CANCELLED -> false;
        };
        if (!allowed) {
            throw new BusinessException("Transição de status não permitida.");
        }
        return new Investigation(id, projectVersionId, title, description, expectedBehavior,
                observedBehavior, next, createdAt, now);
    }
}
