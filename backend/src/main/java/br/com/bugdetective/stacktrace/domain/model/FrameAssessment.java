package br.com.bugdetective.stacktrace.domain.model;

import br.com.bugdetective.sourcecode.domain.SourceStatus;

import java.util.List;

public record FrameAssessment(ClassifiedFrame classified, FrameRelevance relevance,
                              SourceStatus sourceStatus, String relativePath, List<Reason> reasons) {
    public enum Reason {
        APPLICATION, DEEPEST_RECORDED, FIRST_FRAME, VERIFIED_LINE, RECONSTRUCTED,
        UNKNOWN_ORIGIN, INFRASTRUCTURE
    }

    public FrameAssessment {
        reasons = List.copyOf(reasons);
    }

    @Override
    public String toString() {
        return "FrameAssessment[relevance=" + relevance + ", sourceStatus=" + sourceStatus + "]";
    }
}
