package com.morpheus.integration.nexus;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.transport.mcp.McpPeerAdmission;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NexusIntegrationSettingsTest {
    @TempDir
    Path tempDirectory;

    @Test
    void absentConfigurationDisablesNexusWithoutError() {
        NexusIntegrationSettings settings = NexusIntegrationSettings.resolve(Map.of(), new Properties());
        assertEquals(NexusIntegrationSettings.State.DISABLED, settings.state());
        assertFalse(settings.enabled());
        assertTrue(settings.configurationError().isEmpty());
        assertEquals(20, settings.timeout().toSeconds());
    }

    @Test
    void javaPropertiesOverrideEnvironmentAndValidRunnerEnablesIntegration() throws Exception {
        Path envJar = Files.createFile(tempDirectory.resolve("env-nexus.jar"));
        Path propertyJar = Files.createFile(tempDirectory.resolve("property-nexus.jar"));
        Properties properties = new Properties();
        properties.setProperty(NexusIntegrationSettings.JAR_PROPERTY, propertyJar.toString());
        properties.setProperty(NexusIntegrationSettings.TIMEOUT_PROPERTY, "37");
        Path launcher = Path.of(NexusIntegrationSettings.resolve(Map.of(), new Properties()).javaCommand());
        properties.setProperty(NexusIntegrationSettings.JAVA_PROPERTY, launcher.toString());

        NexusIntegrationSettings settings = NexusIntegrationSettings.resolve(
                Map.of(
                        NexusIntegrationSettings.JAR_ENV, envJar.toString(),
                        NexusIntegrationSettings.TIMEOUT_ENV, "12"),
                properties);

        assertEquals(NexusIntegrationSettings.State.CONFIGURED, settings.state());
        assertEquals(propertyJar.toAbsolutePath().normalize(), settings.jarPath().orElseThrow());
        assertEquals(launcher.toRealPath().toString(), settings.javaCommand());
        assertEquals(37, settings.timeout().toSeconds());
    }

    @Test
    void invalidRunnerOrTimeoutIsNonFatalButIntegrationBecomesInvalid() {
        NexusIntegrationSettings missingJar = NexusIntegrationSettings.resolve(
                Map.of(NexusIntegrationSettings.JAR_ENV, tempDirectory.resolve("missing.jar").toString()),
                new Properties());
        assertEquals(NexusIntegrationSettings.State.INVALID, missingJar.state());
        assertFalse(missingJar.enabled());

        Properties properties = new Properties();
        properties.setProperty(NexusIntegrationSettings.TIMEOUT_PROPERTY, "999");
        NexusIntegrationSettings invalidTimeout = NexusIntegrationSettings.resolve(Map.of(), properties);
        assertEquals(NexusIntegrationSettings.State.INVALID, invalidTimeout.state());
    }

    @Test
    void aPinnedJarThatStillMatchesPassesTheIntegrityCheckAndIsLaunched() throws Exception {
        Path jar = tempDirectory.resolve("nexus-unchanged.jar");
        Files.writeString(jar, "trusted-content, and not a server");
        Properties properties = new Properties();
        properties.setProperty(NexusIntegrationSettings.JAR_PROPERTY, jar.toString());
        properties.setProperty(
                NexusIntegrationSettings.JAR_SHA256_PROPERTY,
                com.morpheus.application.security.ExternalJarIntegrity.sha256(jar));
        properties.setProperty(NexusIntegrationSettings.TIMEOUT_PROPERTY, "1");
        NexusIntegrationSettings settings = NexusIntegrationSettings.resolve(Map.of(), properties);

        NexusIntegrationException failure = assertThrows(
                NexusIntegrationException.class,
                () -> new NexusMcpContextGateway(
                        settings, OperationalRecorder.noop(), new McpPeerAdmission(1)));

        assertFalse(failure.getMessage().contains("integrity verification"), failure.getMessage());
        assertTrue(failure.getMessage().startsWith("cannot start or initialize NEXUS MCP server")
                        || failure.getMessage().contains("deadline"),
                failure.getMessage());
    }

    @Test
    void pinnedJarIsReverifiedImmediatelyBeforeLaunch() throws Exception {
        Path jar = tempDirectory.resolve("nexus.jar");
        Files.writeString(jar, "trusted-content");
        Properties properties = new Properties();
        properties.setProperty(NexusIntegrationSettings.JAR_PROPERTY, jar.toString());
        properties.setProperty(
                NexusIntegrationSettings.JAR_SHA256_PROPERTY,
                com.morpheus.application.security.ExternalJarIntegrity.sha256(jar));

        NexusIntegrationSettings settings = NexusIntegrationSettings.resolve(Map.of(), properties);
        assertEquals(NexusIntegrationSettings.State.CONFIGURED, settings.state());
        assertTrue(settings.jarSha256().isPresent());

        Files.writeString(jar, "substituted-content");
        NexusIntegrationException failure = assertThrows(
                NexusIntegrationException.class,
                () -> new NexusMcpContextGateway(
                        settings, OperationalRecorder.noop(), new McpPeerAdmission(1)));
        assertTrue(failure.getMessage().contains("immediately before launch"));
    }

    @Test
    void pinWithoutJarOrMalformedPinFailsClosed() throws Exception {
        NexusIntegrationSettings missingJar = NexusIntegrationSettings.resolve(
                Map.of(NexusIntegrationSettings.JAR_SHA256_ENV, "0".repeat(64)),
                new Properties());
        assertEquals(NexusIntegrationSettings.State.INVALID, missingJar.state());

        Path jar = Files.createFile(tempDirectory.resolve("malformed.jar"));
        NexusIntegrationSettings malformed = NexusIntegrationSettings.resolve(
                Map.of(
                        NexusIntegrationSettings.JAR_ENV, jar.toString(),
                        NexusIntegrationSettings.JAR_SHA256_ENV, "not-a-digest"),
                new Properties());
        assertEquals(NexusIntegrationSettings.State.INVALID, malformed.state());
    }
}
