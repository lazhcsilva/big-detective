package br.com.bugdetective.sourceindex.domain.model;

import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;

import java.util.List;
import java.util.Map;

/** As chaves originais continuam disponíveis para consultar o catálogo sintático. */
public record SourceResolutions(SourceCalls calls, Map<MethodId, MethodId> canonical,
                                List<Binding> bindings) {
    public record Binding(SourceCalls.Id site, MethodResolution resolution) {}

    public SourceResolutions {
        canonical = Map.copyOf(canonical);
        bindings = List.copyOf(bindings);
    }
}
