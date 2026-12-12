package br.com.bugdetective.stacktrace.infrastructure.web;

import br.com.bugdetective.shared.exception.BusinessException;
import br.com.bugdetective.stacktrace.application.StackTraceRepository;
import br.com.bugdetective.stacktrace.application.StackTraceService;
import br.com.bugdetective.stacktrace.domain.model.StackTrace;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/investigations/{investigationId}/stack-traces")
public class StackTraceController {
    private final StackTraceService service;

    public StackTraceController(StackTraceService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.TEXT_PLAIN_VALUE)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "text/plain",
                    schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string")))
    public ResponseEntity<StackTraceRepository.Summary> add(@PathVariable UUID investigationId,
                                                            InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(StackTrace.MAX_BYTES + 1);
        if (bytes.length > StackTrace.MAX_BYTES) {
            throw new MaxUploadSizeExceededException(StackTrace.MAX_BYTES);
        }
        String content;
        try {
            content = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            throw new BusinessException("Envie texto UTF-8 válido.");
        }
        var result = service.add(investigationId, content);
        var location = URI.create("/api/v1/investigations/" + investigationId + "/stack-traces/" + result.id());
        return ResponseEntity.created(location).body(result);
    }

    @GetMapping
    public StackTraceRepository.Result list(@PathVariable UUID investigationId,
                                            @RequestParam(defaultValue = "0") @Min(0) @Max(21474836) int page,
                                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.list(investigationId, page, size);
    }

    @GetMapping("/{id}")
    public ResponseEntity<StackTrace> get(@PathVariable UUID investigationId, @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.get(investigationId, id));
    }
}
