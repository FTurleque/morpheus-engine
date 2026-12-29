package com.morpheus.mcp;

import com.morpheus.application.product.ProductMetadata;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.List;

/** The product metadata tool. Update discovery is a command of the CLI: it opens the manifest URI it is given. */
public final class MorpheusProductMcpTools implements McpToolFamily {
    static final String INFO_TOOL = "get_product_info";

    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(new McpToolDefinition(
                INFO_TOOL,
                "Return MORPHEUS product/build metadata. This tool performs no network access.",
                List.of(), List.of(), McpToolIntent.READ, McpToolProfile.CORE));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private McpServerFeatures.SyncToolSpecification tool(McpToolDefinition definition) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(definition.toTool())
                .callHandler((exchange, request) -> productInfo())
                .build();
    }

    private McpSchema.CallToolResult productInfo() {
        return McpSchema.CallToolResult.builder()
                .addTextContent(json.toJson(ProductMetadata.current()))
                .isError(false)
                .build();
    }
}
