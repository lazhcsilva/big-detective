package br.com.bugdetective.project.domain.model;

import br.com.bugdetective.shared.exception.BusinessException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Project(
        UUID id,
        String name,
        String description,
        String sourcePath,
        Instant createdAt,
        Instant updatedAt,
        Instant archivedAt
) {
    public Project {
        Objects.requireNonNull(id);
        Objects.requireNonNull(createdAt);
        if (name == null || name.isBlank() || name.length() > 160) {
            throw new BusinessException("Nome obrigatório com até 160 caracteres");
        }
        if (sourcePath != null && sourcePath.isBlank()) {
            throw new BusinessException("Diretório vazio");
        }
        Objects.requireNonNull(updatedAt);
    }

    public Project archive(Instant at) {
        if (archivedAt != null) {
            return this;
        }
        return new Project(id, name, description, sourcePath, createdAt, at, at);
    }
}
