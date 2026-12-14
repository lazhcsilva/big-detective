package br.com.bugdetective.sourceindex;

import br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery;
import org.junit.jupiter.api.Test;

import java.util.*;

import static br.com.bugdetective.sourceindex.domain.discovery.ProjectDiscovery.*;
import static org.assertj.core.api.Assertions.assertThat;

class ProjectDiscoveryTest {
    private final ProjectDiscovery discovery = new ProjectDiscovery();

    private Result discover(Map<String, String> files) {
        return discovery.discover(files.keySet(), files::get, Map.of());
    }

    @Test
    void mavenModulesKeepDistinctSourcePathsAndDependencies() {
        var result = discover(Map.of(
                "pom.xml", "<project><modules><module>web</module><module>missing</module></modules></project>",
                "web/pom.xml", """
                        <project><artifactId>web</artifactId>
                        <properties><maven.compiler.release>17</maven.compiler.release></properties>
                        <dependencies><dependency><groupId>org.example</groupId><artifactId>core</artifactId>
                        <version>1</version></dependency></dependencies></project>
                        """,
                "web/src/main/java/A.java", "", "web/src/test/java/A.java", ""));
        assertThat(result.modules()).extracting(ProjectDiscovery.Module::key).containsExactly(".", "web");
        var web = result.modules().getLast();
        assertThat(web.javaLevel()).isEqualTo(17);
        assertThat(web.dependencies()).containsExactly(new Dependency("org.example:core:1", "compile", "web/pom.xml"));
        assertThat(result.production()).containsExactly(new Source("web/src/main/java/A.java", "web", "web/src/main/java", Scope.MAIN));
        assertThat(result.warnings()).contains(new Finding(Warning.MISSING_MODULE, "missing"));
    }

    @Test
    void eclipseAndAntDescribeOneLegacyModule() {
        var result = discover(Map.of(
                ".project", "<projectDescription><name>Legacy</name></projectDescription>",
                ".classpath", """
                        <classpath><classpathentry kind="src" path="java"/>
                        <classpathentry kind="src" path="qa"><attributes><attribute name="test" value="true"/></attributes></classpathentry>
                        <classpathentry kind="lib" path="lib/api.jar"/>
                        <classpathentry kind="con" path="JRE_CONTAINER/JavaSE-1.8"/></classpath>
                        """,
                "build.xml", "<project name='Legacy'><target><javac srcdir='java' source='1.8'/></target></project>",
                "java/A.java", "", "qa/A.java", ""));
        var module = result.modules().getFirst();
        assertThat(module.kinds()).containsExactlyInAnyOrder(Kind.ANT, Kind.ECLIPSE);
        assertThat(module.levelOrigins()).containsExactly(".classpath", "build.xml");
        assertThat(module.javaLevel()).isEqualTo(8);
        assertThat(module.dependencies()).containsExactly(new Dependency("lib/api.jar", "classpath", ".classpath"));
        assertThat(result.sources()).extracting(Source::scope).containsExactly(Scope.MAIN, Scope.TEST);
    }

    @Test
    void gradleIncludesAndToolchainsAreStatic() {
        var result = discover(Map.of(
                "settings.gradle.kts", "rootProject.name = \"demo\"\ninclude(\":app\", \":lib\")",
                "app/build.gradle.kts", """
                        java {
                            toolchain {
                                languageVersion = JavaLanguageVersion.of(21)
                            }
                        }
                        implementation(project(":lib"))
                        sourceSets.test.java.srcDir("checks")
                        """,
                "lib/build.gradle", "sourceCompatibility = '11'\ntestImplementation 'a:b:1'",
                "app/checks/A.java", "", "lib/src/A.java", ""));
        assertThat(result.modules().getFirst().declaredModules()).containsExactly("app", "lib");
        assertThat(result.modules().get(1).javaLevel()).isEqualTo(21);
        assertThat(result.modules().get(1).dependencies()).extracting(Dependency::notation).containsExactly(":lib");
        assertThat(result.modules().getLast().javaLevel()).isEqualTo(11);
        assertThat(result.production()).extracting(Source::module).containsExactly("lib");
    }

    @Test
    void ignoresExcludedPathsResourcesAndUnknownSiblings() {
        var paths = List.of(".env", "../pom.xml", ".git/build.xml", "/.classpath", "target/A.java",
                "generated/B.java", "Main.java", "config/X.java", "src/A.java", "src/test/T.java",
                "src/main/resources/X.java", "src/integrationTest/java/T.java", "build/build.gradle");
        var result = discovery.discover(paths, p -> { throw new AssertionError(p); }, Map.of());
        assertThat(result.production()).extracting(Source::path).containsExactly("Main.java", "src/A.java");
        assertThat(result.sources()).hasSize(4);
        assertThat(result).isEqualTo(discovery.discover(paths.reversed(), p -> null, Map.of()));
    }

    @Test
    void rejectsDtdAndMalformedXmlWhileRetainingSources() {
        var result = discover(Map.of("pom.xml", "<!DOCTYPE project SYSTEM 'file:///missing'><project/>",
                "build.xml", "<project>", "src/A.java", ""));
        assertThat(result.warnings()).contains(new Finding(Warning.INVALID_DESCRIPTOR, "pom.xml"),
                new Finding(Warning.INVALID_DESCRIPTOR, "build.xml"), new Finding(Warning.JAVA_LEVEL_UNKNOWN, "."));
        assertThat(result.production()).hasSize(1);
    }

    @Test
    void dynamicGradleAndUnsafeDeclarationsRemainUnresolved() {
        var result = discover(Map.of("settings.gradle", "include '../other'\ninclude modules",
                "build.gradle", "// sourceCompatibility = 17\nsourceCompatibility = getJavaVersion()\nimplementation libs.core"));
        assertThat(result.warnings()).extracting(Finding::code)
                .contains(Warning.DYNAMIC_CONFIGURATION, Warning.INVALID_PATH, Warning.JAVA_LEVEL_UNKNOWN);
        assertThat(result.modules().getFirst().dependencies()).isEmpty();
    }

    @Test
    void explicitSettingsResolveConflictsAndCustomLayouts() {
        var files = Map.of("build.gradle", "sourceCompatibility = 11\ntargetCompatibility = 17", "code/X.java", "");
        assertThat(discover(files).warnings()).extracting(Finding::code)
                .contains(Warning.JAVA_LEVEL_CONFLICT, Warning.UNCLASSIFIED_SOURCE);
        var result = discovery.discover(files.keySet(), files::get, Map.of(".", new Settings(11, Map.of("code", Scope.MAIN))));
        assertThat(result.warnings()).isEmpty();
        assertThat(result.modules().getFirst().levelOrigins()).containsExactly("manual");
        assertThat(result.production()).hasSize(1);
    }

    @Test
    void conditionalBlocksDoNotProveJavaLevel() {
        var result = discover(Map.of("build.gradle", "if (legacy) {\nsourceCompatibility = 8\n}"));
        assertThat(result.modules().getFirst().javaLevel()).isNull();
        assertThat(result.warnings()).extracting(Finding::code).contains(Warning.DYNAMIC_CONFIGURATION);
    }

    @Test
    void broadManualRootDoesNotPromoteTestsOrResources() {
        var result = discovery.discover(List.of("src/A.java", "src/test/T.java", "src/main/resources/Z.java"),
                p -> null, Map.of(".", new Settings(8, Map.of("src", Scope.MAIN))));
        assertThat(result.production()).extracting(Source::path).containsExactly("src/A.java");
        assertThat(result.warnings()).extracting(Finding::code).contains(Warning.ROOT_CONFLICT);
    }
}
