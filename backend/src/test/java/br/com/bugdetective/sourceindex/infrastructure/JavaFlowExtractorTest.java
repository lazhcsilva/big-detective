package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.application.RevisionSources.Encoding;
import br.com.bugdetective.sourceindex.application.RevisionSources.Unit;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Scope;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Source;
import br.com.bugdetective.sourceindex.domain.model.SourceFlow;
import br.com.bugdetective.sourceindex.domain.model.SourceFlow.*;
import br.com.bugdetective.sourceindex.domain.model.SourceRange;
import com.github.javaparser.ast.expr.MethodCallExpr;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static br.com.bugdetective.sourceindex.domain.model.SourceFlow.Kind.*;
import static br.com.bugdetective.sourceindex.infrastructure.JavaTypeExtractor.range;
import static org.assertj.core.api.Assertions.assertThat;

class JavaFlowExtractorTest {
    private final JavaFlowExtractor extractor = new JavaFlowExtractor(new JavaAttributeExtractor(
            new JavaMethodExtractor(new JavaTypeExtractor())));
    private JavaSourceParser.Parsed parsed;
    private SourceFlow flow;

    private void extract(String code) {
        var source = new Source("app/src/A.java", "app", "app/src", Scope.MAIN);
        var unit = new Unit(source, "a".repeat(64), Encoding.UTF8, code, 21);
        parsed = (JavaSourceParser.Parsed) new JavaSourceParser().parse(UUID.randomUUID(), unit);
        flow = extractor.extract(parsed);
    }

    private SourceRange call(String name) {
        return range(parsed.ast().findFirst(MethodCallExpr.class, e -> e.getNameAsString().equals(name)).orElseThrow());
    }

    private List<Region> around(String name) {
        return flow.surrounding(flow.bodies().getFirst().method(), call(name));
    }

    @Test
    void distinguishesMultipleCallsInsideConditionAndBranchesOnSameLine() {
        extract("class A { void f() { if (a() && (b() || c())) yes(); else no(); } }");
        assertThat(around("a")).extracting(Region::part).containsExactly(Part.CONDITION);
        assertThat(around("c")).extracting(Region::kind).containsExactly(IF, AND, OR);
        assertThat(around("yes")).extracting(Region::part).containsExactly(Part.THEN);
        assertThat(around("no")).extracting(Region::part).containsExactly(Part.ELSE);
        assertThat(around("yes").getFirst().guard()).isEqualTo(around("a").getFirst().range());
        assertThat(around("yes").getFirst().guard().contains(call("c"))).isTrue();
    }

