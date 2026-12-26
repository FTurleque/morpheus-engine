package com.morpheus.application.payload;

import java.util.Objects;

/**
 * A registered project as the CLI and the MCP server show it to a caller of the same machine. A record, because the
 * canonical JSON keeps the order of its components, which is the one the CLI prints.
 */
public record ProjectPayload(String projectId, String workspace, String provider) {
    public ProjectPayload {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(provider, "provider");
    }
}
