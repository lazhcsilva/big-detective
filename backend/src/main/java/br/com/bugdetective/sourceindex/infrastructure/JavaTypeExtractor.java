package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.domain.model.SourceRange;
import br.com.bugdetective.sourceindex.domain.model.SourceRange.Position;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeDeclaration;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeId;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeKind;
import br.com.bugdetective.sourceindex.domain.model.SourceTypes;
import br.com.bugdetective.sourceindex.domain.model.SourceTypes.*;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.EnumConstantDeclaration;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithExtends;
import com.github.javaparser.ast.nodeTypes.NodeWithImplements;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.BiConsumer;

@Component
public final class JavaTypeExtractor {
    public SourceTypes extract(JavaSourceParser.Parsed parsed) {
        return extract(parsed, (node, owner) -> {});
    }

    SourceTypes extract(JavaSourceParser.Parsed parsed, BiConsumer<Node, TypeDeclaration> member) {
        var ast = parsed.ast();
        String pkg = ast.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");
        var imports = ast.getImports().stream()
                .map(i -> new Import(i.getNameAsString(), i.isStatic(), i.isAsterisk(), range(i))).toList();
        var owners = new IdentityHashMap<Node, TypeDeclaration>();
        var types = new ArrayList<DeclaredType>();
        var locals = new ArrayList<LocalType>();

        // Na pré-ordem, o tipo externo já foi identificado ao visitar seus membros.
        ast.walk(Node.TreeTraversal.PREORDER, node -> {
            if (node instanceof com.github.javaparser.ast.body.TypeDeclaration<?> type) {
                Node parent = type.getParentNode().orElseThrow();
                TypeDeclaration owner = owners.get(parent);
                String name = type.getNameAsString();
                if (owner == null && !(parent instanceof CompilationUnit)) {
                    locals.add(new LocalType(name, range(type)));
                    return;
                }
                String qualified = owner == null ? (pkg.isEmpty() ? name : pkg + "." + name)
                        : owner.qualifiedName() + "." + name;
                String binary = owner == null ? qualified : owner.id().binaryName() + "$" + name;
                var declaration = new TypeDeclaration(new TypeId(parsed.file(), binary), kind(type), qualified, range(type));
                owners.put(type, declaration);
                member.accept(type, declaration);
                types.add(new DeclaredType(declaration, owner == null ? null : owner.id(), supertypes(type)));
            } else if (node instanceof ObjectCreationExpr creation && creation.getAnonymousClassBody().isPresent()
                    || node instanceof EnumConstantDeclaration constant && !constant.getClassBody().isEmpty()) {
                locals.add(new LocalType(null, range(node)));
            } else if (node instanceof com.github.javaparser.ast.body.BodyDeclaration<?>) {
                var owner = owners.get(node.getParentNode().orElse(null));
                if (owner != null) member.accept(node, owner);
            }
        });
        return new SourceTypes(parsed.file(), pkg, imports, types, locals);
    }

    private static TypeKind kind(com.github.javaparser.ast.body.TypeDeclaration<?> type) {
        if (type.isClassOrInterfaceDeclaration())
            return type.asClassOrInterfaceDeclaration().isInterface() ? TypeKind.INTERFACE : TypeKind.CLASS;
        if (type.isRecordDeclaration()) return TypeKind.RECORD;
        if (type.isEnumDeclaration()) return TypeKind.ENUM;
        if (type.isAnnotationDeclaration()) return TypeKind.ANNOTATION;
        throw new IllegalArgumentException("Declaração de tipo desconhecida");
    }

    private static List<Supertype> supertypes(Node type) {
        var result = new ArrayList<Supertype>();
        if (type instanceof NodeWithExtends<?> extended)
            extended.getExtendedTypes().forEach(t -> result.add(new Supertype(Relation.EXTENDS, t.asString(), range(t))));
        if (type instanceof NodeWithImplements<?> implemented)
            implemented.getImplementedTypes().forEach(t -> result.add(new Supertype(Relation.IMPLEMENTS, t.asString(), range(t))));
        return result;
    }

    static SourceRange range(Node node) {
        var r = node.getRange().orElseThrow(() -> new IllegalArgumentException("Nó sem posição"));
        return new SourceRange(new Position(r.begin.line, r.begin.column), new Position(r.end.line, r.end.column));
    }
}
