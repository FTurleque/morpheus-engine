package com.morpheus.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No main source of the reactor reads a system property of the test tooling.
 *
 * <p>The probe of a provider plugin read {@code surefire.test.class.path} before {@code java.class.path} to compose the
 * classpath of the child JVM that executes third-party code: the product knew its test harness, and whoever set that
 * property in the launcher chose the classes loaded by the only path that runs plugin code. It is the only read
 * outside {@code src/test}; this keeps it so.</p>
 *
 * <p>The intention is "this name must not appear in a main source", so the check is textual: a property name is a
 * string, which the bytecode rules do not see as a dependency. A name built by concatenation escapes the scan, and the
 * review reads for it. The test sources keep their reads: a test that launches a child JVM needs the classpath
 * Surefire gives it. Planted violation, seen failing before the fix (AUD-TRV-09): the line
 * {@code ProviderPluginProbeProcess.java:260} naming {@code surefire.test.class.path}.</p>
 */
class MainSourcesReadNoTestHarnessPropertyArchitectureTest {
    private static final String TOOLING_PROPERTY_PREFIX = "\"surefire.";
    private static final String MAIN_SOURCES = "/src/main/java/";

    @Test
    void noMainSourceReadsASurefireProperty() throws IOException {
        Path root = RepositoryRoot.locate();
        List<Path> mains = mainSources(root);

        assertTrue(mains.size() > 500, "too few main sources read (" + mains.size() + ")");
        assertEquals(List.of(), offenders(root, mains),
                "a main source reads a system property of the test tooling: the product must not know its harness");
    }

    @Test
    void aMainSourceNamingASurefirePropertyIsReportedWithItsLineAndATestSourceIsNot(@TempDir Path root)
            throws IOException {
        Path main = Files.createDirectories(root.resolve("m/src/main/java/p")).resolve("Reader.java");
        Path test = Files.createDirectories(root.resolve("m/src/test/java/p")).resolve("ReaderTest.java");
        String reading = "class X {\n    String a = System.getProperty(\"java.class.path\");\n"
                + "    String b = System.getProperty(\"surefire.test.class.path\");\n}\n";
        Files.writeString(main, reading);
        Files.writeString(test, reading);

        assertEquals(List.of("m/src/main/java/p/Reader.java:3"), offenders(root, mainSources(root)));
    }

    private static List<Path> mainSources(Path root) {
        return RepositoryTree.files(root).stream()
                .filter(path -> path.toString().replace('\\', '/').contains(MAIN_SOURCES))
                .filter(path -> path.toString().endsWith(".java"))
                .toList();
    }

    private static List<String> offenders(Path root, List<Path> sources) throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path source : sources) {
            List<String> lines = Files.readAllLines(source);
            for (int index = 0; index < lines.size(); index++) {
                if (lines.get(index).contains(TOOLING_PROPERTY_PREFIX)) {
                    offenders.add(root.relativize(source).toString().replace('\\', '/') + ":" + (index + 1));
                }
            }
        }
        return offenders;
    }
}
