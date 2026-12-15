package br.com.bugdetective.sourceindex.domain.model;

import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;

import java.util.List;
import java.util.Objects;

/** Contexto léxico de uma unidade. Não expressa caminhos de execução comprovados. */
public record SourceFlow(SourceAttributes attributes, List<Body> bodies) {
    public enum Kind {
        IF, TERNARY, AND, OR, SWITCH, CASE, DEFAULT, FOR, FOR_EACH, WHILE, DO_WHILE,
        TRY, CATCH, FINALLY, THROW, RETURN, YIELD, LAMBDA, METHOD_REFERENCE
    }

    public enum Part { CONDITION, ITERABLE, THEN, ELSE, RIGHT, SELECTOR, BRANCH, INIT, UPDATE, BODY, RESOURCE, STATEMENT, EXPRESSION }

    /** construct identifica a estrutura inteira, range delimita a parte e guard aponta para a condição associada. */
    public record Region(Kind kind, Part part, SourceRange construct, SourceRange range, SourceRange guard) {
        public Region {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(part);
            if (!construct.contains(range)) throw new IllegalArgumentException("Região fora da estrutura");
        }

        public boolean deferred() {
            return kind == Kind.LAMBDA || kind == Kind.METHOD_REFERENCE;
        }
    }

    public record Body(MethodId method, SourceRange range, List<Region> regions, List<SourceRange> excluded) {
        public Body {
            regions = List.copyOf(regions);
            excluded = List.copyOf(excluded);
        }

        public List<Region> surrounding(SourceRange location) {
            if (!range.contains(location) || excluded.stream().anyMatch(r -> r.contains(location))) return List.of();
            return regions.stream().filter(r -> r.kind() == Kind.METHOD_REFERENCE ? r.range().equals(location) : r.range().contains(location)).toList();
        }
    }

    public SourceFlow {
        bodies = List.copyOf(bodies);
        for (var body : bodies) {
            if (!body.method().owner().file().equals(attributes.methods().types().file()))
                throw new IllegalArgumentException("Corpo de outro arquivo");
        }
    }

    public List<Region> surrounding(MethodId method, SourceRange location) {
        return bodies.stream().filter(b -> b.method().equals(method))
                .flatMap(b -> b.surrounding(location).stream()).toList();
    }
}
