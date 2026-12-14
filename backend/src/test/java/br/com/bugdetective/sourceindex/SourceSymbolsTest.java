package br.com.bugdetective.sourceindex;

import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery;
import br.com.bugdetective.sourceindex.domain.model.MethodResolution;
import br.com.bugdetective.sourceindex.domain.model.SourceRange;
import br.com.bugdetective.sourceindex.domain.model.SourceRange.Position;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Scope.*;
import static br.com.bugdetective.sourceindex.domain.model.MethodResolution.State.*;
import static br.com.bugdetective.sourceindex.domain.model.SourceSymbols.*;
import static org.assertj.core.api.Assertions.*;

class SourceSymbolsTest {
    private final UUID index = UUID.randomUUID();
    private final TypeId service = service("negocio");
    private final Parameter number = new Parameter("Long", "java.lang.Long");
    private final Parameter text = new Parameter("String", "java.lang.String");

    private TypeId service(String module) {
        String root = module + "/src";
        var source = new ProjectDiscovery.Source(root + "/com/loja/PedidoService.java", module, root, MAIN);
        return new TypeId(FileId.from(index, source), "com.loja.PedidoService");
    }

    private MethodDeclaration method(int line, Parameter... parameters) {
        return new MethodDeclaration(service, "buscar", List.of(parameters),
                new SourceRange(new Position(line, 5), new Position(line + 2, 5)), null);
    }

    @Test
    void separatesModulesScopesAndIndexes() {
        assertThat(service).isNotEqualTo(service("legado"));
        var file = service.file();
        assertThat(file).isNotEqualTo(new FileId(file.module(), TEST, file.path()))
                .isNotEqualTo(new FileId(new ModuleId(UUID.randomUUID(), "negocio"), MAIN, file.path()));
        assertThatIllegalArgumentException().isThrownBy(() -> new FileId(file.module(), MAIN, "negocio2/A.java"));
        assertThatIllegalArgumentException().isThrownBy(() -> new FileId(file.module(), MAIN, "negocio/../A.java"));
    }

    @Test
    void distinguishesOverloadsAndParameterOrderButNotLineChanges() {
        var id = method(18, number).id();
        assertThat(id).isNotEqualTo(method(22, text).id()).isEqualTo(method(42, number).id());
        assertThat(id.canonicalSignature()).contains("com.loja.PedidoService#buscar(java.lang.Long)");
        assertThat(method(1, text, number).id()).isNotEqualTo(method(1, number, text).id());
    }

    @Test
    void unresolvedParametersUseExactDeclarationStart() {
        var unknown = new Parameter("Pedido", null);
        var first = method(2, unknown);
        var second = new MethodDeclaration(service, "buscar", List.of(unknown),
                new SourceRange(new Position(2, 30), new Position(2, 49)), null);
        assertThat(first.id()).isNotEqualTo(second.id());
        assertThat(first.id().canonicalSignature()).isEmpty();
        assertThat(first.declaredSignature()).isEqualTo("buscar(Pedido)");
    }

    @Test
    void preservesDeclaredGenericTypesAndNormalizesVarargs() {
        var first = method(1, new Parameter("List<Long>", "java.util.List"), new Parameter("String...", "java.lang.String..."));
        var second = method(5, new Parameter("List<String>", "java.util.List"), new Parameter("String[]", "java.lang.String[]"));
        assertThat(first.id()).isEqualTo(second.id());
        assertThat(first.declaredSignature()).isEqualTo("buscar(List<Long>,String...)");
        assertThat(first.id().canonicalSignature()).contains("com.loja.PedidoService#buscar(java.util.List,java.lang.String[])");
        assertThatIllegalArgumentException().isThrownBy(() -> new Parameter("List<T>", "java.util.List<T>"));
    }

    @Test
    void keepsNestedBinaryNamesAndConstructors() {
        var range = method(1).declaration();
        var nested = new TypeDeclaration(new TypeId(service.file(), "com.loja.PedidoService$Item"),
                TypeKind.RECORD, "com.loja.PedidoService.Item", range);
        var constructor = new MethodDeclaration(nested.id(), "<init>", List.of(), range, range);
        assertThat(constructor.id().canonicalSignature()).contains("com.loja.PedidoService$Item#<init>()");
    }

    @Test
    void validatesInclusivePositionsAndBodyBounds() {
        var range = method(4).declaration();
        assertThat(range.contains(new SourceRange(range.end(), range.end()))).isTrue();
        assertThatIllegalArgumentException().isThrownBy(() -> new Position(1, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> new SourceRange(range.end(), range.start()));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new MethodDeclaration(service, "m", List.of(), range, method(5).declaration()));
    }

    @Test
    void keepsCandidatesImmutableAndWithinIndex() {
        var candidates = new ArrayList<>(List.of(method(1, text).id(), method(4, number).id()));
        var possible = new MethodResolution(index, POSSIBLE, candidates, "OVERLOAD");
        candidates.clear();
        assertThat(possible.candidates()).hasSize(2);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new MethodResolution(UUID.randomUUID(), POSSIBLE, possible.candidates(), "OVERLOAD"));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new MethodResolution(index, RESOLVED, possible.candidates(), "OVERLOAD"));
    }

    @Test
    void requiresUniqueCanonicalTargetForResolvedAndNoneForUnresolved() {
        var target = List.of(method(1, text).id());
        assertThat(new MethodResolution(index, RESOLVED, target, "EXACT_SIGNATURE").candidates()).isEqualTo(target);
        assertThat(new MethodResolution(index, UNRESOLVED, List.of(), "MISSING_TYPE").candidates()).isEmpty();
        assertThatIllegalArgumentException().isThrownBy(() -> new MethodResolution(index, UNRESOLVED, target, "MISSING_TYPE"));
        assertThatIllegalArgumentException().isThrownBy(() -> new MethodResolution(index, RESOLVED,
                List.of(method(1, new Parameter("T", null)).id()), "UNKNOWN_TYPE"));
    }
}
