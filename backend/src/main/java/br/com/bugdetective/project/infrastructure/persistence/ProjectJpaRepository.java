package br.com.bugdetective.project.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;
import java.util.UUID;

interface ProjectJpaRepository extends JpaRepository<ProjectJpaEntity, UUID> {
    Optional<ProjectJpaEntity> findByIdAndArchivedAtIsNull(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ProjectJpaEntity> findLockedByIdAndArchivedAtIsNull(UUID id);

    Page<ProjectJpaEntity> findByArchivedAtIsNullAndNameContainingIgnoreCase(String name, Pageable pageable);
}
