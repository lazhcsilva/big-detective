package br.com.bugdetective.stacktrace.infrastructure.persistence;

import br.com.bugdetective.stacktrace.application.StackTraceRepository;
import br.com.bugdetective.stacktrace.domain.model.StackTrace;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import java.util.UUID;

@Repository
class StackTracePersistenceAdapter implements StackTraceRepository {
    private final StackTraceJpaRepository repository;
    private final StackTraceMapper mapper;

    StackTracePersistenceAdapter(StackTraceJpaRepository repository, StackTraceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    public void insert(StackTrace trace) {
        repository.save(mapper.toEntity(trace));
    }

    public Optional<StackTrace> find(UUID investigationId, UUID id) {
        return repository.findByInvestigationIdAndId(investigationId, id).map(mapper::toDomain);
    }

    public Result list(UUID investigationId, int page, int size) {
        var request = PageRequest.of(page, size, Sort.by("createdAt", "id").descending());
        var rows = repository.findByInvestigationId(investigationId, request);
        return new Result(rows.getContent(), rows.getTotalElements(), page, size);
    }
}
