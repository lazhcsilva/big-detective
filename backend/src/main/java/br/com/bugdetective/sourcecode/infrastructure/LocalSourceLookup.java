package br.com.bugdetective.sourcecode.infrastructure;

import br.com.bugdetective.project.application.SourceDirectory;
import br.com.bugdetective.sourcecode.application.SourceLookup;
import br.com.bugdetective.sourcecode.domain.SourceFile;
import br.com.bugdetective.sourcecode.domain.SourceStatus;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

@Component
public final class LocalSourceLookup implements SourceLookup {
    private static final int MAX_ENTRIES = 100_000;
    private static final int MAX_FILE = 512 * 1024;
    private static final int MAX_TOTAL = 16 * 1024 * 1024;
    private static final Pattern JAVA_ROOT = Pattern.compile("(?:^|/)src/(?:main|test)/java/");
    private static final Pattern LEGACY_ROOT = Pattern.compile("(?:^|/)src/");
    private static final Set<String> EXCLUDED = Set.of("build", "target", "out", "node_modules", "generated");
    private final SourceDirectory directories;

    public LocalSourceLookup(SourceDirectory directories) {
        this.directories = directories;
    }

    @Override
    public Map<String, SourceFile> find(String directory, String revision, Set<String> keys) {
        if (keys.isEmpty() || directory == null) return Map.of();
        try {
            Path root = Path.of(directories.validate(directory));
            if (!root.equals(Path.of(directory)) || !root.equals(root.toRealPath())) return Map.of();
            var matches = new Matches(keys);
            if (!ObjectId.isId(revision)) {
                scanLocal(root, matches);
                return matches.files;
            }
            return scanRevision(root, ObjectId.fromString(revision), matches);
        } catch (IOException | UncheckedIOException | SecurityException | IllegalArgumentException ex) {
            // Falha fechada. O chamador trata a ausência de resultado como UNAVAILABLE.
            return Map.of();
        }
    }

    // Rótulos manuais permitem localizar candidatos, sem ler o conteúdo do diretório de trabalho.
    private void scanLocal(Path root, Matches matches) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                matches.visit();
                if (!dir.equals(root) && excluded(dir.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                matches.visit();
                if (attrs.isRegularFile() && file.getFileName().toString().endsWith(".java")
                        && file.toRealPath().equals(file)) {
                    matches.add(root.relativize(file).toString().replace(file.getFileSystem().getSeparator(), "/"), null);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private Map<String, SourceFile> scanRevision(Path root, ObjectId revision, Matches matches) throws IOException {
        Path objects = root.resolve(".git/objects");
        if (!Files.isDirectory(objects, LinkOption.NOFOLLOW_LINKS) || !objects.toRealPath().equals(objects)) {
            return Map.of();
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
                    return Map.of();
                }
            }
        }
        // Metadados vazios isolam o leitor de .git/config, worktrees, hooks e referências locais.
        Path metadata = Files.createTempDirectory("bug-detective-reader-");
        try (var repo = new FileRepositoryBuilder().setGitDir(metadata.toFile()).setBare()
                .setObjectDirectory(objects.toFile()).build();
             var reader = repo.newObjectReader();
             var commits = new RevWalk(reader);
             var tree = new TreeWalk(reader)) {
            try {
                if (reader.open(revision).getType() != Constants.OBJ_COMMIT) {
                    return mismatch(matches.keys);
                }
                tree.addTree(commits.parseCommit(revision).getTree());
            } catch (MissingObjectException | IncorrectObjectTypeException missing) {
                return mismatch(matches.keys);
            }
            while (tree.next()) {
                matches.visit();
                if (tree.isSubtree()) {
                    if (!excluded(tree.getNameString())) tree.enterSubtree();
                } else if (tree.getFileMode(0).getObjectType() == Constants.OBJ_BLOB
                        && !FileMode.SYMLINK.equals(tree.getRawMode(0)) && tree.getNameString().endsWith(".java")) {
                    matches.add(tree.getPathString(), tree.getObjectId(0));
                }
            }
            matches.readUnique(reader);
            return matches.files;
        } finally {
            Files.deleteIfExists(metadata);
        }
    }

    private static Map<String, SourceFile> mismatch(Set<String> keys) {
        return keys.stream().collect(Collectors.toMap(key -> key,
                key -> SourceFile.missing(SourceStatus.VERSION_MISMATCH)));
    }

    private static boolean excluded(String name) {
        return name.startsWith(".") || EXCLUDED.contains(name);
    }

    private static final class Matches {
        final Set<String> keys;
        final Map<String, SourceFile> files = new HashMap<>();
        final Map<String, ObjectId> blobs = new HashMap<>();
        int entries;

        Matches(Set<String> keys) {
            this.keys = keys;
            for (String key : keys) files.put(key, SourceFile.missing(SourceStatus.NOT_FOUND));
        }

        void visit() throws IOException {
            if (++entries > MAX_ENTRIES) throw new IOException();
        }

        void add(String path, ObjectId blob) {
            if (path.length() > 4096 || path.startsWith("/") || path.contains("\\") || path.contains("../")
                    || path.codePoints().anyMatch(Character::isISOControl)) return;
            // Priorizar a raiz convencional. Um "src" posterior pode fazer parte do pacote.
            var conventional = JAVA_ROOT.matcher(path);
            var legacy = LEGACY_ROOT.matcher(path);
            String key = path;
            if (conventional.find()) {
                key = path.substring(conventional.end());
            } else if (legacy.find()) {
                key = path.substring(legacy.end());
            }
            if (!keys.contains(key)) return;
            if (files.get(key).status() != SourceStatus.NOT_FOUND) {
                files.put(key, SourceFile.missing(SourceStatus.AMBIGUOUS));
                blobs.remove(key);
                return;
            }
            files.put(key, new SourceFile(SourceStatus.UNVERIFIED, path, null, 0));
            if (blob != null) blobs.put(key, blob);
        }

        void readUnique(ObjectReader reader) throws IOException {
            int remaining = MAX_TOTAL;
            for (var entry : blobs.entrySet()) {
                var loader = reader.open(entry.getValue(), Constants.OBJ_BLOB);
                if (loader.getSize() > MAX_FILE) {
                    files.put(entry.getKey(), SourceFile.missing(SourceStatus.UNAVAILABLE));
                    continue;
                }
                if (loader.getSize() > remaining) throw new IOException();
                var bytes = loader.getBytes(MAX_FILE);
                remaining -= bytes.length;
                try {
                    String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                    if (text.indexOf('\0') >= 0) throw new java.nio.charset.CharacterCodingException();
                    String path = files.get(entry.getKey()).relativePath();
                    files.put(entry.getKey(), SourceFile.verified(path, text));
                } catch (java.nio.charset.CharacterCodingException invalid) {
                    files.put(entry.getKey(), SourceFile.missing(SourceStatus.UNAVAILABLE));
                }
            }
        }
    }
}
