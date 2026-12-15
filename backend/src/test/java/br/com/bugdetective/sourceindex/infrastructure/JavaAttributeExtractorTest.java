package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.application.RevisionSources.Encoding;
import br.com.bugdetective.sourceindex.application.RevisionSources.Unit;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Scope;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Source;
import br.com.bugdetective.sourceindex.domain.model.SourceAttributes;
import br.com.bugdetective.sourceindex.domain.model.SourceAttributes.*;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JavaAttributeExtractorTest {
    private final JavaSourceParser parser = new JavaSourceParser();
    private final JavaAttributeExtractor extractor = new JavaAttributeExtractor(
            new JavaMethodExtractor(new JavaTypeExtractor()));

    private SourceAttributes extract(String code, int level) {
        var source = new Source("web/src/A.java", "web", "web/src", Scope.MAIN);
        var unit = new Unit(source, "a".repeat(64), Encoding.UTF8, code, level);
        return extractor.extract((JavaSourceParser.Parsed) parser.parse(UUID.randomUUID(), unit));
    }

    @Test
    void indexesLegacyEjbAndCdiWithoutClasspath() {
        var result = extract("""
                import javax.ejb.EJB;
                import javax.inject.Inject;
                @Stateless class A {
                    @EJB
                    private PagamentoService pagamento;
                    @Inject private Repositorio<Pedido> pedidos;
                }
                """, 8);
        assertThat(result.injections()).extracting(i -> i.site().declaredType())
                .containsExactly("PagamentoService", "Repositorio<Pedido>");
        var point = result.injections().getFirst();
        assertThat(point.site().range().start().line()).isEqualTo(5);
        assertThat(point.marker().range().start().line()).isEqualTo(4);
        assertThat(point.marker().qualifiedName()).isEqualTo("javax.ejb.EJB");
        assertThat(point.evidence()).isEqualTo(Evidence.IMPORTED);
        assertThat(point.site().owner().file().module().key()).isEqualTo("web");
    }

    @Test
    void distinguishesOverloadedSpringConstructorsAndMethodParameters() {
        var result = extract("""
                import org.springframework.beans.factory.annotation.Autowired;
                @Service class A {
                    @Autowired A(Repo repo, @Qualifier("x") Clock clock) {}
                    A(String other) {}
                    @Autowired void configurar(Servico... servicos) {}
                }
                """, 17);
        assertThat(result.injections()).extracting(i -> i.site().name()).containsExactly("repo", "clock", "servicos");
        assertThat(result.injections()).extracting(i -> i.site().position()).containsExactly(0, 1, 0);
        assertThat(result.injections().getFirst().site().method()).isEqualTo(result.methods().methods().getFirst().symbol().id());
        assertThat(result.injections().getLast().site().declaredType()).isEqualTo("Servico...");
    }

    @Test
    void preservesDeclarationAnnotationsButDiscardsValuesAndInitializers() {
        var result = extract("""
                @ManagedBean(name="secret") class A {
                    @EJB(lookup="secret") private Service service = create("secret");
                    @Transactional void run(@Tag("secret") String input) {}
                    @Entity class Nested {}
                }
                @Repository class Repo {}
                """, 8);
        assertThat(result.sites().stream().flatMap(s -> s.annotations().stream()).map(AnnotationUse::name))
                .containsExactly("ManagedBean", "EJB", "Transactional", "Tag", "Entity", "Repository");
        assertThat(result.toString()).doesNotContain("secret", "create(");
        assertThat(result.injections().getFirst().evidence()).isEqualTo(Evidence.SIMPLE_NAME);
    }

    @Test
    void rejectsKnownUnrelatedNamesAndRetainsQualifiedJakartaMarkers() {
        var result = extract("""
                import custom.Inject;
                class A {
                    @Inject A unrelated;
                    @jakarta.inject.Inject Repo repo;
                    @jakarta.ejb.EJB Payment pay;
                }
                """, 21);
        assertThat(result.fields()).hasSize(3);
        assertThat(result.injections()).extracting(i -> i.site().name()).containsExactly("repo", "pay");
        assertThat(result.injections()).extracting(Injection::evidence).containsOnly(Evidence.QUALIFIED);
    }

    @Test
    void separatesMultipleVariablesNestedOwnersAndLocalDeclarations() {
        var result = extract("""
                class A {
                    @Inject private Repo one, two[];
                    class B { @Inject Repo one; }
                    void run() { class Local { @Inject Repo hidden; } }
                }
                """, 8);
        assertThat(result.fields()).extracting(Site::declaredType).containsExactly("Repo", "Repo[]", "Repo");
        assertThat(result.fields()).extracting(f -> f.owner().binaryName()).containsExactly("A", "A", "A$B");
        assertThat(result.fields().getFirst().modifiers()).containsExactly("private");
        assertThat(result.fields().get(0).range()).isNotEqualTo(result.fields().get(1).range());
    }

    @Test
    void handlesRecordComponentsAndExplicitParameterAnnotations() {
        var result = extract("""
                record A(@Tag Repo repo) {
                    A {}
                    void configure(@Autowired Service service) {}
                }
                """, 21);
        assertThat(result.sites()).extracting(Site::target).contains(Target.RECORD_COMPONENT, Target.CONSTRUCTOR);
        assertThat(result.injections()).extracting(i -> i.site().name()).containsExactly("service");
        assertThat(result.fields()).isEmpty();
    }
}
