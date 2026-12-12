package br.com.bugdetective.project.infrastructure.filesystem;

import br.com.bugdetective.project.application.SourceDirectory;
import br.com.bugdetective.shared.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

@Component
public class LocalSourceDirectory implements SourceDirectory {
    private final String root;

    public LocalSourceDirectory(@Value("${bugdetective.source-root:}") String root) {
        this.root = root;
    }

    @Override
    public String validate(String path) {
        if (root.isBlank()) {
            throw new BusinessException("Configure a raiz autorizada para os projetos.");
        }
        try {
            Path base = Path.of(root);
            Path candidate = Path.of(path);
            if (base.isAbsolute() && candidate.isAbsolute() && candidate.normalize().startsWith(base.normalize())) {
                Path real = candidate.normalize().toRealPath();
                if (real.startsWith(base.toRealPath()) && Files.isDirectory(real)
                        && Files.isReadable(real) && Files.isExecutable(real)) {
                    return real.toString();
                }
            }
        } catch (IOException | InvalidPathException | SecurityException ignored) {
            // Não expor caminhos ou detalhes do sistema de arquivos na resposta.
        }
        throw new BusinessException("Informe um diretório acessível dentro da raiz autorizada.");
    }
}
