package br.com.bugdetective.stacktrace.application;

import br.com.bugdetective.stacktrace.domain.model.StackTrace;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StackTraceRepository {
    void insert(StackTrace trace);
    Optional<StackTrace> find(UUID investigationId, UUID id);
    Result list(UUID investigationId, int page, int size);

    record Summary(UUID id, UUID investigationId, boolean redacted, Instant createdAt) {}
    record Result(List<Summary> items, long total, int page, int size) {}
}
