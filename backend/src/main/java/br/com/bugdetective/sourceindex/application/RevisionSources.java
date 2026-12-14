package br.com.bugdetective.sourceindex.application;

import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public interface RevisionSources {
    enum Encoding {
        UTF8(StandardCharsets.UTF_8), LATIN1(StandardCharsets.ISO_8859_1), WINDOWS_1252(Charset.forName("windows-1252"));

        public final Charset charset;
        Encoding(Charset charset) { this.charset = charset; }
    }

    record Request(String directory, String revision, Map<String, ProjectDiscovery.Settings> settings,
                   Encoding encoding, boolean includeTests) {
        @Override public String toString() { return "Request[encoding=" + encoding + "]"; }

        public Request {
            settings = Map.copyOf(settings);
            if (encoding == null) encoding = Encoding.UTF8;
        }
    }

    record Unit(ProjectDiscovery.Source source, String sha256, Encoding encoding, String content, Integer javaLevel) {
        public Unit(ProjectDiscovery.Source source, String sha256, Encoding encoding, String content) {
            this(source, sha256, encoding, content, null);
        }

        @Override public String toString() { return "Unit[sha256=" + sha256 + "]"; }
    }

    enum Code { INVALID_ENCODING, INVALID_PATH, UNAVAILABLE, LIMIT_REACHED, UNSAFE_ENTRY, WARNINGS_TRUNCATED }
    record Warning(Code code, String path) {}
    record Report(ProjectDiscovery.Result discovery, int files, long bytes, List<Warning> warnings,
                  Map<Code, Integer> counts) {}

    /** Lotes provisórios. Descartar a execução inteira se a leitura falhar. */
    Report read(Request request, Consumer<List<Unit>> batch) throws IOException;
}
