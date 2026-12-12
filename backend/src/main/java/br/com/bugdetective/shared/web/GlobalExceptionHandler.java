package br.com.bugdetective.shared.web;

import br.com.bugdetective.shared.exception.BusinessException;
import br.com.bugdetective.shared.exception.ConflictException;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ProblemDetail business(BusinessException ex) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, "Regra de negócio violada", ex.getMessage());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail notFound(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Recurso não encontrado", ex.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    public ProblemDetail conflict(ConflictException ex) {
        return problem(HttpStatus.CONFLICT, "Conflito de dados", ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail integrity() {
        return problem(HttpStatus.CONFLICT, "Conflito de dados",
                "A operação viola uma restrição de integridade dos dados.");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception ex) throws Exception {
        if (ex instanceof AccessDeniedException || ex instanceof AuthenticationException) {
            throw ex;
        }
        LOG.error("Falha inesperada na API ({})", ex.getClass().getName());
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno",
                "Não foi possível concluir a operação.");
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail response;
        if (ex instanceof MethodArgumentNotValidException validation) {
            response = problem(status, "Erro de validação", "Verifique os campos informados.");
            var errors = validation.getBindingResult().getFieldErrors().stream()
                    .map(error -> new FieldIssue(error.getField(), switch (String.valueOf(error.getCode())) {
                        case "NotNull", "NotEmpty", "NotBlank" -> "Campo obrigatório.";
                        case "Size" -> "Tamanho inválido.";
                        default -> "Valor inválido.";
                    })).toList();
            response.setProperty("errors", errors);
        } else if (ex instanceof HttpMessageNotReadableException) {
            response = problem(status, "Requisição inválida", "Corpo da requisição ausente ou inválido.");
        } else {
            String title = switch (status.value()) {
                case 400 -> "Requisição inválida";
                case 404 -> "Recurso não encontrado";
                case 405 -> "Método não permitido";
                case 406 -> "Formato de resposta não aceito";
                case 413 -> "Conteúdo muito grande";
                case 415 -> "Tipo de conteúdo não suportado";
                default -> status.is5xxServerError() ? "Erro interno" : "Erro na requisição";
            };
            response = problem(status, title, "Não foi possível processar a requisição.");
        }
        return super.handleExceptionInternal(ex, response, headers, status, request);
    }

    private static ProblemDetail problem(HttpStatusCode status, String title, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }

    private record FieldIssue(String field, String message) {}
}
