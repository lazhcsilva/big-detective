package br.com.bugdetective.project.infrastructure.filesystem;

import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

public final class GitObjectStore {
    private static final int MAX_ENTRIES = 100_000;

    private GitObjectStore() {}

    public interface Read<T> {
        T apply(ObjectReader reader) throws IOException;
    }

    public static <T> T read(Path root, Read<T> operation) throws IOException {
        Path objects = root.resolve(".git/objects");
        if (!Files.isDirectory(objects, LinkOption.NOFOLLOW_LINKS) || !objects.toRealPath().equals(objects)) {
            throw new IOException("Banco de objetos indisponível");
        }
        // Não seguir links nem carregar bancos alternativos de objetos fora do projeto.
        try (var paths = Files.walk(objects)) {
            var iterator = paths.iterator();
            int entries = 0;
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (++entries > MAX_ENTRIES || Files.isSymbolicLink(path)
                        || path.equals(objects.resolve("info/alternates"))
                        || !(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                        || Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))) {
                    throw new IOException("Banco de objetos indisponível");
                }
            }
        }
        // Metadados vazios isolam o leitor de .git/config, worktrees, hooks e referências locais.
        Path metadata = Files.createTempDirectory("bug-detective-reader-");
        try (var repo = new FileRepositoryBuilder().setGitDir(metadata.toFile()).setBare()
                .setObjectDirectory(objects.toFile()).build();
             var reader = repo.newObjectReader()) {
            return operation.apply(reader);
        } finally {
            Files.deleteIfExists(metadata);
        }
    }
}
