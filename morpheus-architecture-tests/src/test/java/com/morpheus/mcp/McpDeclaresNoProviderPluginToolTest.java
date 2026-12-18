package com.morpheus.mcp;

import com.morpheus.architecture.RepositoryRoot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The MCP module declares no provider-plugin tool, under any wiring (requirement "Le module MCP NE DOIT déclarer
 * aucun outil de plugin provider", capability {@code public-surface-convergence}).
 */
class McpDeclaresNoProviderPluginToolTest {

    @Test
    void noMainSourceOfTheMcpModuleDeclaresAProviderPluginTool() {
        ProviderPluginToolDeclarations.assertNoneDeclared();
    }

    @Test
    void theScanReadsTheMainSourcesOfTheMcpModule() {
        Map<String, String> sources = ProviderPluginToolDeclarations.sourcesOfTheModule(RepositoryRoot.locate());

        assertFalse(sources.isEmpty(), "an empty scan would pass on anything");
        assertTrue(sources.containsKey("morpheus-mcp/src/main/java/com/morpheus/mcp/server/MorpheusMcpServer.java"),
                "the scan must reach the server of the module: " + sources.keySet());
    }

    @Test
    void aToolDeclaredBehindAnUnwiredConstructorIsNamedWithItsSource() {
        Map<String, String> planted = Map.of(
                "morpheus-mcp/src/main/java/com/morpheus/mcp/Planted.java",
                "public Planted(Path directory) { tool(\"discover_provider_plugins\"); }",
                "morpheus-mcp/src/main/java/com/morpheus/mcp/Clean.java",
                "public Clean() { tool(\"get_product_info\"); }");

        assertEquals(
                List.of("morpheus-mcp/src/main/java/com/morpheus/mcp/Planted.java names discover_provider_plugins"),
                ProviderPluginToolDeclarations.offenders(planted));
    }

    @Test
    void theRetiredProbeNameIsRefusedToo() {
        Map<String, String> planted = Map.of("A.java", "String RETIRED = \"probe_provider_plugin\";");

        assertEquals(List.of("A.java names probe_provider_plugin"), ProviderPluginToolDeclarations.offenders(planted));
    }
}
