package br.com.bugdetective.project.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "project_version")
public class ProjectVersionJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    public UUID id;

    @Column(name = "project_id", nullable = false)
    public UUID projectId;

    @Column(name = "revision", nullable = false, columnDefinition = "text")
    public String revision;

    @Column(name = "branch", columnDefinition = "text")
    public String branch;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;
}
