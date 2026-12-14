import java.util.Objects;

/** Amostra local compilada com javac --release 8. */
public class TraceSample {
    static void inspect() {
        Objects.requireNonNull(null, "missing value");
    }

    public static void main(String[] args) {
        try {
            inspect();
        } catch (RuntimeException cause) {
            IllegalStateException failure = new IllegalStateException("sample", cause);
            failure.addSuppressed(new IllegalArgumentException("validation"));
            failure.printStackTrace(System.out);
        }
    }
}
