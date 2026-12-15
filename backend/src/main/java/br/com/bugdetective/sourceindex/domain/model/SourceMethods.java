package br.com.bugdetective.sourceindex.domain.model;

import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.MethodDeclaration;
import br.com.bugdetective.sourceindex.domain.model.SourceSymbols.TypeId;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Declarações explícitas, em ordem de origem. */
public record SourceMethods(SourceTypes types, List<Method> methods) {
    public enum Visibility { PUBLIC, PROTECTED, PACKAGE_PRIVATE, PRIVATE }

    public record Argument(String name, boolean varargs, boolean isFinal) {}
    public record TypeParameter(String name, List<String> bounds) {
        public TypeParameter { bounds = List.copyOf(bounds); }
    }

    /** O retorno é ausente para construtores. Modificadores são os escritos no fonte. */
    public record Method(MethodDeclaration symbol, Visibility visibility, List<String> modifiers,
                         String returnType, List<Argument> arguments, List<TypeParameter> typeParameters) {
        public Method {
            Objects.requireNonNull(visibility);
            modifiers = List.copyOf(modifiers);
            arguments = List.copyOf(arguments);
            typeParameters = List.copyOf(typeParameters);
            if (arguments.size() != symbol.parameters().size())
                throw new IllegalArgumentException("Quantidade de parâmetros incompatível");
            if (symbol.name().equals("<init>") != (returnType == null))
                throw new IllegalArgumentException("Retorno incompatível com a declaração");
        }
    }

    public SourceMethods {
        methods = List.copyOf(methods);
        for (Method method : methods) {
            if (!method.symbol().owner().file().equals(types.file()))
                throw new IllegalArgumentException("Método de outro arquivo");
        }
    }

    /** A linha do frame não informa coluna. Preservar empates entre intervalos de mesmo tamanho. */
    public List<Method> atLine(TypeId owner, String name, Integer line) {
        if (line == null || line < 1 || !types.file().equals(owner.file())) return List.of();
        var matches = new ArrayList<Method>();
        int smallest = Integer.MAX_VALUE;
        for (Method method : methods) {
            var symbol = method.symbol();
            if (!symbol.owner().equals(owner) || !symbol.name().equals(name)) continue;
            var range = symbol.declaration();
            if (line < range.start().line() || line > range.end().line()) continue;
            int span = range.end().line() - range.start().line();
            if (span < smallest) {
                smallest = span;
                matches.clear();
            }
            if (span == smallest) matches.add(method);
        }
        return List.copyOf(matches);
    }
}
