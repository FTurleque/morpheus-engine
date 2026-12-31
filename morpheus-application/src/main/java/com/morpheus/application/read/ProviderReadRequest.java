package com.morpheus.application.read;

import com.morpheus.domain.project.ProjectSpecificationId;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Provider-neutral request for normalized specification content. A request includes the archived changes of the source;
 * {@link #withoutArchivedChanges()} is the one way to do without them.
 */
public final class ProviderReadRequest {
    private final Path workspaceRoot;
    private final ProjectSpecificationId projectId;
    private final Set<ReadCategory> requestedCategories;
    private final boolean includesArchivedChanges;

    public ProviderReadRequest(
            Path workspaceRoot, ProjectSpecificationId projectId, Set<ReadCategory> requestedCategories) {
        this(workspaceRoot, projectId, requestedCategories, true);
    }

    private ProviderReadRequest(
            Path workspaceRoot,
            ProjectSpecificationId projectId,
            Set<ReadCategory> requestedCategories,
            boolean includesArchivedChanges) {
        this.workspaceRoot = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(requestedCategories, "requestedCategories");
        if (requestedCategories.isEmpty()) {
            throw new IllegalArgumentException("requestedCategories must not be empty");
        }
        if (!includesArchivedChanges && requestedCategories.contains(ReadCategory.ARCHIVES)) {
            throw new IllegalArgumentException("a request without archived changes cannot ask for ARCHIVES");
        }
        this.requestedCategories = Set.copyOf(requestedCategories);
        this.includesArchivedChanges = includesArchivedChanges;
    }

    public static ProviderReadRequest all(Path workspaceRoot, ProjectSpecificationId projectId) {
        return new ProviderReadRequest(workspaceRoot, projectId, EnumSet.allOf(ReadCategory.class));
    }

    /**
     * The same request for the changes the source does not archive. A provider that reads no archive for it does less
     * work; one that returns archived changes all the same marks them archived, as for any request.
     *
     * @throws IllegalArgumentException when the request asks for {@link ReadCategory#ARCHIVES}
     */
    public ProviderReadRequest withoutArchivedChanges() {
        return new ProviderReadRequest(workspaceRoot, projectId, requestedCategories, false);
    }

    public Path workspaceRoot() {
        return workspaceRoot;
    }

    public ProjectSpecificationId projectId() {
        return projectId;
    }

    public Set<ReadCategory> requestedCategories() {
        return requestedCategories;
    }

    public boolean includesArchivedChanges() {
        return includesArchivedChanges;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ProviderReadRequest request
                && workspaceRoot.equals(request.workspaceRoot)
                && projectId.equals(request.projectId)
                && requestedCategories.equals(request.requestedCategories)
                && includesArchivedChanges == request.includesArchivedChanges;
    }

    @Override
    public int hashCode() {
        return Objects.hash(workspaceRoot, projectId, requestedCategories, includesArchivedChanges);
    }

    @Override
    public String toString() {
        return "ProviderReadRequest[workspaceRoot=" + workspaceRoot + ", projectId=" + projectId
                + ", requestedCategories=" + requestedCategories
                + ", includesArchivedChanges=" + includesArchivedChanges + "]";
    }
}
