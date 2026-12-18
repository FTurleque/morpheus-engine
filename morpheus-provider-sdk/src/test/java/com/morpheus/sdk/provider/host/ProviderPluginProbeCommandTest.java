package com.morpheus.sdk.provider.host;

import com.morpheus.application.operability.OperationalRecorder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The classpath of the JVM that runs third-party probe code is the host's own, and nothing else chooses it.
 *
 * <p>The production constructor read {@code surefire.test.class.path} before {@code java.class.path}, so a test
 * harness property chose the classes loaded by the only path that executes plugin code. A test cannot pose that
 * property without racing the tests that read it, so the supplier is the seam and the absence of any read of a
 * {@code surefire.} property in main sources is held by {@code MainSourcesReadNoTestHarnessPropertyArchitectureTest}.</p>
 */
class ProviderPluginProbeCommandTest {
    private static final String UNAVAILABLE = "current JVM classpath is unavailable";

    @TempDir
    Path directory;

    private final ProviderPluginCandidate candidate = new ProviderPluginCandidate(
            Path.of("plugin.jar"), Optional.empty(), ProviderPluginStatus.INVALID, List.of());

    @Test
    void theChildClasspathIsTheHostClasspathWhateverTheTestHarnessSets() {
        ProviderPluginProbeProcess process = new ProviderPluginProbeProcess(OperationalRecorder.noop());

        List<String> command = process.command(candidate, directory, "0".repeat(64), directory.resolve("result"));

        assertEquals(System.getProperty("java.class.path"), command.get(command.indexOf("-cp") + 1));
    }

    @Test
    void aClasspathSupplierChoosesTheChildClasspathAndNothingElseDoes() {
        ProviderPluginProbeProcess process = new ProviderPluginProbeProcess(
                Duration.ofSeconds(1), OperationalRecorder.noop(), () -> "supplied-classpath");

        List<String> command = process.command(candidate, directory, "0".repeat(64), directory.resolve("result"));

        assertEquals("supplied-classpath", command.get(command.indexOf("-cp") + 1));
    }

    @Test
    void anEmptyHostClasspathIsRefusedByNameAndNoResultFileIsWritten() throws Exception {
        for (String unavailable : new String[] {"", "  ", null}) {
            ProviderPluginProbeProcess process = new ProviderPluginProbeProcess(
                    Duration.ofSeconds(1), OperationalRecorder.noop(), () -> unavailable);

            ProviderPluginProbeProcessException refusal = assertThrows(ProviderPluginProbeProcessException.class,
                    () -> process.probe(candidate, directory, "0".repeat(64)));

            assertEquals(UNAVAILABLE, refusal.getMessage());
            assertFalse(refusal.timeout());
        }
        try (var entries = Files.list(directory)) {
            assertEquals(List.of(), entries.toList(), "nothing may be written under the workspace");
        }
    }
}
