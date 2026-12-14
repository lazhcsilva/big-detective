package br.com.bugdetective.project.infrastructure.web;

import br.com.bugdetective.project.application.ProjectService;
import br.com.bugdetective.project.domain.model.Project;
import br.com.bugdetective.stacktrace.application.ProjectFrameClassifiers;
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
@RequestMapping("/api/v1/projects")
public class ProjectController {
    private final ProjectService projects;
    private final ProjectFrameClassifiers classifiers;

    public ProjectController(ProjectService projects, ProjectFrameClassifiers classifiers) {
        this.classifiers = classifiers;
        this.projects = projects;
    }

    @PostMapping
    public ResponseEntity<Response> create(@Valid @RequestBody Request input) {
        var project = projects.create(input.name(), input.description(), input.sourcePath(),
                input.inheritPackages() ? null : input.applicationPackages());
        return ResponseEntity.created(URI.create("/api/v1/projects/" + project.id())).body(response(project));
    }

    @GetMapping
    public Page list(@RequestParam(defaultValue = "") @Size(max = 160) String name,
                     @RequestParam(defaultValue = "0") @Min(0) @Max(21474836) int page,
                     @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var result = projects.search(name, page, size);
        return new Page(result.items().stream().map(this::response).toList(), result.total(), page, size);
    }

    @GetMapping("/{id}")
    public Response get(@PathVariable UUID id) {
        return response(projects.get(id));
    }

    @PutMapping("/{id}")
    public Response update(@PathVariable UUID id, @Valid @RequestBody Request input) {
        return response(projects.update(id, input.name(), input.description(), input.sourcePath(),
                input.applicationPackages(), input.inheritPackages()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> archive(@PathVariable UUID id) {
        projects.archive(id);
        return ResponseEntity.noContent().build();
    }

    public record Request(@NotBlank @Size(max = 160) String name, String description,
                          @NotBlank String sourcePath, @Size(max = 50) List<@NotBlank @Size(max = 255) String> applicationPackages,
                          boolean inheritPackages) {}

    public record Page(List<Response> items, long total, int page, int size) {}

    public record Response(UUID id, String name, String description, String sourcePath,
                           Instant createdAt, Instant updatedAt, List<String> applicationPackages,
                           boolean inheritPackages) {}

    private Response response(Project project) {
        return new Response(project.id(), project.name(), project.description(), project.sourcePath(),
                project.createdAt(), project.updatedAt(), classifiers.forProject(project).applicationPackages(),
                project.applicationPackages() == null);
    }
}
