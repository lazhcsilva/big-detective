package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.application.RevisionSources.*;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.*;
import br.com.bugdetective.sourceindex.domain.model.*;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.ModuleId;
import br.com.bugdetective.sourceindex.infrastructure.JavaSourceParser.Parsed;
import br.com.bugdetective.sourceindex.infrastructure.JavaSymbolResolver.ScopeConfig;
import org.junit.jupiter.api.Test;

import java.util.*;

import static br.com.bugdetective.sourceindex.domain.model.MethodResolution.State.*;
import static org.assertj.core.api.Assertions.*;

class JavaSymbolResolverTest {
    private final UUID index = UUID.randomUUID();
    private final JavaSymbolResolver resolver = new JavaSymbolResolver(new JavaCallExtractor(new JavaFlowExtractor(
            new JavaAttributeExtractor(new JavaMethodExtractor(new JavaTypeExtractor())))));
    private final Set<String> platform = Set.of("java.lang.Object", "java.lang.String", "java.lang.Long",
            "java.lang.Number", "java.lang.Integer", "java.lang.Boolean", "java.util.List");

    private Parsed parse(String module, String name, String code) {
        String root = module + "/src";
        var source = new Source(root + "/" + name + ".java", module, root, Scope.MAIN);
        return (Parsed) new JavaSourceParser().parse(index, new Unit(source, "a".repeat(64), Encoding.UTF8, code, 21));
    }

    private SourceResolutions resolve(String code) {
        var input = parse("app", "A", code);
        return resolver.resolve(new ScopeConfig(input.file().module(), Set.of(), platform), input, List.of());
    }

    private static MethodResolution call(SourceResolutions result, int i) {
        return result.bindings().get(i).resolution();
    }

    private static void resolved(MethodResolution result, String signature) {
        assertThat(result.state()).as(result.toString()).isEqualTo(RESOLVED);
        assertThat(result.candidates().getFirst().canonicalSignature()).contains(signature);
    }

    @Test
    void resolvesTypedVariablesAcrossExplicitDependencyAndKeepsSessionsIsolated() {
        var origin = parse("web", "Web", """
                package loja;
                class Web { Service service; void f(Long id) { service.buscar(id); } }
                """);
        var service = parse("negocio", "Service", """
                package loja;
                public class Service {
                    public void buscar(Long id) {}
                    public void buscar(String codigo) {}
                    public void buscar(String codigo, Boolean ativo) {}
                }
                """);
        var allowed = new ScopeConfig(origin.file().module(), Set.of(service.file().module()), platform);
        var denied = new ScopeConfig(origin.file().module(), Set.of(), platform);
        var result = resolver.resolve(allowed, origin, List.of(service));
        resolved(call(result, 0), "loja.Service#buscar(java.lang.Long)");
        assertThat(call(result, 0).candidates().getFirst().owner().file()).isEqualTo(service.file());
        assertThat(call(resolver.resolve(denied, origin, List.of(service)), 0).state()).isEqualTo(UNRESOLVED);
    }

    @Test
    void unrelatedNullOverloadsStayAmbiguousAndPrimitivesAreExcluded() {
        var result = resolve("class A { void f(Long n){} void f(String s){} void f(int i){} void g(){f(null);} }");
        assertThat(call(result, 0).state()).isEqualTo(POSSIBLE);
        assertThat(call(result, 0).candidates()).hasSize(2);
    }

    @Test
    void selectsMostSpecificReferenceForNull() {
        resolved(call(resolve("class A { void f(Object o){} void f(String s){} void g(){f(null);} }"), 0),
                "A#f(java.lang.String)");
    }

    @Test
    void prefersWideningBeforeBoxingThenVarargs() {
        var result = resolve("""
                class A {
                    void f(long id){} void f(Integer id){} void f(int... ids){}
                    void g(){ f(1); f(1,2); }
                }
                """);
        resolved(call(result, 0), "A#f(long)");
        resolved(call(result, 1), "A#f(int[])");
    }

    @Test
    void supportsBoxingAndUnboxing() {
        var result = resolve("class A { void f(Long n){} void h(long n){} void g(Long v){f(1L);h(v);} }");
        resolved(call(result, 0), "A#f(java.lang.Long)");
        resolved(call(result, 1), "A#h(long)");
    }

    @Test
    void preservesDeclaredGenericWhileUsingErasedIdentity() {
        var result = resolve("""
                import java.util.List;
                class A { void f(List<String> names){} void g(List<String> names){ f(names); } }
                """);
        resolved(call(result, 0), "A#f(java.util.List)");
        var symbol = result.calls().flow().attributes().methods().methods().getFirst().symbol();
        assertThat(symbol.declaredSignature()).isEqualTo("f(List<String>)");
        assertThat(result.canonical().get(symbol.id())).isEqualTo(call(result, 0).candidates().getFirst());
    }

    @Test
    void handlesConstructorAndChainedCalls() {
        var result = resolve("class A { A(int n){} void save(){} void g(){new A(1).save();} }");
        resolved(call(result, 0), "A#save()");
        resolved(call(result, 1), "A#<init>(int)");
    }

