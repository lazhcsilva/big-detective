package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.Scope;
import br.com.bugdetective.sourceindex.domain.model.*;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.*;
import br.com.bugdetective.sourceindex.infrastructure.JavaSourceParser.Parsed;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.CompactConstructorDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.ExplicitConstructorInvocationStmt;
import com.github.javaparser.resolution.declarations.ResolvedMethodLikeDeclaration;
import com.github.javaparser.resolution.types.ResolvedType;
import com.github.javaparser.resolution.types.ResolvedReferenceType;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.reflectionmodel.ReflectionFactory;
import com.github.javaparser.symbolsolver.resolution.typesolvers.MemoryTypeSolver;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.CancellationException;

import static br.com.bugdetective.sourceindex.domain.model.MethodResolution.State.*;
import static br.com.bugdetective.sourceindex.infrastructure.JavaTypeExtractor.range;

@Component
public final class JavaSymbolResolver {
    private final JavaCallExtractor extractor;

    public JavaSymbolResolver(JavaCallExtractor extractor) {
        this.extractor = extractor;
    }

    /** A lista fechada evita carregar classes indicadas pelo conteúdo analisado. */
    private static final List<Class<?>> PLATFORM = List.of(Object.class, String.class, Number.class,
            Boolean.class, Byte.class, Short.class, Integer.class, Long.class, Float.class, Double.class,
            Character.class, CharSequence.class, Comparable.class, Iterable.class, Collection.class,
            List.class, Set.class, Map.class, Optional.class, Record.class, Enum.class);

    public record ScopeConfig(ModuleId module, Set<ModuleId> dependencies, Set<String> platformTypes) {
        public ScopeConfig {
            dependencies = Set.copyOf(dependencies);
            platformTypes = Set.copyOf(platformTypes);
            for (var dependency : dependencies)
                if (!module.indexId().equals(dependency.indexId()))
                    throw new IllegalArgumentException("Dependência de outro índice");
        }
    }

    public SourceResolutions resolve(ScopeConfig scope, Parsed origin, List<Parsed> available) {
        if (!scope.module().equals(origin.file().module())) throw new IllegalArgumentException("Origem fora do módulo");
        var session = new Session(scope);
        session.add(origin);
        for (Parsed unit : available) {
            var file = unit.file();
            if (!file.module().indexId().equals(scope.module().indexId()))
                throw new IllegalArgumentException("Unidade de outro índice");
            boolean local = file.module().equals(scope.module());
            if (!local && !scope.dependencies().contains(file.module())) continue;
            if (file.scope() == Scope.TEST && (!local || origin.file().scope() != Scope.TEST)) continue;
            session.add(unit);
        }
        return session.resolve(origin.file());
    }

    private record Unit(Parsed parsed, SourceCalls calls, Map<SourceRange, Node> nodes) {}
    private record Target(SourceMethods.Method method, MethodId id, List<ResolvedType> parameters) {}

    private final class Session {
        private final MemoryTypeSolver solver = new MemoryTypeSolver();
        private final JavaSymbolSolver symbols = new JavaSymbolSolver(solver);
        private final Map<FileId, Unit> units = new LinkedHashMap<>();
        private final Map<String, List<TypeDeclaration<?>>> types = new TreeMap<>();
        private final Map<TypeId, String> names = new HashMap<>();
        private final Map<MethodId, MethodId> canonical = new HashMap<>();
        private final Map<String, List<Target>> targets = new HashMap<>();
        private final UUID index;

        Session(ScopeConfig scope) {
            index = scope.module().indexId();
            for (var type : PLATFORM) {
                if (scope.platformTypes().contains(type.getName()))
                    solver.addDeclaration(type.getName(), ReflectionFactory.typeDeclarationFor(type, solver));
            }
        }

