package br.com.bugdetective.stacktrace.infrastructure.web;

import br.com.bugdetective.stacktrace.application.StackTraceAnalysisService;
import br.com.bugdetective.stacktrace.domain.model.FrameCategory;
import br.com.bugdetective.stacktrace.domain.model.FrameRelevance;
import br.com.bugdetective.stacktrace.infrastructure.web.AnalysisViews.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/investigations/{investigationId}/stack-traces/{stackTraceId}/analyses")
@Tag(name = "Análises de stack traces")
@ApiResponse(responseCode = "400", description = "Identificador, filtro ou paginação inválidos")
@ApiResponse(responseCode = "404", description = "Recurso ausente ou fora do escopo")
public class StackTraceAnalysisController {
    private final StackTraceAnalysisService service;

    public StackTraceAnalysisController(StackTraceAnalysisService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Interpretar o anexo ou reprocessar com nova chave",
            description = "Sem chave, recupera ou cria a primeira solicitação. Reutilize o UUID nas tentativas da mesma operação.",
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "Valor de token retornado por GET /api/v1/csrf na mesma sessão"))
    @ApiResponse(responseCode = "201", description = "Análise criada", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "Solicitação já atendida", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "CSRF ausente ou inválido")
    @ApiResponse(responseCode = "422", description = "Investigação encerrada ou projeto arquivado")
    public ResponseEntity<StackTraceAnalysisService.Submission> analyze(
            @PathVariable UUID investigationId, @PathVariable UUID stackTraceId,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        var submission = key == null ? service.analyze(investigationId, stackTraceId)
                : service.analyze(investigationId, stackTraceId, key);
        var location = URI.create("/api/v1/investigations/" + investigationId + "/stack-traces/"
                + stackTraceId + "/analyses/" + submission.id());
        return ResponseEntity.status(submission.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .location(location).cacheControl(CacheControl.noStore()).body(submission);
    }

    @GetMapping
    @Operation(summary = "Listar o histórico do anexo, do mais recente ao mais antigo")
    @ApiResponse(responseCode = "200", description = "Histórico paginado", useReturnTypeSchema = true)
    public ResponseEntity<AnalysisPage> history(@PathVariable UUID investigationId, @PathVariable UUID stackTraceId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var history = service.list(investigationId, stackTraceId, page, size);
        return noStore(new AnalysisPage(history.items().stream().map(AnalysisSummary::from).toList(),
                history.total(), page, size));
    }

    @GetMapping("/{analysisId}")
    @Operation(summary = "Consultar resumo, cadeia de exceções, causa mais profunda e avisos")
    @ApiResponse(responseCode = "200", description = "Análise persistida", useReturnTypeSchema = true)
    public ResponseEntity<AnalysisDetail> detail(@PathVariable UUID investigationId, @PathVariable UUID stackTraceId,
            @PathVariable UUID analysisId) {
        return noStore(AnalysisDetail.from(service.get(investigationId, stackTraceId, analysisId)));
    }

    @GetMapping("/{analysisId}/frames")
    @Operation(summary = "Filtrar frames por categoria, prioridade e linha do cabeçalho da exceção")
    @ApiResponse(responseCode = "200", description = "Frames na ordem original", useReturnTypeSchema = true)
    public ResponseEntity<FramePage> frames(@PathVariable UUID investigationId, @PathVariable UUID stackTraceId,
            @PathVariable UUID analysisId, @RequestParam(required = false) FrameCategory category,
            @RequestParam(required = false) FrameRelevance relevance,
            @RequestParam(required = false) @Min(1) Integer headerLine,
            @Parameter(description = "Trecho da classe qualificada ou método")
            @RequestParam(defaultValue = "") @Size(max = 160) String q,
            @RequestParam(defaultValue = "false") boolean hideFrameworks,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return noStore(FramePage.from(service.get(investigationId, stackTraceId, analysisId),
                category, relevance, headerLine, q, hideFrameworks, page, size));
    }

    @GetMapping("/{analysisId}/frames/{frameId}/source")
    @Operation(summary = "Consultar código Java após revalidar a revisão e o diretório autorizado")
    @ApiResponse(responseCode = "200", description = "Arquivo e linha verificados", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "422", description = "Referência indisponível ou sem confirmação atual")
    public ResponseEntity<StackTraceAnalysisService.SourceView> source(
            @PathVariable UUID investigationId, @PathVariable UUID stackTraceId,
            @PathVariable UUID analysisId, @PathVariable @Min(1) int frameId) {
        return noStore(service.source(investigationId, stackTraceId, analysisId, frameId));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
