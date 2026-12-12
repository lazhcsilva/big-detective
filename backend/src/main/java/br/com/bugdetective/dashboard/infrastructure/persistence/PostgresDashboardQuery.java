package br.com.bugdetective.dashboard.infrastructure.persistence;

import br.com.bugdetective.dashboard.application.DashboardQuery;
import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.UUID;

@Repository
class PostgresDashboardQuery implements DashboardQuery {
    private final JdbcClient jdbc;

    PostgresDashboardQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // Um único snapshot mantém os contadores e a lista coerentes, inclusive na base vazia.
    private static final String SQL = """
            WITH totals AS (
                SELECT (SELECT count(*) FROM project WHERE archived_at IS NULL) AS projects,
                       count(*) FILTER (WHERE status = 'CREATED') AS created,
                       count(*) FILTER (WHERE status = 'IN_PROGRESS') AS in_progress,
                       count(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                       count(*) FILTER (WHERE status = 'CANCELLED') AS cancelled
                FROM investigation WHERE archived_at IS NULL
            ), recent AS (
                SELECT id, title, status, created_at, project_version_id
                FROM investigation WHERE archived_at IS NULL
                ORDER BY created_at DESC, id DESC LIMIT 5
            )
            SELECT t.*, r.id, r.title, r.status, r.created_at, p.name AS project_name
            FROM totals t LEFT JOIN recent r ON true
            LEFT JOIN project_version v ON v.id = r.project_version_id
            LEFT JOIN project p ON p.id = v.project_id
            ORDER BY r.created_at DESC, r.id DESC
            """;

    @Override
    public Overview overview() {
        return jdbc.sql(SQL).query(rows -> {
            if (!rows.next()) {
                throw new IllegalStateException("Consulta sem totais");
            }
            long projects = rows.getLong("projects");
            var counts = new Counts(rows.getLong("created"), rows.getLong("in_progress"),
                    rows.getLong("completed"), rows.getLong("cancelled"));
            var recent = new ArrayList<Recent>();
            do {
                UUID id = rows.getObject("id", UUID.class);
                if (id != null) {
                    recent.add(new Recent(id, rows.getString("title"), rows.getString("project_name"),
                            InvestigationStatus.valueOf(rows.getString("status")),
                            rows.getTimestamp("created_at").toInstant()));
                }
            } while (rows.next());
            return new Overview(projects, counts, recent);
        });
    }
}
