package br.com.bugdetective.stacktrace.application;

import br.com.bugdetective.investigation.application.InvestigationService;
import br.com.bugdetective.shared.exception.BusinessException;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import br.com.bugdetective.stacktrace.domain.model.SavedAnalysis;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

@Service
public class StackTraceAnalysisService {
    private static final String PARSER_VERSION = "1.4.0";
    private final InvestigationService investigations;
    private final FrameInspectionService inspections;
    private final AnalysisRepository repository;
    private final TransactionTemplate transactions;

    public StackTraceAnalysisService(InvestigationService investigations,
                                     FrameInspectionService inspections, AnalysisRepository repository,
                                     TransactionTemplate transactions) {
        this.investigations = investigations;
        this.inspections = inspections;
        this.repository = repository;
        this.transactions = transactions;
    }

    public record Submission(UUID id, boolean created) {}

    public Submission analyze(UUID investigationId, UUID traceId) {
        return analyze(investigationId, traceId, traceId);
    }

    public Submission analyze(UUID investigationId, UUID traceId, UUID requestId) {
        Objects.requireNonNull(requestId);
        var existing = transactions.execute(tx -> {
            investigations.requireOpenForAnalysis(investigationId);
            requireTrace(investigationId, traceId);
            return repository.findRequest(traceId, requestId);
        });
        if (existing.isPresent()) return new Submission(existing.get(), false);

        // A leitura do Git ocorre fora da transação de gravação e dos bloqueios do banco.
        var input = inspections.load(investigationId, traceId);
        var assessments = inspections.assess(input);
        return transactions.execute(tx -> {
            var investigation = investigations.requireOpenForAnalysis(investigationId);
            var duplicate = repository.findRequest(traceId, requestId);
            if (duplicate.isPresent()) return new Submission(duplicate.get(), false);
            if (!inspections.isCurrent(investigationId, input)) {
                throw new BusinessException("O projeto mudou durante a análise. Tente novamente.");
            }
            var analysis = input.analysis();
            var summary = new SavedAnalysis.Summary(UUID.randomUUID(), traceId, investigation.projectVersionId(),
                    requestId, input.revision(), PARSER_VERSION, input.packages(),
                    Instant.now().truncatedTo(ChronoUnit.MICROS), analysis.status(), analysis.exceptions().size(),
                    assessments.size(), analysis.warnings().size());
            repository.insert(new SavedAnalysis(summary, analysis, assessments));
            return new Submission(summary.id(), true);
        });
    }

    public record SourceView(int frameId, String revision, String relativePath, int lineNumber, String content) {
        @Override
        public String toString() {
            return "SourceView[frameId=" + frameId + "]";
        }
    }

    public SourceView source(UUID investigationId, UUID traceId, UUID analysisId, int frameId) {
        var saved = get(investigationId, traceId, analysisId);
        if (frameId < 1 || frameId > saved.assessments().size()) {
            throw new ResourceNotFoundException("Frame não encontrado.");
        }
        var assessment = saved.assessments().get(frameId - 1);
        String revision = saved.summary().revision();
        var file = inspections.readVerified(investigationId, traceId, revision, assessment)
                .orElseThrow(() -> new BusinessException("Código indisponível para esta referência e revisão."));
        return new SourceView(frameId, revision, file.relativePath(),
                assessment.classified().frame().source().lineNumber(), file.content());
    }

    private void requireTrace(UUID investigationId, UUID traceId) {
        if (!repository.belongsTo(investigationId, traceId)) {
            throw new ResourceNotFoundException("Stack trace não encontrado.");
        }
    }

    @Transactional(readOnly = true)
    public SavedAnalysis get(UUID investigationId, UUID traceId, UUID id) {
        investigations.get(investigationId);
        requireTrace(investigationId, traceId);
        return repository.find(traceId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Análise não encontrada."));
    }

    @Transactional(readOnly = true)
    public AnalysisRepository.History list(UUID investigationId, UUID traceId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("Paginação inválida.");
        investigations.get(investigationId);
        requireTrace(investigationId, traceId);
        return repository.list(traceId, page, size);
    }
}
