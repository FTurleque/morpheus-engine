package com.morpheus.api;

import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.ingestion.SnapshotPublicationSteps;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** A registered project whose ACTIVE snapshot holds nothing: a query over it is accepted and matches no row. */
public final class EmptyPublishedProject {
    private EmptyPublishedProject() {
    }

    static ProjectSpecificationId in(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        publish(database, projectId);
        return projectId;
    }

    public static void publish(Path database, ProjectSpecificationId projectId) {
        NormalizedProjectContent nothing = NormalizedProjectContent.withoutAcceptanceCriteria(
                new ProjectSpecification(projectId, "empty", SourceLocator.file("workspace")),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        try (ApiRuntime runtime = new ApiRuntime(database, OperationalRecorder.noop())) {
            runtime.snapshots().putProject(new ProjectStoreEntry(
                    projectId, nothing.project().rootLocator(), new ProviderId("openspec")));
            new ProjectSnapshotImportService(
                    runtime.snapshots(), runtime.requirements(), runtime.content(), runtime.traceability())
                    .publishFull(nothing, Optional.empty(), Instant.parse("2026-12-30T10:00:00Z"),
                            SnapshotPublicationSteps.none());
        }
    }
}
