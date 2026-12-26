package com.morpheus.mcp;

import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class McpToolDefinitionTest {
    private static final McpToolProperty QUERY = McpToolProperty.nonEmptyText("query", "Words to find.");
    private static final McpToolProperty LIMIT = McpToolProperty.integer("limit", "Page size, 50 by default.", 1, 100);

    @Test
    void aPropertyWithoutADescriptionIsRefusedByName() {
        for (String description : List.of("", "  ")) {
            IllegalArgumentException refused = assertThrows(
                    IllegalArgumentException.class, () -> McpToolProperty.text("query", description));
            assertEquals("MCP tool property without a description: query", refused.getMessage());
        }
    }

    @Test
    void aToolWithoutADescriptionIsRefusedByName() {
        IllegalArgumentException refused = assertThrows(
                IllegalArgumentException.class,
                () -> new McpToolDefinition(
                        "search", " ", List.of(QUERY), List.of(), McpToolIntent.READ, McpToolProfile.CORE));
        assertEquals("MCP tool without a description: search", refused.getMessage());
    }

    @Test
    void aToolWithoutAProfileIsRefusedByName() {
        IllegalArgumentException refused = assertThrows(
                IllegalArgumentException.class,
                () -> new McpToolDefinition("search", "Search.", List.of(QUERY), List.of(), McpToolIntent.READ, null));
        assertEquals("MCP tool without a profile: search", refused.getMessage());
    }

    @Test
    void aRequiredNameThatIsNoPropertyIsRefused() {
        IllegalArgumentException refused = assertThrows(
                IllegalArgumentException.class,
                () -> new McpToolDefinition("search", "Search.", List.of(QUERY), List.of("query", "limit"),
                        McpToolIntent.READ, McpToolProfile.CORE));
        assertEquals("required MCP tool property is not declared: limit", refused.getMessage());
    }

    @Test
    void aPropertyDeclaredTwiceIsRefused() {
        IllegalArgumentException refused = assertThrows(
                IllegalArgumentException.class,
                () -> new McpToolDefinition("search", "Search.", List.of(QUERY, QUERY), List.of(),
                        McpToolIntent.READ, McpToolProfile.CORE));
        assertEquals("MCP tool property declared twice: query", refused.getMessage());
    }

    @Test
    void thePublishedToolCarriesEachDescriptionItsConstraintsAndTheDeclaredOrder() {
        McpSchema.Tool tool = new McpToolDefinition(
                "search", "Search.", List.of(QUERY, LIMIT), List.of("query"),
                McpToolIntent.READ, McpToolProfile.CORE).toTool();

        assertEquals("search", tool.name());
        assertEquals("Search.", tool.description());
        assertEquals("object", tool.inputSchema().get("type"));
        assertEquals(false, tool.inputSchema().get("additionalProperties"));
        assertEquals(List.of("query"), tool.inputSchema().get("required"));
        Map<?, ?> properties = (Map<?, ?>) tool.inputSchema().get("properties");
        assertEquals(List.of("query", "limit"), List.copyOf(properties.keySet()));
        assertEquals(
                Map.of("description", "Words to find.", "type", "string", "minLength", 1), properties.get("query"));
        assertEquals(
                Map.of("description", "Page size, 50 by default.", "type", "integer", "minimum", 1, "maximum", 100),
                properties.get("limit"));
    }

    @Test
    void onlyAReadToolIsAnnouncedAsReadOnly() {
        assertEquals(true, tool(McpToolIntent.READ).annotations().readOnlyHint());
        assertEquals(false, tool(McpToolIntent.WRITE).annotations().readOnlyHint());
    }

    private static McpSchema.Tool tool(McpToolIntent intent) {
        return new McpToolDefinition("search", "Search.", List.of(), List.of(), intent, McpToolProfile.CORE).toTool();
    }
}
