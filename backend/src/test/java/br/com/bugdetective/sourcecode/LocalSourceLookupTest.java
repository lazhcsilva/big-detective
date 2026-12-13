package br.com.bugdetective.sourcecode;

import br.com.bugdetective.project.infrastructure.filesystem.LocalSourceDirectory;
import br.com.bugdetective.sourcecode.domain.SourceFile;
import br.com.bugdetective.sourcecode.domain.SourceStatus;
import br.com.bugdetective.sourcecode.infrastructure.LocalSourceLookup;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class LocalSourceLookupTest {
    @TempDir Path root;
    private static final String KEY = "com/loja/Pedido.java";
    private static final String PATH = "app/src/main/java/" + KEY;

    private Path write(String path, String content) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    private String commit(Git git) throws Exception {
        git.add().addFilepattern(".").call();
        return git.commit().setMessage("fixture").setAuthor("Fixture", "fixture@example.org")
                .setCommitter("Fixture", "fixture@example.org").call().name();
    }

    private LocalSourceLookup lookup() {
        return new LocalSourceLookup(new LocalSourceDirectory(root.toString()));
    }

    private SourceFile find(String revision) {
        return lookup().find(root.toString(), revision, Set.of(KEY)).get(KEY);
    }

    @Test
    void readsSelectedCommitIgnoringCurrentHeadAndUncommittedChanges() throws Exception {
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            String initial = "package com.loja;\r\nclass Pedido {}\r\n";
            write(PATH, initial);
            String revision = commit(git);
            write(PATH, "class Novo {}");
            commit(git);
            write(PATH, "rascunho");
            var result = find(revision);
            assertThat(result).isNotNull();
            assertThat(result.relativePath()).isEqualTo(PATH);
            assertThat(result.content()).isEqualTo(initial);
            assertThat(result.at(2)).isEqualTo(SourceStatus.RESOLVED);
            assertThat(result.at(3)).isEqualTo(SourceStatus.INVALID_LINE);
            assertThat(result.at(null)).isEqualTo(SourceStatus.INVALID_LINE);
            assertThat(result.toString()).doesNotContain("Pedido", "loja");
            assertThat(Files.readString(root.resolve(PATH))).isEqualTo("rascunho");
            assertThat(find("a".repeat(40)).status()).isEqualTo(SourceStatus.VERSION_MISMATCH);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "src/", "src/main/java/", "modulo/src/test/java/"})
    void locatesManualCandidateWithoutReturningText(String prefix) throws Exception {
        write(prefix + KEY, "class Pedido {}");
        var result = find("v1");
        assertThat(result.status()).isEqualTo(SourceStatus.UNVERIFIED);
        assertThat(result.content()).isNull();
        assertThat(result.relativePath()).isEqualTo(prefix + KEY);
    }

    @Test
    void distinguishesMissingAndDuplicateModules() throws Exception {
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            write("src/main/java/com/outra/Pedido.java", "class Pedido {}");
            write("build/" + PATH, "class Pedido {}");
            assertThat(find(commit(git)).status()).isEqualTo(SourceStatus.NOT_FOUND);
            write(PATH, "class Pedido {}");
            write("outra/src/main/java/" + KEY, "class Pedido {}");
            assertThat(find("manual").status()).isEqualTo(SourceStatus.AMBIGUOUS);
            var duplicate = find(commit(git));
            assertThat(duplicate.status()).isEqualTo(SourceStatus.AMBIGUOUS);
            assertThat(duplicate.content()).isNull();
        }
    }

    @Test
    void refusesLinksAndDirectoriesOutsideAuthorization(@TempDir Path outside) throws Exception {
        Path foreign = Files.writeString(outside.resolve("Pedido.java"), "privado");
        Files.createDirectories(root.resolve(PATH).getParent());
        Files.createSymbolicLink(root.resolve(PATH), foreign);
        assertThat(lookup().find(outside.toString(), "manual", Set.of(KEY))).isEmpty();
        assertThat(find("manual").status()).isEqualTo(SourceStatus.NOT_FOUND);
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            String revision = commit(git);
            assertThat(find(revision).status()).isEqualTo(SourceStatus.NOT_FOUND);
            Files.createSymbolicLink(root.resolve(".git/objects/outside"), outside);
            assertThat(find(revision)).isNull();
        }
    }

    @Test
    void refusesAlternatesAndMissingAuthorization() throws Exception {
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            write(PATH, "class Pedido {}");
            String revision = commit(git);
            assertThat(new LocalSourceLookup(new LocalSourceDirectory(""))
                    .find(root.toString(), revision, Set.of(KEY))).isEmpty();
            write(".git/objects/info/alternates", "/other");
            assertThat(find(revision)).isNull();
        }
    }

    @Test
    void readsPackedObjectsAndPreservesSrcInsidePackage() throws Exception {
        String key = "com/src/loja/Pedido.java";
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            write("mod/src/main/java/" + key, "package com.src.loja; class Pedido {}");
            String revision = commit(git);
            git.gc().call();
            var result = lookup().find(root.toString(), revision, Set.of(key, "loja/Pedido.java"));
            assertThat(result.get("loja/Pedido.java").status()).isEqualTo(SourceStatus.NOT_FOUND);
            assertThat(result.get(key).at(1)).isEqualTo(SourceStatus.RESOLVED);
        }
    }

    @Test
    void appliesSizeAndEncodingLimits() throws Exception {
        try (Git git = Git.init().setDirectory(root.toFile()).call()) {
            Path file = write(PATH, "a".repeat(512 * 1024));
            assertThat(find(commit(git)).at(1)).isEqualTo(SourceStatus.RESOLVED);
            write(PATH, "a".repeat(512 * 1024 + 1));
            assertThat(find(commit(git)).status()).isEqualTo(SourceStatus.UNAVAILABLE);
            Files.write(file, new byte[]{(byte) 0xff});
            assertThat(find(commit(git)).status()).isEqualTo(SourceStatus.UNAVAILABLE);
        }
    }
}
