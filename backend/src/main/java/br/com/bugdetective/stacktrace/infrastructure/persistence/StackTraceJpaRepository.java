package br.com.bugdetective.stacktrace.infrastructure.persistence;

import br.com.bugdetective.stacktrace.application.StackTraceRepository.Summary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

interface StackTraceJpaRepository extends JpaRepository<StackTraceJpaEntity, UUID> {
    Optional<StackTraceJpaEntity> findByInvestigationIdAndId(UUID investigationId, UUID id);
    Page<Summary> findByInvestigationId(UUID investigationId, Pageable pageable);
}
