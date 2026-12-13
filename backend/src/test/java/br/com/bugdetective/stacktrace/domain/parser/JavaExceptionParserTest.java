package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.ExceptionRelation;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class JavaExceptionParserTest {
    private final JavaExceptionParser parser = new JavaExceptionParser();

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            java.lang.NullPointerException | java.lang.NullPointerException | NullPointerException |
            AssertionError: valor: inválido | AssertionError | AssertionError | valor: inválido
            MeuThrowable:teste | MeuThrowable | MeuThrowable | teste
            Exception in thread "worker 1" exemplo.Outer$Falha: ação | exemplo.Outer$Falha | Outer$Falha | ação
            domínio.Exceção: erro | domínio.Exceção | Exceção | erro
            """)
    void readsTypesAndMessages(String text, String type, String simple, String message) {
        var header = parser.parseAt(List.of(text), 0).orElseThrow();
        assertThat(header.qualifiedName()).isEqualTo(type);
        assertThat(header.simpleName()).isEqualTo(simple);
        assertThat(header.message()).isEqualTo(message);
        assertThat(header.relation()).isEqualTo(ExceptionRelation.ROOT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "texto comum", "Falha", "a..Falha", "9abc.Falha", ".Falha", "a.",
            "INFO falha", "at exemplo.App.run(App.java:2)", "Caused by:", "***", "... 3 more",
            "Exception in thread main exemplo.Falha", "Caused by: [CIRCULAR REFERENCE: exemplo.Falha]"})
    void rejectsNonHeaders(String text) {
        assertThat(parser.parseAt(List.of(text), 0)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "    at exemplo.App.run(App.java:1)", "\tat quebrado", "Caused by: exemplo.Erro",
            "Suppressed: java.io.IOException", " ... 2 more", "***", "INFO falha", "[WARN] falha",
            "2026-12-13T01:00:00 ERROR", "java.lang.Error", "[CIRCULAR REFERENCE: exemplo.Falha]"})
    void leavesStructuralLinesForTheCaller(String boundary) {
        var header = parser.parseAt(List.of("Error:  erro:  ", boundary, "fora"), 0).orElseThrow();
        assertThat(header.message()).isEqualTo(" erro:  ");
        assertThat(header.lineCount()).isOne();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    void preservesPhysicalLinesAndNormalizesContinuations(String separator) throws IOException {
        var lines = fixture("multiple-causes").replace("\n", separator).lines().toList();
        var header = parser.parseAt(lines, 3).orElseThrow();
        assertThat(header.headerLine()).isEqualTo(4);
        assertThat(header.lineCount()).isEqualTo(2);
        assertThat(header.relation()).isEqualTo(ExceptionRelation.CAUSE);
        assertThat(header.message()).isEqualTo("Autenticação recusada\nSQL State  : 28P01");
        assertThat(header.toString()).doesNotContain("PSQLException", "Autenticação", "28P01");
    }

    @Test
    void identifiesSuppressedHeaderWithoutAssigningAParent() throws IOException {
        var lines = fixture("suppressed-exception").lines().toList();
        var header = parser.parseAt(lines, 2).orElseThrow();
        assertThat(header.relation()).isEqualTo(ExceptionRelation.SUPPRESSED);
        assertThat(header.simpleName()).isEqualTo("IOException");
        assertThat(header.message()).isEqualTo("Fechamento");
    }

    @Test
    void distinguishesEmptyMessageFromMissingSeparator() {
        assertThat(parser.parseAt(List.of("Error:"), 0).orElseThrow().message()).isEmpty();
        assertThat(parser.parseAt(List.of("Error", "detalhe", "  continuação"), 0)
                .orElseThrow().message()).isEqualTo("detalhe\n  continuação");
    }

    @Test
    void respectsLineLimitWithoutTruncating() {
        String type = "a.".repeat(8191) + "Fa";
        assertThat(parser.parseAt(List.of(type), 0)).isPresent();
        assertThat(parser.parseAt(List.of(type + "x"), 0)).isEmpty();
        assertThat(parser.parseAt(List.of("Error", type + "x"), 0).orElseThrow().lineCount()).isOne();
    }

    @Test
    void matchesHeaderPositionsInAllFixtures() throws IOException {
        var manifest = new ObjectMapper().readTree(resource("expected.json"));
        assertThat(manifest.size()).isPositive();
        for (var entry : manifest.properties()) {
            var lines = resource(entry.getKey()).lines().toList();
            var headers = new ArrayList<Integer>();
            for (int index = 0; index < lines.size();) {
                var header = parser.parseAt(lines, index);
                header.ifPresent(value -> headers.add(value.headerLine()));
                index += header.map(JavaExceptionParser.Header::lineCount).orElse(1);
            }
            var expected = new ArrayList<Integer>();
            entry.getValue().required("headers").forEach(line -> expected.add(line.intValue()));
            assertThat(headers).as(entry.getKey()).isEqualTo(expected);
        }
    }

    @Test
    void acceptsIndentedHeaderWithTrailingSpaces() {
        var header = parser.parseAt(List.of("    java.lang.Error  "), 0).orElseThrow();
        assertThat(header.message()).isNull();
    }

    private String fixture(String name) throws IOException {
        return resource(name + ".txt");
    }

    private String resource(String name) throws IOException {
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/stacktrace/" + name))) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
