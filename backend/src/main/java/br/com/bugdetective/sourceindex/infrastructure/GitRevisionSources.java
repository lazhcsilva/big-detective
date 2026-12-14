package br.com.bugdetective.sourceindex.infrastructure;

import br.com.bugdetective.project.application.SourceDirectory;
import br.com.bugdetective.project.infrastructure.filesystem.GitObjectStore;
import br.com.bugdetective.sourceindex.application.RevisionSources;
import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery;
import org.eclipse.jgit.lib.*;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Consumer;

@Component
public final class GitRevisionSources implements RevisionSources {
    private static final int FILE = 512 * 1024;
    private static final int BATCH = 16 * 1024 * 1024;
    private static final long TOTAL = 256L * 1024 * 1024;
    private final SourceDirectory directories;

    public GitRevisionSources(SourceDirectory directories) {
        this.directories = directories;
    }

    @Override
    public Report read(Request request, Consumer<List<Unit>> batch) throws IOException {
        if (request.revision() == null || !ObjectId.isId(request.revision()))
            throw new IOException("REVISION_MISMATCH");
        Path root = authorize(request);
        Report report = GitObjectStore.read(root, reader -> {
            try (var formatter = new ObjectInserter.Formatter()) {
                return new Scan(reader, formatter, request).run(batch);
            }
        });
        authorize(request);
        return report;
    }

    private Path authorize(Request request) throws IOException {
        Path root = Path.of(directories.validate(request.directory()));
        if (!root.equals(Path.of(request.directory())) || !root.equals(root.toRealPath()))
            throw new IOException("ACCESS_DENIED");
        return root;
    }

    private record Tree(String prefix, ObjectId id) {}
    private record Text(String value, String digest, int size) {}

    private final class Scan {
        private final ObjectReader reader;
        private final ObjectInserter.Formatter formatter;
        private final Request request;
        private final Map<String, ObjectId> blobs = new HashMap<>();
        private final List<Warning> warnings = new ArrayList<>();
        private final Map<Code, Integer> counts = new EnumMap<>(Code.class);
        private final long started = System.nanoTime();
        private long remaining = TOTAL;
        private boolean exhausted;

        Scan(ObjectReader reader, ObjectInserter.Formatter formatter, Request request) {
            this.reader = reader;
            this.formatter = formatter;
            this.request = request;
        }

        private void check() throws IOException {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("INTERRUPTED");
            if (System.nanoTime() - started > 900_000_000_000L) throw new IOException("TIMEOUT");
        }

        private void warn(Code code, String path) {
            counts.merge(code, 1, Integer::sum);
            if (warnings.size() < 999) warnings.add(new Warning(code, path));
            else if (warnings.size() == 999) warnings.add(new Warning(Code.WARNINGS_TRUNCATED, null));
        }

        private byte[] verified(ObjectId id, int type, int limit) throws IOException {
            var loader = reader.open(id, type);
            if (loader.getSize() > limit) throw new IOException("LIMIT_REACHED");
            byte[] data = loader.getBytes(limit);
            if (!formatter.idFor(type, data).equals(id)) throw new IOException("REVISION_MISMATCH");
            return data;
        }

