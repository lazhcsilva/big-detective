package br.com.bugdetective.investigation.infrastructure.persistence;

import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "investigation")
public class InvestigationJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    public UUID id;

    @Column(name = "project_version_id", nullable = false)
    public UUID projectVersionId;

    @Column(name = "title", nullable = false, length = 240)
    public String title;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    public String description;

    @Column(name = "expected_behavior", columnDefinition = "text")
    public String expectedBehavior;

    @Column(name = "observed_behavior", columnDefinition = "text")
    public String observedBehavior;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    public InvestigationStatus status;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;

    @Column(name = "archived_at")
    public Instant archivedAt;
}