        void add(Parsed input) {
            check();
            var previous = units.get(input.file());
            if (previous != null) {
                if (!previous.parsed().sha256().equals(input.sha256()) || previous.parsed().javaLevel() != input.javaLevel())
                    throw new IllegalArgumentException("Versões conflitantes do mesmo arquivo");
                return;
            }
            // O solver e seus caches de nós pertencem exclusivamente a este escopo.
            var parsed = new Parsed(input.file(), input.javaLevel(), input.sha256(), input.ast().clone());
            symbols.inject(parsed.ast());
            var calls = extractor.extract(parsed);
            var nodes = new HashMap<SourceRange, Node>();
            parsed.ast().walk(node -> {
                if (node instanceof TypeDeclaration<?> || node instanceof com.github.javaparser.ast.body.CallableDeclaration<?>
                        || node instanceof CompactConstructorDeclaration || node instanceof MethodCallExpr
                        || node instanceof ObjectCreationExpr || node instanceof ExplicitConstructorInvocationStmt
                        || node instanceof MethodReferenceExpr) nodes.put(range(node), node);
            });
            for (var type : calls.flow().attributes().methods().types().types()) {
                var symbol = type.symbol();
                names.put(symbol.id(), symbol.qualifiedName());
                if (nodes.get(symbol.declaration()) instanceof TypeDeclaration<?> node)
                    types.computeIfAbsent(symbol.qualifiedName(), ignored -> new ArrayList<>()).add(node);
            }
            units.put(input.file(), new Unit(parsed, calls, nodes));
        }

        SourceResolutions resolve(FileId file) {
            var facade = JavaParserFacade.get(solver);
            types.forEach((name, matches) -> {
                if (matches.size() == 1 && !name.startsWith("java."))
                    solver.addDeclaration(name, facade.getTypeDeclaration(matches.getFirst()));
            });
            for (var unit : units.values()) {
                check();
                for (var method : unit.calls().flow().attributes().methods().methods()) {
                    var symbol = method.symbol();
                    var target = target(method, unit.nodes().get(symbol.declaration()));
                    targets.computeIfAbsent(names.get(symbol.owner()) + "#" + symbol.name(),
                            ignored -> new ArrayList<>()).add(target);
                }
            }
            Unit unit = units.get(file);
            var bindings = new ArrayList<SourceResolutions.Binding>();
            for (var site : unit.calls().sites()) {
                check();
                var resolution = bind(site, unit.nodes().get(site.id().range()));
                bindings.add(new SourceResolutions.Binding(site.id(), resolution));
            }
            return new SourceResolutions(unit.calls(), canonical, bindings);
        }

