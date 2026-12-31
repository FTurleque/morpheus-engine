package com.morpheus.cli.command;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;

import java.nio.file.Path;

/** A registered project that never published a snapshot: a policy is evaluated on it, and reads nothing. */
public final class UnsynchronizedProject {
    private UnsynchronizedProject() {
    }

    public static ProjectSpecificationId in(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        try (CliRuntime runtime = CliRuntime.recovering(database, OperationalRecorder.noop())) {
            runtime.snapshots().putProject(new ProjectStoreEntry(
                    projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
        }
        return projectId;
    }
}
