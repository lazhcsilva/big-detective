package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.application.RevisionSources.Encoding;
import br.com.bugdetective.sourceindex.application.RevisionSources.Unit;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Scope;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Source;
import br.com.bugdetective.sourceindex.domain.model.SourceCalls;
import br.com.bugdetective.sourceindex.domain.model.SourceCalls.*;
import br.com.bugdetective.sourceindex.domain.model.SourceFlow;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

import static br.com.bugdetective.sourceindex.domain.model.SourceCalls.Kind.*;
import static org.assertj.core.api.Assertions.assertThat;

class JavaCallExtractorTest {
    private final JavaCallExtractor extractor = new JavaCallExtractor(new JavaFlowExtractor(
            new JavaAttributeExtractor(new JavaMethodExtractor(new JavaTypeExtractor()))));

    private SourceCalls extract(String code) {
        String root = "negocio/src/main/java";
        var source = new Source(root + "/com/loja/PedidoService.java", "negocio", root, Scope.MAIN);
        var unit = new Unit(source, "a".repeat(64), Encoding.UTF8, code, 21);
        var parsed = new JavaSourceParser().parse(UUID.randomUUID(), unit);
        return extractor.extract((JavaSourceParser.Parsed) parsed);
    }

    @Test
    void distinguishesNestedCallsInFixtureAndPreservesFlow() throws IOException {
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream(
                "/source-index/negocio/src/main/java/com/loja/PedidoService.java"))) {
            var result = extract(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            var calls = result.sites().stream().filter(s -> s.id().range().start().line() == 15).toList();
            assertThat(calls).extracting(Site::name).containsExactly("processar", "buscar");
            assertThat(calls).extracting(s -> s.id().range().start().column()).containsExactly(16, 36);
            var outer = calls.getFirst();
            assertThat(outer.receiver().name()).isEqualTo("pagamento");
            assertThat(outer.arguments().getFirst().range()).isEqualTo(calls.getLast().id().range());
            assertThat(calls.getLast().enclosing()).isEqualTo(outer.id());
            assertThat(result.surrounding(outer.id()).getFirst().kind()).isEqualTo(SourceFlow.Kind.RETURN);
            var recursive = result.sites().stream().filter(s -> s.name().equals("repetir")).findFirst().orElseThrow();
            assertThat(result.surrounding(recursive.id()).getFirst().part()).isEqualTo(SourceFlow.Part.THEN);
        }
    }

    @Test
    void preservesRepeatedCallsAndChainedReceiverRanges() {
        var calls = extract("class A { void f() { source().next().save(); go(); go(); } }").sites();
        assertThat(calls).extracting(Site::name).containsExactly("save", "next", "source", "go", "go");
        assertThat(calls).extracting(Site::id).doesNotHaveDuplicates();
        assertThat(calls.get(1).enclosing()).isEqualTo(calls.getFirst().id());
        assertThat(calls.get(1).receiver().range()).isEqualTo(calls.get(2).id().range());
        assertThat(calls.get(2).enclosing()).isEqualTo(calls.get(1).id());
        assertThat(calls.getLast().enclosing()).isNull();
        assertThat(calls.getLast().arity()).isZero();
    }

    @Test
    void classifiesExplicitConstructorsAndIgnoresAnonymousMembers() {
        var calls = extract("""
                class A extends Base {
                    A() { this(1); }
                    A(int i) { super(i); new Task(build()) { void run() { hidden(); } }; }
                }
                """).sites();
        assertThat(calls).extracting(Site::kind).containsExactly(THIS_CONSTRUCTOR, SUPER_CONSTRUCTOR, NEW, METHOD);
        assertThat(calls.get(2).receiver().name()).isEqualTo("Task");
        assertThat(calls.getLast().enclosing()).isEqualTo(calls.get(2).id());
        assertThat(calls.getFirst().id().caller()).isNotEqualTo(calls.getLast().id().caller());
    }

    @Test
    void keepsReferencesDeferredWithoutDeferringTheirReceiver() {
        var result = extract("class A { void f() { submit(factory()::run, Task::new); } }");
        var calls = result.sites();
        assertThat(calls).extracting(Site::kind).containsExactly(METHOD, METHOD_REFERENCE, METHOD, CONSTRUCTOR_REFERENCE);
        assertThat(calls).extracting(Site::deferred).containsExactly(false, true, false, true);
        assertThat(calls.get(1).arity()).isNull();
        assertThat(calls.getLast().arity()).isNull();
        assertThat(calls.getFirst().arity()).isEqualTo(2);
        assertThat(result.surrounding(calls.get(2).id())).isEmpty();
    }

    @Test
    void nestedLambdasDoNotLeakIntoSiblingExpressions() {
        var calls = extract("""
                class A { void f() {
                    submit(() -> { later(() -> inner()); again(); }, now());
                }}
                """).sites();
        assertThat(calls).extracting(Site::name).containsExactly("submit", "later", "inner", "again", "now");
        assertThat(calls).extracting(Site::deferred).containsExactly(false, true, true, true, false);
        assertThat(calls.get(1).lambda()).isEqualTo(calls.get(3).lambda()).isNotEqualTo(calls.get(2).lambda());
    }

    @Test
    void preservesArgumentTypesAndOrderWithoutLiteralValues() {
        var result = extract("""
                class A { void f() {
                    send("confidential", 91, 2L, true, 1.0f, (Item) value, other);
                    "sensitive".trim();
                }}
                """);
        assertThat(result.sites().getFirst().arguments()).extracting(Argument::knownType)
                .containsExactly("java.lang.String", "int", "long", "boolean", "float", "Item", null);
        assertThat(result.toString()).doesNotContain("confidential", "sensitive");
    }

    @Test
    void retainsSyntaxForStaticAndInstanceResolution() {
        var result = extract("""
                import static java.lang.Math.max;
                class A extends B { void f() { max(1,2); Math.min(1,2); this.work(); super.work(); } }
                """);
        var sites = result.sites();
        assertThat(result.flow().attributes().methods().types().imports().getFirst().isStatic()).isTrue();
        assertThat(sites.getFirst().receiver()).isNull();
        assertThat(sites.get(1).receiver().name()).isEqualTo("Math");
        assertThat(sites.get(2).receiver().kind()).isEqualTo(ReceiverKind.THIS);
        assertThat(sites.getLast().receiver().kind()).isEqualTo(ReceiverKind.SUPER);
    }

    @Test
    void keepsQualifiedNamesWithoutRenderingComputedReceivers() {
        var result = extract("""
                class A { void f() {
                    java.util.Objects.requireNonNull(item);
                    this.repository.save(item);
                    factory("private-data").client.send();
                }}
                """);
        var sites = result.sites();
        assertThat(sites.getFirst().receiver().name()).isEqualTo("java.util.Objects");
        assertThat(sites.get(1).receiver().name()).isEqualTo("this.repository");
        assertThat(sites.get(2).receiver().kind()).isEqualTo(ReceiverKind.EXPRESSION);
        assertThat(result.toString()).doesNotContain("private-data");
    }
}
