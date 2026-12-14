package br.com.bugdetective.project.domain.model;

import br.com.bugdetective.shared.exception.BusinessException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record Project(
        UUID id,
        String name,
        String description,
        String sourcePath,
        Instant createdAt,
        Instant updatedAt,
        Instant archivedAt,
        List<String> applicationPackages
) {
    public Project(UUID id, String name, String description, String sourcePath, Instant createdAt,
                   Instant updatedAt, Instant archivedAt) {
        this(id, name, description, sourcePath, createdAt, updatedAt, archivedAt, null);
    }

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
        if (applicationPackages != null) {
            if (applicationPackages.size() > 50) {
                throw new BusinessException("Informe até 50 pacotes por projeto.");
            }
            applicationPackages = applicationPackages.stream().map(Project::packagePrefix).distinct().toList();
        }
    }

    private static String packagePrefix(String value) {
        if (value == null || value.length() > 255 || !javax.lang.model.SourceVersion.isName(value.strip())
                || value.codePoints().anyMatch(Character::isIdentifierIgnorable)) {
            throw new BusinessException("Informe nomes de pacotes Java válidos com até 255 caracteres, sem curingas.");
        }
        return value.strip();
    }

    public Project archive(Instant at) {
        if (archivedAt != null) {
            return this;
        }
        return new Project(id, name, description, sourcePath, createdAt, at, at, applicationPackages);
    }
}
