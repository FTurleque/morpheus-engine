package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One parameter of an MCP tool: its name, what a caller must put in it, and the JSON Schema constraints its value
 * meets. A parameter without a description cannot be built, so no tool can publish one.
 */
public record McpToolProperty(String name, String description, Map<String, Object> schema) {
    public McpToolProperty {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        if (description.isBlank()) {
            throw new IllegalArgumentException("MCP tool property without a description: " + name);
        }
        schema = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(schema, "schema")));
    }

    static McpToolProperty text(String name, String description) {
        return new McpToolProperty(name, description, PayloadMap.of("type", "string"));
    }

    static McpToolProperty nonEmptyText(String name, String description) {
        return new McpToolProperty(name, description, PayloadMap.of("type", "string", "minLength", 1));
    }

    static McpToolProperty nonEmptyText(String name, String description, int maxLength) {
        return new McpToolProperty(
                name, description, PayloadMap.of("type", "string", "minLength", 1, "maxLength", maxLength));
    }

    static McpToolProperty integer(String name, String description, long minimum) {
        return new McpToolProperty(name, description, PayloadMap.of("type", "integer", "minimum", minimum));
    }

    static McpToolProperty integer(String name, String description, long minimum, long maximum) {
        return new McpToolProperty(
                name, description, PayloadMap.of("type", "integer", "minimum", minimum, "maximum", maximum));
    }

    static McpToolProperty flag(String name, String description) {
        return new McpToolProperty(name, description, PayloadMap.of("type", "boolean"));
    }

    static McpToolProperty oneOf(String name, String description, List<String> values) {
        return new McpToolProperty(name, description, PayloadMap.of("type", "string", "enum", List.copyOf(values)));
    }

    Map<String, Object> describedSchema() {
        Map<String, Object> described = new LinkedHashMap<>();
        described.put("description", description);
        described.putAll(schema);
        return Collections.unmodifiableMap(described);
    }
}
