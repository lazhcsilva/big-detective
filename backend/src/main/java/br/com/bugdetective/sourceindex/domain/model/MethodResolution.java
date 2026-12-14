package br.com.bugdetective.sourceindex.domain.model;

import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Resolução estática. Observações de pilha pertencem à investigação. */
public record MethodResolution(UUID indexId, State state, List<MethodId> candidates, String reasonCode) {
    public enum State { RESOLVED, POSSIBLE, UNRESOLVED }

    public MethodResolution {
        Objects.requireNonNull(indexId);
        Objects.requireNonNull(state);
        candidates = List.copyOf(candidates);
        if (reasonCode.isBlank()) throw new IllegalArgumentException("Motivo obrigatório");
        if (candidates.stream().anyMatch(id -> !indexId.equals(id.owner().file().module().indexId())))
            throw new IllegalArgumentException("Candidato de outro índice");
        if (candidates.stream().distinct().count() != candidates.size())
            throw new IllegalArgumentException("Candidato repetido");
        boolean valid = switch (state) {
            case RESOLVED -> candidates.size() == 1 && candidates.getFirst().key() instanceof SourceSymbols.Signature;
            case POSSIBLE -> !candidates.isEmpty();
            case UNRESOLVED -> candidates.isEmpty();
        };
        if (!valid) throw new IllegalArgumentException("Candidatos incompatíveis com a resolução");
    }
}
