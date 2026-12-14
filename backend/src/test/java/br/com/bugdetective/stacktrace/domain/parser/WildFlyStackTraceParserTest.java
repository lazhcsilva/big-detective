package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.AnalysisStatus;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class WildFlyStackTraceParserTest {
    private final JavaStackTraceParser parser = new JavaStackTraceParser();

    @Test
    void keepsEarWarModuleVersionAndPhysicalLines() {
        var result = parser.parse("""
                2026-12-13 12:01:00,801 ERROR [org.jboss.as.ejb3.invocation] (default task-1) WFLYEJB0034: Invocation failed: javax.ejb.EJBException: falha
                    at deployment.loja-1.0.ear.web.war//loja.Pedido.salvar(Pedido.java:84)
                    at org.jboss.as.ejb3@26.1.3.Final//org.jboss.Exemplo.run(Exemplo.java:10)
                Caused by: java.lang.IllegalArgumentException: produto
                    at deployment.loja.ear.dados.jar//loja.Dao.get(Dao.java:12)
                    ... 1 more
                """);
        assertThat(result.status()).isEqualTo(AnalysisStatus.COMPLETE);
        var root = result.exceptions().getFirst();
        assertThat(root.qualifiedName()).isEqualTo("javax.ejb.EJBException");
        assertThat(root.message()).isEqualTo("falha");
        var frame = root.frames().getFirst();
        assertThat(frame.moduleName()).isEqualTo("deployment.loja-1.0.ear.web.war");
        assertThat(frame.className()).isEqualTo("loja.Pedido");
        assertThat(frame.source().lineNumber()).isEqualTo(84);
        assertThat(frame.traceLine()).isEqualTo(2);
        var cause = result.deepestCause().orElseThrow();
        assertThat(cause.headerLine()).isEqualTo(4);
        assertThat(cause.frames().getLast().moduleName()).isEqualTo("org.jboss.as.ejb3@26.1.3.Final");
        assertThat(cause.frames().getLast().markerLine()).isEqualTo(6);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ERROR [stderr] (worker-2) at b.B.run(B.java:5)",
            "ERROR [other] (worker-1) at b.B.run(B.java:5)",
            "ERROR [stderr] (worker-1) segunda requisição"})
    void stopsBeforeAnotherEvent(String next) {
        var result = parser.parse("10:22:33.120 ERROR [stderr] (worker-1) java.lang.Error: falha\r\n"
                + "10:22:33.121 ERROR [stderr] (worker-1)  at org.jboss.logging:main//a.A.run(A.java:1)\r\n"
                + next + "\r\n at b.B.run(B.java:5)");
        assertThat(result.countFrames(StackFrame.Origin.EXPLICIT)).isOne();
        assertThat(result.warnings()).containsExactly(new ParsingWarning(ParsingWarning.Code.NEXT_LOG_EVENT, 3));
        assertThat(result.status()).isEqualTo(AnalysisStatus.PARTIAL);
    }

    @Test
    void handlesLegacyPrefixAndPrefixedCause() {
        var result = parser.parse("""
                ERROR [stderr] (http-1) org.example.FalhaException: erro
                ERROR [stderr] (http-1)     at app.Legado.run(Legado.java:17)
                ERROR [stderr] (http-1) Caused by: java.lang.Error: teste
                ERROR [stderr] (http-1)     at deployment.app.war/jdk.proxy11/jdk.proxy11.$Proxy518.version(Unknown Source)
                """);
        assertThat(result.status()).isEqualTo(AnalysisStatus.COMPLETE);
        var proxy = result.deepestCause().orElseThrow().frames().getFirst();
        assertThat(proxy.moduleName()).isEqualTo("deployment.app.war/jdk.proxy11");
        assertThat(proxy.className()).isEqualTo("jdk.proxy11.$Proxy518");
    }

    @ParameterizedTest
    @ValueSource(strings = {"deployment...war//", "deployment.app.war///", "org.jboss@//", "../", "a/b/"})
    void rejectsMalformedLoader(String loader) {
        var result = parser.parse("Error\nat " + loader + "app.Main.run(Main.java:5)");
        assertThat(result.warnings()).containsExactly(new ParsingWarning(ParsingWarning.Code.MALFORMED_FRAME, 2));
    }
}
