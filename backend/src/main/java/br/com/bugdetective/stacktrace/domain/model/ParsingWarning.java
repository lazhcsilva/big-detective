package br.com.bugdetective.stacktrace.domain.model;

import java.util.Objects;

public record ParsingWarning(Code code, int traceLine, Integer hiddenCount) {
    public enum Code {
        MISSING_HEADER, HIDDEN_FRAMES, NO_EXCEPTION, LIMIT_REACHED, MASKED_LINE, CIRCULAR_REFERENCE, MULTIPLE_ROOTS, MULTIPLE_THREADS,
        NEXT_LOG_EVENT, INVALID_RELATION, MALFORMED_FRAME, INVALID_OMISSION, UNRECOGNIZED_LINE
    }

    public ParsingWarning(Code code, int traceLine) {
        this(code, traceLine, null);
    }

    public ParsingWarning {
        if ((code == Code.HIDDEN_FRAMES) != (hiddenCount != null) || hiddenCount != null && hiddenCount < 1) {
            throw new IllegalArgumentException("Contagem de frames ocultos inválida.");
        }
        Objects.requireNonNull(code);
        if (traceLine < 1 || (code == Code.NO_EXCEPTION && traceLine != 1)) {
            throw new IllegalArgumentException("Linha de aviso inválida.");
        }
    }
}
