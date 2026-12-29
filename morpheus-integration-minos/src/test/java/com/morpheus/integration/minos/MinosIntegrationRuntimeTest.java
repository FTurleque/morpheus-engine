package com.morpheus.integration.minos;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalIntegrationStatus;
import com.morpheus.application.security.ExternalJarIntegrity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinosIntegrationRuntimeTest {
    @TempDir
    Path tempDirectory;

    @Test
    void anAbsentConfigurationIsReportedDisabledAndRegistersNoResolver() {
        MinosIntegrationRuntime runtime =
                MinosIntegrationRuntime.resolve(Map.of(), new Properties(), OperationalRecorder.noop());

        ExternalIntegrationStatus status = runtime.status();

        assertEquals("MINOS", status.system());
        assertEquals("DISABLED", status.state());
        assertFalse(status.configured());
        assertEquals("MINOS integration is not configured", status.message());
        assertEquals(List.of("javaCommand", "timeoutSeconds"), status.details().keySet().stream().sorted().toList());
        assertEquals(runtime.settings().javaCommand(), status.details().get("javaCommand"));
        assertEquals(Long.toString(MinosIntegrationSettings.DEFAULT_TIMEOUT_SECONDS),
                status.details().get("timeoutSeconds"));
        assertTrue(runtime.resolverRegistry().find(MinosMcpExternalReferenceResolver.SYSTEM).isEmpty());
    }

    @Test
    void anInvalidConfigurationIsReportedWithItsOwnErrorAndRegistersNoResolver() {
        Properties properties = new Properties();
        properties.setProperty(MinosIntegrationSettings.TIMEOUT_PROPERTY, "999");
        MinosIntegrationRuntime runtime =
                MinosIntegrationRuntime.resolve(Map.of(), properties, OperationalRecorder.noop());

        ExternalIntegrationStatus status = runtime.status();

        assertEquals("INVALID", status.state());
        assertFalse(status.configured());
        assertEquals(runtime.settings().configurationError().orElseThrow(), status.message());
        assertTrue(runtime.resolverRegistry().find("minos").isEmpty());
    }

    @Test
    void anUnpinnedJarIsConfiguredButUnavailableWithoutLaunchingAnything() throws Exception {
        Path jar = Files.createFile(tempDirectory.resolve("minos.jar"));
        MinosIntegrationRuntime runtime = MinosIntegrationRuntime.resolve(
                Map.of(MinosIntegrationSettings.JAR_ENV, jar.toString(),
                        MinosIntegrationSettings.HOME_ENV, tempDirectory.toString()),
                new Properties(),
                OperationalRecorder.noop());

        ExternalIntegrationStatus status = runtime.status();

        assertEquals(MinosIntegrationSettings.State.CONFIGURED, runtime.settings().state());
        assertEquals("UNAVAILABLE", status.state());
        assertTrue(status.configured());
        assertEquals("MINOS integration is not configured: CONFIGURED", status.message());
        assertEquals(runtime.settings().jarPath().orElseThrow().toString(), status.details().get("jarPath"));
        assertEquals(runtime.settings().homeDirectory().orElseThrow().toString(),
                status.details().get("homeDirectory"));
        assertTrue(runtime.resolverRegistry().find("MINOS").isEmpty());
    }

    @Test
    void aPinnedJarRegistersTheResolverAndASubstitutedJarIsUnavailableBeforeLaunch() throws Exception {
        Path jar = tempDirectory.resolve("minos-pinned.jar");
        Files.writeString(jar, "trusted-content");
        Properties properties = new Properties();
        properties.setProperty(MinosIntegrationSettings.JAR_PROPERTY, jar.toString());
        properties.setProperty(MinosIntegrationSettings.JAR_SHA256_PROPERTY, ExternalJarIntegrity.sha256(jar));
        properties.setProperty(MinosIntegrationSettings.TIMEOUT_PROPERTY, "3");
        MinosIntegrationRuntime runtime =
                MinosIntegrationRuntime.resolve(Map.of(), properties, OperationalRecorder.noop());
        Files.writeString(jar, "substituted-content");

        ExternalIntegrationStatus status = runtime.status();

        assertTrue(runtime.settings().enabled());
        assertEquals(MinosMcpExternalReferenceResolver.SYSTEM,
                runtime.resolverRegistry().find("minos").orElseThrow().system());
        assertEquals("UNAVAILABLE", status.state());
        assertTrue(status.configured());
        assertEquals("MINOS JAR integrity verification failed immediately before launch", status.message());
        assertEquals("3", status.details().get("timeoutSeconds"));
    }

    @Test
    void anIntactJarThatCannotBeCopiedPrivatelyIsNotReportedAsAnIntegrityFailure() throws Exception {
        Path jar = Files.writeString(tempDirectory.resolve("minos-intact.jar"), "trusted-content");
        Path shared = Files.createDirectory(tempDirectory.resolve("shared"));
        StatusUnderAnotherTemporaryDirectory.openToAnotherAccount(shared);

        List<String> open = StatusUnderAnotherTemporaryDirectory.ask(
                jar, shared, tempDirectory.resolve("open.txt"));
        List<String> missing = StatusUnderAnotherTemporaryDirectory.ask(
                jar, tempDirectory.resolve("missing"), tempDirectory.resolve("missing.txt"));

        String refusal = "MINOS was not launched: no private copy of the trusted external JAR could be made: ";
        String openMessage = refusal + "the temporary directory is open to another account or does not guarantee a"
                + " private file, set java.io.tmpdir, or TMP and TEMP on Windows, to a directory reserved for the account"
                + " that runs MORPHEUS";
        String missingMessage = refusal + "the JAR cannot be read or its copy cannot be written or read back, check"
                + " the temporary directory and the free space";
        assertEquals(List.of("UNAVAILABLE", openMessage, openMessage), open);
        assertEquals(List.of("UNAVAILABLE", missingMessage, missingMessage), missing);
        try (var left = Files.list(shared)) {
            assertEquals(List.of(), left.toList());
        }
    }
}
