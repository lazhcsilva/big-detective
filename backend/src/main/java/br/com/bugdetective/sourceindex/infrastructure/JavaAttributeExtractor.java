package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.sourceindex.domain.model.SourceAttributes;
import br.com.bugdetective.sourceindex.domain.model.SourceAttributes.*;
import br.com.bugdetective.sourceindex.domain.model.SourceMethods.Method;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodId;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeId;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.javaparser.ast.nodeTypes.NodeWithModifiers;
import org.springframework.stereotype.Component;

import java.util.*;

import static br.com.bugdetective.sourceindex.infrastructure.JavaTypeExtractor.range;

@Component
public final class JavaAttributeExtractor {
    private final JavaMethodExtractor methods;

    public JavaAttributeExtractor(JavaMethodExtractor methods) {
        this.methods = methods;
    }

    public SourceAttributes extract(JavaSourceParser.Parsed parsed) {
        return extract(parsed, (node, owner, method) -> {});
    }

    SourceAttributes extract(JavaSourceParser.Parsed parsed, JavaMethodExtractor.MemberVisitor visitor) {
        var imports = new HashMap<String, String>();
        for (var item : parsed.ast().getImports()) {
            if (item.isAsterisk() || item.isStatic()) continue;
            String name = item.getNameAsString();
            imports.merge(name.substring(name.lastIndexOf('.') + 1), name, (a, b) -> a.equals(b) ? a : "");
        }
        var catalog = new Catalog(imports, new ArrayList<>());
        var declarations = methods.extract(parsed, (node, owner, method) -> {
            catalog.visit(node, owner.id(), method);
            visitor.visit(node, owner, method);
        });
        return new SourceAttributes(declarations, catalog.sites());
    }

    private record Catalog(Map<String, String> imports, List<Site> sites) {
        void visit(Node node, TypeId owner, Method method) {
            if (node instanceof TypeDeclaration<?> type) {
                add(owner, Target.TYPE, type.getNameAsString(), null, null, null, type, type);
                if (type instanceof RecordDeclaration record) {
                    parameters(record.getParameters(), owner, null, Target.RECORD_COMPONENT);
                }
            } else if (node instanceof FieldDeclaration field) {
                for (var variable : field.getVariables()) {
                    add(owner, Target.FIELD, variable.getNameAsString(), variable.getType().asString(),
                            null, null, field, variable.getName());
                }
            } else if (method != null) {
                var symbol = method.symbol();
                var target = method.returnType() == null ? Target.CONSTRUCTOR : Target.METHOD;
                var id = symbol.id();
                add(owner, target, symbol.name(), method.returnType(), id, null, node, node);
                if (node instanceof CallableDeclaration<?> callable) {
                    parameters(callable.getParameters(), owner, id, Target.PARAMETER);
                } else if (node instanceof CompactConstructorDeclaration compact) {
                    var record = (RecordDeclaration) compact.getParentNode().orElseThrow();
                    parameters(record.getParameters(), owner, id, Target.PARAMETER);
                }
            }
        }

        private void parameters(List<Parameter> params, TypeId owner, MethodId id, Target target) {
            for (int i = 0; i < params.size(); i++) {
                var p = params.get(i);
                String type = p.getType().asString() + (p.isVarArgs() ? "..." : "");
                add(owner, target, p.getNameAsString(), type, id, i, p, p.getName());
            }
        }

        private void add(TypeId owner, Target target, String name, String type, MethodId method, Integer position,
                         Node declaration, Node location) {
            var annotations = ((NodeWithAnnotations<?>) declaration).getAnnotations().stream().map(a -> {
                String written = a.getNameAsString();
                String qualified = written.contains(".") ? written : imports.get(written);
                return new AnnotationUse(written, "".equals(qualified) ? null : qualified, range(a));
            }).toList();
            var modifiers = ((NodeWithModifiers<?>) declaration).getModifiers().stream()
                    .map(m -> m.getKeyword().asString()).toList();
            sites.add(new Site(owner, target, name, type, method, position, range(location), modifiers, annotations));
        }
    }
}
