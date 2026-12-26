package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What a client is told about one MCP tool: its name, its purpose, its described parameters and whether it only reads.
 * Every tool of the server is declared through this type, and no other class builds an {@link McpSchema.Tool}.
 *
 * <p>{@code profile} is the smallest profile that serves the tool. It decides whether the server registers it and is
 * not published.</p>
 *
 * <p>Parameters are published in the order they are declared, so {@code tools/list} reads the same from one process to
 * the next.</p>
 */
public record McpToolDefinition(
        String name,
        String description,
        List<McpToolProperty> properties,
        List<String> required,
        McpToolIntent intent,
        McpToolProfile profile) {
    public McpToolDefinition {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        if (description.isBlank()) {
            throw new IllegalArgumentException("MCP tool without a description: " + name);
        }
        properties = List.copyOf(properties);
        required = List.copyOf(required);
        Objects.requireNonNull(intent, "intent");
        if (profile == null) {
            throw new IllegalArgumentException("MCP tool without a profile: " + name);
        }
        objectSchema(properties, required);
    }

    public Map<String, Object> inputSchema() {
        return objectSchema(properties, required);
    }

    McpSchema.Tool toTool() {
        return McpSchema.Tool.builder(name, inputSchema())
                .description(description)
                .annotations(McpSchema.ToolAnnotations.builder().readOnlyHint(intent == McpToolIntent.READ).build())
                .build();
    }

    /** The strict object schema of described properties, for a tool's input or for the items of one of its lists. */
    static Map<String, Object> objectSchema(List<McpToolProperty> properties, List<String> required) {
        Map<String, Object> described = new LinkedHashMap<>();
        for (McpToolProperty property : properties) {
            if (described.putIfAbsent(property.name(), property.describedSchema()) != null) {
                throw new IllegalArgumentException("MCP tool property declared twice: " + property.name());
            }
        }
        for (String name : required) {
            if (!described.containsKey(name)) {
                throw new IllegalArgumentException("required MCP tool property is not declared: " + name);
            }
        }
        return Collections.unmodifiableMap(PayloadMap.of(
                "$schema", "https://json-schema.org/draft/2020-12/schema",
                "type", "object",
                "properties", Collections.unmodifiableMap(described),
                "required", List.copyOf(required),
                "additionalProperties", false));
    }
}