        private Target target(SourceMethods.Method method, Node node) {
            var symbol = method.symbol();
            try {
                ResolvedMethodLikeDeclaration declaration = switch (node) {
                    case com.github.javaparser.ast.body.MethodDeclaration m -> m.resolve();
                    case ConstructorDeclaration c -> c.resolve();
                    case CompactConstructorDeclaration c -> c.resolve();
                    case null, default -> null;
                };
                if (declaration != null && declaration.getNumberOfParams() == symbol.parameters().size()) {
                    var parameters = declaration.formalParameterTypes();
                    var erased = parameters.stream().map(t -> t.erasure().describe()).toList();
                    var id = new MethodId(symbol.owner(), new Signature(symbol.name(), erased));
                    canonical.put(symbol.id(), id);
                    return new Target(method, id, parameters);
                }
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (RuntimeException | StackOverflowError incomplete) {
                // Conservar a identidade provisória quando faltar um tipo da assinatura.
            }
            return new Target(method, symbol.id(), null);
        }

        private MethodResolution bind(SourceCalls.Site site, Node node) {
            try {
                return resolveSite(site, node);
            } catch (UnsolvedSymbolException missing) {
                return missing("MISSING_DEPENDENCY");
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (RuntimeException | StackOverflowError incomplete) {
                return missing("UNRESOLVED_SYMBOL");
            }
        }

        private MethodResolution missing(String code) {
            return new MethodResolution(index, UNRESOLVED, List.of(), code);
        }

        private MethodResolution resolveSite(SourceCalls.Site site, Node node) {
            String owner;
            ResolvedReferenceType receiver = null;
            boolean staticOnly = false;
            List<Expression> arguments;
            switch (node) {
                case MethodCallExpr call -> {
                    arguments = call.getArguments();
                    if (call.getScope().isEmpty()) {
                        owner = names.get(site.id().caller().owner());
                        if (!targets.containsKey(owner + "#" + site.name()))
                            owner = call.resolve().declaringType().getQualifiedName();
                    } else {
                        var scope = call.getScope().orElseThrow();
                        if (scope instanceof NameExpr name)
                            staticOnly = !JavaParserFacade.get(solver).solve(name).isSolved();
                        try {
                            receiver = scope.calculateResolvedType().asReferenceType();
                            owner = receiver.getQualifiedName();
                        } catch (CancellationException cancelled) {
                            throw cancelled;
                        } catch (RuntimeException unknown) {
                            String duplicate = duplicateReceiver(call.getScope().get());
                            owner = duplicate != null ? duplicate : call.resolve().declaringType().getQualifiedName();
                        }
                    }
                }
                case ObjectCreationExpr creation -> {
                    receiver = creation.getType().resolve().asReferenceType();
                    owner = receiver.getQualifiedName();
                    arguments = creation.getArguments();
                }
                case ExplicitConstructorInvocationStmt invocation -> {
                    owner = invocation.isThis() ? names.get(site.id().caller().owner())
                            : invocation.resolve().declaringType().getQualifiedName();
                    arguments = invocation.getArguments();
                }
                case MethodReferenceExpr ref -> {
                    if (site.kind() == SourceCalls.Kind.CONSTRUCTOR_REFERENCE) return missing("UNRESOLVED_SYMBOL");
                    owner = ref.resolve().declaringType().getQualifiedName();
                    arguments = List.of();
                }
                default -> { return missing("UNRESOLVED_SYMBOL"); }
            }
            var options = targets.getOrDefault(owner + "#" + site.name(), List.of());
            if (options.isEmpty()) return missing(types.containsKey(owner) ? "UNRESOLVED_SYMBOL" : "MISSING_DEPENDENCY");
            var caller = site.id().caller().owner();
            var visible = options.stream().filter(t -> accessible(caller, t)).toList();
            if (visible.isEmpty()) return missing("UNRESOLVED_SYMBOL");
            var actual = new ArrayList<ResolvedType>();
            for (Expression arg : arguments) {
                try {
                    actual.add(arg.calculateResolvedType());
                } catch (RuntimeException unavailable) {
                    actual.add(null);
                }
            }
            var matches = new ArrayList<OverloadMatcher.Match>();
            for (var target : visible) {
                if (staticOnly && !target.method().modifiers().contains("static")) continue;
                if (site.reference()) {
                    matches.add(OverloadMatcher.Match.unknown(target.id()));
                    continue;
                }
                var formal = target.parameters();
                if (receiver != null && formal != null && !receiver.typeParametersValues().isEmpty()) {
                    var substitutions = receiver.typeParametersMap();
                    formal = formal.stream().map(substitutions::replaceAll).toList();
                }
                OverloadMatcher.match(target.id(), formal, target.method(), actual).ifPresent(matches::add);
            }
            return OverloadMatcher.choose(index, matches, types.get(owner).size() > 1);
        }

        // Tipos homônimos não entram no solver. Recuperar somente o nome declarado
        // de uma variável identificada lexicalmente, sem escolher um dos módulos.
        private String duplicateReceiver(Expression scope) {
            if (!(scope instanceof NameExpr name)) return null;
            Node source = name.resolve().toAst().orElse(null);
            Type declared = switch (source) {
                case FieldDeclaration field -> field.getVariables().stream()
                        .filter(v -> v.getNameAsString().equals(name.getNameAsString()))
                        .map(VariableDeclarator::getType).findFirst().orElse(null);
                case VariableDeclarator variable -> variable.getType();
                case Parameter parameter -> parameter.getType();
                case null, default -> null;
            };
            if (declared == null || !declared.isClassOrInterfaceType()) return null;
            var unit = source.findCompilationUnit().orElseThrow();
            String simple = declared.asClassOrInterfaceType().getNameWithScope();
            String qualified = simple;
            if (!simple.contains(".")) {
                var imports = unit.getImports().stream().filter(i -> !i.isStatic() && !i.isAsterisk())
                        .map(i -> i.getNameAsString()).filter(n -> n.endsWith("." + simple)).distinct().toList();
                if (imports.size() > 1) return null;
                qualified = imports.isEmpty() ? unit.getPackageDeclaration()
                        .map(p -> p.getNameAsString() + "." + simple).orElse(simple) : imports.getFirst();
            }
            return types.getOrDefault(qualified, List.of()).size() > 1 ? qualified : null;
        }

        private boolean accessible(TypeId caller, Target target) {
            var owner = target.id().owner();
            if (caller.equals(owner)) return true;
            return switch (target.method().visibility()) {
                case PUBLIC -> true;
                case PRIVATE -> false;
                default -> units.get(caller.file()).calls().flow().attributes().methods().types().packageName()
                        .equals(units.get(owner.file()).calls().flow().attributes().methods().types().packageName());
            };
        }
    }

    private static void check() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("INTERRUPTED");
    }
}
