package br.com.bugdetective.sourceindex.domain.model;

import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;

import java.util.List;
import java.util.Objects;

/** Pontos sintáticos por origem. A resolução de destinos ocorre em outra etapa. */
public record SourceCalls(SourceFlow flow, List<Site> sites) {
    public enum Kind { METHOD, NEW, THIS_CONSTRUCTOR, SUPER_CONSTRUCTOR, METHOD_REFERENCE, CONSTRUCTOR_REFERENCE }
    public enum ReceiverKind { THIS, SUPER, NAME, TYPE, EXPRESSION }

    public record Receiver(ReceiverKind kind, String name, SourceRange range) {}
    public record Argument(SourceRange range, String knownType) {}
    public record Id(MethodId caller, SourceRange range) {
        public Id {
            Objects.requireNonNull(caller);
            Objects.requireNonNull(range);
        }
    }

    public record Site(Id id, Kind kind, String name, Receiver receiver, List<Argument> arguments,
                       Id enclosing, SourceRange lambda) {
        public Site {
            arguments = List.copyOf(arguments);
            if (enclosing != null && (!id.caller().equals(enclosing.caller())
                    || !enclosing.range().contains(id.range()) || id.equals(enclosing)))
                throw new IllegalArgumentException("Chamada externa incompatível");
        }

        public boolean reference() {
            return kind == Kind.METHOD_REFERENCE || kind == Kind.CONSTRUCTOR_REFERENCE;
        }

        public boolean deferred() { return reference() || lambda != null; }

        /** Referências não informam a aridade da futura invocação. */
        public Integer arity() { return reference() ? null : arguments.size(); }
    }

    public SourceCalls {
        sites = List.copyOf(sites);
        var file = flow.attributes().methods().types().file();
        for (Site site : sites) {
            if (!site.id().caller().owner().file().equals(file))
                throw new IllegalArgumentException("Chamada de outro arquivo");
        }
    }

    public List<SourceFlow.Region> surrounding(Id id) {
        return flow.surrounding(id.caller(), id.range());
    }
}
