package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.domain.model.SourceMethods;
import br.com.bugdetective.sourceindex.domain.model.SourceMethods.*;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeKind;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.type.Type;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import static br.com.bugdetective.sourceindex.infrastructure.JavaTypeExtractor.range;

@Component
public final class JavaMethodExtractor {
    private final JavaTypeExtractor types;

    public JavaMethodExtractor(JavaTypeExtractor types) {
        this.types = types;
    }

    public SourceMethods extract(JavaSourceParser.Parsed parsed) {
        return extract(parsed, (node, owner, method) -> {});
    }

    interface MemberVisitor {
        void visit(Node node, SourceSymbols.TypeDeclaration owner, Method method);
    }

    SourceMethods extract(JavaSourceParser.Parsed parsed, MemberVisitor visitor) {
        var methods = new ArrayList<Method>();
        var declarations = types.extract(parsed, (node, owner) -> {
            Method method = extractMember(node, owner);
            if (method != null) methods.add(method);
            visitor.visit(node, owner, method);
        });
        return new SourceMethods(declarations, methods);
    }

    private Method extractMember(Node node, SourceSymbols.TypeDeclaration owner) {
        String name = "<init>";
        String result = null;
        BlockStmt body;
        List<Parameter> parameters;
        List<com.github.javaparser.ast.type.TypeParameter> generics;
        if (node instanceof MethodDeclaration method) {
            name = method.getNameAsString();
            result = method.getType().asString();
            body = method.getBody().orElse(null);
            parameters = method.getParameters();
            generics = method.getTypeParameters();
        } else if (node instanceof ConstructorDeclaration constructor) {
            body = constructor.getBody();
            parameters = constructor.getParameters();
            generics = constructor.getTypeParameters();
        } else if (node instanceof CompactConstructorDeclaration compact) {
            body = compact.getBody();
            parameters = ((RecordDeclaration) compact.getParentNode().orElseThrow()).getParameters();
            generics = compact.getTypeParameters();
        } else if (node instanceof AnnotationMemberDeclaration member) {
            name = member.getNameAsString();
            result = member.getType().asString();
            body = null;
            parameters = List.of();
            generics = List.of();
        } else {
            return null;
        }
        var modifiers = ((NodeWithModifiers<?>) node).getModifiers().stream()
                .map(Modifier::getKeyword).map(Modifier.Keyword::asString).toList();
        var symbol = new SourceSymbols.MethodDeclaration(owner.id(), name,
                parameters.stream().map(JavaMethodExtractor::parameter).toList(),
                range(node), body == null ? null : range(body));
        var args = parameters.stream()
                .map(p -> new Argument(p.getNameAsString(), p.isVarArgs(), p.isFinal())).toList();
        var typeParameters = generics.stream().map(t -> new TypeParameter(t.getNameAsString(),
                t.getTypeBound().stream().map(Type::asString).toList())).toList();
        return new Method(symbol, visibility(owner.kind(), modifiers, result == null), modifiers, result, args, typeParameters);
    }

    private static SourceSymbols.Parameter parameter(Parameter parameter) {
        Type type = parameter.getType();
        String declared = type.asString() + (parameter.isVarArgs() ? "..." : "");
        // Não resolver nomes simples ou apagar variáveis de tipo sem evidência semântica.
        return new SourceSymbols.Parameter(declared, type.getElementType().isPrimitiveType() ? declared : null);
    }

    private static Visibility visibility(TypeKind owner, List<String> modifiers, boolean constructor) {
        if (modifiers.contains("private")) return Visibility.PRIVATE;
        if (modifiers.contains("protected")) return Visibility.PROTECTED;
        if (modifiers.contains("public") || owner == TypeKind.INTERFACE || owner == TypeKind.ANNOTATION)
            return Visibility.PUBLIC;
        if (constructor && owner == TypeKind.ENUM) return Visibility.PRIVATE;
        return Visibility.PACKAGE_PRIVATE;
    }
}
