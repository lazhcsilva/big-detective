package br.com.bugdetective.sourceindex.domain.model;

import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.FileId;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeDeclaration;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeId;

import java.util.List;
import java.util.Objects;

/** Metadados sintáticos de uma unidade, sem referências à AST. */
public record SourceTypes(FileId file, String packageName, List<Import> imports,
                          List<DeclaredType> types, List<LocalType> localTypes) {
    public SourceTypes {
        Objects.requireNonNull(file);
        Objects.requireNonNull(packageName);
        imports = List.copyOf(imports);
        types = List.copyOf(types);
        localTypes = List.copyOf(localTypes);
        for (var type : types) {
            if (!file.equals(type.symbol().id().file())
                    || (type.enclosing() != null && !file.equals(type.enclosing().file())))
                throw new IllegalArgumentException("Tipo de outro arquivo");
        }
    }

    public record Import(String name, boolean isStatic, boolean wildcard, SourceRange range) {}

    public enum Relation { EXTENDS, IMPLEMENTS }

    public record Supertype(Relation relation, String declaredName, SourceRange range) {}

    public record DeclaredType(TypeDeclaration symbol, TypeId enclosing, List<Supertype> supertypes) {
        public DeclaredType {
            supertypes = List.copyOf(supertypes);
        }
    }

    /** Nome ausente para classes anônimas. A posição identifica a ocorrência no arquivo. */
    public record LocalType(String name, SourceRange range) {}
}
