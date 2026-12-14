package br.com.bugdetective.project.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "project")
public class ProjectJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    public UUID id;

    @Column(name = "name", nullable = false, length = 160)
    public String name;

    @Column(name = "description", columnDefinition = "text")
    public String description;

    @Column(name = "source_path", columnDefinition = "text")
    public String sourcePath;

    @Column(name = "application_packages", columnDefinition = "text")
    public String applicationPackages;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;

    @Column(name = "archived_at")
    public Instant archivedAt;
}
