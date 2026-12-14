package br.com.bugdetective.stacktrace.domain.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Normaliza apenas a cópia de leitura. Os índices continuam sendo os do anexo. */
record ServerLog(List<String> lines, int nextEventLine) {
    private static final Pattern PREFIX = Pattern.compile(
            "\\h*+(?:(?:[0-9]{4}-[0-9]{2}-[0-9]{2}[ T])?[0-9]{2}:[0-9]{2}:[0-9]{2}"
            + "(?:[.,][0-9]++)?\\h++)?(?:TRACE|DEBUG|INFO|WARN|ERROR|FATAL)\\h++"
            + "\\[([^\\]]++)\\]\\h++\\(([^)]++)\\)\\h?(.*+)");
    private static final Pattern EXCEPTION = Pattern.compile(
            "(?:^|:\\h++)((?:[\\p{javaJavaIdentifierPart}.]++)(?=:|$))");

    static ServerLog read(String text) {
        var lines = new ArrayList<String>();
        String logger = null;
        String thread = null;
        boolean started = false;
        for (var it = text.lines().iterator(); it.hasNext();) {
            String raw = it.next();
            if (raw.length() > JavaTraceSyntax.MAX_LINE_LENGTH) {
                lines.add(raw);
                break;
            }
            var prefix = PREFIX.matcher(raw);
            if (prefix.matches()) {
                String body = prefix.group(3);
                String trimmed = body.stripLeading();
                boolean continuation = JavaTraceSyntax.FRAME_PREFIX.matcher(trimmed).lookingAt()
                        || JavaTraceSyntax.isCauseMarker(trimmed) || JavaTraceSyntax.isSuppressedMarker(trimmed)
                        || trimmed.startsWith("...");
                if (started && (!continuation || !prefix.group(1).equals(logger) || !prefix.group(2).equals(thread))) {
                    return new ServerLog(lines, lines.size() + 1);
                }
                logger = prefix.group(1);
                thread = prefix.group(2);
                raw = continuation ? body : exceptionBody(body);
            }
            String line = raw.stripLeading();
            if (!started && (JavaTraceSyntax.FRAME_PREFIX.matcher(line).lookingAt()
                    || EclipseStackFrameParser.isFrame(line) || JavaExceptionParser.isRoot(line))) {
                started = true;
            }
            lines.add(raw);
        }
        return new ServerLog(lines, 0);
    }

    // Ex.: WFLYEJB0034: ...: javax.ejb.EJBException: ...
    private static String exceptionBody(String body) {
        String text = body.stripLeading();
        if (text.startsWith("Exception in thread ")) return text;
        var match = EXCEPTION.matcher(text);
        while (match.find()) {
            String token = match.group(1);
            if (JavaTraceSyntax.isJavaName(token)
                    && (token.endsWith("Exception") || token.endsWith("Error") || token.endsWith("Throwable"))) {
                return text.substring(match.start(1));
            }
        }
        return text;
    }
}
