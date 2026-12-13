package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.AnalysisStatus;
import br.com.bugdetective.stacktrace.domain.model.ParsedException;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning.Code;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class AdvancedStackTraceParserTest {
    private final JavaStackTraceParser parser = new JavaStackTraceParser();
    private static final String FRAME = " at A.m(A.java:1)\n";
    private static final String CHILD = "Error\n" + FRAME + "Caused by: Error\n";

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    void matchesFullManifest(String separator) throws IOException {
        var mapper = new ObjectMapper();
        var manifest = mapper.readTree(resource("expected.json"));
        assertThat(manifest.size()).isGreaterThanOrEqualTo(15);
        for (var entry : manifest.properties()) {
            var analysis = parser.parse(String.join(separator, resource(entry.getKey()).lines().toList()));
            var exceptions = analysis.exceptions();
            var frames = exceptions.stream().flatMap(item -> item.frames().stream()).toList();
            var projection = Map.of(
                    "status", analysis.status().name(),
                    "headers", exceptions.stream().map(ParsedException::headerLine).toList(),
                    "relations", exceptions.stream().skip(1)
                            .map(e -> List.of(e.headerLine(), e.parentLine(), e.relation().name())).toList(),
                    "explicitFrames", frames.stream().filter(f -> f.origin() == StackFrame.Origin.EXPLICIT)
                            .map(StackFrame::traceLine).toList(),
                    "expandedFrom", frames.stream().filter(f -> f.origin() == StackFrame.Origin.RECONSTRUCTED)
                            .map(StackFrame::traceLine).toList(),
                    "warnings", analysis.warnings().stream().map(w -> List.of(w.code().name(), w.traceLine())).toList());
            var actual = mapper.valueToTree(projection);
            assertThat(actual).as(entry.getKey()).isEqualTo(entry.getValue());
        }
    }

    @Test
    void reconstructsAcrossNestedBranchesSiblingsAndSuccessiveCauses() {
        var result = parser.parse("Error\n" + FRAME + FRAME
                + "\tSuppressed: AException\n\t\t... 2 more\n"
                + "\t\tSuppressed: BException\n\t\t\t... 1 more\n"
                + "    Caused by: CException\n        ... 1 more\n"
                + "\tSuppressed: DException\n\t\t... 1 more\n"
                + "Caused by: EException\n    ... 1 more\nCaused by: FException\n    ... 1 more");
        assertThat(result.status()).isEqualTo(AnalysisStatus.COMPLETE);
        assertThat(result.exceptions()).extracting(ParsedException::parentLine).containsExactly(null, 1, 4, 4, 1, 1, 12);
        assertThat(result.exceptions()).extracting(ParsedException::depth).containsExactly(0, 1, 2, 2, 1, 1, 2);
        assertThat(result.countFrames(StackFrame.Origin.RECONSTRUCTED)).isEqualTo(7);
        var deepest = result.deepestCause().orElseThrow();
        assertThat(deepest.simpleName()).isEqualTo("FException");
        assertThat(deepest.frames().getFirst().traceLine()).isEqualTo(3);
        assertThat(deepest.frames().getFirst().markerLine()).isEqualTo(15);
    }

    @ParameterizedTest
    @ValueSource(strings = {"... 0 more", "... -1 more", "... 2 more", "... 1.5 more", "... more",
            "... 1 more\n... 1 more", "... 1 more\n at A.m(A.java:3)"})
    void rejectsInvalidOrNonTerminalMarkers(String marker) {
        var result = parser.parse(CHILD + marker);
        assertThat(result.warnings()).extracting(ParsingWarning::code).containsExactly(Code.INVALID_OMISSION);
        assertThat(result.countFrames(StackFrame.Origin.RECONSTRUCTED)).isZero();
        assertThat(result.countFrames(StackFrame.Origin.EXPLICIT)).isEqualTo(marker.contains(" at ") ? 2 : 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"***", "at Broken", "... 3 more"})
    void refusesUncertainParentSuffix(String gap) {
        var result = parser.parse("Error\n" + FRAME + gap + "\nCaused by: Error\n... 1 more");
        assertThat(result.warnings().getLast()).isEqualTo(new ParsingWarning(Code.INVALID_OMISSION, 5));
        assertThat(result.countFrames(StackFrame.Origin.RECONSTRUCTED)).isZero();
    }

    @Test
    void resolvesOnlyFromImmediateParent() {
        var result = parser.parse(CHILD + " at B.m(B.java:9)\nCaused by: Error\n... 1 more");
        var frame = result.deepestCause().orElseThrow().frames().getFirst();
        assertThat(frame.traceLine()).isEqualTo(4);
        assertThat(frame.className()).isEqualTo("B");
    }

    @Test
    void resumesAfterCircularSuppression() {
        var result = parser.parse("Error\n\tSuppressed: [CIRCULAR REFERENCE: Error]\nCaused by: AException");
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.CIRCULAR_REFERENCE, 2));
        assertThat(result.deepestCause().orElseThrow().simpleName()).isEqualTo("AException");
    }

    @Test
    void capsWideTreesAndDepthIndependently() {
        var siblings = "Error\n" + "\tSuppressed: Error\n".repeat(255);
        assertThat(parser.parse(siblings).status()).isEqualTo(AnalysisStatus.COMPLETE);
        var result = parser.parse(siblings + "\tSuppressed: Error");
        assertThat(result.exceptions()).hasSize(256);
        assertThat(result.warnings()).containsExactly(new ParsingWarning(Code.LIMIT_REACHED, 257));
        var nested = new StringBuilder("Error\n");
        for (int i = 1; i <= 64; i++) {
            nested.append("\t".repeat(i)).append("Suppressed: Error\n");
        }
        assertThat(parser.parse(nested.toString()).warnings()).containsExactly(new ParsingWarning(Code.LIMIT_REACHED, 65));
    }

    @Test
    void allowsExactFrameBudgetAndRejectsExpansionAtomically() {
        String prefix = "Error\n" + FRAME.repeat(4096) + "Caused by: Error\n";
        var exact = parser.parse(prefix + "... 4096 more");
        assertThat(exact.status()).isEqualTo(AnalysisStatus.COMPLETE);
        assertThat(exact.countFrames(StackFrame.Origin.RECONSTRUCTED)).isEqualTo(4096);
        var over = parser.parse(prefix + FRAME + "... 4096 more");
        assertThat(over.warnings()).containsExactly(new ParsingWarning(Code.LIMIT_REACHED, 4100));
        assertThat(over.countFrames(StackFrame.Origin.RECONSTRUCTED)).isZero();
    }

    @Test
    void enforcesLineAndWarningBoundaries() {
        String line = "Error:" + "a".repeat(16378);
        assertThat(parser.parse(line).status()).isEqualTo(AnalysisStatus.COMPLETE);
        assertThat(parser.parse(line + "b").warnings()).containsExactly(new ParsingWarning(Code.LIMIT_REACHED, 1));
        for (int count : List.of(99, 100, 101)) {
            var warnings = parser.parse("Error\n" + "***\n".repeat(count)).warnings();
            assertThat(warnings).hasSize(Math.min(100, count));
            assertThat(warnings.getLast().code()).isEqualTo(count < 100 ? Code.MASKED_LINE : Code.LIMIT_REACHED);
        }
    }

    @Test
    void isolatesDescendantsOfTruncatedSuppressionAndResumesAtSibling() {
        var result = parser.parse("Error\n    Suppressed\n        Suppressed: OrphanError\n"
                + "    Caused by: OrphanError\n    Suppressed: ValidError\nCaused by: FinalError");
        assertThat(result.exceptions()).extracting(ParsedException::headerLine).containsExactly(1, 5, 6);
        assertThat(result.warnings()).extracting(ParsingWarning::traceLine).containsExactly(2, 3, 4);
        assertThat(result.deepestCause().orElseThrow().simpleName()).isEqualTo("FinalError");
    }

    private String resource(String name) throws IOException {
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/stacktrace/" + name))) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
