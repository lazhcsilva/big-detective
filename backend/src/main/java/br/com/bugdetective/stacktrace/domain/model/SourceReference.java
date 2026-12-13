package br.com.bugdetective.stacktrace.domain.model;

public record SourceReference(String fileName, Integer lineNumber) {
    public SourceReference {
        if (fileName == null || fileName.isBlank() || (lineNumber != null && lineNumber < 1)) {
            throw new IllegalArgumentException("Referência de origem inválida.");
        }
    }

    @Override
    public String toString() {
        return "SourceReference[lineNumber=" + lineNumber + "]";
    }
}
