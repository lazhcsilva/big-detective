package br.com.bugdetective.sourceindex.domain.model;

import java.util.Objects;

/** Intervalo inclusivo. Linha e coluna começam em 1, em unidades UTF-16. */
public record SourceRange(Position start, Position end) {
    public record Position(int line, int column) implements Comparable<Position> {
        public Position {
            if (line < 1 || column < 1) throw new IllegalArgumentException("Posição inválida");
        }

        @Override
        public int compareTo(Position other) {
            int byLine = Integer.compare(line, other.line);
            return byLine != 0 ? byLine : Integer.compare(column, other.column);
        }
    }

    public SourceRange {
        if (start.compareTo(Objects.requireNonNull(end)) > 0)
            throw new IllegalArgumentException("Intervalo invertido");
    }

    public boolean contains(SourceRange other) {
        return start.compareTo(other.start) <= 0 && end.compareTo(other.end) >= 0;
    }
}
