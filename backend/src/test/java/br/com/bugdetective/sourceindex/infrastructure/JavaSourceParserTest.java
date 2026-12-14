package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.application.RevisionSources.Encoding;
import br.com.bugdetective.sourceindex.application.RevisionSources.Unit;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Scope;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Source;
import br.com.bugdetective.sourceindex.infrastructure.JavaSourceParser.*;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration.LanguageLevel;
import com.github.javaparser.ast.CompilationUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CancellationException;

import static org.assertj.core.api.Assertions.*;

class JavaSourceParserTest {
    private final JavaSourceParser parser = new JavaSourceParser();
    private final UUID index = UUID.randomUUID();

    private Unit unit(String name, Integer level, String content) {
        return new Unit(new Source("app/src/" + name, "app", "app/src", Scope.MAIN),
                "a".repeat(64), Encoding.UTF8, content, level);
    }

    private String sample(String path) throws IOException {
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/source-index/" + path))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 11, 17, 21})
    void preservesMetadataAndCoordinatesWithoutResolvingDependencies(int level) {
        var source = unit("A.java", level, "package app;\r\n\tclass A { Missing value; }");
        var parsed = (Parsed) parser.parse(index, source);
        assertThat(parsed.javaLevel()).isEqualTo(level);
        assertThat(parsed.file().module().indexId()).isEqualTo(index);
        assertThat(parsed.sha256()).isEqualTo(source.sha256());
        var start = parsed.ast().getType(0).getBegin().orElseThrow();
        assertThat(start.line).isEqualTo(2);
        assertThat(start.column).isEqualTo(2);
        assertThat(parsed.toString()).doesNotContain("Missing");
    }

    @Test
    void isolatesSyntaxErrorsAndLanguageLevelsWithinBatch() throws IOException {
        String modern = sample("modern/src/main/java/com/loja/Item.java");
        var results = new ArrayList<Outcome>();
        parser.parseBatch(index, List.of(unit("Invalid.java", 8, sample("invalid.java.txt")),
                unit("Legacy.java", 8, modern), unit("Item.java", 21, modern)), results::add);
        var warning = (Warning) results.getFirst();
        assertThat(warning.file().path()).isEqualTo("app/src/Invalid.java");
        assertThat(warning.code()).isEqualTo(Code.PARSE_ERROR);
        assertThat(warning.range().start().line()).isEqualTo(3);
        assertThat(warning.toString()).doesNotContain("salvar", "Incompleta");
        assertThat(((Warning) results.get(1)).code()).isEqualTo(Code.PARSE_ERROR);
        assertThat(((Parsed) results.getLast()).ast().getType(0).isRecordDeclaration()).isTrue();
    }

    @Test
    void doesNotGuessMissingOrUnsupportedLevels() {
        assertThat(((Warning) parser.parse(index, unit("A.java", null, ""))).code()).isEqualTo(Code.JAVA_LEVEL_UNKNOWN);
        assertThat(((Warning) parser.parse(index, unit("A.java", 12, ""))).code()).isEqualTo(Code.UNSUPPORTED_JAVA);
    }

    @Test
    void separatesExecutionFailureFromSyntaxAndRedactsMessages() {
        var failing = new JavaSourceParser() {
            @Override ParseResult<CompilationUnit> parseSource(LanguageLevel level, String content) {
                if (content.equals("private-data")) throw new IllegalStateException(content);
                return super.parseSource(level, content);
            }
        };
        var results = new ArrayList<Outcome>();
        failing.parseBatch(index, List.of(unit("A.java", 11, "private-data"), unit("B.java", 17, "class B {}")), results::add);
        assertThat(((Warning) results.getFirst()).code()).isEqualTo(Code.PARSER_FAILURE);
        assertThat(results.getFirst().toString()).doesNotContain("private-data");
        assertThat(results.getLast()).isInstanceOf(Parsed.class);
    }

    @Test
    void propagatesConsumerFailuresAndCancellation() {
        var batch = List.of(unit("A.java", 11, "class A {}"));
        assertThatThrownBy(() -> parser.parseBatch(index, batch, ignored -> { throw new IllegalStateException(); }))
                .isInstanceOf(IllegalStateException.class);
        try {
            Thread.currentThread().interrupt();
            assertThatThrownBy(() -> parser.parseBatch(index, batch, ignored -> fail("cancelled")))
                    .isInstanceOf(CancellationException.class);
        } finally {
            Thread.interrupted();
        }
    }
}
