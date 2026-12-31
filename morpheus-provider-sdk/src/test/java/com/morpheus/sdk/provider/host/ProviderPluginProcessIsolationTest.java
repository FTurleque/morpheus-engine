package com.morpheus.sdk.provider.host;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.security.ExternalJarIntegrity;
import com.morpheus.sdk.provider.MorpheusProviderPlugin;
import com.morpheus.sdk.provider.ProviderSdk;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A worker that is killed, or that its plugin ends, leaves its copy of the JAR behind. The property gives the workers a
 * temporary directory of their own, emptied after each test, so that no copy stays in the one of the machine.
 */
@Isolated
class ProviderPluginProcessIsolationTest {
    private static final int LEAK_STRESS_ITERATIONS = 12;

    @TempDir
    Path directory;
    @TempDir
    Path workerTemporaryDirectory;
    private String configuredTemporaryDirectory;

    @BeforeEach
    void giveTheWorkersATemporaryDirectoryOfTheirOwn() {
        configuredTemporaryDirectory = System.getProperty("java.io.tmpdir");
        System.setProperty("java.io.tmpdir", workerTemporaryDirectory.toString());
    }

    @AfterEach
    void removeWhatTheWorkersLeft() throws Exception {
        System.setProperty("java.io.tmpdir", configuredTemporaryDirectory);
        List<Path> left;
        try (var entries = Files.list(workerTemporaryDirectory)) {
            left = entries.toList();
        }
        for (Path copy : left) {
            deleteOnceItsWorkerIsDead(copy);
        }
    }

