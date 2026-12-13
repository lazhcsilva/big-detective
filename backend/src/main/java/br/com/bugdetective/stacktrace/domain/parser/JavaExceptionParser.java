package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.ExceptionRelation;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Lê um cabeçalho no índice indicado, sem consumir o próximo elemento estrutural. */
public final class JavaExceptionParser {
    static final int MAX_LINE_LENGTH = 16_384;
    private static final Pattern HEADER = Pattern.compile(
            "(?:(Caused by:|Suppressed:)\\h*+|Exception in thread \"[^\"]*+\"\\h++)?"
            + "([^\\s:]++)(?:: ?(.*)|\\h*)", Pattern.DOTALL);
    private static final Pattern LOG = Pattern.compile(
            "(?:\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}|\\d{2}:\\d{2}:\\d{2}"
            + "|\\[?(?:TRACE|DEBUG|INFO|WARN|ERROR|FATAL)\\b)");
    private static final Pattern FRAME = Pattern.compile("at(?:\\h|$)");

    public record Header(int headerLine, int lineCount, ExceptionRelation relation,
                         String qualifiedName, String message) {
        public String simpleName() {
            return qualifiedName.substring(qualifiedName.lastIndexOf('.') + 1);
        }

        @Override
        public String toString() {
            return "Header[headerLine=" + headerLine + ", lineCount=" + lineCount + ", relation=" + relation + "]";
        }
    }

    public Optional<Header> parseAt(List<String> lines, int index) {
        String first = lines.get(index);
        if (first.length() > MAX_LINE_LENGTH) {
            return Optional.empty();
        }
        var match = HEADER.matcher(first.stripLeading());
        if (!match.matches() || !isExceptionType(match.group(2))) {
            return Optional.empty();
        }
        var relation = switch (match.group(1)) {
            case "Caused by:" -> ExceptionRelation.CAUSE;
            case "Suppressed:" -> ExceptionRelation.SUPPRESSED;
            case null, default -> ExceptionRelation.ROOT;
        };
        String initial = match.group(3);
        var message = new StringBuilder(initial == null ? "" : initial);
        int next = index + 1;
        while (next < lines.size()) {
            String line = lines.get(next);
            if (line.length() > MAX_LINE_LENGTH || isBoundary(line.stripLeading())) {
                break;
            }
            if (initial != null || next > index + 1) {
                message.append('\n');
            }
            message.append(line);
            next++;
        }
        String result = initial == null && next == index + 1 ? null : message.toString();
        return Optional.of(new Header(index + 1, next - index, relation, match.group(2), result));
    }

    private static boolean isBoundary(String line) {
        if (line.isEmpty() || line.startsWith("***") || line.startsWith("...")
                || line.startsWith("[CIRCULAR REFERENCE:") || line.startsWith("Caused by:")
                || line.startsWith("Suppressed:") || line.startsWith("Exception in thread ")
                || FRAME.matcher(line).lookingAt() || LOG.matcher(line).lookingAt()) {
            return true;
        }
        var match = HEADER.matcher(line);
        return match.matches() && isExceptionType(match.group(2));
    }

    // Percurso iterativo evita recursão da regex em nomes com muitos segmentos.
    private static boolean isExceptionType(String name) {
        boolean start = true;
        boolean qualified = false;
        for (int i = 0; i < name.length();) {
            int cp = name.codePointAt(i);
            if (cp == '.' && !start) {
                qualified = true;
                start = true;
            } else if (start ? Character.isJavaIdentifierStart(cp) : Character.isJavaIdentifierPart(cp)) {
                start = false;
            } else {
                return false;
            }
            i += Character.charCount(cp);
        }
        return !start && (qualified || name.endsWith("Exception")
                || name.endsWith("Error") || name.endsWith("Throwable"));
    }
}
