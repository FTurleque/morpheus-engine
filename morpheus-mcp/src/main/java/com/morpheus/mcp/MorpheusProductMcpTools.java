package com.morpheus.mcp;

import com.morpheus.application.product.ProductMetadata;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.List;

/** M21 product metadata tools. Update discovery remains CLI-only; MCP performs no file or network I/O. */
public final class MorpheusProductMcpTools {
    static final String INFO_TOOL = "get_product_info";
    static final String UPDATE_TOOL = "check_product_update";

    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return List.of(
                tool(
                        INFO_TOOL,
                        "Return MORPHEUS product/build metadata. This tool performs no network access."),
                tool(
                        UPDATE_TOOL,
                        "Compatibility stub. URI-backed update discovery is CLI-only and this MCP tool performs no file or network I/O."));
    }

    private McpServerFeatures.SyncToolSpecification tool(String name, String description) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(new McpToolDefinition(name, description, List.of(), List.of(), McpToolIntent.READ).toTool())
                .callHandler((exchange, request) -> call(name))
                .build();
    }

    private McpSchema.CallToolResult call(String toolName) {
        if (INFO_TOOL.equals(toolName)) {
            return McpSchema.CallToolResult.builder()
                    .addTextContent(json.toJson(ProductMetadata.current()))
                    .isError(false)
                    .build();
        }
        if (UPDATE_TOOL.equals(toolName)) {
            return McpToolFailure.refusal(
                    "URI-backed update discovery is CLI-only; check_product_update performs no file or network I/O.");
        }
        throw new IllegalArgumentException("unknown M21 MCP tool: " + toolName);
    }
}
