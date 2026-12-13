package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.SourceReference;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class JavaStackFrameParserTest {
    private final JavaStackFrameParser parser = new JavaStackFrameParser();

    @Test
    void separatesPositionTraceLineAndSourceLine() {
        var frame = parser.parse("\tat br.com.loja.Pedido.salvar(Pedido.java:87)  ", 12, 3).orElseThrow();
        assertThat(frame.position()).isEqualTo(3);
        assertThat(frame.traceLine()).isEqualTo(12);
        assertThat(frame.moduleName()).isNull();
        assertThat(frame.className()).isEqualTo("br.com.loja.Pedido");
        assertThat(frame.packageName()).isEqualTo("br.com.loja");
        assertThat(frame.simpleClassName()).isEqualTo("Pedido");
        assertThat(frame.methodName()).isEqualTo("salvar");
        assertThat(frame.location()).isEqualTo(StackFrame.Location.SOURCE);
        assertThat(frame.source()).isEqualTo(new SourceReference("Pedido.java", 87));
        assertThat(frame.origin()).isEqualTo(StackFrame.Origin.EXPLICIT);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            App$Task, <init>
            App, <clinit>
            Outer$1, run
            App, lambda$main$0
            Pedido$$SpringCGLIB$$0, salvar
            Serviço, ação
            """)
    void keepsGeneratedNamesAndMissingLineNumbers(String type, String method) {
        var frame = parser.parse("at " + type + "." + method + "(App.java)", 2, 1).orElseThrow();
        assertThat(frame.packageName()).isNull();
        assertThat(frame.simpleClassName()).isEqualTo(type);
        assertThat(frame.methodName()).isEqualTo(method);
        assertThat(frame.source()).isEqualTo(new SourceReference("App.java", null));
    }

    @ParameterizedTest
    @CsvSource({"Native Method,NATIVE", "Unknown Source,UNKNOWN"})
    void preservesModuleWithoutInventingSource(String location, StackFrame.Location expected) {
        var frame = parser.parse("at java.base/java.lang.Thread.start0(" + location + ")", 2, 1).orElseThrow();
        assertThat(frame.location()).isEqualTo(expected);
        assertThat(frame.source()).isNull();
        assertThat(frame.moduleName()).isEqualTo("java.base");
        assertThat(frame.className()).isEqualTo("java.lang.Thread");
    }

    @Test
    void acceptsVersionAndLargestLineNumber() {
        var frame = parser.parse("at java.base@21.0.1/java.lang.Thread.run(Thread.java:2147483647)", 2, 1)
                .orElseThrow();
        assertThat(frame.moduleName()).isEqualTo("java.base@21.0.1");
        assertThat(frame.source().lineNumber()).isEqualTo(Integer.MAX_VALUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"at", "at exemplo.Controller", "at A.m()", "at A.m(A.java:0)",
            "at A.m(A.java:-1)", "at A.m(A.java:2147483648)", "at A.m(A.java:)", "at A.m(:1)",
            "at A.m(A.java:1:2)", "at A.m(A.java:1) extra", "at A.m(A.java", "at A..m(A.java)",
            "at /A.m(A.java)", "at a/b/A.m(A.java)", "at A.9(A.java)", "at A.m(../A.java)",
            "at A.<other>(A.java)", "at A.m(Unknown Source:4)", "at A.m( )", "at A.m(A.java:abc)"})
    void distinguishesMalformedFrames(String line) {
        assertThat(parser.isFrameLine(line)).isTrue();
        assertThat(parser.parse(line, 2, 1)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "***", "Caused by: exemplo.Falha", "... 2 more", "atualização", "INFO at A.m(A.java)"})
    void leavesOtherLinesAlone(String line) {
        assertThat(parser.isFrameLine(line)).isFalse();
        assertThat(parser.parse(line, 2, 1)).isEmpty();
    }

    @Test
    void enforcesLengthBeforeParsing() {
        String end = "A.m(A.java:1)";
        String line = "at " + "x".repeat(16_384 - 3 - end.length()) + end;
        assertThat(parser.parse(line, 2, 1)).isPresent();
        assertThat(parser.parse(line + " ", 2, 1)).isEmpty();
    }

    @Test
    void matchesExplicitFrameLinesAcrossFixtures() throws IOException {
        var manifest = new ObjectMapper().readTree(resource("expected.json"));
        assertThat(manifest.size()).isPositive();
        for (var entry : manifest.properties()) {
            var lines = resource(entry.getKey()).lines().toList();
            var actual = new ArrayList<Integer>();
            for (int i = 0; i < lines.size(); i++) {
                parser.parse(lines.get(i), i + 1, 1).ifPresent(frame -> actual.add(frame.traceLine()));
            }
            var expected = new ArrayList<Integer>();
            entry.getValue().required("explicitFrames").forEach(line -> expected.add(line.intValue()));
            assertThat(actual).as(entry.getKey()).isEqualTo(expected);
        }
    }

    private String resource(String name) throws IOException {
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/stacktrace/" + name))) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
