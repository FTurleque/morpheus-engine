package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.product.ProductMetadata;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusProductMcpToolsTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void mcpServerVersionComesFromSharedProductMetadata() {
        assertEquals(ProductMetadata.version(), MorpheusMcpServer.SERVER_VERSION);
    }

    @Test
    void theProductFamilyServesItsReadOnlyMetadataToolAlone() {
        List<McpSchema.Tool> tools = new MorpheusProductMcpTools().specifications().stream()
                .map(McpServerFeatures.SyncToolSpecification::tool)
                .toList();

        assertEquals(List.of(MorpheusProductMcpTools.INFO_TOOL), tools.stream().map(McpSchema.Tool::name).toList());
        assertTrue(tools.getFirst().annotations().readOnlyHint());
    }

    @Test
    void productInfoAnswersFromSharedMetadataWithoutTouchingTheFilesystem() {
        McpSchema.CallToolResult result = McpToolCall.call(
                new MorpheusProductMcpTools().specifications(),
                MorpheusProductMcpTools.INFO_TOOL,
                Map.of());
        String body = McpToolCall.text(result);

        assertFalse(result.isError(), () -> body);
        assertTrue(body.contains(ProductMetadata.version()), () -> body);
    }

    /** Update discovery opens the URI it is given, so it stays a command of the CLI: no profile serves a tool for it. */
    @Test
    void noProfileServesAnUpdateDiscoveryTool() {
        for (McpToolProfile profile : McpToolProfile.values()) {
            List<String> served = MorpheusMcpServer.toolSpecifications(
                            temporaryDirectory.resolve("product.db").toAbsolutePath().normalize(),
                            new ExternalReferenceResolverRegistry(List.of()),
                            McpServerTestDefaults.unconfiguredTechnicalContext(),
                            McpServerTestDefaults.deniedWriteCapability(),
                            OperationalRecorder.noop(),
                            McpServerTestDefaults.noProviders(),
                            profile)
                    .stream()
                    .map(specification -> specification.tool().name())
                    .toList();

            assertFalse(served.contains("check_product_update"), () -> profile + " serves " + served);
            assertTrue(served.contains(MorpheusProductMcpTools.INFO_TOOL), () -> profile + " serves " + served);
        }
    }
}
