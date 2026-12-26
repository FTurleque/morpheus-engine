package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server serves no provider-plugin tool: the manifest rows {@code provider.plugins.discover} and
 * {@code provider.plugins.probe} say {@code EXPLICITLY_NOT_EXPOSED} in their {@code mcp} column, and no wiring of this
 * module can make that false.
 */
class MorpheusMcpServesNoProviderPluginToolTest {

    @TempDir
    Path temporaryDirectory;

    private Set<String> servedToolNames() {
        List<McpServerFeatures.SyncToolSpecification> served = MorpheusMcpServer.toolSpecifications(
                temporaryDirectory.resolve("plugins.db").toAbsolutePath().normalize(),
                new ExternalReferenceResolverRegistry(List.of()),
                McpServerTestDefaults.unconfiguredTechnicalContext(),
                McpServerTestDefaults.deniedWriteCapability(),
                OperationalRecorder.noop(),
                McpServerTestDefaults.noProviders());
        Set<String> names = new TreeSet<>();
        served.forEach(specification -> names.add(specification.tool().name()));
        return names;
    }

    @Test
    void noServedToolNameCarriesProviderPlugin() {
        Set<String> names = servedToolNames();

        assertTrue(names.size() > new MorpheusMcpToolCatalog().tools().size(), "too few tools to be read: " + names);
        assertEquals(Set.of(), filtered(names, "provider_plugin"), "served tools that name a provider plugin");
    }

    @Test
    void theDiscoveryToolAndTheRetiredProbeAreNotServed() {
        Set<String> names = servedToolNames();

        assertFalse(names.contains("discover_provider_plugins"), "metadata discovery is not model-facing");
        assertFalse(names.contains("probe_provider_plugin"), "executing third-party code is not model-facing");
    }

    @Test
    void theCatalogueDefinesNoPluginTool() {
        Set<String> catalogued = new TreeSet<>();
        new MorpheusMcpToolCatalog().tools().forEach(tool -> catalogued.add(tool.name()));

        assertFalse(catalogued.isEmpty());
        assertEquals(Set.of(), filtered(catalogued, "plugin"), "catalogue tools that name a plugin");
    }

    @Test
    void theModuleDoesNotCarryTheProviderPluginHost() {
        String pluginHostClass = "com.morpheus.sdk.provider.host.ProviderPluginDiscovery";

        ClassNotFoundException refusal = assertThrows(ClassNotFoundException.class,
                () -> Class.forName(pluginHostClass),
                "a module that serves no plugin tool has no reason to reach the plugin host");

        assertEquals(pluginHostClass, refusal.getMessage());
    }

    private static Set<String> filtered(Set<String> names, String fragment) {
        Set<String> found = new TreeSet<>();
        names.stream().filter(name -> name.contains(fragment)).forEach(found::add);
        return found;
    }
}
