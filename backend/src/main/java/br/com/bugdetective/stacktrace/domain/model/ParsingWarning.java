package br.com.bugdetective.stacktrace.domain.model;

import java.util.Objects;

public record ParsingWarning(Code code, int traceLine) {
    public enum Code {
        NO_EXCEPTION, LIMIT_REACHED, MASKED_LINE, CIRCULAR_REFERENCE, MULTIPLE_ROOTS,
        INVALID_RELATION, MALFORMED_FRAME, INVALID_OMISSION, UNRECOGNIZED_LINE
    }

    public ParsingWarning {
        Objects.requireNonNull(code);
        if (traceLine < 1 || (code == Code.NO_EXCEPTION && traceLine != 1)) {
            throw new IllegalArgumentException("Linha de aviso inválida.");
        }
    }
}
