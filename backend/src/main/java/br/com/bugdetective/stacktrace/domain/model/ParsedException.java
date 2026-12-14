package br.com.bugdetective.stacktrace.domain.model;

import java.util.List;
import java.util.Objects;

public record ParsedException(int headerLine, Integer parentLine, ExceptionRelation relation, int depth,
                              String qualifiedName, String message, List<StackFrame> frames) {
    // Chave interna impossível em um nome Java. O grupo começa no primeiro frame.
    public static final String FRAME_GROUP = "<frames>";

    public boolean headerless() {
        return FRAME_GROUP.equals(qualifiedName);
    }

    public ParsedException {
        Objects.requireNonNull(relation);
        boolean root = relation == ExceptionRelation.ROOT;
        if (headerLine < 1 || depth < 0 || root != (parentLine == null) || root != (depth == 0)
                || (!root && (parentLine < 1 || parentLine >= headerLine))
                || qualifiedName == null || qualifiedName.isBlank() || qualifiedName.endsWith(".")) {
            throw new IllegalArgumentException("Cabeçalho de exceção inválido.");
        }
        frames = List.copyOf(frames);
        boolean headerless = FRAME_GROUP.equals(qualifiedName);
        if (headerless && (!root || message != null || frames.isEmpty() || frames.getFirst().traceLine() != headerLine)) {
            throw new IllegalArgumentException("Grupo de frames sem cabeçalho inválido.");
        }
        int previous = headerless ? headerLine - 1 : headerLine;
        Integer marker = null;
        for (int i = 0; i < frames.size(); i++) {
            StackFrame frame = frames.get(i);
            if (frame.position() != i + 1) {
                throw new IllegalArgumentException("Posição de frame inválida.");
            }
            if (frame.markerLine() == null) {
                if (marker != null || frame.traceLine() <= previous) {
                    throw new IllegalArgumentException("Ordem de frames inválida.");
                }
                previous = frame.traceLine();
            } else {
                if (root || frame.markerLine() <= previous || (marker != null && !marker.equals(frame.markerLine()))) {
                    throw new IllegalArgumentException("Marcador de reconstrução inválido.");
                }
                marker = frame.markerLine();
            }
        }
    }

    public String simpleName() {
        return qualifiedName.substring(qualifiedName.lastIndexOf('.') + 1);
    }

    @Override
    public String toString() {
        return "ParsedException[headerLine=" + headerLine + ", relation=" + relation + ", depth=" + depth + "]";
    }
}
