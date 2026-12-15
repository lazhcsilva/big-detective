package br.com.bugdetective.sourceindex.domain.model;

import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeId;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Metadados de declaração. Não guarda inicializadores nem argumentos das anotações. */
public record SourceAttributes(SourceMethods methods, List<Site> sites) {
    public enum Target { TYPE, FIELD, CONSTRUCTOR, METHOD, PARAMETER, RECORD_COMPONENT }
    public enum Evidence { QUALIFIED, IMPORTED, SIMPLE_NAME }

    public record AnnotationUse(String name, String qualifiedName, SourceRange range) {}

    /** method identifica a sobrecarga nos parâmetros. position é o índice do parâmetro a partir de zero. */
    public record Site(TypeId owner, Target target, String name, String declaredType, MethodId method,
                       Integer position, SourceRange range, List<String> modifiers, List<AnnotationUse> annotations) {
        public Site {
            modifiers = List.copyOf(modifiers);
            annotations = List.copyOf(annotations);
        }
    }

    public record Injection(Site site, AnnotationUse marker, Evidence evidence) {}

    public SourceAttributes {
        sites = List.copyOf(sites);
        for (var site : sites) {
            if (!site.owner().file().equals(methods.types().file())
                    || site.method() != null && !site.method().owner().equals(site.owner()))
                throw new IllegalArgumentException("Declaração fora do escopo");
        }
    }

    public List<Site> fields() {
        return sites.stream().filter(site -> site.target() == Target.FIELD).toList();
    }

    private static final Set<String> MARKERS = Set.of(
            "org.springframework.beans.factory.annotation.Autowired",
            "javax.inject.Inject", "jakarta.inject.Inject", "javax.ejb.EJB", "jakarta.ejb.EJB");

    /** Uma marca no método ou construtor identifica os parâmetros na ordem de declaração. */
    public List<Injection> injections() {
        var result = new ArrayList<Injection>();
        Site callable = null;
        for (var site : sites) {
            switch (site.target()) {
                case METHOD, CONSTRUCTOR -> callable = site;
                case FIELD -> collect(site, site.annotations(), result);
                case PARAMETER -> {
                    if (callable != null && callable.method().equals(site.method()))
                        collect(site, callable.annotations(), result);
                    collect(site, site.annotations(), result);
                }
                default -> callable = null;
            }
        }
        return List.copyOf(result);
    }

    private static void collect(Site site, List<AnnotationUse> annotations, List<Injection> result) {
        for (var marker : annotations) {
            if (marker.qualifiedName() == null) {
                if (Set.of("Autowired", "Inject", "EJB").contains(marker.name()))
                    result.add(new Injection(site, marker, Evidence.SIMPLE_NAME));
            } else if (MARKERS.contains(marker.qualifiedName())) {
                var evidence = marker.name().equals(marker.qualifiedName()) ? Evidence.QUALIFIED : Evidence.IMPORTED;
                result.add(new Injection(site, marker, evidence));
            }
        }
    }
}
