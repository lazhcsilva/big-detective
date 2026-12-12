package br.com.bugdetective.dashboard.application;

import br.com.bugdetective.investigation.domain.model.InvestigationStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface DashboardQuery {
    Overview overview();

    record Overview(long activeProjects, Counts investigations, List<Recent> recent) {}
    record Counts(long created, long inProgress, long completed, long cancelled) {}
    record Recent(UUID id, String title, String projectName, InvestigationStatus status, Instant createdAt) {}
}
