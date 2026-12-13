package br.com.bugdetective.sourcecode.domain;

import java.util.Objects;

public record SourceFile(SourceStatus status, String relativePath, String content, int lineCount) {
    public SourceFile {
        Objects.requireNonNull(status);
        if ((status == SourceStatus.RESOLVED) != (content != null)) {
            throw new IllegalArgumentException("Conteúdo exige revisão verificada.");
        }
    }

    public static SourceFile missing(SourceStatus status) {
        return new SourceFile(status, null, null, 0);
    }

    public static SourceFile verified(String path, String content) {
        return new SourceFile(SourceStatus.RESOLVED, path, content, (int) content.lines().count());
    }

    public SourceStatus at(Integer line) {
        if (status == SourceStatus.RESOLVED && (line == null || line < 1 || line > lineCount)) {
            return SourceStatus.INVALID_LINE;
        }
        return status;
    }

    @Override
    public String toString() {
        return "SourceFile[status=" + status + "]";
    }
}
