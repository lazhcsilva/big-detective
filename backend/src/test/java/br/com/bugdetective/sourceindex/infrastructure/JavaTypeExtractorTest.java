package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.application.RevisionSources.Encoding;
import br.com.bugdetective.sourceindex.application.RevisionSources.Unit;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Scope;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Source;
import br.com.bugdetective.sourceindex.domain.model.SourceTypes;
import br.com.bugdetective.sourceindex.domain.model.SourceTypes.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.UUID;

import static br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeKind.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JavaTypeExtractorTest {
    private final UUID index = UUID.randomUUID();
    private final JavaSourceParser parser = new JavaSourceParser();
    private final JavaTypeExtractor extractor = new JavaTypeExtractor();

    private Unit unit(String module, int level, String code) {
        String root = module + "/src";
        return new Unit(new Source(root + "/Pedido.java", module, root, Scope.MAIN),
                "a".repeat(64), Encoding.UTF8, code, level);
    }

    private SourceTypes extract(String code) {
        return extractor.extract((JavaSourceParser.Parsed) parser.parse(index, unit("app", 21, code)));
    }

    @Test
    void keepsImportsAndExplicitGenericRelationshipsWithoutClasspath() {
        var result = extract("""
                package com.loja;
                import externo.*;
                import static regras.Validar.pedido;
                interface Api extends Base, Outra {}
                class Pedido extends externo.Modelo<Long> implements Api, Comparable<Pedido> {}
                """);
        assertThat(result.packageName()).isEqualTo("com.loja");
        assertThat(result.imports()).extracting(Import::name).containsExactly("externo", "regras.Validar.pedido");
        assertThat(result.imports().getFirst().wildcard()).isTrue();
        assertThat(result.imports().getLast().isStatic()).isTrue();
        var api = result.types().getFirst();
        assertThat(api.symbol().kind()).isEqualTo(INTERFACE);
        assertThat(api.supertypes()).extracting(Supertype::declaredName).containsExactly("Base", "Outra");
        var order = result.types().getLast();
        assertThat(order.symbol().kind()).isEqualTo(CLASS);
        assertThat(order.supertypes()).extracting(Supertype::relation)
                .containsExactly(Relation.EXTENDS, Relation.IMPLEMENTS, Relation.IMPLEMENTS);
        assertThat(order.supertypes()).extracting(Supertype::declaredName)
                .containsExactly("externo.Modelo<Long>", "Api", "Comparable<Pedido>");
        assertThat(order.supertypes().getFirst().range().start().line()).isEqualTo(5);
    }

    @Test
    void distinguishesBinaryAndQualifiedNamesAtEachDepth() {
        var result = extract("package loja; class Pedido { interface Item { class Chave {} } }");
        var types = result.types();
        assertThat(types).extracting(t -> t.symbol().qualifiedName())
                .containsExactly("loja.Pedido", "loja.Pedido.Item", "loja.Pedido.Item.Chave");
        assertThat(types.getLast().symbol().id().binaryName()).isEqualTo("loja.Pedido$Item$Chave");
        assertThat(types.getLast().enclosing()).isEqualTo(types.get(1).symbol().id());
        assertThat(types.getFirst().enclosing()).isNull();
        assertThat(types.getFirst().symbol().declaration().contains(types.getLast().symbol().declaration())).isTrue();
    }

    @Test
    void handlesDefaultPackageAnnotationsEnumsAndRecords() {
        var result = extract("@interface Marca {} enum Cor implements Codigo { AZUL } record Item(int id) implements Codigo {}");
        assertThat(result.packageName()).isEmpty();
        assertThat(result.types()).extracting(t -> t.symbol().kind()).containsExactly(ANNOTATION, ENUM, RECORD);
        assertThat(result.types().getLast().symbol().id().binaryName()).isEqualTo("Item");
        assertThat(result.types().subList(1, 3)).allSatisfy(t ->
                assertThat(t.supertypes()).extracting(Supertype::declaredName).containsExactly("Codigo"));
    }

    @Test
    void keepsHomonymsInDifferentModulesWhenConsumingBatch() {
        String code = "package loja; class Pedido {}";
        var results = new ArrayList<SourceTypes>();
        parser.parseBatch(index, java.util.List.of(unit("legado", 8, code), unit("negocio", 17, code)),
                outcome -> results.add(extractor.extract((JavaSourceParser.Parsed) outcome)));
        var first = results.getFirst().types().getFirst().symbol().id();
        var second = results.getLast().types().getFirst().symbol().id();
        assertThat(first.binaryName()).isEqualTo(second.binaryName());
        assertThat(first).isNotEqualTo(second);
        assertThat(first.file().module().indexId()).isEqualTo(index);
        assertThat(first.file().module().key()).isEqualTo("legado");
        assertThat(second.file().path()).isEqualTo("negocio/src/Pedido.java");
    }

    @Test
    void preservesLocalOccurrencesWithoutFabricatingBinaryNames() {
        var result = extract("""
                class Pedido {
                    void a() { class Local {} }
                    void b() { class Local {} }
                    Object ref = new Object() { class Interna {} };
                }
                """);
        assertThat(result.types()).hasSize(1);
        assertThat(result.localTypes()).extracting(LocalType::name).containsExactly("Local", "Local", null, "Interna");
        assertThat(result.localTypes().getFirst().range()).isNotEqualTo(result.localTypes().get(1).range());
    }

    @Test
    void omitsCommentsAnnotationValuesAndBodiesFromMetadata() {
        var result = extract("""
                // confidential
                @Marca("confidential") class Pedido extends @Marca("confidential") Base {
                    String field = "confidential";
                }
                """);
        assertThat(result.toString()).doesNotContain("confidential");
        assertThat(result.types().getFirst().supertypes().getFirst().declaredName()).isEqualTo("Base");
        assertThatThrownBy(() -> result.types().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void acceptsPackageInfoWithoutInventingATopLevelType() {
        var result = extract("package loja;");
        assertThat(result.packageName()).isEqualTo("loja");
        assertThat(result.types()).isEmpty();
    }
}
