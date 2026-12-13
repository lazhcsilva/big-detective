package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.ExceptionRelation;
import br.com.bugdetective.stacktrace.domain.model.ParsedException;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning.Code;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import br.com.bugdetective.stacktrace.domain.model.StackTraceAnalysis;

import java.util.ArrayList;
import java.util.List;

/** Interpreta a cadeia principal a partir do conteúdo já tratado do anexo. */
public final class JavaStackTraceParser {
    private static final int MAX_LEVELS = 64;
    private static final int MAX_FRAMES = 8192;
    private static final int MAX_WARNINGS = 100;

    private final JavaExceptionParser headers = new JavaExceptionParser();
    private final JavaStackFrameParser frames = new JavaStackFrameParser();

    public StackTraceAnalysis parse(String content) {
        var lines = content.lines().toList();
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
            // Até a etapa 2.6, isolar o ramo suprimido até o retorno à cadeia principal.
            if (chain.skippingBranch && (indentation(raw) > chain.rootIndent || frames.isFrameLine(raw))) {
                continue;
            }
            if (line.startsWith("Suppressed:")) {
                chain.warn(Code.UNRECOGNIZED_LINE, number);
                chain.skippingBranch = true;
            } else if (line.stripTrailing().equals("***")) {
                chain.warn(Code.MASKED_LINE, number);
            } else if (line.startsWith("[CIRCULAR REFERENCE:") || line.startsWith("Caused by: [CIRCULAR REFERENCE:")) {
                chain.warn(Code.CIRCULAR_REFERENCE, number);
                break;
            } else if (frames.isFrameLine(raw)) {
                chain.addFrame(frames, raw, number);
            } else {
                var header = headers.parseAt(lines, i);
                if (header.isPresent()) {
                    var value = header.get();
                    chain.open(value, indentation(raw));
                    i += value.lineCount() - 1;
                } else if (JavaTraceSyntax.isCauseMarker(line)) {
                    chain.warn(Code.INVALID_RELATION, number);
                    break;
                } else {
                    chain.warn(Code.UNRECOGNIZED_LINE, number);
                }
            }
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

    private static final class Chain {
        private final List<ParsedException> exceptions = new ArrayList<>();
        private final List<ParsingWarning> warnings = new ArrayList<>();
        private final List<StackFrame> currentFrames = new ArrayList<>();
        private JavaExceptionParser.Header current;
        private int rootIndent;
        private int frameCount;
        private boolean skippingBranch;
        private boolean stopped;

        void open(JavaExceptionParser.Header header, int indent) {
            if (header.relation() == ExceptionRelation.ROOT) {
                if (current != null) {
                    warn(Code.MULTIPLE_ROOTS, header.headerLine());
                    stopped = true;
                    return;
                }
                rootIndent = indent;
            } else if (current == null || indent != rootIndent) {
                if (!skippingBranch) {
                    warn(Code.INVALID_RELATION, header.headerLine());
                }
                skippingBranch = true;
                return;
            }
            if (current != null && exceptions.size() + 1 >= MAX_LEVELS) {
                warn(Code.LIMIT_REACHED, header.headerLine());
                return;
            }
            closeCurrent();
            current = header;
            skippingBranch = false;
        }

        void addFrame(JavaStackFrameParser parser, String raw, int number) {
            var frame = parser.parse(raw, number, currentFrames.size() + 1);
            if (frame.isEmpty()) {
                warn(Code.MALFORMED_FRAME, number);
            } else if (current == null) {
                warn(Code.INVALID_RELATION, number);
            } else if (frameCount >= MAX_FRAMES) {
                warn(Code.LIMIT_REACHED, number);
            } else {
                currentFrames.add(frame.get());
                frameCount++;
            }
        }

        void warn(Code code, int number) {
            if (warnings.size() == MAX_WARNINGS - 1) {
                code = Code.LIMIT_REACHED;
            }
            warnings.add(new ParsingWarning(code, number));
            stopped = code == Code.LIMIT_REACHED;
        }

        private void closeCurrent() {
            if (current == null) {
                return;
            }
            Integer parent = exceptions.isEmpty() ? null : exceptions.getLast().headerLine();
            exceptions.add(new ParsedException(current.headerLine(), parent, current.relation(), exceptions.size(),
                    current.qualifiedName(), current.message(), currentFrames));
            currentFrames.clear();
        }

        StackTraceAnalysis finish() {
            closeCurrent();
            if (exceptions.isEmpty()) {
                var warning = stopped ? warnings.getLast() : new ParsingWarning(Code.NO_EXCEPTION, 1);
                return new StackTraceAnalysis(List.of(), List.of(warning));
            }
            return new StackTraceAnalysis(exceptions, warnings);
        }
    }
}
