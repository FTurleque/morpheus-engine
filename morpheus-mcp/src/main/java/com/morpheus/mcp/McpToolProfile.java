package com.morpheus.mcp;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * A catalogue the server can serve. A tool declares the smallest profile that serves it, so a tool of {@link #CORE} is
 * served by {@link #ALL} too, and no list of tools is held anywhere else.
 *
 * <p>A profile reduces what a model is offered. It is not an access control: a tool that writes checks its own
 * authorisation whatever the profile.</p>
 */
public enum McpToolProfile {
    /** Reading and synchronizing one project: its specifications, changes, context, quality and composition. */
    CORE,
    /**
     * Every tool: portfolios, structured queries and exports, saved views, policy packs and their evaluation, reasoning
     * and applying a transition included. {@code docs/user/MCP_CLIENTS.md} lists by name those {@link #CORE} leaves out.
     */
    ALL;

    /** The name of this profile on the command line. */
    public String launchName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The names a launch may give, the smallest profile first. */
    public static List<String> launchNames() {
        return Arrays.stream(values()).map(McpToolProfile::launchName).toList();
    }

    public static McpToolProfile named(String launchName) {
        return Arrays.stream(values())
                .filter(profile -> profile.launchName().equals(launchName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "unknown MCP tool profile: " + launchName + "; expected one of " + launchNames()));
    }

    /** Whether a server started with this profile serves a tool that declares {@code declared}. */
    public boolean serves(McpToolProfile declared) {
        return declared.compareTo(this) <= 0;
    }
}
