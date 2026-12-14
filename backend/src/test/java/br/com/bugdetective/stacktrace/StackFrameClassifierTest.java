package br.com.bugdetective.stacktrace;

import br.com.bugdetective.stacktrace.application.ProjectFrameClassifiers;
import br.com.bugdetective.stacktrace.domain.classification.StackFrameClassifier;
import br.com.bugdetective.stacktrace.domain.model.ClassifiedFrame;
import br.com.bugdetective.stacktrace.domain.model.ClassifiedFrame.Rule;
import br.com.bugdetective.stacktrace.domain.model.FrameCategory;
import br.com.bugdetective.stacktrace.domain.model.StackFrame;
import br.com.bugdetective.stacktrace.domain.parser.JavaStackTraceParser;
import br.com.bugdetective.stacktrace.infrastructure.config.FrameClassificationConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class StackFrameClassifierTest {
    private final JavaStackTraceParser parser = new JavaStackTraceParser();
    private final StackFrameClassifier classifier = new StackFrameClassifier(List.of("com.loja", "com.loja.erp"));
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(FrameClassificationConfiguration.class);

    @ParameterizedTest
    @CsvSource(textBlock = """
            com.loja.App.run, APPLICATION, PROJECT_PACKAGE, com.loja
            com.loja.erp.service.App$1.run, APPLICATION, PROJECT_PACKAGE, com.loja.erp
            com.loja.Pedido.lambda$salvar$0, APPLICATION, PROJECT_PACKAGE, com.loja
            com.loja.Pedido$$SpringCGLIB$$0.run, GENERATED, CGLIB_PROXY,
            com.loja.Pedido$$EnhancerBySpringCGLIB$$abc.run, GENERATED, CGLIB_PROXY,
            com.loja.App$EnhancerByCGLIB$Helper.run, APPLICATION, PROJECT_PACKAGE, com.loja
            com.loja.App$$Lambda$42.run, GENERATED, LAMBDA_CLASS,
            jdk.proxy2/jdk.proxy2.$Proxy17.run, GENERATED, JDK_PROXY,
            java.base@21/java.lang.Thread.run, JDK, JDK_PACKAGE, java
            com.loja.Pedido$Proxy$_$$_WeldClientProxy.salvar, GENERATED, WELD_PROXY,
            com.loja.Pedido$Proxy$_$$_WeldSubclass.salvar, GENERATED, WELD_PROXY,
            com.loja.Pedido$Proxy$_$$_WeldEnterpriseProxy.salvar, GENERATED, WELD_PROXY,
            deployment.loja.ear.ejb.jar//com.loja.Pedido$$$view12.salvar, GENERATED, EJB_VIEW,
            com.loja.Pedido$HibernateProxy$X1a.salvar, GENERATED, HIBERNATE_PROXY,
            com.loja.Pedido$$$view12Helper.salvar, APPLICATION, PROJECT_PACKAGE, com.loja
            com.loja.PedidoProxy.salvar, APPLICATION, PROJECT_PACKAGE, com.loja
            com.sun.faces.lifecycle.InvokeApplicationPhase.execute, FRAMEWORK, FRAMEWORK_PACKAGE, com.sun.faces
            com.sun.facesx.Exemplo.run, JDK, JDK_PACKAGE, com.sun
            javax.transaction.xa.XAResource.commit, JDK, JDK_PACKAGE, javax.transaction.xa
            javax.naming.InitialContext.lookup, JDK, JDK_PACKAGE, javax.naming
            org.jboss.as.ejb3@26.1.3.Final//org.jboss.as.ejb3.tx.CMTTxInterceptor.processInvocation, FRAMEWORK, FRAMEWORK_PACKAGE, org.jboss.as
            org.jboss.invocation.InterceptorContext.proceed, FRAMEWORK, FRAMEWORK_PACKAGE, org.jboss.invocation
            org.jboss.weld.bean.proxy.ProxyMethodHandler.invoke, FRAMEWORK, FRAMEWORK_PACKAGE, org.jboss.weld
            org.primefaces.component.Button.run, FRAMEWORK, FRAMEWORK_PACKAGE, org.primefaces
            io.undertow.servlet.ServletHandler.handleRequest, FRAMEWORK, FRAMEWORK_PACKAGE, io.undertow
            org.hibernate.internal.SessionImpl.flush, FRAMEWORK, FRAMEWORK_PACKAGE, org.hibernate
            javax.facesx.Bean.process, UNKNOWN, NO_MATCH,
            jakarta.custom.Bean.run, UNKNOWN, NO_MATCH,
            org.jboss.custom.Bean.run, UNKNOWN, NO_MATCH,
            javax.sql.DataSource.getConnection, JDK, JDK_PACKAGE, javax.sql
            org.springframework.web.DispatcherServlet.doDispatch, FRAMEWORK, FRAMEWORK_PACKAGE, org.springframework
            org.apache.catalina.core.ApplicationFilterChain.doFilter, FRAMEWORK, FRAMEWORK_PACKAGE, org.apache.catalina
            javax.servlet.Filter.doFilter, FRAMEWORK, FRAMEWORK_PACKAGE, javax.servlet
            com.zaxxer.hikari.HikariPool.getConnection, LIBRARY, LIBRARY_PACKAGE, com.zaxxer.hikari
            org.apache.commons.lang3.StringUtils.trim, LIBRARY, LIBRARY_PACKAGE, org.apache.commons
            org.postgresql.Driver.connect, LIBRARY, LIBRARY_PACKAGE, org.postgresql
            com.lojas.App.run, UNKNOWN, NO_MATCH,
            com.Loja.App.run, UNKNOWN, NO_MATCH,
            org.springframeworkx.App.run, UNKNOWN, NO_MATCH,
            javascript.App.run, UNKNOWN, NO_MATCH,
            App.run, UNKNOWN, NO_MATCH,
            """)
    void explainsClassification(String call, FrameCategory category, Rule rule, String prefix) {
        var analysis = parser.parse("Error\n at " + call + "(Unknown Source)");
        var item = classifier.classify(analysis).getFirst();
        assertThat(item.category()).isEqualTo(category);
        assertThat(item.rule()).isEqualTo(rule);
        assertThat(item.matchedPrefix()).isEqualTo(prefix);
        assertThat(item.toString()).doesNotContain("com.loja", "org.springframework", "Pedido");
    }

    @ParameterizedTest
    @ValueSource(strings = {"faces", "ejb", "persistence", "enterprise.inject", "inject", "interceptor",
            "transaction", "validation", "ws.rs", "el", "servlet"})
    void recognizesBothEnterpriseNamespaces(String api) {
        for (String namespace : List.of("javax.", "jakarta.")) {
            var trace = parser.parse("Error\n at " + namespace + api + ".Api.run(Unknown Source)");
            assertThat(classifier.classify(trace).getFirst().category()).isEqualTo(FrameCategory.FRAMEWORK);
        }
    }

    @Test
    void moreSpecificBusinessPackageWinsButGeneratedViewStaysGenerated() {
        var rules = new StackFrameClassifier(List.of("org", "org.jboss.as.loja"));
        var trace = parser.parse("""
                Error
                 at org.jboss.as.ejb3.Interceptor.run(Unknown Source)
                 at org.jboss.as.loja.Pedido.run(Pedido.java:84)
                 at org.jboss.as.loja.Pedido$$$view3.run(Unknown Source)
                """);
        assertThat(rules.classify(trace)).extracting(ClassifiedFrame::category)
                .containsExactly(FrameCategory.FRAMEWORK, FrameCategory.APPLICATION, FrameCategory.GENERATED);
    }

    @Test
    void filteringPreservesDuplicatesAndProvenanceAcrossBranches() {
        var analysis = parser.parse("Error\n at java.lang.Thread.run(Thread.java:1)\n"
                + " at com.loja.App.run(App.java:3)\n".repeat(2)
                + "\tSuppressed: IOException\n\t\t... 1 more\nCaused by: Error\n... 2 more");
        var all = classifier.classify(analysis);
        var filtered = classifier.filter(analysis, FrameCategory.APPLICATION);
        assertThat(filtered).extracting(ClassifiedFrame::headerLine).containsExactly(1, 1, 5, 7, 7);
        assertThat(filtered.stream().map(item -> item.frame().traceLine())).containsExactly(3, 4, 4, 3, 4);
        assertThat(filtered.getLast().frame().origin()).isEqualTo(StackFrame.Origin.RECONSTRUCTED);
        assertThat(filtered.getLast().frame().markerLine()).isEqualTo(8);
        assertThat(all).hasSize(6).isEqualTo(classifier.classify(analysis));
        assertThat(all.getFirst().frame()).isSameAs(analysis.exceptions().getFirst().frames().getFirst());
        assertThat(classifier.classify(parser.parse("texto inválido"))).isEmpty();
    }

    @Test
    void respectsSpecificPackagesAndReservesJdk() {
        var rules = new StackFrameClassifier(List.of("org", "java.lang", "org.springframework.local", "org.postgresql"));
        var analysis = parser.parse("Error\n at org.springframework.App.run(App.java:1)\n"
                + " at java.lang.Thread.run(Thread.java:1)\n at org.springframework.local.App.run(App.java:1)\n"
                + " at org.postgresql.Driver.run(Unknown Source)");
        assertThat(rules.classify(analysis)).extracting(ClassifiedFrame::category)
                .containsExactly(FrameCategory.FRAMEWORK, FrameCategory.JDK, FrameCategory.APPLICATION, FrameCategory.LIBRARY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", ".org", "org.", "com..app", "org.*", "a/b", "3abc", "org.foo bar"})
    void rejectsMalformedPackagePrefixes(String prefix) {
        assertThatIllegalArgumentException().isThrownBy(() -> new StackFrameClassifier(List.of(prefix)));
    }

    @Test
    void freezesConfiguredPackages() {
        var prefixes = new ArrayList<>(List.of("com.loja", "com.loja"));
        var rules = new StackFrameClassifier(prefixes);
        prefixes.clear();
        assertThat(rules.classify(parser.parse("Error\n at com.loja.App.run(Unknown Source)")))
                .extracting(ClassifiedFrame::category).containsExactly(FrameCategory.APPLICATION);
    }

    @Test
    void bindsProjectIdsAndKeepsConfigurationsIndependent() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var analysis = parser.parse("Error\n at com.loja.App.run(Unknown Source)\n at br.erp.Item.run(Item.java:1)");
        String base = "bugdetective.classification.projects.";
        context.withPropertyValues(base + first + "[0]=com.loja", base + first + "[1]=br.erp",
                base + second + "[0]=br.erp").run(ctx -> {
            var registry = ctx.getBean(ProjectFrameClassifiers.class);
            assertThat(registry.forProject(first).filter(analysis, FrameCategory.APPLICATION)).hasSize(2);
            assertThat(registry.forProject(second).filter(analysis, FrameCategory.APPLICATION)).hasSize(1);
            assertThat(registry.forProject(UUID.randomUUID()).filter(analysis, FrameCategory.APPLICATION)).isEmpty();
        });
    }

    @Test
    void startsWithoutConfiguration() {
        context.run(ctx -> {
            var rules = ctx.getBean(ProjectFrameClassifiers.class).forProject(UUID.randomUUID());
            var analysis = parser.parse("Error\n at com.loja.App.run(App.java:1)\n at java.lang.Thread.run(Native Method)");
            assertThat(rules.classify(analysis)).extracting(ClassifiedFrame::category)
                    .containsExactly(FrameCategory.UNKNOWN, FrameCategory.JDK);
        });
    }
}
