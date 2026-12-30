package com.morpheus.application.provider;

import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.source.SourceLocator;

/**
 * The registered root of a project is not a directory MORPHEUS can read: it is gone, or it is not local. The message
 * names the project and never the root, so that every surface may relay it; a surface whose caller owns the machine
 * adds {@link #registeredRoot()} itself.
 */
public final class RegisteredWorkspaceUnavailableException extends IllegalStateException {
    private final transient SourceLocator registeredRoot;
    private final boolean directoryGone;

    private RegisteredWorkspaceUnavailableException(String message, SourceLocator registeredRoot, boolean directoryGone) {
        super(message);
        this.registeredRoot = registeredRoot;
        this.directoryGone = directoryGone;
    }

    static RegisteredWorkspaceUnavailableException gone(ProjectStoreEntry project) {
        return new RegisteredWorkspaceUnavailableException(
                "project workspace is no longer a directory: " + project.id(), project.rootLocator(), true);
    }

    static RegisteredWorkspaceUnavailableException notLocal(ProjectStoreEntry project) {
        return new RegisteredWorkspaceUnavailableException("project workspace is not a local directory: " + project.id()
                + " is registered with the scheme " + project.rootLocator().scheme(), project.rootLocator(), false);
    }

    /** The root as it was registered, for a surface that may tell it to its caller. */
    public SourceLocator registeredRoot() {
        return registeredRoot;
    }

    /** Whether the root is a local path with no directory there, as opposed to a root that is not local. */
    public boolean directoryGone() {
        return directoryGone;
    }
}
