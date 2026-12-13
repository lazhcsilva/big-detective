package br.com.bugdetective.stacktrace.domain.classification;

import br.com.bugdetective.sourcecode.domain.SourceStatus;
import br.com.bugdetective.stacktrace.domain.model.ClassifiedFrame;
import br.com.bugdetective.stacktrace.domain.model.FrameAssessment;
import br.com.bugdetective.stacktrace.domain.model.FrameAssessment.Reason;
import br.com.bugdetective.stacktrace.domain.model.FrameCategory;
import br.com.bugdetective.stacktrace.domain.model.FrameRelevance;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;

import java.util.ArrayList;

public final class FrameRelevanceEvaluator {
    public FrameAssessment evaluate(ClassifiedFrame item, int deepestLine, SourceStatus status, String path) {
        var reasons = new ArrayList<Reason>();
        boolean deepest = item.headerLine() == deepestLine;
        boolean first = item.frame().position() == 1;
        boolean explicit = item.frame().origin() == StackFrame.Origin.EXPLICIT;
        boolean verified = status == SourceStatus.RESOLVED;
        FrameRelevance relevance;
        if (item.category() == FrameCategory.APPLICATION) {
            reasons.add(Reason.APPLICATION);
            if (deepest && first && explicit && verified) {
                relevance = FrameRelevance.HIGH;
            } else if (explicit && (deepest || first || verified)) {
                relevance = FrameRelevance.MEDIUM;
            } else {
                relevance = FrameRelevance.LOW;
            }
        } else if (item.category() == FrameCategory.UNKNOWN) {
            reasons.add(Reason.UNKNOWN_ORIGIN);
            relevance = FrameRelevance.LOW;
        } else {
            reasons.add(Reason.INFRASTRUCTURE);
            relevance = FrameRelevance.CONTEXTUAL;
        }
        if (deepest) reasons.add(Reason.DEEPEST_RECORDED);
        if (first) reasons.add(Reason.FIRST_FRAME);
        if (!explicit) reasons.add(Reason.RECONSTRUCTED);
        if (verified) reasons.add(Reason.VERIFIED_LINE);
        return new FrameAssessment(item, relevance, status, path, reasons);
    }
}
