package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.domain.model.MethodResolution;
import br.com.bugdetective.sourceindex.domain.model.SourceMethods;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.Signature;
import com.github.javaparser.resolution.types.ResolvedType;

import java.util.*;

import static br.com.bugdetective.sourceindex.domain.model.MethodResolution.State.*;

final class OverloadMatcher {
    private OverloadMatcher() {}

    private enum Phase { STRICT, BOXING, VARARGS, UNKNOWN }

    record Match(MethodId id, Phase phase, List<ResolvedType> types) {
        static Match unknown(MethodId id) { return new Match(id, Phase.UNKNOWN, List.of()); }
    }

    static Optional<Match> match(MethodId id, List<ResolvedType> formal, SourceMethods.Method method,
                                 List<ResolvedType> actual) {
        var params = method.arguments();
        boolean variable = !params.isEmpty() && params.getLast().varargs();
        if (variable ? actual.size() < params.size() - 1 : actual.size() != params.size()) return Optional.empty();
        if (formal == null) return Optional.of(Match.unknown(id));
        try {
            if (actual.size() == formal.size()) {
                Match fixed = evaluate(id, formal, actual, Phase.STRICT);
                if (fixed != null) return Optional.of(fixed);
            }
            if (!variable) return Optional.empty();
            var expanded = new ArrayList<>(formal.subList(0, formal.size() - 1));
            var component = formal.getLast().asArrayType().getComponentType();
            while (expanded.size() < actual.size()) expanded.add(component);
            return Optional.ofNullable(evaluate(id, expanded, actual, Phase.VARARGS));
        } catch (RuntimeException incomplete) {
            return Optional.of(Match.unknown(id));
        }
    }

    private static Match evaluate(MethodId id, List<ResolvedType> formal, List<ResolvedType> actual, Phase phase) {
        boolean unknown = false;
        for (int i = 0; i < actual.size(); i++) {
            var from = actual.get(i);
            var to = formal.get(i);
            if (from == null) {
                unknown = true;
                continue;
            }
            if (from.isNull()) {
                if (to.isPrimitive()) return null;
                continue;
            }
            if (to.isTypeVariable()) to = to.erasure();
            if (!to.isAssignableBy(from)) return null;
            if (phase == Phase.STRICT && to.isPrimitive() != from.isPrimitive()) phase = Phase.BOXING;
        }
        return unknown ? Match.unknown(id) : new Match(id, phase, formal);
    }

    private static boolean moreSpecific(Match a, Match b) {
        boolean strict = false;
        for (int i = 0; i < a.types().size(); i++) {
            var x = a.types().get(i).erasure();
            var y = b.types().get(i).erasure();
            if (x.describe().equals(y.describe())) continue;
            if (x.isPrimitive() != y.isPrimitive() || !y.isAssignableBy(x)) return false;
            strict = true;
        }
        return strict;
    }

    static MethodResolution choose(UUID index, List<Match> matches, boolean duplicateType) {
        if (matches.isEmpty()) return new MethodResolution(index, UNRESOLVED, List.of(), "UNRESOLVED_SYMBOL");
        boolean incomplete = matches.stream().anyMatch(m -> m.phase() == Phase.UNKNOWN);
        if (!incomplete && !duplicateType) {
            var phase = matches.stream().map(Match::phase).min(Comparator.naturalOrder()).orElseThrow();
            var applicable = matches.stream().filter(m -> m.phase() == phase).toList();
            var best = applicable.stream().filter(m -> applicable.stream().noneMatch(n -> moreSpecific(n, m))).toList();
            matches = best.isEmpty() ? applicable : best;
        }
        var ids = matches.stream().map(Match::id).distinct().sorted(Comparator
                .comparing((MethodId id) -> id.owner().file().module().key())
                .thenComparing(id -> id.owner().file().path())
                .thenComparing(id -> id.key().toString())).toList();
        if (matches.size() == 1 && !duplicateType && !incomplete && ids.getFirst().key() instanceof Signature)
            return new MethodResolution(index, RESOLVED, ids, matches.getFirst().phase().name());
        return new MethodResolution(index, POSSIBLE, ids, duplicateType ? "AMBIGUOUS_TYPE"
                : incomplete ? "INCOMPLETE_TYPES" : "AMBIGUOUS_OVERLOAD");
    }
}
