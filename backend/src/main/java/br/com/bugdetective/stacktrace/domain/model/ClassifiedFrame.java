package br.com.bugdetective.stacktrace.domain.model;

import java.util.Objects;

public record ClassifiedFrame(int headerLine, StackFrame frame, FrameCategory category,
                              Rule rule, String matchedPrefix) {
    public enum Rule {
        PROJECT_PACKAGE, JDK_PACKAGE, FRAMEWORK_PACKAGE, LIBRARY_PACKAGE,
        CGLIB_PROXY, JDK_PROXY, WELD_PROXY, EJB_VIEW, HIBERNATE_PROXY, LAMBDA_CLASS, NO_MATCH
    }

    public ClassifiedFrame {
        if (headerLine < 1) {
            throw new IllegalArgumentException("Linha de cabeçalho inválida.");
        }
        Objects.requireNonNull(frame);
        Objects.requireNonNull(category);
        Objects.requireNonNull(rule);
    }

    @Override
    public String toString() {
        return "ClassifiedFrame[headerLine=" + headerLine + ", frame=" + frame
                + ", category=" + category + ", rule=" + rule + "]";
    }
}
