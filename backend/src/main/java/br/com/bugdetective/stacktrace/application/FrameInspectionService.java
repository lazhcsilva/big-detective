package br.com.bugdetective.stacktrace.application;

import br.com.bugdetective.investigation.application.InvestigationService;
import br.com.bugdetective.project.application.ProjectService;
import br.com.bugdetective.sourcecode.application.SourceLookup;
import br.com.bugdetective.sourcecode.domain.SourceFile;
import br.com.bugdetective.sourcecode.domain.SourceStatus;
import br.com.bugdetective.stacktrace.domain.classification.FrameRelevanceEvaluator;
import br.com.bugdetective.stacktrace.domain.model.ClassifiedFrame;
import br.com.bugdetective.stacktrace.domain.model.FrameAssessment;
import br.com.bugdetective.stacktrace.domain.model.FrameCategory;
import br.com.bugdetective.stacktrace.domain.model.ParsedException;
import br.com.bugdetective.stacktrace.domain.parser.JavaStackTraceParser;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class FrameInspectionService {
    private final InvestigationService investigations;
    private final ProjectService projects;
    private final StackTraceService traces;
    private final ProjectFrameClassifiers classifiers;
    private final SourceLookup sources;
    private final JavaStackTraceParser parser = new JavaStackTraceParser();
    private final FrameRelevanceEvaluator evaluator = new FrameRelevanceEvaluator();

    public FrameInspectionService(InvestigationService investigations, ProjectService projects,
                                  StackTraceService traces, ProjectFrameClassifiers classifiers, SourceLookup sources) {
        this.investigations = investigations;
        this.projects = projects;
        this.traces = traces;
        this.classifiers = classifiers;
        this.sources = sources;
    }

    public List<FrameAssessment> inspect(UUID investigationId, UUID traceId) {
        var input = load(investigationId, traceId);
        var keys = input.frames().stream().map(FrameInspectionService::key)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        var files = sources.find(input.directory(), input.revision(), keys);
        return input.frames().stream().map(item -> {
            String key = key(item);
            var file = key == null ? null : files.get(key);
            var status = file == null ? SourceStatus.UNAVAILABLE : file.at(item.frame().source().lineNumber());
            return evaluator.evaluate(item, input.deepestLine(), status, file == null ? null : file.relativePath());
        }).toList();
    }

    // Refaz a autorização e a resolução. Nenhum caminho ou conteúdo é recebido do cliente.
    public Optional<SourceFile> read(UUID investigationId, UUID traceId, int headerLine, int position) {
        var input = load(investigationId, traceId);
        return input.frames().stream().filter(f -> f.headerLine() == headerLine && f.frame().position() == position)
                .findFirst().flatMap(item -> {
                    String key = key(item);
                    if (key == null) return Optional.empty();
                    return Optional.ofNullable(sources.find(input.directory(), input.revision(), java.util.Set.of(key)).get(key))
                            .filter(file -> file.at(item.frame().source().lineNumber()) == SourceStatus.RESOLVED);
                });
    }

    private Input load(UUID investigationId, UUID traceId) {
        var trace = traces.get(investigationId, traceId);
        var context = investigations.context(investigationId);
        var analysis = parser.parse(trace.content());
        var frames = classifiers.forProject(context.projectId()).classify(analysis);
        String directory = context.archived() ? null : projects.get(context.projectId()).sourcePath();
        return new Input(directory, context.revision(), frames,
                analysis.deepestCause().map(ParsedException::headerLine).orElse(0));
    }

    private static String key(ClassifiedFrame item) {
        var frame = item.frame();
        if (item.category() != FrameCategory.APPLICATION || frame.source() == null || frame.packageName() == null) {
            return null;
        }
        String file = frame.source().fileName();
        if (!file.endsWith(".java") || file.length() <= 5) return null;
        String type = file.substring(0, file.length() - 5);
        if (!frame.simpleClassName().equals(type) && !frame.simpleClassName().startsWith(type + "$")) {
            return null;
        }
        return frame.packageName().replace('.', '/') + "/" + file;
    }

    private record Input(String directory, String revision, List<ClassifiedFrame> frames, int deepestLine) {
        @Override public String toString() { return "Input[frames=" + frames.size() + "]"; }
    }
}
