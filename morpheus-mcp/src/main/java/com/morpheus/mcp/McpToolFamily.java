package com.morpheus.mcp;

import io.modelcontextprotocol.server.McpServerFeatures;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** A capability class that declares its own tools: what a client is told about each, and the handler that serves it. */
public interface McpToolFamily {
    List<McpToolDefinition> definitions();

    /** Each tool of {@link #definitions()} with its handler, declared by the capability class itself. */
    List<McpServerFeatures.SyncToolSpecification> specifications();

    /**
     * The tools of this family the profile {@code served} serves. A tool served without a definition has no profile, so
     * it stops the server from being built.
     */
    default List<McpServerFeatures.SyncToolSpecification> specifications(McpToolProfile served) {
        List<McpToolDefinition> definitions = definitions();
        Set<String> defined = definitions.stream().map(McpToolDefinition::name).collect(Collectors.toSet());
        Set<String> kept = definitions.stream()
                .filter(definition -> served.serves(definition.profile()))
                .map(McpToolDefinition::name)
                .collect(Collectors.toSet());
        return specifications().stream()
                .filter(specification -> {
                    String name = specification.tool().name();
                    if (!defined.contains(name)) {
                        throw new IllegalStateException("MCP tool served without a definition: " + name);
                    }
                    return kept.contains(name);
                })
                .toList();
    }
}
