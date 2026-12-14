package br.com.bugdetective.sourceindex.domain.discovery;

import java.util.*;
import java.util.function.Function;

/** Entrada de uma única revisão. Não abre caminhos nem executa o projeto. */
public final class ProjectDiscovery {
    public enum Kind { MAVEN, GRADLE, ANT, ECLIPSE }
    public enum Scope { MAIN, TEST }
    public enum Warning {
        INVALID_PATH, INVALID_DESCRIPTOR, DYNAMIC_CONFIGURATION, JAVA_LEVEL_UNKNOWN,
        JAVA_LEVEL_CONFLICT, UNSUPPORTED_JAVA, MISSING_MODULE, ROOT_CONFLICT, UNCLASSIFIED_SOURCE
    }

    public record Finding(Warning code, String origin) {}
    public record Root(String path, Scope scope, String origin) {}
    public record Dependency(String notation, String scope, String origin) {}
    public record Module(String key, Set<Kind> kinds, String name, Integer javaLevel, List<String> levelOrigins,
                         List<Root> roots, List<Dependency> dependencies, List<String> declaredModules) {}
    public record Source(String path, String module, String root, Scope scope) {}
    public record Result(List<Module> modules, List<Source> sources, List<Finding> warnings) {
        public List<Source> production() {
            return sources.stream().filter(s -> s.scope() == Scope.MAIN).toList();
        }
    }

    /** Raízes relativas ao módulo. Uma lista explícita substitui as convenções. */
    public record Settings(Integer javaLevel, Map<String, Scope> roots) {
        public Settings {
            if (javaLevel != null && !LEVELS.contains(javaLevel)) throw new IllegalArgumentException("Nível Java inválido");
            if (roots != null) roots = Map.copyOf(roots);
        }
    }

    private static final Set<Integer> LEVELS = Set.of(8, 11, 17, 21);
    private static final Set<String> EXCLUDED = Set.of("build", "target", "out", "generated", "node_modules");
    private static final Map<String, Kind> DESCRIPTORS = Map.of(
            "pom.xml", Kind.MAVEN, "build.gradle", Kind.GRADLE, "build.gradle.kts", Kind.GRADLE,
            "settings.gradle", Kind.GRADLE, "settings.gradle.kts", Kind.GRADLE,
            "build.xml", Kind.ANT, ".project", Kind.ECLIPSE, ".classpath", Kind.ECLIPSE);

    public static boolean acceptsDirectory(String path) {
        return !path.equals(".") && safe(path, false);
    }

    public static boolean accepts(String path) {
        String file = leaf(path);
        return (DESCRIPTORS.containsKey(file) || file.endsWith(".java")) && safe(path, true);
    }

    public Result discover(Collection<String> paths, Function<String, String> descriptor,
                           Map<String, Settings> settings) {
        if (paths.size() > 100_000) throw new IllegalArgumentException("Limite de entradas excedido");
        var modules = new TreeMap<String, Draft>();
        var warnings = new LinkedHashSet<Finding>();
        var files = new TreeSet<String>();
        for (String path : new TreeSet<>(paths)) {
            String file = leaf(path);
            if (!accepts(path)) continue;
            if (file.endsWith(".java")) {
                files.add(path);
                continue;
            }
            var module = modules.computeIfAbsent(parent(path), k -> new Draft(k, warnings));
            var kind = DESCRIPTORS.get(file);
            module.kinds.add(kind);
            String text = descriptor.apply(path);
            if (text == null || text.length() > 512 * 1024) {
                module.warn(Warning.INVALID_DESCRIPTOR, path);
            } else if (kind == Kind.GRADLE) {
                GradleDescriptor.read(module, path, text);
            } else {
                XmlDescriptor.read(module, path, text);
            }
        }
        for (String key : new TreeSet<>(settings.keySet())) {
            if (!safe(key, false)) throw new IllegalArgumentException("Módulo inválido");
            modules.computeIfAbsent(key, k -> new Draft(k, warnings)).configure(settings.get(key));
        }
        for (String child : modules.values().stream().flatMap(m -> m.children.stream()).distinct().toList()) {
            if (modules.containsKey(child)) continue;
            String first = files.ceiling(child + "/");
            if (first != null && first.startsWith(child + "/")) modules.put(child, new Draft(child, warnings));
            else warnings.add(new Finding(Warning.MISSING_MODULE, child));
        }
        var sources = new ArrayList<Source>();
        for (String file : files) {
            String key = parent(file);
            while (!key.equals(".") && !modules.containsKey(key)) key = parent(key);
            modules.computeIfAbsent(key, k -> new Draft(k, warnings)).addSource(file, sources);
        }
        var results = modules.values().stream().map(Draft::freeze).toList();
        return new Result(results, List.copyOf(sources), List.copyOf(warnings));
    }

    static String leaf(String path) { return path.substring(path.lastIndexOf('/') + 1); }
    static String parent(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "." : path.substring(0, slash);
    }