    @Test
    void associatesThrowWithGuardButDoesNotPropagateItToLaterReturn() throws IOException {
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream(
                "/source-index/negocio/src/main/java/com/loja/PedidoService.java"))) {
            extract(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        var first = flow.bodies().getFirst();
        var thrown = first.regions().stream().filter(r -> r.kind() == THROW).findFirst().orElseThrow();
        assertThat(thrown.range().start().line()).isEqualTo(13);
        assertThat(first.surrounding(thrown.range())).extracting(Region::kind).containsExactly(IF, THROW);
        assertThat(around("processar")).extracting(Region::kind).containsExactly(RETURN);
        assertThat(around("buscar")).extracting(Region::kind).containsExactly(RETURN);
        assertThat(around("repetir")).isEmpty();
        var recursive = flow.bodies().stream().filter(b -> b.range().contains(call("repetir"))).findFirst().orElseThrow();
        assertThat(recursive.surrounding(call("repetir")).getFirst().guard().start().line()).isEqualTo(31);
    }

    @Test
    void separatesResourcesHandlersAndFinally() {
        extract("""
                class A { A() {
                    try (var r = open()) { work(); }
                    catch (IOException | Error e) { handle(e); }
                    finally { clean(); }
                }}
                """);
        assertThat(around("open").getFirst().part()).isEqualTo(Part.RESOURCE);
        assertThat(around("work")).extracting(Region::kind).containsExactly(TRY);
        assertThat(around("handle")).extracting(Region::kind).containsExactly(CATCH);
        assertThat(around("handle").getFirst().guard().start().line()).isEqualTo(3);
        assertThat(around("clean")).extracting(Region::kind).containsExactly(FINALLY);
    }

    @Test
    void retainsLoopSectionsAndNesting() {
        extract("""
                class A { void f() {
                    for (init(); test(); update()) while (ready()) act();
                    for (var v : items()) do save(v); while (again());
                    for (;;) { stop(); break; }
                }}
                """);
        assertThat(around("init").getFirst().part()).isEqualTo(Part.INIT);
        assertThat(around("test").getFirst().part()).isEqualTo(Part.CONDITION);
        assertThat(around("update").getFirst().part()).isEqualTo(Part.UPDATE);
        assertThat(around("act")).extracting(Region::kind).containsExactly(FOR, WHILE);
        assertThat(around("items").getFirst().part()).isEqualTo(Part.ITERABLE);
        assertThat(around("save")).extracting(Region::kind).containsExactly(FOR_EACH, DO_WHILE);
        assertThat(around("save").getLast().guard()).isNull();
        assertThat(around("stop").getFirst().guard()).isNull();
    }

    @Test
    void distinguishesSwitchExpressionsStatementsAndNestedTernaries() {
        extract("""
                class A { int f() {
                    switch (mode()) { case 1: check(); break; default: skip(); }
                    return switch (key()) {
                        case 2 -> ok() ? first() : second();
                        default -> { yield fallback(); }
                    };
                }}
                """);
        assertThat(around("mode").getFirst().part()).isEqualTo(Part.SELECTOR);
        assertThat(around("check").getFirst().kind()).isEqualTo(CASE);
        assertThat(around("skip").getFirst().kind()).isEqualTo(DEFAULT);
        assertThat(around("first")).extracting(Region::kind).containsExactly(RETURN, CASE, TERNARY);
        assertThat(around("second").getLast().part()).isEqualTo(Part.ELSE);
        assertThat(around("fallback")).extracting(Region::kind).containsExactly(RETURN, DEFAULT, YIELD);
    }

    @Test
    void marksNestedLambdasWithoutDeferringReferenceReceiver() {
        extract("""
                class A { void f() {
                    if (ok()) submit(() -> { if (check()) return action(); return null; });
                    submit(factory()::run);
                    submit(() -> later());
                }}
                """);
        assertThat(around("action")).extracting(Region::kind).containsExactly(IF, LAMBDA, IF, RETURN);
        assertThat(around("later").getFirst().deferred()).isTrue();
        assertThat(around("factory")).isEmpty();
        var ref = flow.bodies().getFirst().regions().stream()
                .filter(r -> r.kind() == METHOD_REFERENCE).findFirst().orElseThrow();
        assertThat(ref.deferred()).isTrue();
    }

    @Test
    void excludesNestedMembersAndDoesNotCopyExceptionDetails() {
        extract("""
                abstract class A { abstract void run(); void f() {
                    if (ok()) {
                        class Local { void g() { throw hidden(); } }
                        Object obj = new Object() { void h() { return; } };
                        throw new RuntimeException("confidential");
                    }
                }}
                """);
        assertThat(flow.bodies()).hasSize(1);
        assertThat(around("hidden")).isEmpty();
        assertThat(flow.bodies().getFirst().regions()).extracting(Region::kind).containsExactly(IF, IF, THROW);
        assertThat(flow.toString()).doesNotContain("confidential");
    }

    @Test
    void distinguishesJava21CaseGuardFromSelector() {
        extract("""
                class A { void f(Object item) {
                    switch (item) {
                        case String s when valid(s) -> use(s);
                        default -> reject();
                    }
                }}
                """);
        assertThat(around("valid").getLast().part()).isEqualTo(Part.CONDITION);
        assertThat(around("use").getLast().guard()).isEqualTo(call("valid"));
        assertThat(around("reject")).extracting(Region::kind).containsExactly(DEFAULT);
    }
}
