package com.morpheus.sdk.provider.host;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.security.ExternalJarIntegrity;
import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.sdk.provider.ProviderSdk;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ProviderPluginDiscoveryTest {
    @TempDir
    Path directory;

    @Test
    void discoveryIsMetadataOnlyDeterministicAndDoesNotRequireLoadablePluginClasses() throws Exception {
        writeMetadataOnlyJar(directory.resolve("b-provider.jar"), metadata("b-plugin", ProviderSdk.API_VERSION, "1.0.0"));
        writeMetadataOnlyJar(directory.resolve("a-provider.jar"), metadata("a-plugin", ProviderSdk.API_VERSION, "1.0.0"));

        ProviderPluginDiscoveryResult result = new ProviderPluginDiscovery().discover(directory);

        assertEquals(2, result.candidates().size());
        assertEquals("a-provider.jar", result.candidates().get(0).jarPath().getFileName().toString());
        assertEquals("b-provider.jar", result.candidates().get(1).jarPath().getFileName().toString());
        assertTrue(result.candidates().stream().allMatch(ProviderPluginCandidate::compatible));
        assertEquals(2, result.compatibleCount());
    }

    @Test
    void discoveryRetainsOnlyDeterministicBoundedJarSetBeforeInspection() throws Exception {
        for (int index = 0; index <= ProviderPluginDiscovery.MAX_PLUGIN_JARS; index++) {
            Files.write(directory.resolve("plugin-%03d.jar".formatted(index)), new byte[0]);
        }

        ProviderPluginDiscoveryResult result = new ProviderPluginDiscovery().discover(directory);

        assertEquals(ProviderPluginDiscovery.MAX_PLUGIN_JARS, result.candidates().size());
        assertEquals("plugin-000.jar", result.candidates().getFirst().jarPath().getFileName().toString());
        assertEquals("plugin-255.jar", result.candidates().getLast().jarPath().getFileName().toString());
        assertTrue(result.diagnostics().stream().anyMatch(d -> d.code().equals("PLUGIN_SCAN_LIMIT_REACHED")));
    }

    @Test
    void symbolicJarCannotEscapePluginDirectoryDuringDiscovery() throws Exception {
        Path plugins = Files.createDirectory(directory.resolve("plugins"));
        Path external = directory.resolve("external.jar");
        writeMetadataOnlyJar(external, metadata("external-plugin", ProviderSdk.API_VERSION, "1.0.0"));
        Path link = plugins.resolve("linked.jar");
        assumeTrue(createSymlink(link, external), "symbolic links cannot be created in this environment");

        ProviderPluginDiscoveryResult result = new ProviderPluginDiscovery().discover(plugins);
        assertTrue(result.candidates().isEmpty());
    }

    @Test
    void symbolicPluginDirectoryIsRejected() throws Exception {
        Path real = Files.createDirectory(directory.resolve("real-plugins"));
        writeMetadataOnlyJar(real.resolve("provider.jar"), metadata("provider", ProviderSdk.API_VERSION, "1.0.0"));
        Path link = directory.resolve("linked-plugins");
        assumeTrue(createSymlink(link, real), "symbolic links cannot be created in this environment");

        ProviderPluginDiscoveryResult result = new ProviderPluginDiscovery().discover(link);
        assertTrue(result.candidates().isEmpty());
        assertTrue(result.diagnostics().stream().anyMatch(d -> d.code().equals("PLUGIN_PATH_NOT_DIRECTORY")));
    }

    /**
     * A linked ancestor is an ordinary deployment -- an installation directory mounted elsewhere -- so it is
     * followed rather than refused. What discovery owes the operator is the directory it actually enumerated.
     */
    @Test
    void aLinkedAncestorIsResolvedAndTheEnumeratedDirectoryIsDeclared() throws Exception {
        Path real = Files.createDirectories(directory.resolve("real").resolve("plugins"));
        writeMetadataOnlyJar(real.resolve("provider.jar"), metadata("provider", ProviderSdk.API_VERSION, "1.0.0"));
        Path alias = directory.resolve("alias");
        assumeTrue(createSymlink(alias, real.getParent()) || createJunction(alias, real.getParent()),
                "neither a symbolic link nor a junction can be created in this environment");
        Path requested = alias.resolve("plugins");

        ProviderPluginDiscoveryResult result = new ProviderPluginDiscovery().discover(requested);

        Path resolved = real.toRealPath();
        assertEquals(resolved, result.directory());
        assertEquals(resolved.resolve("provider.jar"), result.candidates().getFirst().jarPath());
        ProviderPluginDiagnostic declared = result.diagnostics().stream()
                .filter(d -> d.code().equals("PLUGIN_DIRECTORY_PATH_RESOLVED"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("resolution must be declared: " + result.diagnostics()));
        assertEquals(ProviderPluginDiagnostic.Severity.INFO, declared.severity());
        assertEquals(requested.toAbsolutePath().normalize().toString(), declared.details().get("directory"));
        assertEquals(resolved.toString(), declared.details().get("resolvedDirectory"));

        assertEquals("true", declared.details().get("pathResolved"));

        String remote = ProviderPluginViews.remoteDiscovery(result).toString();
        assertTrue(remote.contains("PLUGIN_DIRECTORY_PATH_RESOLVED"), remote);
        assertFalse(remote.contains(resolved.toString()) || remote.contains(requested.toString()),
                "neither the configured nor the resolved pathname may reach a remote caller: " + remote);
    }

    /**
     * The remote projection is asserted against the production disclosure rule itself, not an approximation of it:
     * the fact of the resolution crosses, its target does not, and the message stays true without the details.
     */
    @Test
    void theRemoteProjectionOfAResolutionCarriesTheFactAndNoServerLocation() throws Exception {
        Path real = Files.createDirectories(directory.resolve("real").resolve("plugins"));
        writeMetadataOnlyJar(real.resolve("provider.jar"), metadata("provider", ProviderSdk.API_VERSION, "1.0.0"));
        Path alias = directory.resolve("alias");
        assumeTrue(createSymlink(alias, real.getParent()) || createJunction(alias, real.getParent()),
                "neither a symbolic link nor a junction can be created in this environment");

        ProviderPluginDiscoveryResult result = new ProviderPluginDiscovery().discover(alias.resolve("plugins"));

        ProviderPluginViews.RemoteProviderDiagnostic projected = ProviderPluginViews.remoteDiscovery(result)
                .diagnostics().stream()
                .filter(d -> d.code().equals("PLUGIN_DIRECTORY_PATH_RESOLVED"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("resolution must reach the remote view: " + result));
        assertEquals(Map.of("pathResolved", "true"), projected.details());
        assertFalse(ServerLocationDisclosure.namesAServerLocation(projected.message()), projected.message());
        projected.details().values().forEach(value ->
                assertFalse(ServerLocationDisclosure.namesAServerLocation(value), value));
        String localMessage = result.diagnostics().stream()
                .filter(d -> d.code().equals("PLUGIN_DIRECTORY_PATH_RESOLVED"))
                .findFirst().orElseThrow().message();
        assertEquals(localMessage, projected.message(), "the same sentence must be true on both transports");
    }

    @Test
    void aDirectoryReachedWithoutAnyLinkDeclaresNoResolution() throws Exception {
        Path real = directory.toRealPath();
        writeMetadataOnlyJar(real.resolve("provider.jar"), metadata("provider", ProviderSdk.API_VERSION, "1.0.0"));

        ProviderPluginDiscoveryResult result = new ProviderPluginDiscovery().discover(real);

        assertEquals(real, result.directory());
        assertTrue(result.diagnostics().isEmpty(), result.diagnostics()::toString);
    }

    @Test
    void incompatibleSdkVersionIsVisibleButNotActivable() throws Exception {
        writeMetadataOnlyJar(directory.resolve("future.jar"), metadata("future-plugin", 999, "1.0.0"));
        ProviderPluginCandidate candidate = new ProviderPluginDiscovery().discover(directory).candidates().getFirst();
        assertEquals(ProviderPluginStatus.INCOMPATIBLE, candidate.status());
        assertFalse(candidate.compatible());
        assertTrue(candidate.diagnostics().stream().anyMatch(d -> d.code().equals("SDK_API_VERSION_MISMATCH")));
    }

    /** Built against 1.2.5, a plugin calls constructors 1.2.6 does not have: it is refused by name, never loaded. */
    @Test
    void aPluginBuiltForTheFirstSdkApiIsRefusedByNameBeforeAnyOfItIsLoaded() throws Exception {
        // The real path: a temporary directory named in its 8.3 form adds its own diagnostic ahead of the refusal.
        Path plugins = directory.toRealPath();
        Path jar = plugins.resolve("first-api.jar");
        writeMetadataOnlyJar(jar, metadata("first-api", 1, "1.0.0"));

        ProviderPluginProbeOutcome outcome = new ProviderPluginService(OperationalRecorder.noop())
                .probe(plugins, "first-api", plugins, ExternalJarIntegrity.sha256(jar));

        assertFalse(outcome.success());
        ProviderPluginDiagnostic refusal = outcome.diagnostics().getFirst();
        assertEquals("SDK_API_VERSION_MISMATCH", refusal.code());
        assertEquals("1", refusal.details().get("pluginSdkApiVersion"));
        assertEquals("2", refusal.details().get("runtimeSdkApiVersion"));
    }

    @Test
    void missingOptionalPluginDirectoryIsNonFatal() {
        ProviderPluginDiscoveryResult result = new ProviderPluginDiscovery().discover(directory.resolve("missing"));
        assertTrue(result.candidates().isEmpty());
        assertTrue(result.diagnostics().stream().anyMatch(d -> d.code().equals("PLUGIN_DIRECTORY_NOT_FOUND")));
    }

    @Test
    void activationFailureIsReturnedAsDiagnosticInsteadOfEscaping() throws Exception {
        Path jar = directory.resolve("metadata-only.jar");
        writeMetadataOnlyJar(jar, metadata("metadata-only", ProviderSdk.API_VERSION, "1.0.0"));

        ProviderPluginProbeOutcome outcome = new ProviderPluginService(OperationalRecorder.noop())
                .probe(directory, "metadata-only", directory, ExternalJarIntegrity.sha256(jar));

        assertFalse(outcome.success());
        assertTrue(outcome.diagnostics().stream()
                .anyMatch(d -> d.code().equals("PLUGIN_ACTIVATION_OR_PROBE_FAILED")));
    }

    @Test
    void duplicatePluginIdIsRejectedInsteadOfSelectingFirstJarSilently() throws Exception {
        writeMetadataOnlyJar(directory.resolve("a-duplicate.jar"), metadata("duplicate-plugin", ProviderSdk.API_VERSION, "1.0.0"));
        writeMetadataOnlyJar(directory.resolve("b-duplicate.jar"), metadata("duplicate-plugin", ProviderSdk.API_VERSION, "1.0.0"));

        ProviderPluginProbeOutcome outcome = new ProviderPluginService(OperationalRecorder.noop())
                .probe(directory, "duplicate-plugin", directory, "0".repeat(64));

        assertFalse(outcome.success());
        assertTrue(outcome.diagnostics().stream().anyMatch(d -> d.code().equals("PLUGIN_ID_AMBIGUOUS")));
    }

    private static boolean createSymlink(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
            return true;
        } catch (UnsupportedOperationException | java.io.IOException | SecurityException unsupported) {
            return false;
        }
    }

    /** Windows grants junctions without the symbolic-link privilege, so an ancestor link is testable there too. */
    private static boolean createJunction(Path link, Path target) throws Exception {
        if (!System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win")) return false;
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null || systemRoot.isBlank()) return false;
        Path shell = Path.of(systemRoot, "System32", "cmd.exe");
        if (!Files.isRegularFile(shell)) return false;
        Process process = new ProcessBuilder(
                shell.toString(), "/d", "/c", "mklink", "/J", link.toString(), target.toString())
                .redirectErrorStream(true)
                .start();
        process.getInputStream().readAllBytes();
        return process.waitFor() == 0;
    }

    private static Properties metadata(String pluginId, int sdkApiVersion, String minimumVersion) {
        Properties properties = new Properties();
        properties.setProperty("plugin.id", pluginId);
        properties.setProperty("provider.id", pluginId + "-provider");
        properties.setProperty("plugin.version", "1.0.0");
        properties.setProperty("sdk.apiVersion", Integer.toString(sdkApiVersion));
        properties.setProperty("morpheus.minVersion", minimumVersion);
        return properties;
    }

    private static void writeMetadataOnlyJar(Path path, Properties properties) throws Exception {
        StringWriter metadata = new StringWriter();
        properties.store(metadata, null);
        byte[] bytes = metadata.toString().getBytes(StandardCharsets.UTF_8);
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(path))) {
            jar.putNextEntry(new JarEntry(ProviderSdk.METADATA_PATH));
            jar.write(bytes);
            jar.closeEntry();
        }
    }
}
