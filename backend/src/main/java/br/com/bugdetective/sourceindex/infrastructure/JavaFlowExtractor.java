package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.domain.model.SourceFlow;
import br.com.bugdetective.sourceindex.domain.model.SourceFlow.*;
import br.com.bugdetective.sourceindex.domain.model.SourceRange;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.*;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static br.com.bugdetective.sourceindex.infrastructure.JavaTypeExtractor.range;

@Component
public final class JavaFlowExtractor {
    private final JavaAttributeExtractor attributes;

    public JavaFlowExtractor(JavaAttributeExtractor attributes) {
        this.attributes = attributes;
    }

    public SourceFlow extract(JavaSourceParser.Parsed parsed) {
        return extract(parsed, (method, node) -> {});
    }

    SourceFlow extract(JavaSourceParser.Parsed parsed, BiConsumer<MethodId, Node> visitor) {
        var bodies = new ArrayList<Body>();
        var catalog = attributes.extract(parsed, (node, owner, method) -> {
            if (method == null || method.symbol().body() == null) return;
            for (Node child : node.getChildNodes()) {
                if (child instanceof BlockStmt block)
                    bodies.add(new Collector().collect(method.symbol().id(), block, visitor));
            }
        });
        return new SourceFlow(catalog, bodies);
    }

    private static final class Collector {
        private final List<Region> regions = new ArrayList<>();

        Body collect(MethodId method, BlockStmt block, BiConsumer<MethodId, Node> visitor) {
            var excluded = new ArrayList<SourceRange>();
            var pending = new ArrayDeque<Node>();
            pending.push(block);
            while (!pending.isEmpty()) {
                Node node = pending.pop();
                if (node instanceof BodyDeclaration<?>) {
                    // Não atribuir ao método externo os membros de classes locais ou anônimas.
                    excluded.add(range(node));
                    continue;
                }
                visitor.accept(method, node);
                inspect(node);
                for (var child : node.getChildNodes().reversed()) pending.push(child);
            }
            return new Body(method, range(block), regions, excluded);
        }

        private void add(Kind kind, Part part, Node construct, Node section, Node guard) {
            regions.add(new Region(kind, part, range(construct), range(section), guard == null ? null : range(guard)));
        }

        private void branches(Kind kind, Node node, Node condition, Node yes, Node no) {
            add(kind, Part.CONDITION, node, condition, null);
            add(kind, Part.THEN, node, yes, condition);
            if (no != null) add(kind, Part.ELSE, node, no, condition);
        }

        private void loop(Kind kind, Node node, Node condition, Node body) {
            if (condition != null) add(kind, Part.CONDITION, node, condition, null);
            add(kind, Part.BODY, node, body, condition);
        }

        private void selection(Node node, Expression selector, List<SwitchEntry> entries) {
            add(Kind.SWITCH, Part.SELECTOR, node, selector, null);
            for (var entry : entries) {
                add(entry.getLabels().isEmpty() ? Kind.DEFAULT : Kind.CASE, Part.BRANCH, node, entry, selector);
                entry.getGuard().ifPresent(g -> {
                    add(Kind.CASE, Part.CONDITION, entry, g, null);
                    entry.getStatements().forEach(s -> add(Kind.CASE, Part.BODY, entry, s, g));
                });
            }
        }

        private void inspect(Node node) {
            switch (node) {
                case IfStmt s -> branches(Kind.IF, s, s.getCondition(), s.getThenStmt(), s.getElseStmt().orElse(null));
                case ConditionalExpr e -> branches(Kind.TERNARY, e, e.getCondition(), e.getThenExpr(), e.getElseExpr());
                case BinaryExpr e -> {
                    if (e.getOperator() == BinaryExpr.Operator.AND || e.getOperator() == BinaryExpr.Operator.OR)
                        add(e.getOperator() == BinaryExpr.Operator.AND ? Kind.AND : Kind.OR,
                                Part.RIGHT, e, e.getRight(), e.getLeft());
                }
                case SwitchStmt s -> selection(s, s.getSelector(), s.getEntries());
                case SwitchExpr e -> selection(e, e.getSelector(), e.getEntries());
                case ForStmt s -> {
                    s.getInitialization().forEach(i -> add(Kind.FOR, Part.INIT, s, i, null));
                    loop(Kind.FOR, s, s.getCompare().orElse(null), s.getBody());
                    s.getUpdate().forEach(u -> add(Kind.FOR, Part.UPDATE, s, u, s.getCompare().orElse(null)));
                }
                case ForEachStmt s -> {
                    add(Kind.FOR_EACH, Part.ITERABLE, s, s.getIterable(), null);
                    add(Kind.FOR_EACH, Part.BODY, s, s.getBody(), s.getIterable());
                }
                case WhileStmt s -> loop(Kind.WHILE, s, s.getCondition(), s.getBody());
                case DoStmt s -> {
                    // A primeira iteração ocorre antes de avaliar a condição.
                    add(Kind.DO_WHILE, Part.BODY, s, s.getBody(), null);
                    add(Kind.DO_WHILE, Part.CONDITION, s, s.getCondition(), null);
                }
                case TryStmt s -> {
                    s.getResources().forEach(r -> add(Kind.TRY, Part.RESOURCE, s, r, null));
                    add(Kind.TRY, Part.BODY, s, s.getTryBlock(), null);
                    for (var c : s.getCatchClauses()) add(Kind.CATCH, Part.BODY, s, c.getBody(), c.getParameter());
                    s.getFinallyBlock().ifPresent(b -> add(Kind.FINALLY, Part.BODY, s, b, null));
                }
                case ThrowStmt s -> add(Kind.THROW, Part.STATEMENT, s, s, null);
                case ReturnStmt s -> add(Kind.RETURN, Part.STATEMENT, s, s, null);
                case YieldStmt s -> add(Kind.YIELD, Part.STATEMENT, s, s, null);
                case LambdaExpr e -> add(Kind.LAMBDA, Part.BODY, e, e.getBody(), null);
                case MethodReferenceExpr e -> add(Kind.METHOD_REFERENCE, Part.EXPRESSION, e, e, null);
                default -> { }
            }
        }
    }
}