    /** Windows refuses to delete the copy as long as the worker that loaded it lives. */
    private static void deleteOnceItsWorkerIsDead(Path copy) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (true) {
            try {
                Files.deleteIfExists(copy);
                return;
            } catch (IOException stillOpen) {
                if (System.nanoTime() > deadline) {
                    throw stillOpen;
                }
                TimeUnit.MILLISECONDS.sleep(50);
            }
        }
    }

    @Test
    void nonCooperativeProbeAndItsDescendantAreTerminatedWithoutBlockingMorpheus() throws Exception {
        Path jar = pluginJar(
                "blocking.jar",
                "blocking-plugin",
                "blocking-provider",
                TestBlockingProviderPlugin.class);
        ProviderPluginService service = service(Duration.ofSeconds(3));

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            ProviderPluginProbeOutcome outcome = service.probe(
                    directory,
                    "blocking-plugin",
                    directory,
                    ExternalJarIntegrity.sha256(jar));

            assertFalse(outcome.success());
            assertTrue(outcome.diagnostics().stream()
                    .anyMatch(diagnostic -> diagnostic.code().equals("PLUGIN_PROBE_TIMEOUT")));
        });

        assertDescendantTerminated(directory.resolve(TestBlockingProviderPlugin.CHILD_PID_FILE));
    }

    @Test
    void successfulProbeCannotLeaveDescendantRunningAfterWorkerExit() throws Exception {
        Path jar = pluginJar(
                "successful-descendant.jar",
                "successful-descendant-plugin",
                "successful-descendant-provider",
                TestSuccessfulDescendantProviderPlugin.class);
        ProviderPluginService service = service(Duration.ofSeconds(5));

        ProviderPluginProbeOutcome outcome = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> service.probe(
                directory,
                "successful-descendant-plugin",
                directory,
                ExternalJarIntegrity.sha256(jar)));

        assertTrue(outcome.success(), outcome.diagnostics().toString());
        assertDescendantTerminated(directory.resolve(TestSuccessfulDescendantProviderPlugin.CHILD_PID_FILE));
    }

    @Test
    void descendantSpawnedJustBeforeWorkerExitIsTerminatedWithoutHavingBeenObserved() throws Exception {
        Path jar = pluginJar(
                "late-descendant.jar",
                "late-descendant-plugin",
                "late-descendant-provider",
                TestLateDescendantProviderPlugin.class);
        ProviderPluginService service = service(Duration.ofSeconds(10));

        ProviderPluginProbeOutcome outcome = assertTimeoutPreemptively(Duration.ofSeconds(20), () -> service.probe(
                directory,
                "late-descendant-plugin",
                directory,
                ExternalJarIntegrity.sha256(jar)));

        assertTrue(outcome.success(), outcome.diagnostics().toString());
        assertDescendantTerminated(directory.resolve(TestLateDescendantProviderPlugin.CHILD_PID_FILE));
    }

    @Test
    void repeatedLateDescendantProbesNeverLeakAProcess() throws Exception {
        Path jar = pluginJar(
                "late-descendant-stress.jar",
                "late-descendant-plugin",
                "late-descendant-provider",
                TestLateDescendantProviderPlugin.class);
        ProviderPluginService service = service(Duration.ofSeconds(10));
        Path pidFile = directory.resolve(TestLateDescendantProviderPlugin.CHILD_PID_FILE);
        String sha256 = ExternalJarIntegrity.sha256(jar);
        List<Long> leaked = new ArrayList<>();

        for (int iteration = 0; iteration < LEAK_STRESS_ITERATIONS; iteration++) {
            Files.deleteIfExists(pidFile);
            ProviderPluginProbeOutcome outcome = service.probe(directory, "late-descendant-plugin", directory, sha256);
            assertTrue(outcome.success(), outcome.diagnostics().toString());

            long childPid = Long.parseLong(Files.readString(pidFile).trim());
            ProcessHandle.of(childPid).filter(ProcessHandle::isAlive).ifPresent(handle -> {
                handle.destroyForcibly();
                leaked.add(handle.pid());
            });
        }

        assertEquals(List.of(), leaked,
                "every probe descendant must be terminated by the worker before it exits");
    }

    @Test
    void aSuccessfulProbeLeavesNoStagingDirectoryBehind() throws Exception {
        Path jar = pluginJar(
                "staging-success.jar",
                "successful-descendant-plugin",
                "successful-descendant-provider",
                TestSuccessfulDescendantProviderPlugin.class);
        List<Path> before = stagingDirectories();

        ProviderPluginProbeOutcome outcome = service(Duration.ofSeconds(10))
                .probe(directory, "successful-descendant-plugin", directory, ExternalJarIntegrity.sha256(jar));

        assertTrue(outcome.success(), outcome.diagnostics().toString());
        assertEquals(before, stagingDirectories(), "a successful probe must remove its staging directory");
    }

    @Test
    void aFailedProbeAlsoLeavesNoStagingDirectoryBehind() throws Exception {
        Path jar = pluginJar(
                "staging-failure.jar",
                "blocking-plugin",
                "blocking-provider",
                TestBlockingProviderPlugin.class);
        List<Path> before = stagingDirectories();

        ProviderPluginProbeOutcome outcome = service(Duration.ofSeconds(2))
                .probe(directory, "blocking-plugin", directory, ExternalJarIntegrity.sha256(jar));

        assertFalse(outcome.success(), "the blocking fixture must not report success");
        assertEquals(before, stagingDirectories(), "a failed probe must remove its staging directory too");
    }

    /** MORPHEUS stages in the directory this JVM started with: the JDK reads the property once. */
    private List<Path> stagingDirectories() throws IOException {
        Path temp = Path.of(configuredTemporaryDirectory);
        try (var entries = Files.list(temp)) {
            return entries
                    .filter(path -> path.getFileName().toString().startsWith("morpheus-provider-probe-"))
                    .sorted()
                    .toList();
        }
    }

    @Test
    void aProbeFailureAfterAVerifiedPinIsNotReportedAsAPinMismatch() throws Exception {
        Path jar = pluginJar(
                "malformed-result.jar",
                "malformed-result-plugin",
                "malformed-result-provider",
                TestMalformedResultProviderPlugin.class);

        // The real path, so the exact list below is not joined by the declaration of a resolved directory.
        ProviderPluginProbeOutcome outcome = service(Duration.ofSeconds(10)).probe(
                directory.toRealPath(),
                "malformed-result-plugin",
                directory,
                ExternalJarIntegrity.sha256(jar));

        assertFalse(outcome.success());
        assertEquals(
                List.of("PLUGIN_ACTIVATION_OR_PROBE_FAILED"),
                outcome.diagnostics().stream().map(ProviderPluginDiagnostic::code).toList());
        assertEquals("IllegalArgumentException", outcome.diagnostics().getFirst().details().get("reasonType"));
    }

    @Test
    void childEnvironmentKeepsExecutionVariablesButDropsSecretsAndJvmInjection() {
        Map<String, String> environment = new LinkedHashMap<>();
        environment.put("MORPHEUS_TOKEN", "secret");
        environment.put("JAVA_TOOL_OPTIONS", "-javaagent:unexpected.jar");
        environment.put("PATH", "/safe/execution/path");
        environment.put("LANG", "fr_FR.UTF-8");
        environment.put("TMPDIR", "/tmp/morpheus");

        ProviderPluginProbeProcess.sanitizeEnvironment(environment);

        assertEquals(Map.of(
                "PATH", "/safe/execution/path",
                "LANG", "fr_FR.UTF-8",
                "TMPDIR", "/tmp/morpheus"), environment);
    }

    private ProviderPluginService service(Duration timeout) {
        return new ProviderPluginService(
                new ProviderPluginDiscovery(),
                new ProviderPluginActivator(),
                new ProviderPluginProbeProcess(
                        timeout, OperationalRecorder.noop(), ProbeTestClasspath.supplier()));
    }

    private void assertDescendantTerminated(Path childPidFile) throws Exception {
        assertTrue(Files.isRegularFile(childPidFile), "plugin must have spawned its descendant fixture");
        long childPid = Long.parseLong(Files.readString(childPidFile).trim());
        ProcessHandle.of(childPid).filter(ProcessHandle::isAlive).ifPresent(handle -> {
            try {
                handle.onExit().get(5, TimeUnit.SECONDS);
            } catch (Exception failure) {
                throw new AssertionError("probe descendant did not terminate", failure);
            }
        });
        assertTrue(
                ProcessHandle.of(childPid).map(handle -> !handle.isAlive()).orElse(true),
                "probe descendant must not survive the worker process");
    }

    private Path pluginJar(
            String fileName,
            String pluginId,
            String providerId,
            Class<? extends MorpheusProviderPlugin> pluginClass) throws Exception {
        Path jar = directory.resolve(fileName);
        Properties properties = new Properties();
        properties.setProperty("plugin.id", pluginId);
        properties.setProperty("provider.id", providerId);
        properties.setProperty("plugin.version", "1.0.0");
        properties.setProperty("sdk.apiVersion", Integer.toString(ProviderSdk.API_VERSION));
        properties.setProperty("morpheus.minVersion", "1.0.0");

        StringWriter metadata = new StringWriter();
        properties.store(metadata, null);
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry(ProviderSdk.METADATA_PATH));
            output.write(metadata.toString().getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            output.putNextEntry(new JarEntry("META-INF/services/" + MorpheusProviderPlugin.class.getName()));
            output.write((pluginClass.getName() + "\n").getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return jar;
    }
}
