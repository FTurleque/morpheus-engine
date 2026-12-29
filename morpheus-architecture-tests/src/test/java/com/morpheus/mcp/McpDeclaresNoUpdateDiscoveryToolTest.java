package com.morpheus.mcp;

import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.m21.PublicSurfaceManifest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No main source of {@code morpheus-mcp} names {@code check_product_update}, wired or not (requirement "Le module MCP NE
 * DOIT déclarer aucun outil de recherche de mise à jour", capability {@code public-surface-convergence}): the search
 * opens the URI it is given, which a server must not do for a model.
 *
 * <p><b>What it does not cover.</b> It compares a name: an equivalent tool declared under another name passes here. A
 * served one still needs a row in the manifest ({@link PublicSurfaceManifestCoversEveryServedToolTest}), which the
 * review reads.</p>
 *
 * <p>Seen to fail on the module that still served the tool: "morpheus-mcp/src/main/java/com/morpheus/mcp/
 * MorpheusProductMcpTools.java names check_product_update".</p>
 */
class McpDeclaresNoUpdateDiscoveryToolTest {
    private static final String FAMILY = "update-discovery";
    private static final List<String> TOOL_NAMES = List.of("check_product_update");

    @Test
    void noMainSourceOfTheMcpModuleDeclaresAnUpdateDiscoveryTool() {
        McpModuleToolNames.assertNoneNamed(FAMILY, TOOL_NAMES, McpModuleToolNames.sourcesOfTheModule());
    }

    @Test
    void theManifestDeclaresTheAbsenceAndKeepsTheCommand() throws IOException {
        List<List<String>> rows = PublicSurfaceManifest.rows(RepositoryRoot.locate()).stream()
                .filter(columns -> columns[0].equals("product.update-discovery"))
                .map(columns -> List.of(columns[PublicSurfaceManifest.CLI], columns[PublicSurfaceManifest.MCP]))
                .toList();

        assertEquals(List.of(List.of("update-check --manifest", "EXPLICITLY_NOT_EXPOSED")), rows);
    }

    @Test
    void aToolDeclaredBehindAnUnwiredConstructorIsNamedWithItsSource() {
        Map<String, String> planted = Map.of(
                "morpheus-mcp/src/main/java/com/morpheus/mcp/Planted.java",
                "public Planted(URI manifest) { tool(\"check_product_update\"); }",
                "morpheus-mcp/src/main/java/com/morpheus/mcp/Clean.java",
                "public Clean() { tool(\"get_product_info\"); }");

        AssertionError refused = assertThrows(AssertionError.class,
                () -> McpModuleToolNames.assertNoneNamed(FAMILY, TOOL_NAMES, planted));

        assertTrue(refused.getMessage().contains("the MCP module declares no update-discovery tool, wired or not: "
                        + "[morpheus-mcp/src/main/java/com/morpheus/mcp/Planted.java names check_product_update]"),
                refused.getMessage());
    }

    @Test
    void aScanThatReadsNoSourceIsRefused() {
        AssertionError refused = assertThrows(AssertionError.class,
                () -> McpModuleToolNames.assertNoneNamed(FAMILY, TOOL_NAMES, Map.of()));

        assertTrue(refused.getMessage().contains("the scan read no source under morpheus-mcp/src/main/java"),
                refused.getMessage());
    }
}
