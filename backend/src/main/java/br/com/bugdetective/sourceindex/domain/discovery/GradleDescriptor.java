package br.com.bugdetective.sourceindex.domain.discovery;

import java.util.regex.Pattern;

import static br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.*;

/** Subconjunto literal, uma declaração por linha. */
final class GradleDescriptor {
    private static final String LITERAL = "([\"'])([^\"'$\\\\]+)\\1";
    private static final Pattern STRING = Pattern.compile(LITERAL);
    private static final Pattern LEVEL = Pattern.compile(
            "(?:java\\.)?(?:sourceCompatibility|targetCompatibility|languageVersion|options\\.release)"
            + "\\s*(?:=|\\.set\\(|\\s)\\s*(?:JavaLanguageVersion\\.of\\(|JavaVersion\\.VERSION_)?"
            + "[\"']?(1[._]8|\\d{1,2})[\"']?\\)?");
    private static final Pattern ROOT = Pattern.compile("sourceSets\\.(main|test)\\.java\\.srcDirs?\\s*(.*)");
    private static final Pattern DEP = Pattern.compile(
            "((?:test|compile|runtime|implementation|api|annotationProcessor)[a-zA-Z]*)\\s*(.*)");

    static void read(Draft module, String path, String text) {
        boolean comment = false;
        int ignoredDepth = 0;
        for (String raw : text.lines().toList()) {
            String line = raw.strip();
            if (comment) {
                comment = !line.contains("*/");
                continue;
            }
            if (line.startsWith("/*")) {
                comment = !line.contains("*/");
                continue;
            }
            if (line.isEmpty() || line.startsWith("//")) continue;
            if (line.contains("\"\"\"") || line.contains("'''") || line.contains("/*")) {
                module.warn(Warning.DYNAMIC_CONFIGURATION, path);
                break;
            }
            line = line.replaceFirst("\\s+//.*$", "").replaceFirst(";$", "").strip();
            if (ignoredDepth > 0) {
                if (line.endsWith("{")) ignoredDepth++;
                if (line.equals("}")) ignoredDepth--;
                continue;
            }
            if (line.equals("}")) continue;
            if (line.endsWith("{") && line.matches("(plugins|repositories|dependencies|java|toolchain)\\s*\\{")) continue;
            if (line.endsWith("{")) {
                module.warn(Warning.DYNAMIC_CONFIGURATION, path);
                ignoredDepth++;
                continue;
            }
            var level = LEVEL.matcher(line);
            var root = ROOT.matcher(line);
            var dep = DEP.matcher(line);
            if (level.matches()) {
                module.level(level.group(1).replace('_', '.'), path);
            } else if (line.startsWith("rootProject.name")) {
                var name = STRING.matcher(line.substring(line.indexOf('=') + 1).strip());
                if (name.matches()) module.name = name.group(2);
                else module.warn(Warning.DYNAMIC_CONFIGURATION, path);
            } else if (line.matches("include\\b.*") || root.matches()) {
                boolean include = line.startsWith("include");
                String list = include ? line.substring(7) : root.group(2).replaceFirst("^=\\s*", "");
                list = unwrap(list.strip());
                for (String item : list.split(",")) {
                    var literal = STRING.matcher(item.strip());
                    if (!literal.matches()) module.warn(Warning.DYNAMIC_CONFIGURATION, path);
                    else if (include) module.child(literal.group(2).replaceFirst("^:", "").replace(':', '/'), path);
                    else module.root(literal.group(2), root.group(1).equals("test") ? Scope.TEST : Scope.MAIN, path);
                }
            } else if (dep.matches()) {
                String value = unwrap(dep.group(2));
                if (value.startsWith("project(")) value = unwrap(value.substring(7));
                var literal = STRING.matcher(value);
                if (literal.matches()) module.dependencies.add(new Dependency(literal.group(2), dep.group(1), path));
                else module.warn(Warning.DYNAMIC_CONFIGURATION, path);
            } else if (!line.equals("mavenCentral()")) {
                module.warn(Warning.DYNAMIC_CONFIGURATION, path);
            }
        }
        if (comment || ignoredDepth > 0) module.warn(Warning.INVALID_DESCRIPTOR, path);
    }

    private static String unwrap(String value) {
        if ((value.startsWith("(") && value.endsWith(")")) || (value.startsWith("[") && value.endsWith("]")))
            return value.substring(1, value.length() - 1).strip();
        return value;
    }
}
