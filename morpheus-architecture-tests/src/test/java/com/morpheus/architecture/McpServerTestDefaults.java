package com.morpheus.architecture;

import com.morpheus.application.context.DisabledTechnicalContextProvider;
import com.morpheus.application.context.TechnicalContextProvider;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityObservation;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityResolver;
import com.morpheus.application.provider.PublishableProviderCatalog;

/** What a test server is built with when it configures neither NEXUS, nor a write capability, nor a provider. */
public final class McpServerTestDefaults {
    private McpServerTestDefaults() {
    }

    public static TechnicalContextProvider unconfiguredTechnicalContext() {
        return new DisabledTechnicalContextProvider("NEXUS", "NEXUS integration is not configured");
    }

    public static ChangeWriteCapabilityResolver deniedWriteCapability() {
        return projectId -> ChangeWriteCapabilityObservation.denied(
                "No WRITE_CHANGE provider capability resolver is configured for this MCP server");
    }

    public static PublishableProviderCatalog noProviders() {
        return PublishableProviderCatalog.none();
    }
}
