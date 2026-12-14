package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.ExceptionRelation;
import br.com.bugdetective.stacktrace.domain.model.ParsedException;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning.Code;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import br.com.bugdetective.stacktrace.domain.model.StackTraceAnalysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;

/** Interpreta o conteúdo já tratado do anexo sem executar o código investigado. */
public final class JavaStackTraceParser {
    private static final int MAX_LEVELS = 64;
    private static final int MAX_EXCEPTIONS = 256;
    private static final int MAX_FRAMES = 8192;
    private static final int MAX_WARNINGS = 100;
    private static final Pattern OMISSION = Pattern.compile("\\.\\.\\.\\h++([0-9]++)\\h++more\\h*+");
    private static final Pattern CIRCULAR = Pattern.compile(
            "(?:(?:Caused by:|Suppressed:)\\h*+)?\\[CIRCULAR REFERENCE:");

    private final JavaExceptionParser headers = new JavaExceptionParser();
    private final JavaStackFrameParser frames = new JavaStackFrameParser();

    public StackTraceAnalysis parse(String content) {
        var log = ServerLog.read(content);
        var lines = log.lines();
        var chain = new Chain();
        for (int i = 0; i < lines.size() && !chain.stopped; i++) {
            String raw = lines.get(i);
            int number = i + 1;
            if (raw.length() > JavaTraceSyntax.MAX_LINE_LENGTH) {
                chain.warn(Code.LIMIT_REACHED, number);
                break;
            }
            String line = raw.stripLeading();
            if (line.isEmpty()) {
                continue;
            }
            if (line.stripTrailing().equals("***")) {
                chain.gap(Code.MASKED_LINE, number);
            } else if (CIRCULAR.matcher(line).lookingAt()) {
                chain.rejectBranch(Code.CIRCULAR_REFERENCE, number, indentation(raw));
            } else if (EclipseStackFrameParser.isThread(line)) {
                if (!chain.exceptions.isEmpty()) {
                    chain.warn(Code.MULTIPLE_THREADS, number);
                    break;
                }
            } else if (frames.isFrameLine(raw)) {
                chain.addFrame(frames, raw, number);
            } else if (JavaTraceSyntax.HIDDEN.matcher(line).matches()) {
                chain.hidden(line, number);
            } else if (line.startsWith("...")) {
                chain.expand(line, number);
            } else {
                var header = headers.parseAt(lines, i);
                if (header.isPresent()) {
                    var value = header.get();
                    chain.open(value, indentation(raw));
                    i += value.lineCount() - 1;
                } else if (JavaTraceSyntax.isCauseMarker(line) || JavaTraceSyntax.isSuppressedMarker(line)) {
                    chain.rejectBranch(Code.INVALID_RELATION, number, indentation(raw));
                } else {
                    chain.gap(Code.UNRECOGNIZED_LINE, number);
                }
            }
        }
        if (!chain.stopped && log.nextEventLine() > 0) {
            chain.warn(Code.NEXT_LOG_EVENT, log.nextEventLine());
        }
        return chain.finish();
    }

    private static int indentation(String line) {
        int width = 0;
        for (int i = 0; i < line.length() && Character.isWhitespace(line.charAt(i)); i++) {
            width += line.charAt(i) == '\t' ? 4 : 1;
        }
        return width;
    }

    private static final class Context {
        final JavaExceptionParser.Header header;
        final int indent;
        final Context parent;
        final int depth;
        final List<StackFrame> frames = new ArrayList<>();
        boolean uncertain;
        boolean markerSeen;
        int expanded;

        Context(JavaExceptionParser.Header header, int indent, Context parent) {
            this.header = header;
            this.indent = indent;
            this.parent = parent;
            this.depth = parent == null ? 0 : parent.depth + 1;
        }

        ParsedException freeze() {
            return new ParsedException(header.headerLine(), parent == null ? null : parent.header.headerLine(),
                    header.relation(), depth, header.qualifiedName(), header.message(), frames);
        }
    }

    private static final class Chain {
        private final List<Context> exceptions = new ArrayList<>();
        private final Deque<Context> active = new ArrayDeque<>();
        private final List<ParsingWarning> warnings = new ArrayList<>();
        private int frameCount;
        private Integer rejectedIndent;
        private boolean stopped;

        void open(JavaExceptionParser.Header header, int indent) {
            if (!exceptions.isEmpty() && (header.relation() == ExceptionRelation.ROOT
                    || ParsedException.FRAME_GROUP.equals(exceptions.getFirst().header.qualifiedName()))) {
                warn(Code.MULTIPLE_ROOTS, header.headerLine());
                stopped = true;
                return;
            }
            Context parent = null;
            if (header.relation() != ExceptionRelation.ROOT) {
                // Não associar filhos de um cabeçalho inválido ao último pai válido.
                if (rejectedIndent != null && (indent > rejectedIndent
                        || (indent == rejectedIndent && header.relation() == ExceptionRelation.CAUSE))) {
                    warn(Code.INVALID_RELATION, header.headerLine());
                    return;
                }
                parent = findParent(header.relation(), indent);
                if (parent == null) {
                    rejectBranch(Code.INVALID_RELATION, header.headerLine(), indent);
                    return;
                }
            }
            if (exceptions.size() >= MAX_EXCEPTIONS || (parent != null && parent.depth + 1 >= MAX_LEVELS)) {
                warn(Code.LIMIT_REACHED, header.headerLine());
                return;
            }
            while (active.peek() != parent) {
                active.pop();
            }
            // Uma causa substitui seu pai no mesmo nível de indentação.
            if (header.relation() == ExceptionRelation.CAUSE) {
                active.pop();
            }
            var current = new Context(header, indent, parent);
            exceptions.add(current);
            active.push(current);
            rejectedIndent = null;
        }

