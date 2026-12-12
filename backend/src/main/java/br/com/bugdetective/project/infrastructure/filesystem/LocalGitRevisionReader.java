package br.com.bugdetective.project.infrastructure.filesystem;

import br.com.bugdetective.project.application.RevisionReader;
import br.com.bugdetective.shared.exception.BusinessException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

@Component
public class LocalGitRevisionReader implements RevisionReader {
    // Ler somente referências. Não carregar configurações, hooks ou repositórios externos.
    @Override
    public Head read(String directory) {
        Path git = Path.of(directory).resolve(".git");
        try {
            if (!Files.isDirectory(git, LinkOption.NOFOLLOW_LINKS)) {
                throw invalid();
            }
            String head = readFile(git, "HEAD", 4096).strip();
            if (!head.startsWith("ref: ")) {
                return new Head(hash(head), null);
            }
            String ref = head.substring(5);
            if (!ref.startsWith(Constants.R_HEADS) || !Repository.isValidRefName(ref)) {
                throw invalid();
            }
            String branch = ref.substring(Constants.R_HEADS.length());
            String revision;
            try {
                revision = readFile(git, ref, 4096).strip();
            } catch (java.nio.file.NoSuchFileException absent) {
                String suffix = " " + ref;
                revision = readFile(git, "packed-refs", 8 * 1024 * 1024).lines()
                        .filter(line -> line.endsWith(suffix))
                        .map(line -> line.substring(0, line.length() - suffix.length()))
                        .findFirst().orElseThrow(LocalGitRevisionReader::invalid);
            }
            return new Head(hash(revision), branch);
        } catch (IOException | SecurityException | java.nio.file.InvalidPathException ex) {
            throw invalid();
        }
    }

    private String readFile(Path git, String name, int limit) throws IOException {
        Path file = git.resolve(name).normalize();
        if (!file.startsWith(git) || !file.toRealPath().equals(file) || !Files.isRegularFile(file)) {
            throw invalid();
        }
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] data = input.readNBytes(limit + 1);
            if (data.length > limit) {
                throw invalid();
            }
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    private String hash(String value) {
        if (!ObjectId.isId(value) || ObjectId.zeroId().name().equals(value)) {
            throw invalid();
        }
        return ObjectId.fromString(value).name();
    }

    private static BusinessException invalid() {
        return new BusinessException("Não foi possível ler HEAD neste projeto. Verifique o Git ou informe a revisão manualmente.");
    }
}
