package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.application.RevisionSources.Encoding;
import br.com.bugdetective.sourceindex.application.RevisionSources.Unit;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Scope;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Source;
import br.com.bugdetective.sourceindex.domain.model.SourceMethods;
import br.com.bugdetective.sourceindex.domain.model.SourceMethods.Method;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeId;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

import static br.com.bugdetective.sourceindex.domain.model.SourceMethods.Visibility.*;
import static org.assertj.core.api.Assertions.assertThat;

class JavaMethodExtractorTest {
    private final JavaSourceParser parser = new JavaSourceParser();
    private final JavaMethodExtractor extractor = new JavaMethodExtractor(new JavaTypeExtractor());

    private SourceMethods extract(String content) {
        String root = "negocio/src/main/java";
        var source = new Source(root + "/com/loja/PedidoService.java", "negocio", root, Scope.MAIN);
        var unit = new Unit(source, "a".repeat(64), Encoding.UTF8, content, 21);
        return extractor.extract((JavaSourceParser.Parsed) parser.parse(UUID.randomUUID(), unit));
    }

    @Test
    void identifiesOverloadsWithoutGuessingReferenceTypes() {
        var methods = extract("""
                class PedidoService {
                    void buscar(Long id) {}
                    void buscar(String nome) {}
                    void buscar(String nome, Boolean ativo) {}
                }
                """).methods();
        assertThat(methods).extracting(m -> m.symbol().declaredSignature())
                .containsExactly("buscar(Long)", "buscar(String)", "buscar(String,Boolean)");
        assertThat(methods).extracting(m -> m.symbol().id()).doesNotHaveDuplicates();
        assertThat(methods).allSatisfy(m -> assertThat(m.symbol().id().canonicalSignature()).isEmpty());
    }

    @Test
    void matchesFixtureByOwnerNameAndInclusiveLines() throws IOException {
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream(
                "/source-index/negocio/src/main/java/com/loja/PedidoService.java"))) {
            var result = extract(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            var owner = result.types().types().getFirst().symbol().id();
            for (int line : new int[]{18, 19, 20}) {
                assertThat(result.atLine(owner, "buscar", line)).extracting(m -> m.symbol().declaredSignature())
                        .containsExactly("buscar(Long)");
            }
            assertThat(result.atLine(owner, "buscar", 23).getFirst().symbol().declaredSignature()).isEqualTo("buscar(String)");
            assertThat(result.atLine(owner, "buscar", 21)).isEmpty();
            assertThat(result.atLine(owner, "buscar", null)).isEmpty();
            assertThat(result.atLine(owner, "finalizar", 19)).isEmpty();
            assertThat(result.atLine(new TypeId(owner.file(), "outro.Tipo"), "buscar", 19)).isEmpty();
        }
    }

    @Test
    void prefersSmallestSpanAndPreservesTiesOnSameLine() {
        var result = extract("""
                class A {
                    void f() {
                    } void f(int i) {} void f(long i) {}
                }
                """);
        var owner = result.methods().getFirst().symbol().owner();
        assertThat(result.atLine(owner, "f", 3)).extracting(m -> m.symbol().declaredSignature())
                .containsExactly("f(int)", "f(long)");
    }

    @Test
    void preservesGenericBoundsParameterMetadataAndSeparateBodyRange() {
        var method = extract("""
                class A {
                    protected static final <T extends Base & Comparable<T>> java.util.List<T> listar(
                            final T valor, String... nomes)
                    {
                        return null;
                    }
                }
                """).methods().getFirst();
        assertThat(method.visibility()).isEqualTo(PROTECTED);
        assertThat(method.modifiers()).containsExactly("protected", "static", "final");
        assertThat(method.returnType()).isEqualTo("java.util.List<T>");
        assertThat(method.typeParameters().getFirst().bounds()).containsExactly("Base", "Comparable<T>");
        assertThat(method.arguments().getFirst().isFinal()).isTrue();
        assertThat(method.arguments().getLast().name()).isEqualTo("nomes");
        assertThat(method.arguments().getLast().varargs()).isTrue();
        assertThat(method.symbol().declaredSignature()).isEqualTo("listar(T,String...)");
        assertThat(method.symbol().declaration().start().line()).isEqualTo(2);
        assertThat(method.symbol().body().start().line()).isEqualTo(4);
        assertThat(method.symbol().body().end().line()).isEqualTo(6);
    }

    @Test
    void recognizesConstructorsAndPrimitiveVarargs() {
        var result = extract("class A { A(int[]... valores) {} private A() {} } enum E { X; E() {} }");
        assertThat(result.methods()).extracting(Method::visibility).containsExactly(PACKAGE_PRIVATE, PRIVATE, PRIVATE);
        assertThat(result.methods()).allSatisfy(m -> {
            assertThat(m.returnType()).isNull();
            assertThat(m.symbol().name()).isEqualTo("<init>");
        });
        assertThat(result.methods().getFirst().symbol().id().canonicalSignature()).contains("A#<init>(int[][])");
    }

    @Test
    void derivesCompactConstructorParametersFromRecordHeader() {
        var method = extract("record Item(int id, String nome) { public Item { validar(id); } }").methods().getFirst();
        assertThat(method.symbol().declaredSignature()).isEqualTo("<init>(int,String)");
        assertThat(method.visibility()).isEqualTo(PUBLIC);
        assertThat(method.symbol().body()).isNotNull();
    }

    @Test
    void respectsInterfaceVisibilityAndAvoidsAnnotationValues() {
        var result = extract("""
                interface Api { void run(); private void helper() {} }
                @interface Tag { String value() default "confidential"; }
                abstract class Base { protected abstract void execute(); }
                """);
        assertThat(result.methods()).extracting(Method::visibility).containsExactly(PUBLIC, PRIVATE, PUBLIC, PROTECTED);
        assertThat(result.methods().getFirst().symbol().body()).isNull();
        assertThat(result.methods().getLast().symbol().body()).isNull();
        assertThat(result.toString()).doesNotContain("confidential");
    }

    @Test
    void neverBindsAnonymousOrLocalMembersToOuterClass() {
        var result = extract("""
                class A {
                    void run() { class Local { void hidden() {} } }
                    Object obj = new Object() { void hidden() {} };
                    class B { void run() {} }
                }
                """);
        assertThat(result.methods()).extracting(m -> m.symbol().owner().binaryName()).containsExactly("A", "A$B");
    }
}
