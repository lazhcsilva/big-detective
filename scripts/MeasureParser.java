import br.com.bugdetective.stacktrace.domain.model.AnalysisStatus;
import br.com.bugdetective.stacktrace.domain.model.StackTrace;
import br.com.bugdetective.stacktrace.domain.parser.JavaStackTraceParser;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

/** Medição local do parser. Não inclui upload, classificação, Git ou persistência. */
public class MeasureParser {
    public static void main(String[] args) {
        var parser = new JavaStackTraceParser();
        String frame = "    at com.loja.PedidoService.salvar(PedidoService.java:42)\n";
        String header = "java.lang.IllegalStateException: ";
        int remaining = StackTrace.MAX_BYTES - header.length() - 1;
        int count = remaining / frame.length();
        String text = header + "x".repeat(remaining % frame.length()) + "\n" + frame.repeat(count);
        if (text.getBytes(StandardCharsets.UTF_8).length != StackTrace.MAX_BYTES) throw new AssertionError("bytes");
        String content = StackTrace.capture(UUID.randomUUID(), text).content();
        var memory = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        if (!memory.isThreadAllocatedMemorySupported()) throw new IllegalStateException("JVM sem contador de alocação");
        memory.setThreadAllocatedMemoryEnabled(true);
        long[] times = new long[30];
        long[] bytes = new long[times.length];
        for (int i = -10; i < times.length; i++) {
            long startBytes = memory.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            var result = parser.parse(content);
            long elapsed = System.nanoTime() - start;
            long allocated = memory.getCurrentThreadAllocatedBytes() - startBytes;
            if (result.status() != AnalysisStatus.COMPLETE || result.exceptions().getFirst().frames().size() != count) {
                throw new AssertionError("Análise incompleta");
            }
            if (i >= 0) {
                times[i] = elapsed;
                bytes[i] = allocated;
            }
        }
        Arrays.sort(times);
        Arrays.sort(bytes);
        System.out.printf(Locale.ROOT, "%d frames, p50 %.2f ms, p95 %.2f ms, alocação p50 %.2f MiB%n",
                count, times[14] / 1e6, times[28] / 1e6, bytes[14] / 1048576.0);
    }
}
