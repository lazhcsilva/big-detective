package br.com.bugdetective.stacktrace.domain.parser;

import java.util.regex.Pattern;

final class JavaTraceSyntax {
    private JavaTraceSyntax() {
    }

    static final int MAX_LINE_LENGTH = 16_384;
    static final Pattern HIDDEN = Pattern.compile("([1-9][0-9]{0,9})\\h++hidden\\h++frames?\\h*+");
    static final Pattern FRAME_PREFIX = Pattern.compile("at(?:\\h|$)");

    static boolean isCauseMarker(String line) {
        return line.startsWith("Caused by:") || line.stripTrailing().equals("Caused by");
    }

    static boolean isSuppressedMarker(String line) {
        return line.startsWith("Suppressed:") || line.stripTrailing().equals("Suppressed");
    }

    // Percurso iterativo evita recursão da regex em nomes com muitos segmentos.
    static boolean isJavaName(String name) {
        boolean start = true;
        for (int i = 0; i < name.length();) {
            int cp = name.codePointAt(i);
            if (cp == '.' && !start) {
                start = true;
            } else if (start ? Character.isJavaIdentifierStart(cp) : Character.isJavaIdentifierPart(cp)) {
                start = false;
            } else {
                return false;
            }
            i += Character.charCount(cp);
        }
        return !start;
    }
}
