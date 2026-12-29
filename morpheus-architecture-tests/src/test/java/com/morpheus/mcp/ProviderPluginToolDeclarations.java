package com.morpheus.mcp;

import java.util.List;
import java.util.Map;

/**
 * The provider-plugin tools the main sources of {@code morpheus-mcp} must not name: the manifest says
 * {@code EXPLICITLY_NOT_EXPOSED} in the {@code mcp} column of {@code provider.plugins.discover} and
 * {@code provider.plugins.probe}. {@link McpModuleToolNames} says why the check reads the sources.
 */
public final class ProviderPluginToolDeclarations {

    static final List<String> TOOL_NAMES = List.of("discover_provider_plugins", "probe_provider_plugin");

    private ProviderPluginToolDeclarations() {
    }

    /** Refuses a provider-plugin tool name in the main sources of the MCP module, naming the source and the tool. */
    public static void assertNoneDeclared() {
        McpModuleToolNames.assertNoneNamed("provider-plugin", TOOL_NAMES, McpModuleToolNames.sourcesOfTheModule());
    }

    static List<String> offenders(Map<String, String> sourcesByPath) {
        return McpModuleToolNames.offenders(TOOL_NAMES, sourcesByPath);
    }
}
