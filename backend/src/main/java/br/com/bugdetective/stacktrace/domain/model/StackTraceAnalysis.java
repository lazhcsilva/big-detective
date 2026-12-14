package br.com.bugdetective.stacktrace.domain.model;

import java.util.HashMap;
import java.util.List;
import java.util.Optional;

public record StackTraceAnalysis(List<ParsedException> frameGroups, List<ParsingWarning> warnings) {
    public StackTraceAnalysis {
        frameGroups = List.copyOf(frameGroups);
        if (!frameGroups.isEmpty() && frameGroups.getFirst().headerless()
                && (frameGroups.size() != 1 || warnings.stream().noneMatch(w -> w.code() == ParsingWarning.Code.MISSING_HEADER))) {
            throw new IllegalArgumentException("Pilha sem cabeçalho inconsistente.");
        }
        warnings = List.copyOf(warnings);
        validateWarnings(frameGroups.isEmpty(), warnings);
        validateTree(frameGroups);
    }

    private static void validateWarnings(boolean empty, List<ParsingWarning> warnings) {
        if (empty && (warnings.size() != 1 || (warnings.getFirst().code() != ParsingWarning.Code.NO_EXCEPTION
                && warnings.getFirst().code() != ParsingWarning.Code.LIMIT_REACHED))) {
            throw new IllegalArgumentException("Uma entrada sem exceções exige um aviso de reconhecimento ou limite.");
        }
        int previous = 0;
        for (ParsingWarning warning : warnings) {
            if (warning.traceLine() < previous || (!empty && warning.code() == ParsingWarning.Code.NO_EXCEPTION)) {
                throw new IllegalArgumentException("Avisos inconsistentes.");
            }
            previous = warning.traceLine();
        }
    }

    private static void validateTree(List<ParsedException> exceptions) {
        var active = new HashMap<Integer, ParsedException>();
        int lastLine = 0;
        for (ParsedException current : exceptions) {
            if (current.headerLine() <= lastLine || (current.depth() == 0) != (lastLine == 0)) {
                throw new IllegalArgumentException("Raiz ou ordem de exceções inválida.");
            }
            if (current.depth() > 0) {
                ParsedException parent = active.get(current.depth() - 1);
                if (parent == null || parent.headerLine() != current.parentLine()) {
                    throw new IllegalArgumentException("Exceção pai incompatível.");
                }
                validateSuffix(current.frames(), parent.frames());
                // Uma causa encerra os filhos do pai. Supressões podem ter irmãs.
                if (current.relation() == ExceptionRelation.CAUSE) {
                    active.remove(current.depth() - 1);
                }
            }
            active.keySet().removeIf(depth -> depth > current.depth());
            active.put(current.depth(), current);
            lastLine = current.headerLine();
            if (!current.frames().isEmpty()) {
                var last = current.frames().getLast();
                lastLine = last.markerLine() == null ? last.traceLine() : last.markerLine();
            }
        }
    }

    private static void validateSuffix(List<StackFrame> frames, List<StackFrame> parent) {
        for (int i = frames.size() - 1, j = parent.size() - 1; i >= 0; i--, j--) {
            StackFrame frame = frames.get(i);
            if (frame.markerLine() == null) {
                break;
            }
            if (j < 0 || !frame.equals(parent.get(j).reconstruct(frame.position(), frame.markerLine()))) {
                throw new IllegalArgumentException("Reconstrução divergente dos frames do pai.");
            }
        }
    }

    public List<ParsedException> exceptions() {
        return !frameGroups.isEmpty() && frameGroups.getFirst().headerless() ? List.of() : frameGroups;
    }

    public AnalysisStatus status() {
        if (frameGroups.isEmpty()) {
            return AnalysisStatus.UNRECOGNIZED;
        }
        return warnings.isEmpty() ? AnalysisStatus.COMPLETE : AnalysisStatus.PARTIAL;
    }

    public Optional<ParsedException> deepestCause() {
        var exceptions = exceptions();
        if (exceptions.isEmpty()) {
            return Optional.empty();
        }
        ParsedException deepest = exceptions.getFirst();
        for (ParsedException item : exceptions) {
            if (item.relation() == ExceptionRelation.CAUSE && item.parentLine() == deepest.headerLine()) {
                deepest = item;
            }
        }
        return Optional.of(deepest);
    }

    public long countFrames(StackFrame.Origin origin) {
        return frameGroups.stream().flatMap(item -> item.frames().stream())
                .filter(frame -> frame.origin() == origin).count();
    }
}
