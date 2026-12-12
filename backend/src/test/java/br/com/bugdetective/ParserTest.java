package br.com.bugdetective;

import com.github.javaparser.JavaParser;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ParserTest {
    @Test
    void parsesJavaMethodWithoutExecutingIt() {
        var unit = new JavaParser().parse("class Example { void run() {} }").getResult().orElseThrow();
        assertThat(unit.getType(0).getMethodsByName("run")).hasSize(1);
    }
}
