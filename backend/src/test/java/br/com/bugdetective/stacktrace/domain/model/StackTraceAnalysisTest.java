package br.com.bugdetective.stacktrace.domain.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static br.com.bugdetective.stacktrace.domain.model.ExceptionRelation.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StackTraceAnalysisTest {
    private final StackFrame frame = new StackFrame(1, 2, null, "exemplo.Pedido", "salvar",
            StackFrame.Location.SOURCE, new SourceReference("Pedido.java", 87), null);
    private final ParsedException root = exception(1, null, ROOT, 0, frame);

    private ParsedException exception(int line, Integer parent, ExceptionRelation relation,
                                      int depth, StackFrame... frames) {
        return new ParsedException(line, parent, relation, depth, "exemplo.Falha", null, List.of(frames));
    }

    @Test
    void preservesPhysicalAndSourceLines() {
        var analysis = new StackTraceAnalysis(List.of(root), List.of());
        assertThat(analysis.status()).isEqualTo(AnalysisStatus.COMPLETE);
        assertThat(analysis.deepestCause()).contains(root);
        assertThat(root.simpleName()).isEqualTo("Falha");
        assertThat(root.message()).isNull();
        assertThat(frame.traceLine()).isEqualTo(2);
        assertThat(frame.source().lineNumber()).isEqualTo(87);
    }

    @Test
    void ignoresCausesInsideSuppressedExceptions() {
        var suppressed = exception(3, 1, SUPPRESSED, 1);
        var nested = exception(5, 3, CAUSE, 2);
        var cause = exception(7, 1, CAUSE, 1);
        assertThat(new StackTraceAnalysis(List.of(root, suppressed, nested), List.of()).deepestCause())
                .contains(root);
        assertThat(new StackTraceAnalysis(List.of(root, suppressed, nested, cause), List.of()).deepestCause())
                .contains(cause);
    }

    @Test
    void tracksOriginalLineThroughRepeatedReconstructions() {
        var cause = exception(3, 1, CAUSE, 1, frame.reconstruct(1, 4));
        var deep = exception(5, 3, CAUSE, 2, cause.frames().getFirst().reconstruct(1, 6));
        var analysis = new StackTraceAnalysis(List.of(root, cause, deep), List.of());
        assertThat(analysis.deepestCause()).contains(deep);
        assertThat(analysis.countFrames(StackFrame.Origin.EXPLICIT)).isOne();
        assertThat(analysis.countFrames(StackFrame.Origin.RECONSTRUCTED)).isEqualTo(2);
        assertThat(deep.frames().getFirst().traceLine()).isEqualTo(2);
        assertThat(deep.frames().getFirst().markerLine()).isEqualTo(6);
    }

    @Test
    void rejectsInventedSuffixAndMisorderedPositions() {
        var childFrame = new StackFrame(1, 4, null, "exemplo.App", "run", StackFrame.Location.UNKNOWN, null, null);
        var child = exception(3, 1, CAUSE, 1, childFrame, childFrame.reconstruct(2, 5));
        assertThatIllegalArgumentException().isThrownBy(() -> new StackTraceAnalysis(List.of(root, child), List.of()));
        assertThatIllegalArgumentException().isThrownBy(() -> exception(3, 1, CAUSE, 1, frame.reconstruct(2, 4)));
    }

    @Test
    void rejectsOrphanDuplicateCauseAndOverlappingHeaders() {
        for (var child : List.of(exception(3, 2, CAUSE, 1), exception(3, 1, CAUSE, 2),
                exception(2, 1, CAUSE, 1), exception(3, null, ROOT, 0))) {
            assertThatIllegalArgumentException().isThrownBy(() -> new StackTraceAnalysis(List.of(root, child), List.of()));
        }
        var chain = List.of(root, exception(3, 1, CAUSE, 1), exception(4, 1, CAUSE, 1));
        assertThatIllegalArgumentException().isThrownBy(() -> new StackTraceAnalysis(chain, List.of()));
    }

    @Test
    void distinguishesPartialFromUnrecognized() {
        var masked = new ParsingWarning(ParsingWarning.Code.MASKED_LINE, 3);
        var missing = new ParsingWarning(ParsingWarning.Code.NO_EXCEPTION, 1);
        var partial = new StackTraceAnalysis(List.of(root), List.of(masked));
        assertThat(partial.status()).isEqualTo(AnalysisStatus.PARTIAL);
        for (var warning : List.of(missing, new ParsingWarning(ParsingWarning.Code.LIMIT_REACHED, 42))) {
            var unknown = new StackTraceAnalysis(List.of(), List.of(warning));
            assertThat(unknown.status()).isEqualTo(AnalysisStatus.UNRECOGNIZED);
            assertThat(unknown.deepestCause()).isEmpty();
        }
        assertThatIllegalArgumentException().isThrownBy(() -> new StackTraceAnalysis(List.of(root), List.of(missing)));
        assertThatIllegalArgumentException().isThrownBy(() -> new StackTraceAnalysis(List.of(), List.of()));
        var earlier = new ParsingWarning(ParsingWarning.Code.UNRECOGNIZED_LINE, 1);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new StackTraceAnalysis(List.of(root), List.of(masked, earlier)));
    }

    @Test
    void supportsUnavailableLocationsWithoutInventingLineNumbers() {
        assertThat(new SourceReference("App.java", null).lineNumber()).isNull();
        assertThatIllegalArgumentException().isThrownBy(() -> new SourceReference("App.java", 0));
        for (var location : List.of(StackFrame.Location.NATIVE, StackFrame.Location.UNKNOWN)) {
            var call = new StackFrame(1, 2, "java.base", "java.lang.Thread", "run", location, null, null);
            assertThat(call.source()).isNull();
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new StackFrame(1, 2, null, "App", "run", location, frame.source(), null));
        }
    }

    @Test
    void copiesCollectionsAndKeepsTextOutOfDiagnostics() {
        var frames = new ArrayList<>(List.of(frame));
        var item = new ParsedException(1, null, ROOT, 0, "exemplo.Falha", "mensagem privada", frames);
        var items = new ArrayList<>(List.of(item));
        var warnings = new ArrayList<ParsingWarning>();
        var analysis = new StackTraceAnalysis(items, warnings);
        items.clear();
        frames.clear();
        warnings.add(new ParsingWarning(ParsingWarning.Code.MASKED_LINE, 3));
        assertThat(analysis.exceptions()).containsExactly(item);
        assertThat(item.frames()).containsExactly(frame);
        assertThat(analysis.warnings()).isEmpty();
        assertThatThrownBy(() -> item.frames().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThat(analysis.toString() + frame + frame.source())
                .doesNotContain("mensagem privada", "exemplo", "Pedido", "salvar", "Falha");
    }
}
