package br.com.bugdetective.investigation.infrastructure.web;

import br.com.bugdetective.investigation.application.InvestigationRepository;
import br.com.bugdetective.investigation.application.InvestigationService;
import br.com.bugdetective.investigation.domain.model.Investigation;
import br.com.bugdetective.investigation.domain.model.InvestigationStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/investigations")
public class InvestigationController {
    private final InvestigationService service;

    public InvestigationController(InvestigationService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<InvestigationResponse> create(@Valid @RequestBody CreateInvestigation input) {
        var item = service.create(input.projectVersionId(), input.title(), input.description(),
                input.expectedBehavior(), input.observedBehavior());
        return ResponseEntity.created(URI.create("/api/v1/investigations/" + item.id()))
                .body(InvestigationResponse.of(item));
    }

    @GetMapping("/{id}")
    public InvestigationResponse get(@PathVariable UUID id) {
        return InvestigationResponse.of(service.get(id));
    }

    @GetMapping("/{id}/context")
    public InvestigationRepository.Context context(@PathVariable UUID id) {
        return service.context(id);
    }

    @GetMapping
    public InvestigationPage list(@RequestParam(required = false) UUID projectId,
                                  @RequestParam(required = false) UUID projectVersionId,
                                  @RequestParam(required = false) InvestigationStatus status,
                                  @RequestParam(defaultValue = "") @Size(max = 240) String title,
                                  @RequestParam(defaultValue = "0") @Min(0) @Max(21474836) int page,
                                  @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var result = service.search(projectId, projectVersionId, status, title.strip(), page, size);
        return new InvestigationPage(result.items().stream().map(InvestigationResponse::of).toList(),
                result.total(), page, size);
    }

    @PutMapping("/{id}")
    public InvestigationResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateInvestigation input) {
        return InvestigationResponse.of(service.update(id, input.title(), input.description(),
                input.expectedBehavior(), input.observedBehavior()));
    }

    @PatchMapping("/{id}/status")
    public InvestigationResponse transition(@PathVariable UUID id, @Valid @RequestBody ChangeStatus input) {
        return InvestigationResponse.of(service.transition(id, input.status()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> archive(@PathVariable UUID id) {
        service.archive(id);
        return ResponseEntity.noContent().build();
    }

    public record CreateInvestigation(@NotNull UUID projectVersionId, @NotBlank @Size(max = 240) String title,
                                      @NotBlank String description, String expectedBehavior, String observedBehavior) {}
    public record UpdateInvestigation(@NotBlank @Size(max = 240) String title, @NotBlank String description,
                                      String expectedBehavior, String observedBehavior) {}
    public record ChangeStatus(@NotNull InvestigationStatus status) {}
    public record InvestigationPage(List<InvestigationResponse> items, long total, int page, int size) {}
    public record InvestigationResponse(UUID id, UUID projectVersionId, String title, String description,
                                        String expectedBehavior, String observedBehavior, InvestigationStatus status,
                                        Instant createdAt, Instant updatedAt) {
        static InvestigationResponse of(Investigation item) {
            return new InvestigationResponse(item.id(), item.projectVersionId(), item.title(), item.description(),
                    item.expectedBehavior(), item.observedBehavior(), item.status(), item.createdAt(), item.updatedAt());
        }
    }
}
