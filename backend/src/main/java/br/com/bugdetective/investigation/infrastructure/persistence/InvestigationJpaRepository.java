package br.com.bugdetective.investigation.infrastructure.persistence;

import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface InvestigationJpaRepository extends JpaRepository<InvestigationJpaEntity, UUID> {
    @Query("select v.projectId from ProjectVersionJpaEntity v where v.id = :versionId")
    Optional<UUID> projectOf(UUID versionId);

    Optional<InvestigationJpaEntity> findByIdAndArchivedAtIsNull(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<InvestigationJpaEntity> findLockedByIdAndArchivedAtIsNull(UUID id);

    interface ProjectContext {
        UUID getProjectId();
        String getProjectName();
        String getRevision();
        String getBranch();
        boolean getArchived();
    }

    @Query("""
            select p.id as projectId, p.name as projectName, v.revision as revision, v.branch as branch,
                   (p.archivedAt is not null) as archived
            from InvestigationJpaEntity i
            join ProjectVersionJpaEntity v on v.id = i.projectVersionId
            join ProjectJpaEntity p on p.id = v.projectId
            where i.id = :id and i.archivedAt is null
            """)
    Optional<ProjectContext> context(UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update InvestigationJpaEntity i set i.archivedAt = :now, i.updatedAt = :now where i.id = :id")
    void archive(UUID id, Instant now);

    @Query("""
            select i from InvestigationJpaEntity i
            join ProjectVersionJpaEntity v on v.id = i.projectVersionId
            where i.archivedAt is null
              and (:projectId is null or v.projectId = :projectId)
              and (:versionId is null or v.id = :versionId)
              and (:status is null or i.status = :status)
              and locate(lower(:title), lower(i.title)) > 0
            order by i.createdAt desc, i.id desc
            """)
    Page<InvestigationJpaEntity> search(UUID projectId, UUID versionId, InvestigationStatus status, String title, Pageable pageable);
}
