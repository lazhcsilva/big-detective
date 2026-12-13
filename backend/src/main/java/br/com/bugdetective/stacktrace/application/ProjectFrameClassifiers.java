package br.com.bugdetective.stacktrace.application;

import br.com.bugdetective.stacktrace.domain.classification.StackFrameClassifier;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public final class ProjectFrameClassifiers {
    private static final StackFrameClassifier DEFAULT = new StackFrameClassifier(List.of());
    private final Map<UUID, StackFrameClassifier> classifiers;

    public ProjectFrameClassifiers(Map<UUID, List<String>> projects) {
        classifiers = projects.entrySet().stream().collect(Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> new StackFrameClassifier(entry.getValue())));
    }

    public StackFrameClassifier forProject(UUID projectId) {
        return classifiers.getOrDefault(projectId, DEFAULT);
    }
}
