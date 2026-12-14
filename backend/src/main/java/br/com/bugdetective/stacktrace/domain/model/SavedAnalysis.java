package br.com.bugdetective.stacktrace.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SavedAnalysis(Summary summary, StackTraceAnalysis analysis, List<FrameAssessment> assessments) {
    public record Summary(UUID id, UUID stackTraceId, UUID projectVersionId, UUID requestId, String revision,
                          String parserVersion, List<String> applicationPackages, Instant createdAt,
                          AnalysisStatus status, int exceptionCount, int frameCount, int warningCount) {
        public Summary {
            applicationPackages = List.copyOf(applicationPackages);
        }

        @Override
        public String toString() {
            return "Summary[id=" + id + ", status=" + status + "]";
        }
    }

    public SavedAnalysis {
        assessments = List.copyOf(assessments);
        int index = 0;
        for (var exception : analysis.frameGroups()) {
            for (var frame : exception.frames()) {
                if (index >= assessments.size()) throw inconsistent();
                var classified = assessments.get(index++).classified();
                if (classified.headerLine() != exception.headerLine() || !frame.equals(classified.frame())) {
                    throw inconsistent();
                }
            }
        }
        if (index != assessments.size() || summary.frameCount() != index || summary.status() != analysis.status()
                || summary.exceptionCount() != analysis.exceptions().size()
                || summary.warningCount() != analysis.warnings().size()) {
            throw inconsistent();
        }
    }

    private static IllegalArgumentException inconsistent() {
        return new IllegalArgumentException("Resultado incompatível com a análise.");
    }

    @Override
    public String toString() {
        return "SavedAnalysis[id=" + summary.id() + "]";
    }
}
