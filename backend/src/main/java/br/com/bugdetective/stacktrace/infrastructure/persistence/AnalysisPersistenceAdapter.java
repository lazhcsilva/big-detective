package br.com.bugdetective.stacktrace.infrastructure.persistence;

import br.com.bugdetective.sourcecode.domain.SourceStatus;
import br.com.bugdetective.stacktrace.application.AnalysisRepository;
import br.com.bugdetective.stacktrace.domain.model.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
class AnalysisPersistenceAdapter implements AnalysisRepository {
    private final JdbcTemplate jdbc;

    // A coluna textual preserva os códigos anteriores e o parâmetro do marcador da IDE.
    private static String warningCode(ParsingWarning warning) {
        return warning.hiddenCount() == null ? warning.code().name() : warning.code().name() + ":" + warning.hiddenCount();
    }

    private static ParsingWarning readWarning(String value, int line) {
        var parts = value.split(":", 2);
        return new ParsingWarning(ParsingWarning.Code.valueOf(parts[0]), line,
                parts.length == 2 ? Integer.valueOf(parts[1]) : null);
    }

    AnalysisPersistenceAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean belongsTo(UUID investigationId, UUID traceId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM stack_trace WHERE investigation_id = ? AND id = ?)
                """, Boolean.class, investigationId, traceId));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(SavedAnalysis result) {
        var s = result.summary();
        jdbc.update("""
                INSERT INTO stack_trace_analysis (id, stack_trace_id, project_version_id, request_id, revision,
                    parser_version, application_packages, created_at, status, exception_count, frame_count, warning_count)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, s.id(), s.stackTraceId(), s.projectVersionId(), s.requestId(), s.revision(), s.parserVersion(),
                String.join(",", s.applicationPackages()), java.sql.Timestamp.from(s.createdAt()), s.status().name(),
                s.exceptionCount(), s.frameCount(), s.warningCount());

        jdbc.batchUpdate("""
                INSERT INTO parsed_exception (analysis_id, header_line, parent_line, relation, depth, qualified_name, message)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, result.analysis().frameGroups().stream().map(e -> new Object[]{s.id(), e.headerLine(),
                e.parentLine(), e.relation().name(), e.depth(), e.qualifiedName(), e.message()}).toList());

        jdbc.batchUpdate("""
                INSERT INTO stack_frame (analysis_id, header_line, frame_position, trace_line, marker_line,
                    module_name, class_name, method_name, location, file_name, line_number, category,
                    classification_rule, matched_prefix, relevance, source_status, relative_path, reasons)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, result.assessments(), 128, (statement, item) -> {
            var classified = item.classified();
            var frame = classified.frame();
            var source = frame.source();
            statement.setObject(1, s.id());
            statement.setInt(2, classified.headerLine());
            statement.setInt(3, frame.position());
            statement.setInt(4, frame.traceLine());
            statement.setObject(5, frame.markerLine(), java.sql.Types.INTEGER);
            statement.setString(6, frame.moduleName());
            statement.setString(7, frame.className());
            statement.setString(8, frame.methodName());
            statement.setString(9, frame.location().name());
            statement.setString(10, source == null ? null : source.fileName());
            statement.setObject(11, source == null ? null : source.lineNumber(), java.sql.Types.INTEGER);
            statement.setString(12, classified.category().name());
            statement.setString(13, classified.rule().name());
            statement.setString(14, classified.matchedPrefix());
            statement.setString(15, item.relevance().name());
            statement.setString(16, item.sourceStatus().name());
            statement.setString(17, item.relativePath());
            statement.setString(18, item.reasons().stream().map(Enum::name).collect(Collectors.joining(",")));
        });

        var warnings = new ArrayList<Object[]>();
        for (var warning : result.analysis().warnings()) {
            warnings.add(new Object[]{s.id(), warnings.size() + 1, warningCode(warning), warning.traceLine()});
        }
        jdbc.batchUpdate("INSERT INTO parsing_warning (analysis_id, ordinal, code, trace_line) VALUES (?, ?, ?, ?)",
                warnings);
    }

    @Override
    public Optional<UUID> findRequest(UUID traceId, UUID requestId) {
        return jdbc.queryForList("SELECT id FROM stack_trace_analysis WHERE stack_trace_id = ? AND request_id = ?",
                UUID.class, traceId, requestId).stream().findFirst();
    }

    @Override
    public History list(UUID traceId, int page, int size) {
        var items = jdbc.query("""
                SELECT * FROM stack_trace_analysis WHERE stack_trace_id = ?
                ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?
                """, this::summary, traceId, size, (long) page * size);
        long count = jdbc.queryForObject("SELECT count(*) FROM stack_trace_analysis WHERE stack_trace_id = ?",
                Long.class, traceId);
        return new History(items, count, page, size);
    }

    @Override
    public Optional<SavedAnalysis> find(UUID traceId, UUID id) {
        var metadata = jdbc.query("SELECT * FROM stack_trace_analysis WHERE stack_trace_id = ? AND id = ?",
                this::summary, traceId, id).stream().findFirst();
        if (metadata.isEmpty()) return Optional.empty();

        var assessments = jdbc.query("""
                SELECT * FROM stack_frame WHERE analysis_id = ? ORDER BY header_line, frame_position
                """, this::assessment, id);
        var frames = new HashMap<Integer, List<StackFrame>>();
        for (var assessment : assessments) {
            var item = assessment.classified();
            frames.computeIfAbsent(item.headerLine(), key -> new ArrayList<>()).add(item.frame());
        }
        var exceptions = jdbc.query("""
                SELECT * FROM parsed_exception WHERE analysis_id = ? ORDER BY header_line
                """, (rs, row) -> new ParsedException(rs.getInt("header_line"), rs.getObject("parent_line", Integer.class),
                ExceptionRelation.valueOf(rs.getString("relation")), rs.getInt("depth"), rs.getString("qualified_name"),
                rs.getString("message"), frames.getOrDefault(rs.getInt("header_line"), List.of())), id);
        var warnings = jdbc.query("""
                SELECT * FROM parsing_warning WHERE analysis_id = ? ORDER BY ordinal
                """, (rs, row) -> readWarning(rs.getString("code"), rs.getInt("trace_line")), id);
        return Optional.of(new SavedAnalysis(metadata.get(), new StackTraceAnalysis(exceptions, warnings), assessments));
    }

    private SavedAnalysis.Summary summary(ResultSet rs, int row) throws SQLException {
        var prefixes = rs.getString("application_packages");
        return new SavedAnalysis.Summary(rs.getObject("id", UUID.class), rs.getObject("stack_trace_id", UUID.class),
                rs.getObject("project_version_id", UUID.class), rs.getObject("request_id", UUID.class),
                rs.getString("revision"), rs.getString("parser_version"),
                prefixes.isEmpty() ? List.of() : List.of(prefixes.split(",")), rs.getTimestamp("created_at").toInstant(),
                AnalysisStatus.valueOf(rs.getString("status")), rs.getInt("exception_count"),
                rs.getInt("frame_count"), rs.getInt("warning_count"));
    }

    private FrameAssessment assessment(ResultSet rs, int row) throws SQLException {
        String file = rs.getString("file_name");
        var source = file == null ? null : new SourceReference(file, rs.getObject("line_number", Integer.class));
        var frame = new StackFrame(rs.getInt("frame_position"), rs.getInt("trace_line"), rs.getString("module_name"),
                rs.getString("class_name"), rs.getString("method_name"), StackFrame.Location.valueOf(rs.getString("location")),
                source, rs.getObject("marker_line", Integer.class));
        var classified = new ClassifiedFrame(rs.getInt("header_line"), frame,
                FrameCategory.valueOf(rs.getString("category")), ClassifiedFrame.Rule.valueOf(rs.getString("classification_rule")),
                rs.getString("matched_prefix"));
        return new FrameAssessment(classified, FrameRelevance.valueOf(rs.getString("relevance")),
                SourceStatus.valueOf(rs.getString("source_status")), rs.getString("relative_path"),
                Arrays.stream(rs.getString("reasons").split(",")).map(FrameAssessment.Reason::valueOf).toList());
    }
}
