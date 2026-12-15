package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.domain.model.SourceCalls;
import br.com.bugdetective.sourceindex.domain.model.SourceCalls.*;
import br.com.bugdetective.sourceindex.domain.model.SourceRange;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.ExplicitConstructorInvocationStmt;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static br.com.bugdetective.sourceindex.infrastructure.JavaTypeExtractor.range;

@Component
public final class JavaCallExtractor {
    private final JavaFlowExtractor flow;

    public JavaCallExtractor(JavaFlowExtractor flow) {
        this.flow = flow;
    }

    public SourceCalls extract(JavaSourceParser.Parsed parsed) {
        var collector = new Collector();
        var context = flow.extract(parsed, collector::visit);
        return new SourceCalls(context, collector.sites);
    }

    private static final class Collector {
        private final List<Site> sites = new ArrayList<>();
        private final ArrayDeque<Id> parents = new ArrayDeque<>();
        private final ArrayDeque<SourceRange> lambdas = new ArrayDeque<>();

        void visit(MethodId caller, Node node) {
            switch (node) {
                case LambdaExpr lambda -> lambdas.push(range(lambda.getBody()));
                case MethodCallExpr call -> add(caller, call, Kind.METHOD, call.getNameAsString(),
                        call.getScope().map(JavaCallExtractor::receiver).orElse(null), call.getArguments());
                case ObjectCreationExpr creation -> add(caller, creation, Kind.NEW, "<init>",
                        new Receiver(ReceiverKind.TYPE, creation.getType().asString(), range(creation.getType())),
                        creation.getArguments());
                case ExplicitConstructorInvocationStmt invocation -> add(caller, invocation,
                        invocation.isThis() ? Kind.THIS_CONSTRUCTOR : Kind.SUPER_CONSTRUCTOR, "<init>",
                        invocation.getExpression().map(JavaCallExtractor::receiver).orElse(null), invocation.getArguments());
                case MethodReferenceExpr ref -> {
                    boolean constructor = ref.getIdentifier().equals("new");
                    add(caller, ref, constructor ? Kind.CONSTRUCTOR_REFERENCE : Kind.METHOD_REFERENCE,
                            constructor ? "<init>" : ref.getIdentifier(), receiver(ref.getScope()), List.of());
                }
                default -> { }
            }
        }

        private void add(MethodId caller, Node node, Kind kind, String name, Receiver receiver, List<Expression> args) {
            var location = range(node);
            // A travessia em pré-ordem visita a expressão externa antes de seus argumentos e receptor.
            while (!parents.isEmpty() && (!parents.peek().caller().equals(caller)
                    || !parents.peek().range().contains(location))) parents.pop();
            while (!lambdas.isEmpty() && !lambdas.peek().contains(location)) lambdas.pop();
            var id = new Id(caller, location);
            var arguments = args.stream().map(arg -> new Argument(range(arg), knownType(arg))).toList();
            sites.add(new Site(id, kind, name, receiver, arguments, parents.peek(), lambdas.peek()));
            parents.push(id);
        }
    }

    private static Receiver receiver(Expression expression) {
        var position = range(expression);
        return switch (expression) {
            case ThisExpr e -> new Receiver(ReceiverKind.THIS, "this", position);
            case SuperExpr e -> new Receiver(ReceiverKind.SUPER, "super", position);
            case TypeExpr e -> new Receiver(ReceiverKind.TYPE, e.getType().asString(), position);
            case NameExpr e -> new Receiver(ReceiverKind.NAME, e.getNameAsString(), position);
            case FieldAccessExpr e -> fieldReceiver(e, position);
            default -> new Receiver(ReceiverKind.EXPRESSION, null, position);
        };
    }

    // Reconstruir apenas cadeias de identificadores, sem copiar expressões ou literais.
    private static Receiver fieldReceiver(FieldAccessExpr field, SourceRange position) {
        var names = new ArrayDeque<String>();
        Expression root = field;
        while (root instanceof FieldAccessExpr part) {
            names.push(part.getNameAsString());
            root = part.getScope();
        }
        if (root instanceof NameExpr name) names.push(name.getNameAsString());
        else if (root instanceof ThisExpr) names.push("this");
        else if (root instanceof SuperExpr) names.push("super");
        else return new Receiver(ReceiverKind.EXPRESSION, null, position);
        return new Receiver(ReceiverKind.NAME, String.join(".", names), position);
    }

    private static String knownType(Expression arg) {
        return switch (arg) {
            case BooleanLiteralExpr e -> "boolean";
            case CharLiteralExpr e -> "char";
            case IntegerLiteralExpr e -> "int";
            case LongLiteralExpr e -> "long";
            case DoubleLiteralExpr e -> e.getValue().endsWith("f") || e.getValue().endsWith("F") ? "float" : "double";
            case StringLiteralExpr e -> "java.lang.String";
            case TextBlockLiteralExpr e -> "java.lang.String";
            case CastExpr e -> e.getType().asString();
            case ObjectCreationExpr e -> e.getType().asString();
            default -> null;
        };
    }
}
