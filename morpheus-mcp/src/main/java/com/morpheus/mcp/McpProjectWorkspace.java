package com.morpheus.mcp;

import com.morpheus.application.provider.RegisteredWorkspace;
import com.morpheus.application.provider.RegisteredWorkspaceUnavailableException;
import com.morpheus.application.store.ProjectStoreEntry;

import java.nio.file.Path;

/**
 * The workspace of a registered project, as the tools that read one require it. A refusal names the project and never
 * the directory: the caller gave an identifier, not a path.
 */
final class McpProjectWorkspace {
    private McpProjectWorkspace() {
    }

    static Path of(ProjectStoreEntry project) {
        try {
            return RegisteredWorkspace.directoryOf(project);
        } catch (RegisteredWorkspaceUnavailableException refused) {
            if (!refused.directoryGone()) {
                throw refused;
            }
            throw new IllegalStateException(refused.getMessage()
                    + "; " + MorpheusProjectMcpTools.LIST + " gives the path it was registered with", refused);
        }
    }
}
