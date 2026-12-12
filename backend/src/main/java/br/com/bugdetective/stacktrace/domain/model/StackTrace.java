package br.com.bugdetective.stacktrace.domain.model;

import br.com.bugdetective.shared.exception.BusinessException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

public record StackTrace(UUID id, UUID investigationId, String content, boolean redacted, Instant createdAt) {
    public static final int MAX_BYTES = 256 * 1024;
    private static final Pattern SECRET = Pattern.compile(
            "(?i)(?:password|passwd|pwd|senha|secret|token|api[-_ ]?key|authorization|cookie|session[-_]?id)"
            + "[\\\"']?\\s*[:=]|\\b(?:bearer|basic)\\s+\\S+|://[^/\\s@]+@"
            + "|\\beyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+");
    private static final Pattern KEY = Pattern.compile("(?i)-----BEGIN [^-\\r\\n]*PRIVATE KEY-----");
    private static final Pattern LINE = Pattern.compile("[^\\r\\n]+");

    public static StackTrace capture(UUID investigationId, String source) {
        if (source.isBlank() || source.indexOf(0) >= 0 || source.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new BusinessException("Informe um stack trace válido de até 256 KiB.");
        }
        if (KEY.matcher(source).find()) {
            throw new BusinessException("Remova as chaves privadas antes de enviar o conteúdo.");
        }
        String safe = LINE.matcher(source).replaceAll(match -> {
            String line = match.group();
            return SECRET.matcher(line).find() ? "***" : java.util.regex.Matcher.quoteReplacement(line);
        });
        return new StackTrace(UUID.randomUUID(), investigationId, safe, !safe.equals(source),
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
    }

    @Override
    public String toString() {
        return "StackTrace[id=" + id + ", investigationId=" + investigationId + "]";
    }
}
