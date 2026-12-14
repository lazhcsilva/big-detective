package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.SourceReference;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;

import java.util.Optional;
import java.util.regex.Pattern;

/** Rótulos da visão Debug do Eclipse JDT. A assinatura completa permanece no anexo. */
final class EclipseStackFrameParser {
    private static final Pattern FRAME = Pattern.compile(
            "([^()\\s]+)(?:\\(([^()\\s]++)\\))?\\.([^().\\s]++)\\([^()]*+\\)\\h++line:\\h*+(.++)");
    private static final Pattern THREAD = Pattern.compile(
            "(?:Daemon )?Thread \\[[^\\]]++\\](?:\\h++\\(.*+)?");
    private static final Pattern NUMBER = Pattern.compile("[1-9][0-9]{0,9}");

    private EclipseStackFrameParser() {}

    static boolean isThread(String line) {
        return THREAD.matcher(line.strip()).matches();
    }

    static boolean isFrame(String line) {
        return line.contains("line:") && FRAME.matcher(line.strip()).matches();
    }

    static Optional<StackFrame> parse(String line, int traceLine, int position) {
        var match = FRAME.matcher(line.strip());
        if (!match.matches()) return Optional.empty();
        // Em Subclasse(Base).metodo(), a implementação pertence à classe entre parênteses.
        String receiver = match.group(1);
        String type = match.group(2) == null ? receiver : match.group(2);
        String method = match.group(3);
        if (!JavaTraceSyntax.isJavaName(receiver) || !JavaTraceSyntax.isJavaName(type)
                || !JavaStackFrameParser.validMethod(method)) return Optional.empty();

        String location = match.group(4);
        if (location.equals("not available") || location.equals("not available [native method]")) {
            var kind = location.endsWith("[native method]") ? StackFrame.Location.NATIVE : StackFrame.Location.UNKNOWN;
            return Optional.of(new StackFrame(position, traceLine, null, type, method, kind, null, null));
        }
        if (!NUMBER.matcher(location).matches() || Long.parseLong(location) > Integer.MAX_VALUE) return Optional.empty();
        String simple = type.substring(type.lastIndexOf('.') + 1);
        int inner = simple.indexOf('$');
        String outer = inner > 0 ? simple.substring(0, inner) : simple;
        var source = new SourceReference(outer + ".java", Integer.valueOf(location));
        return Optional.of(new StackFrame(position, traceLine, null, type, method, StackFrame.Location.SOURCE, source, null));
    }
}
