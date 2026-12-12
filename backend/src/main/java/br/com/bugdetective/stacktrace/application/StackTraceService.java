package br.com.bugdetective.stacktrace.application;

import br.com.bugdetective.investigation.application.InvestigationService;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import br.com.bugdetective.stacktrace.domain.model.StackTrace;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class StackTraceService {
    private final InvestigationService investigations;
    private final StackTraceRepository traces;

    public StackTraceService(InvestigationService investigations, StackTraceRepository traces) {
        this.investigations = investigations;
        this.traces = traces;
    }

    @Transactional
    public StackTraceRepository.Summary add(UUID investigationId, String content) {
        var trace = StackTrace.capture(investigationId, content);
        investigations.requireOpenForAttachment(investigationId);
        traces.insert(trace);
        return new StackTraceRepository.Summary(trace.id(), investigationId, trace.redacted(), trace.createdAt());
    }

    public StackTraceRepository.Result list(UUID investigationId, int page, int size) {
        investigations.get(investigationId);
        return traces.list(investigationId, page, size);
    }

    public StackTrace get(UUID investigationId, UUID id) {
        investigations.get(investigationId);
        return traces.find(investigationId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Stack trace não encontrado."));
    }
}
