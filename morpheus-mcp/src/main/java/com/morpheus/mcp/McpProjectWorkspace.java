package com.morpheus.mcp;

import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The workspace of a registered project, as the tools that read one require it. A refusal names the project and never
 * the directory: the caller gave an identifier, not a path.
 */
final class McpProjectWorkspace {
    private McpProjectWorkspace() {
    }

    static ProjectStoreEntry requireProject(MorpheusMcpRuntime runtime, ProjectSpecificationId projectId) {
        return runtime.snapshots().findProject(projectId)
                .orElseThrow(() -> McpCatalogTool.notFound("project not found: " + projectId));
    }

    static Path of(ProjectStoreEntry project) {
        if (!project.rootLocator().scheme().equals("file")) {
            throw new IllegalStateException("project workspace is not a local directory: " + project.id()
                    + " is registered with the scheme " + project.rootLocator().scheme());
        }
        Path workspace = Path.of(project.rootLocator().value()).toAbsolutePath().normalize();
        if (!Files.isDirectory(workspace)) {
            throw new IllegalStateException("project workspace is no longer a directory: " + project.id()
                    + "; " + MorpheusProjectMcpTools.LIST + " gives the path it was registered with");
        }
        return workspace;
    }
}