    @Test
    void missingDependencyDoesNotBreakLaterCallsOrUseBackendClasspath() {
        var result = resolve("""
                class A {
                    org.springframework.context.ApplicationContext context;
                    void ok() {}
                    void f(){ context.getId(); ok(); }
                }
                """);
        assertThat(call(result, 0).state()).isEqualTo(UNRESOLVED);
        assertThat(call(result, 0).reasonCode()).isEqualTo("MISSING_DEPENDENCY");
        resolved(call(result, 1), "A#ok()");
    }

    @Test
    void missingArgumentTypeDoesNotProveUniqueOverload() {
        var result = resolve("class A { void save(Missing value){} void run(Missing value){ save(value); } }");
        assertThat(call(result, 0).state()).isEqualTo(POSSIBLE);
        assertThat(call(result, 0).candidates().getFirst().canonicalSignature()).isEmpty();
    }

    @Test
    void rejectsCrossIndexDependencies() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ScopeConfig(new ModuleId(index, "web"),
                Set.of(new ModuleId(UUID.randomUUID(), "core")), platform));
    }

    @Test
    void ambiguousModuleOwnersNeverDependOnInputOrder() {
        var web = parse("web", "Web", "package loja; class Web { Service service; void g() { service.save(); } }");
        var one = parse("negocio", "Service", "package loja; public class Service { public void save(){} }");
        var two = parse("legado", "Service", "package loja; public class Service { public void save(){} }");
        var scope = new ScopeConfig(web.file().module(), Set.of(one.file().module(), two.file().module()), platform);
        var first = call(resolver.resolve(scope, web, List.of(one, two)), 0);
        assertThat(first).isEqualTo(call(resolver.resolve(scope, web, List.of(two, one)), 0));
        assertThat(first.state()).isEqualTo(POSSIBLE);
        assertThat(first.candidates()).hasSize(2);
        assertThat(first.reasonCode()).isEqualTo("AMBIGUOUS_TYPE");
    }

    @Test
    void excludesUnapprovedJavaClasses() {
        var unit = parse("app", "A", "class A { void f(Long value){} void run(){ f(1L); } }");
        var result = resolver.resolve(new ScopeConfig(unit.file().module(), Set.of(), Set.of()), unit, List.of());
        assertThat(call(result, 0).state()).isNotEqualTo(RESOLVED);
    }

    @Test
    void distinguishesBoundedTypeVariables() {
        var result = resolve("""
                class A { <T extends Number> void f(T value){} void run(Long n, String s){ f(n); f(s); } }
                """);
        resolved(call(result, 0), "A#f(java.lang.Number)");
        assertThat(call(result, 1).state()).isNotEqualTo(RESOLVED);
    }

    @Test
    void rejectsIncompatibleParameterizedArguments() {
        var result = resolve("""
                import java.util.List;
                class A { void f(List<String> values){} void run(List<Long> values){ f(values); } }
                """);
        assertThat(call(result, 0).state()).isNotEqualTo(RESOLVED);
    }

    @Test
    void resolvesStaticCallWithoutUsingInstanceOverload() {
        var result = resolve("""
                class A { static void f(long v){} void f(String v){} void run(){ A.f(1L); } }
                """);
        resolved(call(result, 0), "A#f(long)");
    }

    @Test
    void resolvesNestedCallAsArgument() {
        var result = resolve("""
                class A { Long id(){return null;} void f(Long v){} void f(String v){} void run(){f(id());} }
                """);
        resolved(call(result, 0), "A#f(java.lang.Long)");
        resolved(call(result, 1), "A#id()");
    }

    @Test
    void neverImportsTestSourcesIntoProduction() {
        var source = parse("app", "A", "class A { Helper helper; void f(){ helper.test(); } }");
        var test = parse("app", "Helper", "class Helper { void test() {} }");
        var file = new SourceSymbols.FileId(test.file().module(), Scope.TEST, "app/test/Helper.java");
        var scope = new ScopeConfig(source.file().module(), Set.of(), platform);
        var result = resolver.resolve(scope, source, List.of(new Parsed(file, 21, test.sha256(), test.ast())));
        assertThat(call(result, 0).state()).isEqualTo(UNRESOLVED);
    }

    @Test
    void handlesUnboxingFollowedByWidening() {
        var result = resolve("class A { void f(long n){} void run(Integer value){ f(value); } }");
        resolved(call(result, 0), "A#f(long)");
    }

    @Test
    void keepsStaticAndPrivateMethodsInTheirScope() {
        var result = resolve("""
                class A { void g(){ B.f(1); B.hidden(); } }
                class B { void f(int n){} private static void hidden(){} }
                """);
        assertThat(call(result, 0).state()).isNotEqualTo(RESOLVED);
        assertThat(call(result, 1).state()).isNotEqualTo(RESOLVED);
    }

    @Test
    void declarationWithUnknownTypeCannotOverrideKnownAlternative() {
        var result = resolve("class A { void f(Missing x){} void f(Long n){} void run(Long n){ f(n); } }");
        assertThat(call(result, 0).state()).isEqualTo(POSSIBLE);
        assertThat(call(result, 0).candidates()).hasSize(2);
    }

    @Test
    void keepsTheStaticTargetOfAParameterizedReceiverConservative() {
        var result = resolve("""
                class Box<T> { void set(T value){} }
                class A { void g(Box<String> box){ box.set(1); box.set("ok"); } }
                """);
        assertThat(call(result, 0).state()).isNotEqualTo(RESOLVED);
        resolved(call(result, 1), "Box#set(java.lang.Object)");
    }
}
