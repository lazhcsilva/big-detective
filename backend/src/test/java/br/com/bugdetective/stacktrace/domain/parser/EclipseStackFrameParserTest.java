package br.com.bugdetective.stacktrace.domain.parser;

import br.com.bugdetective.stacktrace.domain.model.AnalysisStatus;
import br.com.bugdetective.stacktrace.domain.model.ParsingWarning;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class EclipseStackFrameParserTest {
    private final JavaStackTraceParser parser = new JavaStackTraceParser();

    @Test
    void keepsLinesAndDoesNotGuessPackagesOrExceptionFromThread() {
        var result = parser.parse("Thread [main] (Suspended (exception NumberFormatException))\r\n"
                + "\tInteger.parseInt(String, int) line: not available\r\n"
                + "\tPedidoDAO.salvar(Pedido) line: 185\r\n"
                + "\tloja.PedidoService$Item.finalizar(List<String>, int[]) line: 320\r\n"
                + "\tPedidoBean.confirmar() line: 97");
        assertThat(result.status()).isEqualTo(AnalysisStatus.PARTIAL);
        assertThat(result.exceptions()).isEmpty();
        var frames = result.frameGroups().getFirst().frames();
        assertThat(frames).extracting(StackFrame::traceLine).containsExactly(2, 3, 4, 5);
        assertThat(frames.getFirst().location()).isEqualTo(StackFrame.Location.UNKNOWN);
        assertThat(frames.get(1).packageName()).isNull();
        assertThat(frames.get(1).source().lineNumber()).isEqualTo(185);
        assertThat(frames.get(2).source().fileName()).isEqualTo("PedidoService.java");
        assertThat(frames.get(2).className()).isEqualTo("loja.PedidoService$Item");
    }

    @Test
    void separatesFramesFromMessageAndAcceptsMixedInput() {
        var result = parser.parse("""
                java.lang.IllegalStateException: falha
                    Child(loja.Base).run() line: 7
                    java.lang.Thread.sleep(long) line: not available [native method]
                Caused by: java.lang.Exception
                    at loja.Main.main(Main.java:10)
                    ... 1 more
                """);
        assertThat(result.status()).isEqualTo(AnalysisStatus.COMPLETE);
        var root = result.exceptions().getFirst();
        assertThat(root.message()).isEqualTo("falha");
        assertThat(root.frames().getFirst().className()).isEqualTo("loja.Base");
        assertThat(root.frames().getLast().location()).isEqualTo(StackFrame.Location.NATIVE);
        assertThat(result.countFrames(StackFrame.Origin.RECONSTRUCTED)).isOne();
    }

    @Test
    void stopsAtNextThread() {
        var result = parser.parse("Thread [a]\nA.a() line: 1\nDaemon Thread [b] (Suspended)\nB.b() line: 2");
        assertThat(result.countFrames(StackFrame.Origin.EXPLICIT)).isOne();
        assertThat(result.warnings().getLast()).isEqualTo(new ParsingWarning(ParsingWarning.Code.MULTIPLE_THREADS, 3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"A.f() line: 0", "A.f() line: -1", "A.f() line: 2147483648",
            "A.f() line: 12xyz", "Thread [main] (Suspended)", "../A.f() line: 3", "INFO line: 5"})
    void rejectsInvalidInput(String input) {
        assertThat(parser.parse(input).status()).isEqualTo(AnalysisStatus.UNRECOGNIZED);
    }
}
