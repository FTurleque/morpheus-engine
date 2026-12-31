package com.morpheus.application.analysis;

import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.domain.change.ChangeId;

/** The workspace, as it was read, proposes no change under the identifier it was asked for. */
public final class UnknownChangeException extends ProjectEntityNotFoundException {
    private static final long serialVersionUID = 1L;

    UnknownChangeException(ChangeId changeId) {
        super("change not found in the workspace: " + changeId);
    }
}
