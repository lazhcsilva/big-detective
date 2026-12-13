package br.com.bugdetective.stacktrace.infrastructure.web;

import br.com.bugdetective.sourcecode.domain.SourceStatus;
import br.com.bugdetective.stacktrace.domain.model.*;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;

final class AnalysisViews {
    private AnalysisViews() {}

    record AnalysisSummary(UUID id, UUID stackTraceId, UUID projectVersionId, String revision,
                           String parserVersion, Instant createdAt, AnalysisStatus status,
                           int exceptionCount, int frameCount, int warningCount) {
        static AnalysisSummary from(SavedAnalysis.Summary s) {
            return new AnalysisSummary(s.id(), s.stackTraceId(), s.projectVersionId(), s.revision(),
                    s.parserVersion(), s.createdAt(), s.status(), s.exceptionCount(), s.frameCount(), s.warningCount());
        }

        @Override public String toString() { return "AnalysisSummary[id=" + id + "]"; }
    }

    record AnalysisPage(List<AnalysisSummary> items, long total, int page, int size) {}

    record ExceptionView(int headerLine, Integer parentLine, ExceptionRelation relation, int depth,
                         String qualifiedName, String simpleName, String message, int frameCount) {
        static ExceptionView from(ParsedException e) {
            return new ExceptionView(e.headerLine(), e.parentLine(), e.relation(), e.depth(),
                    e.qualifiedName(), e.simpleName(), e.message(), e.frames().size());
        }

        @Override public String toString() { return "ExceptionView[headerLine=" + headerLine + "]"; }
    }

    record AnalysisDetail(AnalysisSummary summary, Integer deepestCauseLine, List<ExceptionView> exceptions,
                          List<ParsingWarning> warnings) {
        static AnalysisDetail from(SavedAnalysis result) {
            var analysis = result.analysis();
            return new AnalysisDetail(AnalysisSummary.from(result.summary()),
                    analysis.deepestCause().map(ParsedException::headerLine).orElse(null),
                    analysis.exceptions().stream().map(ExceptionView::from).toList(), analysis.warnings());
        }
    }

    record FrameView(int id, int headerLine, int position, int traceLine, Integer markerLine,
                     StackFrame.Origin origin, String moduleName, String packageName, String className,
                     String simpleClassName, String methodName, StackFrame.Location location,
                     String fileName, Integer lineNumber, FrameCategory category, ClassifiedFrame.Rule rule,
                     String matchedPrefix, FrameRelevance relevance, List<FrameAssessment.Reason> reasons,
                     SourceStatus sourceStatus, String relativePath) {
        static FrameView from(int id, FrameAssessment item) {
            var classified = item.classified();
            var frame = classified.frame();
            var source = frame.source();
            return new FrameView(id, classified.headerLine(), frame.position(), frame.traceLine(), frame.markerLine(),
                    frame.origin(), frame.moduleName(), frame.packageName(), frame.className(), frame.simpleClassName(),
                    frame.methodName(), frame.location(), source == null ? null : source.fileName(),
                    source == null ? null : source.lineNumber(), classified.category(), classified.rule(),
                    classified.matchedPrefix(), item.relevance(), item.reasons(), item.sourceStatus(), item.relativePath());
        }

        @Override public String toString() { return "FrameView[id=" + id + "]"; }
    }

    record FramePage(List<FrameView> items, int total, int page, int size) {
        static FramePage from(SavedAnalysis result, FrameCategory category, FrameRelevance relevance,
                              Integer headerLine, String query, boolean hideFrameworks, int page, int size) {
            String term = query.strip().toLowerCase(Locale.ROOT);
            var frames = result.assessments();
            // O identificador é o ordinal original, antes de qualquer filtro ou paginação.
            var ids = IntStream.range(0, frames.size()).filter(i -> {
                var frame = frames.get(i);
                var call = frame.classified().frame();
                return (!hideFrameworks || frame.classified().category() != FrameCategory.FRAMEWORK)
                        && (term.isEmpty() || (call.className() + "." + call.methodName()).toLowerCase(Locale.ROOT).contains(term))
                        && (category == null || frame.classified().category() == category)
                        && (relevance == null || frame.relevance() == relevance)
                        && (headerLine == null || frame.classified().headerLine() == headerLine);
            }).toArray();
            var items = IntStream.of(ids).skip((long) page * size).limit(size)
                    .mapToObj(i -> FrameView.from(i + 1, frames.get(i))).toList();
            return new FramePage(items, ids.length, page, size);
        }
    }
}
