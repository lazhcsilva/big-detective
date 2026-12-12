package br.com.bugdetective.project.infrastructure.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface ProjectVersionJpaRepository extends JpaRepository<ProjectVersionJpaEntity, UUID> {
    boolean existsByProjectIdAndRevision(UUID projectId, String revision);
    Optional<ProjectVersionJpaEntity> findByProjectIdAndId(UUID projectId, UUID id);
    Page<ProjectVersionJpaEntity> findByProjectId(UUID projectId, Pageable pageable);
}
