package br.com.bugdetective.sourceindex.domain.model;

import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class SourceSymbols {
    private SourceSymbols() {}

    public enum TypeKind { CLASS, INTERFACE, ENUM, RECORD, ANNOTATION }

    public record ModuleId(UUID indexId, String key) {
        public ModuleId {
            Objects.requireNonNull(indexId);
            if (!key.equals(".") && !ProjectDiscovery.acceptsDirectory(key))
                throw new IllegalArgumentException("Módulo inválido");
        }
    }

    public record FileId(ModuleId module, ProjectDiscovery.Scope scope, String path) {
        public FileId {
            Objects.requireNonNull(scope);
            if (!path.endsWith(".java") || !ProjectDiscovery.accepts(path)
                    || (!module.key().equals(".") && !path.startsWith(module.key() + "/")))
                throw new IllegalArgumentException("Arquivo fora do módulo");
        }

        public static FileId from(UUID indexId, ProjectDiscovery.Source source) {
            return new FileId(new ModuleId(indexId, source.module()), source.scope(), source.path());
        }
    }

    public record TypeId(FileId file, String binaryName) {
        public TypeId {
            Objects.requireNonNull(file);
            requireName(binaryName);
        }
    }

    public record TypeDeclaration(TypeId id, TypeKind kind, String qualifiedName, SourceRange declaration) {
        public TypeDeclaration {
            Objects.requireNonNull(id);
            Objects.requireNonNull(kind);
            requireName(qualifiedName);
            Objects.requireNonNull(declaration);
        }
    }

    /** O chamador fornece o tipo apagado somente quando comprovado. null mantém a assinatura provisória. */
    public record Parameter(String declaredType, String erasedType) {
        public Parameter {
            requireName(declaredType);
            if (erasedType != null) {
                erasedType = erasedType.strip();
                if (erasedType.endsWith("...")) erasedType = erasedType.substring(0, erasedType.length() - 3) + "[]";
                if (declaredType.stripTrailing().endsWith("...") && !erasedType.endsWith("[]"))
                    throw new IllegalArgumentException("Varargs exige tipo de array");
                validateErased(erasedType);
            }
        }
    }

    public sealed interface MethodKey permits Signature, Provisional {}

    public record Signature(String name, List<String> parameterTypes) implements MethodKey {
        public Signature {
            requireName(name);
            parameterTypes = List.copyOf(parameterTypes);
            parameterTypes.forEach(SourceSymbols::validateErased);
        }
    }

    public record Provisional(SourceRange.Position start) implements MethodKey {
        public Provisional { Objects.requireNonNull(start); }
    }

    public record MethodId(TypeId owner, MethodKey key) {
        public MethodId {
            Objects.requireNonNull(owner);
            Objects.requireNonNull(key);
        }

        public Optional<String> canonicalSignature() {
            if (!(key instanceof Signature signature)) return Optional.empty();
            return Optional.of(owner.binaryName() + "#" + signature.name()
                    + "(" + String.join(",", signature.parameterTypes()) + ")");
        }
    }

    /** Construtores usam <init>. Métodos abstratos podem omitir o corpo. */
    public record MethodDeclaration(TypeId owner, String name, List<Parameter> parameters,
                                    SourceRange declaration, SourceRange body) {
        public MethodDeclaration {
            Objects.requireNonNull(owner);
            requireName(name);
            parameters = List.copyOf(parameters);
            Objects.requireNonNull(declaration);
            if (body != null && !declaration.contains(body))
                throw new IllegalArgumentException("Corpo fora da declaração");
        }

        public MethodId id() {
            if (parameters.stream().anyMatch(p -> p.erasedType() == null))
                return new MethodId(owner, new Provisional(declaration.start()));
            return new MethodId(owner, new Signature(name, parameters.stream().map(Parameter::erasedType).toList()));
        }

        public String declaredSignature() {
            return name + "(" + String.join(",", parameters.stream().map(Parameter::declaredType).toList()) + ")";
        }
    }

    private static void requireName(String name) {
        if (name.isBlank()) throw new IllegalArgumentException("Nome vazio");
    }

    private static void validateErased(String type) {
        requireName(type);
        if (type.contains("<") || type.contains(">") || type.contains("...") || type.contains(","))
            throw new IllegalArgumentException("Tipo de parâmetro sem apagamento");
    }
}