    private static boolean safe(String path, boolean file) {
        if (!file && path.equals(".")) return true;
        if (path.length() > 4096 || path.contains("\\") || path.contains(":")
                || path.codePoints().anyMatch(Character::isISOControl)) return false;
        String[] parts = path.split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (file && i == parts.length - 1 && DESCRIPTORS.containsKey(part)) continue;
            if (part.isBlank() || part.startsWith(".") || EXCLUDED.contains(part)) return false;
        }
        return true;
    }

    static final class Draft {
        final String key;
        final Set<Finding> warnings;
        final EnumSet<Kind> kinds = EnumSet.noneOf(Kind.class);
        final Set<String> children = new TreeSet<>();
        final Set<Dependency> dependencies = new LinkedHashSet<>();
        final Map<String, Root> roots = new TreeMap<>();
        final Set<Integer> levels = new TreeSet<>();
        final Set<String> origins = new TreeSet<>();
        String name;
        boolean manualRoots;

        Draft(String key, Set<Finding> warnings) {
            this.key = key;
            this.warnings = warnings;
        }

        void warn(Warning code, String origin) { warnings.add(new Finding(code, origin)); }
        String full(String path) { return path.equals(".") ? key : key.equals(".") ? path : key + "/" + path; }

        void level(String value, String origin) {
            if (value == null || value.isBlank()) return;
            if (value.contains("$")) {
                warn(Warning.DYNAMIC_CONFIGURATION, origin);
                return;
            }
            String normalized = value.equals("1.8") ? "8" : value;
            if (!normalized.matches("[0-9]{1,2}")) {
                warn(Warning.UNSUPPORTED_JAVA, origin);
                return;
            }
            levels.add(Integer.parseInt(normalized));
            origins.add(origin);
        }

        boolean valid(String path, String origin) {
            if (path.contains("$")) warn(Warning.DYNAMIC_CONFIGURATION, origin);
            else if (!safe(path, false) || !safe(full(path), false)) warn(Warning.INVALID_PATH, origin);
            else return true;
            return false;
        }

        void child(String path, String origin) {
            if (!path.equals(".") && valid(path, origin)) children.add(full(path));
        }

        void root(String path, Scope scope, String origin) {
            if (!valid(path, origin)) return;
            String qualified = full(path);
            Root old = roots.putIfAbsent(qualified, new Root(qualified, scope, origin));
            if (old != null && old.scope() != scope) {
                warn(Warning.ROOT_CONFLICT, origin);
                roots.put(qualified, new Root(qualified, Scope.TEST, origin));
            }
        }

        void configure(Settings settings) {
            if (settings.javaLevel() != null) {
                levels.clear();
                origins.clear();
                level(settings.javaLevel().toString(), "manual");
            }
            if (settings.roots() != null) {
                manualRoots = true;
                roots.clear();
                new TreeMap<>(settings.roots()).forEach((path, scope) -> root(path, scope, "manual"));
            }
        }

        void addSource(String file, List<Source> sources) {
            String local = key.equals(".") ? file : file.substring(key.length() + 1);
            String dir = parent(file);
            while (!dir.equals(key) && !roots.containsKey(dir)) dir = parent(dir);
            Root root = roots.get(dir);
            if (local.startsWith("src/main/resources/") || local.startsWith("src/test/resources/")
                    || local.startsWith("src/resources/")) return;
            if (manualRoots && root != null && root.scope() == Scope.MAIN
                    && local.matches("(src/)?(tests?|integrationTest)/.*")) {
                warn(Warning.ROOT_CONFLICT, "manual");
                return;
            }
            if (!manualRoots) {
                String conventional = null;
                for (String prefix : List.of("src/main/java", "src/test/java", "src/test", "src/integrationTest", "src/tests", "src", "test", "tests")) {
                    if (local.startsWith(prefix + "/")) {
                        conventional = prefix;
                        break;
                    }
                }
                if (conventional == null && !local.contains("/")) conventional = ".";
                if (conventional == null && root != null && root.origin().equals("convention")) root = null;
                if (conventional != null && (root == null || root.scope() != Scope.TEST && full(conventional).length() > root.path().length())) {
                    Scope scope = conventional.startsWith("test") || conventional.startsWith("src/test") || conventional.equals("src/integrationTest")
                            ? Scope.TEST : Scope.MAIN;
                    root(conventional, scope, "convention");
                    root = roots.get(full(conventional));
                }
            }
            if (root == null) warn(Warning.UNCLASSIFIED_SOURCE, key);
            else sources.add(new Source(file, key, root.path(), root.scope()));
        }

        Module freeze() {
            Integer level = levels.size() == 1 ? levels.iterator().next() : null;
            if (levels.size() > 1) warn(Warning.JAVA_LEVEL_CONFLICT, key);
            if (level != null && !LEVELS.contains(level)) {
                warn(Warning.UNSUPPORTED_JAVA, key);
                level = null;
            }
            if (level == null) warn(Warning.JAVA_LEVEL_UNKNOWN, key);
            return new Module(key, Collections.unmodifiableSet(EnumSet.copyOf(kinds)), name, level,
                    List.copyOf(origins), List.copyOf(roots.values()), List.copyOf(dependencies), List.copyOf(children));
        }
    }
}
