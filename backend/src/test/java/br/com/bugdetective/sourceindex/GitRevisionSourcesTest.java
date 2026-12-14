package br.com.bugdetective.sourceindex;

import br.com.bugdetective.project.infrastructure.filesystem.LocalSourceDirectory;
import br.com.bugdetective.shared.exception.BusinessException;
import br.com.bugdetective.sourceindex.infrastructure.GitRevisionSources;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

import static br.com.bugdetective.sourceindex.application.RevisionSources.*;
import static org.assertj.core.api.Assertions.*;

class GitRevisionSourcesTest {
    @TempDir Path root;
    private Git git;
    private GitRevisionSources reader;
    private final List<Unit> units = new ArrayList<>();

    @BeforeEach
    void init() throws Exception {
        git = Git.init().setDirectory(root.toFile()).call();
        reader = new GitRevisionSources(new LocalSourceDirectory(root.toString()));
    }

    @AfterEach
    void close() { git.close(); }

    private Path write(String path, String text) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    private String commit() throws Exception {
        git.add().addFilepattern(".").call();
        return git.commit().setMessage("fixture").setAuthor("Fixture", "fixture@example.org")
                .setCommitter("Fixture", "fixture@example.org").call().name();
    }

    private Request request(String revision) {
        return new Request(root.toString(), revision, Map.of(), null, false);
    }

    @Test
    void pinsDescriptorsAndSourcesToCommitAcrossBranchesAndLocalChanges() throws Exception {
        write("a/build.gradle", "sourceCompatibility = 8");
        write("a/src/A.java", "original");
        write("b/pom.xml", "<project/>");
        write("b/src/main/java/B.java", "second");
        write("b/src/test/java/T.java", "test");
        write("target/Z.java", "excluded");
        write(".private/X.java", "excluded");
        String sha = commit();
        git.checkout().setCreateBranch(true).setName("other").call();
        write("a/build.gradle", "sourceCompatibility = 17");
        write("a/src/A.java", "changed");
        commit();
        write("a/src/A.java", "draft");
        var result = reader.read(request(sha), units::addAll);
        assertThat(result.files()).isEqualTo(2);
        assertThat(result.discovery().modules().getFirst().javaLevel()).isEqualTo(8);
        assertThat(units).extracting(Unit::content).containsExactly("original", "second");
        assertThat(units).extracting(Unit::javaLevel).containsExactly(8, null);
        assertThat(units.getFirst().toString()).doesNotContain("original");
        assertThat(reader.read(new Request(root.toString(), sha, Map.of(), null, true), ignored -> {}).files()).isEqualTo(3);
    }

    @Test
    void explicitLegacyEncodingPreservesRawDigest() throws Exception {
        byte[] bytes = "// ação €".getBytes(Encoding.WINDOWS_1252.charset);
        Files.write(root.resolve("A.java"), bytes);
        write("B.java", "ok");
        write("C.java", "bad\0binary");
        String sha = commit();
        var report = reader.read(request(sha), units::addAll);
        assertThat(report.counts()).containsEntry(Code.INVALID_ENCODING, 2);
        assertThat(report.files()).isOne();
        units.clear();
        reader.read(new Request(root.toString(), sha, Map.of(), Encoding.WINDOWS_1252, false), units::addAll);
        assertThat(units.getFirst().content()).isEqualTo("// ação €");
        assertThat(units.getFirst().sha256()).isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
    }

    @Test
    void neverFallsBackToLocalFilesForInvalidRevisionOrUnauthorizedDirectory() throws Exception {
        write("A.java", "ok");
        String sha = commit();
        for (String invalid : List.of("HEAD", sha.substring(0, 8), "a".repeat(40), git.getRepository().resolve("HEAD^{tree}").name()))
            assertThatThrownBy(() -> reader.read(request(invalid), units::addAll)).isInstanceOf(IOException.class);
        var outside = new Request(root.getParent().toString(), sha, Map.of(), null, false);
        assertThatThrownBy(() -> reader.read(outside, units::addAll)).isInstanceOf(BusinessException.class);
        assertThat(units).isEmpty();
    }

    @Test
    void skipsLinksAndRefusesAlternateStores() throws Exception {
        write("A.java", "ok");
        Files.createSymbolicLink(root.resolve("Link.java"), Path.of("A.java"));
        String sha = commit();
        var result = reader.read(request(sha), units::addAll);
        assertThat(result.counts()).containsEntry(Code.UNSAFE_ENTRY, 1);
        assertThat(result.files()).isOne();
        write(".git/objects/info/alternates", "../other");
        assertThatThrownBy(() -> reader.read(request(sha), units::addAll)).isInstanceOf(IOException.class);
        assertThat(units).hasSize(1);
    }

    @Test
    void splitsAtByteLimitAndSkipsOversize() throws Exception {
        String content = "x".repeat(512 * 1024);
        for (int i = 0; i < 33; i++) write("A" + i + ".java", content);
        write("B.java", content + "x");
        var sizes = new ArrayList<Integer>();
        var result = reader.read(request(commit()), batch -> sizes.add(batch.size()));
        assertThat(sizes).containsExactly(32, 1);
        assertThat(result.counts()).containsEntry(Code.LIMIT_REACHED, 1);
        assertThat(result.bytes()).isEqualTo(33L * content.length());
    }

    @Test
    void splitsAtFileCount() throws Exception {
        for (int i = 0; i < 129; i++) write("A" + i + ".java", "ok");
        var sizes = new ArrayList<Integer>();
        reader.read(request(commit()), batch -> sizes.add(batch.size()));
        assertThat(sizes).containsExactly(128, 1);
    }

    @Test
    void missingBlobIsReportedWithoutReadingWorkingCopy() throws Exception {
        write("A.java", "draft");
        write("B.java", "ok");
        String sha = commit();
        String id = git.getRepository().resolve(sha + ":A.java").name();
        Path object = root.resolve(".git/objects").resolve(id.substring(0, 2)).resolve(id.substring(2));
        Files.move(object, root.resolve("held-object"));
        var report = reader.read(request(sha), units::addAll);
        assertThat(report.counts()).containsEntry(Code.UNAVAILABLE, 1);
        assertThat(units).extracting(Unit::content).containsExactly("ok");
    }

    @Test
    void checksAuthorizationBeforeDeliveringBatch() throws Exception {
        write("A.java", "ok");
        String sha = commit();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var guarded = new GitRevisionSources(path -> {
            if (calls.incrementAndGet() > 1) throw new BusinessException("ACCESS_DENIED");
            return path;
        });
        assertThatThrownBy(() -> guarded.read(request(sha), units::addAll)).isInstanceOf(BusinessException.class);
        assertThat(units).isEmpty();
    }
}