        private void enumerate() throws IOException {
            var id = ObjectId.fromString(request.revision());
            var commit = RevCommit.parse(verified(id, Constants.OBJ_COMMIT, BATCH));
            var pending = new ArrayDeque<Tree>();
            pending.add(new Tree("", commit.getTree().copy()));
            int entries = 0;
            long pathBudget = BATCH;
            long treeBudget = TOTAL;
            while (!pending.isEmpty()) {
                check();
                Tree tree = pending.removeFirst();
                var parser = new CanonicalTreeParser();
                byte[] raw = verified(tree.id(), Constants.OBJ_TREE, BATCH);
                if ((treeBudget -= raw.length) < 0) {
                    warn(Code.LIMIT_REACHED, null);
                    return;
                }
                new ObjectChecker().checkTree(raw);
                parser.reset(raw);
                for (; !parser.eof(); parser.next(1)) {
                    check();
                    if (++entries > 100_000) {
                        warn(Code.LIMIT_REACHED, null);
                        return;
                    }
                    String name;
                    try {
                        name = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(parser.getEntryPathBuffer(),
                                0, parser.getEntryPathLength())).toString();
                    } catch (CharacterCodingException invalid) {
                        warn(Code.INVALID_PATH, null);
                        continue;
                    }
                    String path = tree.prefix() + name;
                    if (path.length() > 4096 || name.contains("/") || name.contains("\\") || name.contains(":")
                            || name.codePoints().anyMatch(Character::isISOControl)) {
                        warn(Code.INVALID_PATH, null);
                        continue;
                    }
                    if ((pathBudget -= path.length()) < 0) {
                        warn(Code.LIMIT_REACHED, null);
                        return;
                    }
                    int mode = parser.getEntryRawMode();
                    if (FileMode.TREE.equals(mode)) {
                        if (ProjectDiscovery.acceptsDirectory(path))
                            pending.addLast(new Tree(path + "/", parser.getEntryObjectId()));
                    } else if (mode != FileMode.REGULAR_FILE.getBits() && mode != FileMode.EXECUTABLE_FILE.getBits()) {
                        warn(Code.UNSAFE_ENTRY, null);
                    } else if (ProjectDiscovery.accepts(path)) {
                        blobs.put(path, parser.getEntryObjectId());
                    }
                }
            }
        }

        private Text load(String path) {
            if (exhausted) return null;
            try {
                ObjectId id = blobs.get(path);
                long size = reader.getObjectSize(id, Constants.OBJ_BLOB);
                if (size > FILE || size > remaining) {
                    exhausted = size <= FILE;
                    warn(Code.LIMIT_REACHED, path);
                    return null;
                }
                remaining -= size;
                byte[] bytes = verified(id, Constants.OBJ_BLOB, FILE);
                String text = request.encoding().charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                if (text.indexOf(0) >= 0) {
                    warn(Code.INVALID_ENCODING, path);
                    return null;
                }
                String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                return new Text(text, digest, bytes.length);
            } catch (CharacterCodingException invalid) {
                warn(Code.INVALID_ENCODING, path);
            } catch (IOException unavailable) {
                warn(Code.UNAVAILABLE, path);
            } catch (NoSuchAlgorithmException impossible) {
                throw new IllegalStateException(impossible);
            }
            return null;
        }

        private String descriptor(String path) {
            try {
                check();
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            Text text = load(path);
            return text == null ? null : text.value();
        }

        private void deliver(Consumer<List<Unit>> batch, List<Unit> units) throws IOException {
            check();
            authorize(request);
            batch.accept(List.copyOf(units));
        }

        Report run(Consumer<List<Unit>> batch) throws IOException {
            enumerate();
            ProjectDiscovery.Result discovery;
            try {
                discovery = new ProjectDiscovery().discover(blobs.keySet(), this::descriptor, request.settings());
            } catch (UncheckedIOException failure) {
                throw failure.getCause();
            }
            var levels = new HashMap<String, Integer>();
            discovery.modules().forEach(module -> levels.put(module.key(), module.javaLevel()));
            var units = new ArrayList<Unit>();
            int candidates = 0;
            int files = 0;
            int size = 0;
            long total = 0;
            for (var source : request.includeTests() ? discovery.sources() : discovery.production()) {
                check();
                if (exhausted) break;
                if (++candidates > 10_000) {
                    warn(Code.LIMIT_REACHED, source.path());
                    break;
                }
                Text text = load(source.path());
                if (text == null) continue;
                if (units.size() == 128 || size + text.size() > BATCH) {
                    deliver(batch, units);
                    units.clear();
                    size = 0;
                }
                units.add(new Unit(source, text.digest(), request.encoding(), text.value(), levels.get(source.module())));
                size += text.size();
                total += text.size();
                files++;
            }
            if (!units.isEmpty()) deliver(batch, units);
            check();
            return new Report(discovery, files, total, List.copyOf(warnings), Map.copyOf(counts));
        }
    }
}
