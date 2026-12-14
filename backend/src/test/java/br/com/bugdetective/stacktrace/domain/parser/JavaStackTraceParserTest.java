package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.AnalysisStatus;
import br.com.bugdetective.stacktrace.domain.model.ExceptionRelation;
import br.com.bugdetective.stacktrace.domain.model.ParsedException;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning.Code;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class JavaStackTraceParserTest {
    private final JavaStackTraceParser parser = new JavaStackTraceParser();

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    void followsMainChainAcrossAnExceptionWithoutFrames(String separator) throws IOException {
        var text = String.join(separator, fixture("multiple-causes").lines().toList());
        var result = parser.parse(text);
        assertThat(result).isEqualTo(parser.parse(text));
        assertThat(result.status()).isEqualTo(AnalysisStatus.COMPLETE);
        assertThat(result.exceptions()).extracting(ParsedException::simpleName)
                .containsExactly("BeanCreationException", "FlywaySqlException", "PSQLException");
        assertThat(result.exceptions()).extracting(ParsedException::headerLine).containsExactly(1, 3, 4);
        assertThat(result.exceptions()).extracting(ParsedException::parentLine).containsExactly(null, 1, 3);
        assertThat(result.exceptions()).extracting(ParsedException::depth).containsExactly(0, 1, 2);
        assertThat(result.exceptions()).extracting(ParsedException::relation)
                .containsExactly(ExceptionRelation.ROOT, ExceptionRelation.CAUSE, ExceptionRelation.CAUSE);
        assertThat(result.exceptions().get(1).frames()).isEmpty();
        var cause = result.deepestCause().orElseThrow();
        assertThat(cause.message()).isEqualTo("Autenticação recusada\nSQL State  : 28P01");
        assertThat(cause.frames()).extracting(StackFrame::traceLine).containsExactly(6);
        assertThat(result.toString()).doesNotContain("28P01", "Autenticação");
    }

    @Test
    void keepsRepeatedCallsAndResetsFramePositions() {
        var result = parser.parse("Error\n\n" + " at App.run(App.java:1)\n".repeat(2)
                + "Caused by: exemplo.Falha\n at App.run(App.java:2)");
        var root = result.exceptions().getFirst();
        assertThat(root.frames()).extracting(StackFrame::position).containsExactly(1, 2);
        assertThat(root.frames()).extracting(StackFrame::traceLine).containsExactly(3, 4);
        var call = result.deepestCause().orElseThrow().frames().getFirst();
        assertThat(call.position()).isOne();
        assertThat(call.traceLine()).isEqualTo(6);
        assertThat(call.source().lineNumber()).isEqualTo(2);
    }

    @Test
    void matchesTabAndFourSpaceIndentation() {
        var result = parser.parse("\tError\n    Caused by: exemplo.Falha");
        assertThat(result.status()).isEqualTo(AnalysisStatus.COMPLETE);
        assertThat(result.deepestCause().orElseThrow().depth()).isOne();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "texto comum", "at inválido", "12 hidden frames", "Caused by: exemplo.Falha\n at App.run(App.java:2)"})
    void neverInventsARoot(String text) {
        var result = parser.parse(text);
        assertThat(result.status()).isEqualTo(AnalysisStatus.UNRECOGNIZED);
        assertThat(result.deepestCause()).isEmpty();
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.NO_EXCEPTION, 1));
    }

    @Test
    void stopsBeforeAnotherRoot() {
        var result = parser.parse("Error\nIllegalStateException\n at App.run(App.java:1)");
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.MULTIPLE_ROOTS, 2));
        assertThat(result.exceptions()).hasSize(1);
        assertThat(result.countFrames(StackFrame.Origin.EXPLICIT)).isZero();
    }

    @Test
    void reportsIncompleteInputInPhysicalOrder() {
        var result = parser.parse("INFO log\nError\n***\n at App.run(App.java:2)\n at App\nCaused by:");
        assertThat(result.status()).isEqualTo(AnalysisStatus.PARTIAL);
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.UNRECOGNIZED_LINE, 1),
                new ParsingWarning(Code.MASKED_LINE, 3), new ParsingWarning(Code.MALFORMED_FRAME, 5),
                new ParsingWarning(Code.INVALID_RELATION, 6));
        assertThat(result.exceptions().getFirst().frames()).extracting(StackFrame::traceLine).containsExactly(4);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Caused by", "Caused by:", "Caused by: incomplete"})
    void keepsTruncatedMarkerOutOfMessage(String marker) {
        var result = parser.parse("Error: detalhe\n" + marker);
        assertThat(result.exceptions().getFirst().message()).isEqualTo("detalhe");
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.INVALID_RELATION, 2));
    }

    @Test
    void isolatesMisindentedFrames() {
        var result = parser.parse("Error\n    Caused by: exemplo.Falha\n        at App.run(App.java:1)");
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.INVALID_RELATION, 2));
        assertThat(result.countFrames(StackFrame.Origin.EXPLICIT)).isZero();
    }

    @Test
    void doesNotPromoteSuppressedCauses() throws IOException {
        var result = parser.parse(fixture("suppressed-exception"));
        assertThat(result.status()).isEqualTo(AnalysisStatus.COMPLETE);
        assertThat(result.exceptions()).extracting(ParsedException::headerLine).containsExactly(1, 3, 5, 7);
        assertThat(result.exceptions().getFirst().frames()).extracting(StackFrame::traceLine).containsExactly(2);
        assertThat(result.deepestCause().orElseThrow().frames()).extracting(StackFrame::traceLine).containsExactly(8);
    }

    @Test
    void stopsAtCircularReference() throws IOException {
        var result = parser.parse(fixture("circular-reference"));
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.CIRCULAR_REFERENCE, 3));
    }

    @Test
    void limitsDepthIncludingRoot() {
        String text = "Error\n" + "Caused by: Error\n".repeat(63);
        assertThat(parser.parse(text).status()).isEqualTo(AnalysisStatus.COMPLETE);
        var result = parser.parse(text + "Caused by: Error");
        assertThat(result.exceptions()).hasSize(64);
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.LIMIT_REACHED, 65));
    }

    @Test
    void boundsFramesAndWarnings() {
        var result = parser.parse("Error\n" + " at App.run(App.java:1)\n".repeat(8193));
        assertThat(result.countFrames(StackFrame.Origin.EXPLICIT)).isEqualTo(8192);
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.LIMIT_REACHED, 8194));
        var warnings = parser.parse("Error\n" + "***\n".repeat(120)).warnings();
        assertThat(warnings).hasSize(100);
        assertThat(warnings.getLast()).isEqualTo(new ParsingWarning(Code.LIMIT_REACHED, 101));
    }

    @Test
    void stopsBeforeOversizedLineEvenWithoutRoot() {
        var result = parser.parse("x".repeat(16385) + "\nError");
        assertThat(result.status()).isEqualTo(AnalysisStatus.UNRECOGNIZED);
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.LIMIT_REACHED, 1));
    }

    @Test
    void readsCopyStackWithoutInventingAnException() {
        var result = parser.parse("""
                at java.util.Optional.orElseThrow(Optional.java:403)
                at example.OrderService.getOrder(OrderService.java:84)
                at example.OrderService.findById(OrderService.java:52)
                12 hidden frames
                at example.OrderService$$SpringCGLIB$$0.findById(<generated>:-1)
                at example.OrderController.findById(OrderController.java:59)
                10 hidden frames
                at example.OrderController$$SpringCGLIB$$0.findById(<generated>:-1)
                45 hidden frames
                """);
        assertThat(result.status()).isEqualTo(AnalysisStatus.PARTIAL);
        assertThat(result.exceptions()).isEmpty();
        assertThat(result.deepestCause()).isEmpty();
        assertThat(result.countFrames(StackFrame.Origin.EXPLICIT)).isEqualTo(6);
        var frames = result.frameGroups().getFirst().frames();
        assertThat(frames).extracting(StackFrame::traceLine).containsExactly(1, 2, 3, 5, 6, 8);
        assertThat(frames.get(3).location()).isEqualTo(StackFrame.Location.UNKNOWN);
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.MISSING_HEADER, 1),
                new ParsingWarning(Code.HIDDEN_FRAMES, 4, 12), new ParsingWarning(Code.HIDDEN_FRAMES, 7, 10),
                new ParsingWarning(Code.HIDDEN_FRAMES, 9, 45));
    }

    @Test
    void hiddenFramesAreNeverExpandedOrTreatedAsMessage() {
        var result = parser.parse("Error\n1 hidden frame\nat App.run(App.java:1)\nCaused by: Error\n... 1 more");
        assertThat(result.exceptions().getFirst().message()).isNull();
        assertThat(result.countFrames(StackFrame.Origin.RECONSTRUCTED)).isZero();
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.HIDDEN_FRAMES, 2, 1),
                new ParsingWarning(Code.INVALID_OMISSION, 5));
    }

    @Test
    void limitsIdeMarkers() {
        var result = parser.parse("at App.run(App.java:1)\n9999999999 hidden frames\n" + "1 hidden frame\n".repeat(101));
        assertThat(result.warnings()).hasSize(100);
        assertThat(result.warnings().get(1).code()).isEqualTo(Code.INVALID_OMISSION);
        assertThat(result.warnings().getLast().code()).isEqualTo(Code.LIMIT_REACHED);
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 11, 17, 21})
    void readsJvmPrintStackTrace(int version) throws IOException {
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/jvm/java-" + version + ".txt"))) {
            var result = parser.parse(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            assertThat(result.status()).isEqualTo(AnalysisStatus.COMPLETE);
            assertThat(result.exceptions()).extracting(ParsedException::relation)
                    .containsExactly(ExceptionRelation.ROOT, ExceptionRelation.SUPPRESSED, ExceptionRelation.CAUSE);
            var cause = result.deepestCause().orElseThrow();
            assertThat(cause.qualifiedName()).isEqualTo("java.lang.NullPointerException");
            assertThat(cause.frames().getFirst().moduleName()).isEqualTo(version == 8 ? null : "java.base");
            assertThat(cause.frames().get(1).source().lineNumber()).isEqualTo(6);
            assertThat(result.countFrames(StackFrame.Origin.EXPLICIT)).isEqualTo(5);
        }
    }

    private String fixture(String name) throws IOException {
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/stacktrace/" + name + ".txt"))) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
