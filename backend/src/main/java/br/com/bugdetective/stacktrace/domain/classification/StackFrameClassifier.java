package br.com.bugdetective.stacktrace.domain.classification;

import br.com.bugdetective.stacktrace.domain.model.ClassifiedFrame;
import br.com.bugdetective.stacktrace.domain.model.ClassifiedFrame.Rule;
import br.com.bugdetective.stacktrace.domain.model.FrameCategory;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import br.com.bugdetective.stacktrace.domain.model.StackTraceAnalysis;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

public final class StackFrameClassifier {
    private static final Pattern IDENTIFIER = Pattern.compile("\\p{javaJavaIdentifierStart}\\p{javaJavaIdentifierPart}*+");
    private static final Pattern PROXY = Pattern.compile("\\$Proxy[0-9]++");
    private static final Pattern LAMBDA = Pattern.compile("\\$\\$Lambda\\$[0-9]++$");
    private static final List<String> JDK = List.of("java", "jdk", "sun", "com.sun", "javax.sql",
            "javax.net", "javax.crypto", "javax.management", "javax.swing", "javax.naming");
    private static final List<String> FRAMEWORKS = List.of("org.springframework", "org.hibernate",
            "org.apache.catalina", "org.apache.tomcat", "jakarta.servlet", "javax.servlet");
    private static final List<String> LIBRARIES = List.of("org.apache.commons", "com.zaxxer.hikari",
            "org.postgresql", "org.flywaydb", "com.fasterxml.jackson", "org.slf4j");

    private final List<String> packages;

    public StackFrameClassifier(List<String> prefixes) {
        packages = prefixes.stream().map(StackFrameClassifier::validate)
                .distinct().sorted(Comparator.comparingInt(String::length).reversed()).toList();
    }

    private static String validate(String prefix) {
        for (String part : prefix.split("\\.", -1)) {
            if (!IDENTIFIER.matcher(part).matches() || part.codePoints().anyMatch(Character::isIdentifierIgnorable)) {
                throw new IllegalArgumentException("Prefixo de pacote Java inválido.");
            }
        }
        return prefix;
    }

    public List<String> applicationPackages() {
        return packages;
    }

    public List<ClassifiedFrame> classify(StackTraceAnalysis analysis) {
        return analysis.frameGroups().stream()
                .flatMap(e -> e.frames().stream().map(frame -> classify(e.headerLine(), frame))).toList();
    }

    public List<ClassifiedFrame> filter(StackTraceAnalysis analysis, FrameCategory category) {
        Objects.requireNonNull(category);
        return classify(analysis).stream().filter(item -> item.category() == category).toList();
    }

    private ClassifiedFrame classify(int header, StackFrame frame) {
        String name = frame.simpleClassName();
        String pkg = frame.packageName();
        if (name.contains("$$SpringCGLIB$$") || name.contains("$$EnhancerBySpringCGLIB$$")
                || name.contains("$$EnhancerByCGLIB$$")
                || name.contains("$$FastClassByCGLIB$$")) {
            return new ClassifiedFrame(header, frame, FrameCategory.GENERATED, Rule.CGLIB_PROXY, null);
        }
        if (PROXY.matcher(name).matches()) {
            return new ClassifiedFrame(header, frame, FrameCategory.GENERATED, Rule.JDK_PROXY, null);
        }
        if (LAMBDA.matcher(name).find()) {
            return new ClassifiedFrame(header, frame, FrameCategory.GENERATED, Rule.LAMBDA_CLASS, null);
        }
        String prefix = match(pkg, JDK);
        if (prefix != null) {
            return new ClassifiedFrame(header, frame, FrameCategory.JDK, Rule.JDK_PACKAGE, prefix);
        }
        String framework = match(pkg, FRAMEWORKS);
        String library = match(pkg, LIBRARIES);
        prefix = match(pkg, packages);
        if (prefix != null && (framework == null || prefix.length() > framework.length())
                && (library == null || prefix.length() > library.length())) {
            return new ClassifiedFrame(header, frame, FrameCategory.APPLICATION, Rule.PROJECT_PACKAGE, prefix);
        }
        if (framework != null) {
            return new ClassifiedFrame(header, frame, FrameCategory.FRAMEWORK, Rule.FRAMEWORK_PACKAGE, framework);
        }
        if (library != null) {
            return new ClassifiedFrame(header, frame, FrameCategory.LIBRARY, Rule.LIBRARY_PACKAGE, library);
        }
        return new ClassifiedFrame(header, frame, FrameCategory.UNKNOWN, Rule.NO_MATCH, null);
    }

    private static String match(String pkg, List<String> prefixes) {
        if (pkg != null) {
            for (String prefix : prefixes) {
                if (pkg.equals(prefix) || (pkg.startsWith(prefix) && pkg.charAt(prefix.length()) == '.')) {
                    return prefix;
                }
            }
        }
        return null;
    }
}
