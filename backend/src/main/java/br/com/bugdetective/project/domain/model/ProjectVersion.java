package br.com.bugdetective.project.domain.model;

import br.com.bugdetective.shared.exception.BusinessException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ProjectVersion(
        UUID id,
        UUID projectId,
        String revision,
        String branch,
        Instant createdAt
) {
    public ProjectVersion {
        Objects.requireNonNull(id);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(projectId);
        if (revision == null || revision.isBlank()) {
            throw new BusinessException("Revisão obrigatória");
        }
    }
}
