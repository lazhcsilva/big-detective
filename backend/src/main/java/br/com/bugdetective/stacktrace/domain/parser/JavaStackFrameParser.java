package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.SourceReference;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;

import java.util.Optional;
import java.util.regex.Pattern;

public final class JavaStackFrameParser {
    private static final Pattern FRAME = Pattern.compile(
            "\\h*+at\\h++([^()\\s]++)\\(([^()\\r\\n]++)\\)\\h*+");
    private static final Pattern SOURCE = Pattern.compile("([^:/\\\\\\s\\p{Cntrl}]++)(?::([0-9]++))?");
    private static final Pattern SERVER_MODULE = Pattern.compile(
            "[a-zA-Z0-9_][a-zA-Z0-9_.-]*+(?::[a-zA-Z0-9_+.-]++)?(?:@[a-zA-Z0-9._+~-]++)?");
    private static final Pattern VERSION = Pattern.compile("[a-zA-Z0-9._+~-]++");

    public boolean isFrameLine(String line) {
        return line.length() <= JavaTraceSyntax.MAX_LINE_LENGTH
                && (JavaTraceSyntax.FRAME_PREFIX.matcher(line.stripLeading()).lookingAt()
                || EclipseStackFrameParser.isFrame(line));
    }

    /** traceLine é a linha física do anexo. position começa em 1 em cada exceção. */
    public Optional<StackFrame> parse(String line, int traceLine, int position) {
        if (line.length() > JavaTraceSyntax.MAX_LINE_LENGTH) {
            return Optional.empty();
        }
        var frame = FRAME.matcher(line);
        if (!frame.matches()) {
            return EclipseStackFrameParser.parse(line, traceLine, position);
        }
        String call = frame.group(1);
        int slash = call.lastIndexOf('/');
        String module = slash < 0 ? null : call.substring(0, slash);
        int separator = call.lastIndexOf('.');
        if (separator <= slash + 1 || (module != null && !validModule(module))) {
            return Optional.empty();
        }
        if (module != null && module.endsWith("/")) module = module.substring(0, module.length() - 1);
        String className = call.substring(slash + 1, separator);
        String method = call.substring(separator + 1);
        if (!JavaTraceSyntax.isJavaName(className) || !validMethod(method)) {
            return Optional.empty();
        }

        String location = frame.group(2);
        StackFrame.Location kind = switch (location) {
            case "Native Method" -> StackFrame.Location.NATIVE;
            case "Unknown Source", "<generated>:-1" -> StackFrame.Location.UNKNOWN;
            default -> StackFrame.Location.SOURCE;
        };
        SourceReference source = null;
        if (kind == StackFrame.Location.SOURCE) {
            var match = SOURCE.matcher(location);
            if (!match.matches() || match.group(1).equals(".") || match.group(1).equals("..")) {
                return Optional.empty();
            }
            Integer number = null;
            if (match.group(2) != null) {
                try {
                    number = Integer.valueOf(match.group(2));
                } catch (NumberFormatException overflow) {
                    return Optional.empty();
                }
                if (number < 1) {
                    return Optional.empty();
                }
            }
            source = new SourceReference(match.group(1), number);
        }
        return Optional.of(new StackFrame(position, traceLine, module, className, method, kind, source, null));
    }

    static boolean validMethod(String method) {
        return method.equals("<init>") || method.equals("<clinit>") || JavaTraceSyntax.isJavaName(method);
    }

    private static boolean validModule(String module) {
        int separator = module.indexOf('/');
        String loader = separator < 0 ? module : module.substring(0, separator);
        if (separator >= 0 || loader.startsWith("deployment.") || loader.contains(":")) {
            if (!SERVER_MODULE.matcher(loader).matches() || loader.contains("..") || loader.endsWith(".")) return false;
            if (separator < 0 || separator == module.length() - 1) return true;
            if (!loader.startsWith("deployment.") || module.lastIndexOf('/') != separator) return false;
            module = module.substring(separator + 1);
        }
        int at = module.indexOf('@');
        return at < 0 ? JavaTraceSyntax.isJavaName(module)
                : JavaTraceSyntax.isJavaName(module.substring(0, at))
                && VERSION.matcher(module.substring(at + 1)).matches();
    }
}
