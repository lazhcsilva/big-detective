package br.com.bugdetective.project.infrastructure.web;

import br.com.bugdetective.project.application.ProjectVersionService;
import br.com.bugdetective.project.domain.model.ProjectVersion;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/versions")
public class ProjectVersionController {
    private final ProjectVersionService service;

    public ProjectVersionController(ProjectVersionService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<VersionResponse> register(@PathVariable UUID projectId,
                                                    @Valid @RequestBody VersionRequest request) {
        return created(service.register(projectId, request.revision(), request.branch()));
    }

    @PostMapping("/git")
    public ResponseEntity<VersionResponse> registerHead(@PathVariable UUID projectId) {
        return created(service.registerHead(projectId));
    }

    @GetMapping("/{id}")
    public VersionResponse get(@PathVariable UUID projectId, @PathVariable UUID id) {
        return VersionResponse.of(service.get(projectId, id));
    }

    @GetMapping
    public VersionPage list(@PathVariable UUID projectId,
                            @RequestParam(defaultValue = "0") @Min(0) @Max(21474836) int page,
                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var result = service.list(projectId, page, size);
        return new VersionPage(result.items().stream().map(VersionResponse::of).toList(), result.total(), page, size);
    }

    private ResponseEntity<VersionResponse> created(ProjectVersion version) {
        var location = URI.create("/api/v1/projects/" + version.projectId() + "/versions/" + version.id());
        return ResponseEntity.created(location).body(VersionResponse.of(version));
    }

    public record VersionRequest(@NotBlank @Size(max = 512) String revision, @Size(max = 4096) String branch) {}
    public record VersionPage(List<VersionResponse> items, long total, int page, int size) {}
    public record VersionResponse(UUID id, UUID projectId, String revision, String branch, Instant createdAt) {
        static VersionResponse of(ProjectVersion version) {
            return new VersionResponse(version.id(), version.projectId(), version.revision(), version.branch(),
                    version.createdAt());
        }
    }
}
