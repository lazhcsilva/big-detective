package br.com.bugdetective.sourceindex;

import br.com.bugdetective.stacktrace.domain.model.AnalysisStatus;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning;
import br.com.bugdetective.stacktrace.domain.parser.JavaStackTraceParser;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ParserConfiguration.LanguageLevel;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.stmt.ThrowStmt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifica a integridade dos exemplos da especificação, sem resolver nem executar os fontes. */
class SourceIndexContractTest {
    private static final String SERVICE = "negocio/src/main/java/com/loja/PedidoService.java";
    private static final String BEAN = "web/src/com/loja/PedidoBean.java";

    private String sample(String file) throws IOException {
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream("/source-index/" + file))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private JavaParser parser(LanguageLevel level) {
        return new JavaParser(new ParserConfiguration().setLanguageLevel(level).setTabSize(1));
    }

    private CompilationUnit unit(String file) throws IOException {
        var result = parser(LanguageLevel.JAVA_8).parse(sample(file));
        assertThat(result.isSuccessful()).isTrue();
        return result.getResult().orElseThrow();
    }

    @ParameterizedTest
    @CsvSource({
            "web/src/com/loja/PedidoBean.java,10,16,finalizar",
            "negocio/src/main/java/com/loja/PedidoService.java,15,16,processar",
            "negocio/src/main/java/com/loja/PedidoService.java,15,36,buscar",
            "negocio/src/main/java/com/loja/PedidoService.java,19,16,toString",
            "negocio/src/main/java/com/loja/PedidoService.java,27,16,buscar",
            "negocio/src/main/java/com/loja/PedidoService.java,31,28,repetir",
            "negocio/src/main/java/com/loja/PedidoService.java,35,9,publicar"
    })
    void anchorsCallsAtExpressionStart(String path, int line, int column, String method) throws IOException {
        assertThat(unit(path).findAll(MethodCallExpr.class))
                .filteredOn(call -> call.getBegin().orElseThrow().line == line
                        && call.getBegin().orElseThrow().column == column)
                .extracting(MethodCallExpr::getNameAsString).containsExactly(method);
    }

    @Test
    void separatesOverloadsAndDuplicateClassInAnotherModule() throws IOException {
        var service = unit(SERVICE);
        var other = unit("legado/src/com/loja/PedidoService.java");
        assertThat(service.getType(0).getFullyQualifiedName().orElseThrow()).isEqualTo("com.loja.PedidoService");
        assertThat(other.getType(0).getFullyQualifiedName()).isEqualTo(service.getType(0).getFullyQualifiedName());
        assertThat(service.findAll(MethodDeclaration.class)).filteredOn(m -> m.getNameAsString().equals("buscar"))
                .extracting(m -> m.getParameter(0).getTypeAsString()).containsExactly("Long", "String");
        assertThat(other.getType(0).getMethodsByName("buscar")).isEmpty();
    }

    @Test
    void retainsTwoImplementationsAndUnresolvedDependencyInInput() throws IOException {
        var payment = unit("negocio/src/main/java/com/loja/Pagamento.java");
        assertThat(payment.getTypes()).filteredOn(type -> type.isClassOrInterfaceDeclaration()
                && type.asClassOrInterfaceDeclaration().getImplementedTypes().stream()
                .anyMatch(parent -> parent.getNameAsString().equals("Pagamento")))
                .extracting(type -> type.getNameAsString()).containsExactly("Pix", "Cartao");
        assertThat(unit(SERVICE).findAll(MethodCallExpr.class)).extracting(Object::toString)
                .contains("externo.Fila.publicar()", "pagamento.processar(buscar(id))");
    }

    @Test
    void distinguishesSyntaxLevelsAndBrokenSource() throws IOException {
        String modern = sample("modern/src/main/java/com/loja/Item.java");
        assertThat(parser(LanguageLevel.JAVA_21).parse(modern).isSuccessful()).isTrue();
        assertThat(parser(LanguageLevel.JAVA_8).parse(modern).isSuccessful()).isFalse();
        assertThat(parser(LanguageLevel.JAVA_21).parse(sample("invalid.java.txt")).isSuccessful()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"observed.txt,COMPLETE", "gap.txt,PARTIAL"})
    void matchesTraceCoordinatesButPreservesMissingEvidence(String file, AnalysisStatus status) throws IOException {
        var result = new JavaStackTraceParser().parse(sample(file));
        assertThat(result.status()).isEqualTo(status);
        var frames = result.frameGroups().getFirst().frames();
        assertThat(frames).hasSize(2);
        assertThat(frames.getFirst().source().lineNumber())
                .isEqualTo(unit(SERVICE).findFirst(ThrowStmt.class).orElseThrow().getBegin().orElseThrow().line);
        assertThat(frames.getLast().source().lineNumber())
                .isEqualTo(unit(BEAN).findFirst(MethodCallExpr.class).orElseThrow().getBegin().orElseThrow().line);
        if (status == AnalysisStatus.PARTIAL) {
            assertThat(result.warnings()).contains(new ParsingWarning(ParsingWarning.Code.HIDDEN_FRAMES, 2, 4));
        }
    }
}
