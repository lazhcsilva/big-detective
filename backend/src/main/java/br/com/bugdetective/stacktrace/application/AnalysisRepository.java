package br.com.bugdetective.stacktrace.application;

import br.com.bugdetective.stacktrace.domain.model.SavedAnalysis;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AnalysisRepository {
    boolean belongsTo(UUID investigationId, UUID traceId);
    void insert(SavedAnalysis result);
    Optional<SavedAnalysis> find(UUID traceId, UUID id);
    Optional<UUID> findRequest(UUID traceId, UUID requestId);
    History list(UUID traceId, int page, int size);

    record History(List<SavedAnalysis.Summary> items, long total, int page, int size) {
        public History {
            items = List.copyOf(items);
        }
    }
}
