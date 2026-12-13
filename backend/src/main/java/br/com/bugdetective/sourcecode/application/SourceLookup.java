package br.com.bugdetective.sourcecode.application;

import br.com.bugdetective.sourcecode.domain.SourceFile;

import java.util.Map;
import java.util.Set;

public interface SourceLookup {
    // Chaves relativas derivadas do pacote e nome Java, nunca caminhos fornecidos pela interface.
    Map<String, SourceFile> find(String directory, String revision, Set<String> keys);
}
