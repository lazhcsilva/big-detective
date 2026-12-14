package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.application.RevisionSources.Unit;
import br.com.bugdetective.sourceindex.domain.model.SourceRange;
import br.com.bugdetective.sourceindex.domain.model.SourceRange.Position;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.FileId;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseException;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ParserConfiguration.LanguageLevel;
import com.github.javaparser.Problem;
import com.github.javaparser.TokenMgrException;
import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.CompilationUnit;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

@Component
public class JavaSourceParser {
    public enum Code { JAVA_LEVEL_UNKNOWN, UNSUPPORTED_JAVA, PARSE_ERROR, PARSER_FAILURE }

    public sealed interface Outcome permits Parsed, Warning {
        FileId file();
    }

    /** AST transitória, consumida antes da próxima unidade. */
    public record Parsed(FileId file, int javaLevel, String sha256, CompilationUnit ast) implements Outcome {
        @Override public String toString() { return "Parsed[file=" + file + ", javaLevel=" + javaLevel + "]"; }
    }

    /** Intervalo ausente quando o parser não informou uma posição válida. */
    public record Warning(FileId file, Code code, SourceRange range) implements Outcome {}

    public void parseBatch(UUID indexId, List<Unit> batch, Consumer<Outcome> consumer) {
        for (Unit unit : batch) {
            if (Thread.currentThread().isInterrupted()) throw new CancellationException("INTERRUPTED");
            consumer.accept(parse(indexId, unit));
        }
    }

    public Outcome parse(UUID indexId, Unit unit) {
        FileId file = FileId.from(indexId, unit.source());
        if (unit.javaLevel() == null) return new Warning(file, Code.JAVA_LEVEL_UNKNOWN, null);
        LanguageLevel level = switch (unit.javaLevel()) {
            case 8 -> LanguageLevel.JAVA_8;
            case 11 -> LanguageLevel.JAVA_11;
            case 17 -> LanguageLevel.JAVA_17;
            case 21 -> LanguageLevel.JAVA_21;
            default -> null;
        };
        if (level == null) return new Warning(file, Code.UNSUPPORTED_JAVA, null);

        ParseResult<CompilationUnit> result;
        try {
            result = parseSource(level, unit.content());
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (RuntimeException | StackOverflowError failure) {
            return new Warning(file, Code.PARSER_FAILURE, null);
        }
        if (result.isSuccessful()) {
            return new Parsed(file, unit.javaLevel(), unit.sha256(), result.getResult().orElseThrow());
        }
        // JavaParser também pode encapsular falhas internas em Problem.
        for (Problem problem : result.getProblems()) {
            Throwable cause = problem.getCause().orElse(null);
            if (cause instanceof CancellationException cancelled) throw cancelled;
            if (cause != null && !(cause instanceof ParseException || cause instanceof TokenMgrException))
                return new Warning(file, Code.PARSER_FAILURE, null);
        }
        if (result.getProblems().isEmpty()) return new Warning(file, Code.PARSER_FAILURE, null);
        return new Warning(file, Code.PARSE_ERROR, firstRange(result.getProblems()));
    }

    ParseResult<CompilationUnit> parseSource(LanguageLevel level, String content) {
        var configuration = new ParserConfiguration().setLanguageLevel(level).setTabSize(1)
                .setAttributeComments(false);
        return new JavaParser(configuration).parse(content);
    }

    private static SourceRange firstRange(List<Problem> problems) {
        for (Problem problem : problems) {
            var range = problem.getLocation().flatMap(TokenRange::toRange).orElse(null);
            if (range == null || range.begin.line < 1 || range.begin.column < 1
                    || range.end.line < 1 || range.end.column < 1 || range.end.isBefore(range.begin)) continue;
            return new SourceRange(new Position(range.begin.line, range.begin.column),
                    new Position(range.end.line, range.end.column));
        }
        return null;
    }
}