        private Context findParent(ExceptionRelation relation, int indent) {
            for (var candidate : active) {
                if (relation == ExceptionRelation.CAUSE ? candidate.indent == indent : candidate.indent < indent) {
                    return candidate;
                }
            }
            return null;
        }

        void rejectBranch(Code code, int number, int indent) {
            warn(code, number);
            rejectedIndent = rejectedIndent == null ? indent : Math.min(rejectedIndent, indent);
        }

        void gap(Code code, int number) {
            if (rejectedIndent == null && !active.isEmpty()) {
                active.peek().uncertain = true;
            }
            warn(code, number);
        }

        // Um novo frame ou marcador torna a abreviação anterior não terminal.
        private void invalidateExpansion(Context current, int number) {
            if (current.expanded > 0) {
                int size = current.frames.size();
                current.frames.subList(size - current.expanded, size).clear();
                frameCount -= current.expanded;
                current.expanded = 0;
                gap(Code.INVALID_OMISSION, number);
            }
        }

        void addFrame(JavaStackFrameParser parser, String raw, int number) {
            if (rejectedIndent != null) {
                return;
            }
            var current = active.peek();
            if (current == null) {
                if (parser.parse(raw, number, 1).isEmpty()) {
                    warn(Code.MALFORMED_FRAME, number);
                    return;
                }
                warn(Code.MISSING_HEADER, number);
                if (stopped) return;
                open(new JavaExceptionParser.Header(number, 0, ExceptionRelation.ROOT,
                        ParsedException.FRAME_GROUP, null), 0);
                current = active.peek();
            }
            invalidateExpansion(current, number);
            if (stopped) {
                return;
            }
            var frame = parser.parse(raw, number, current.frames.size() + 1);
            if (frame.isEmpty()) {
                gap(Code.MALFORMED_FRAME, number);
            } else if (frameCount >= MAX_FRAMES) {
                warn(Code.LIMIT_REACHED, number);
            } else {
                current.frames.add(frame.get());
                frameCount++;
            }
        }

        void hidden(String line, int number) {
            var match = JavaTraceSyntax.HIDDEN.matcher(line);
            if (!match.matches() || Long.parseLong(match.group(1)) > Integer.MAX_VALUE) {
                gap(Code.INVALID_OMISSION, number);
                return;
            }
            if (!active.isEmpty() && rejectedIndent == null) {
                invalidateExpansion(active.peek(), number);
                if (stopped) return;
                active.peek().uncertain = true;
            }
            if (warnings.size() >= MAX_WARNINGS - 1) {
                warn(Code.LIMIT_REACHED, number);
                return;
            }
            warnings.add(new ParsingWarning(Code.HIDDEN_FRAMES, number, Integer.valueOf(match.group(1))));
        }

        void expand(String line, int number) {
            if (rejectedIndent != null) {
                return;
            }
            var current = active.peek();
            if (current == null || current.parent == null) {
                gap(Code.INVALID_OMISSION, number);
                return;
            }
            if (current.markerSeen) {
                if (current.expanded > 0) {
                    invalidateExpansion(current, number);
                } else {
                    gap(Code.INVALID_OMISSION, number);
                }
                return;
            }
            current.markerSeen = true;
            var parent = current.parent;
            int count = omittedCount(line);
            if (count < 1 || count > parent.frames.size() || parent.uncertain) {
                gap(Code.INVALID_OMISSION, number);
                return;
            }
            if (count > MAX_FRAMES - frameCount) {
                warn(Code.LIMIT_REACHED, number);
                return;
            }
            for (int i = parent.frames.size() - count; i < parent.frames.size(); i++) {
                current.frames.add(parent.frames.get(i).reconstruct(current.frames.size() + 1, number));
            }
            current.expanded = count;
            frameCount += count;
        }

        private static int omittedCount(String line) {
            var match = OMISSION.matcher(line);
            if (!match.matches()) {
                return 0;
            }
            int count = 0;
            for (int i = match.start(1); i < match.end(1); i++) {
                count = count * 10 + line.charAt(i) - '0';
                if (count > MAX_FRAMES) {
                    return 0;
                }
            }
            return count;
        }

        void warn(Code code, int number) {
            if (warnings.size() == MAX_WARNINGS - 1) {
                code = Code.LIMIT_REACHED;
            }
            warnings.add(new ParsingWarning(code, number));
            stopped = code == Code.LIMIT_REACHED;
        }

        StackTraceAnalysis finish() {
            if (exceptions.isEmpty()) {
                var warning = stopped ? warnings.getLast() : new ParsingWarning(Code.NO_EXCEPTION, 1);
                return new StackTraceAnalysis(List.of(), List.of(warning));
            }
            return new StackTraceAnalysis(exceptions.stream().map(Context::freeze).toList(), warnings);
        }
    }
}
