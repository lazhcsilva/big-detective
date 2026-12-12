package br.com.bugdetective.stacktrace.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "stack_trace")
public class StackTraceJpaEntity {
    @Id
    public UUID id;
    @Column(name = "investigation_id", nullable = false)
    public UUID investigationId;
    @Column(nullable = false, columnDefinition = "text")
    public String content;
    @Column(nullable = false)
    public boolean redacted;
    @Column(name = "created_at", nullable = false)
    public Instant createdAt;
}
