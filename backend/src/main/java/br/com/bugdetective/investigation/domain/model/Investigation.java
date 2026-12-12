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
}
