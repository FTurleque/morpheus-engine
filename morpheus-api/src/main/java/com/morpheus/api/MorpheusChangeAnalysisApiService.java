package com.morpheus.api;

import com.morpheus.application.analysis.WorkspaceChangeAnalysis;
import com.morpheus.application.analysis.compact.CompactChangeAnalysisView;
import com.morpheus.application.analysis.compact.CompactChangeAnalysisViewService;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * The analysis of one change over HTTP: the impact it would have on the ACTIVE snapshot, as the registered workspace
 * proposes it now. It takes no path, writes nothing, and answers the document of {@code analyze_change}.
 */
public final class MorpheusChangeAnalysisApiService {
    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final Optional<AllowedWorkspaceRoots> allowedWorkspaceRoots;
    private final PublishableProviderCatalog providers;

    MorpheusChangeAnalysisApiService(
            Path databasePath,
            OperationalRecorder recorder,
            Optional<AllowedWorkspaceRoots> allowedWorkspaceRoots,
            PublishableProviderCatalog providers) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.allowedWorkspaceRoots = Objects.requireNonNull(allowedWorkspaceRoots, "allowedWorkspaceRoots");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    public CompactChangeAnalysisView analyze(String projectIdValue, String changeIdValue, int depth) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        ChangeId changeId = ChangeId.parse(changeIdValue);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            ProjectStoreEntry project = runtime.projects().requireProject(projectId);
            PublishableProvider provider = providers.providerOf(project);
            runtime.projects().requireActiveSnapshot(projectId);
            Path workspace = ApiProjectWorkspace.of(project, allowedWorkspaceRoots);
            return new WorkspaceChangeAnalysis(
                    runtime.snapshots(), runtime.content(), runtime.requirements(), runtime.traceability(),
                    runtime.identities())
                    .analyze(projectId, provider, workspace, changeId, depth)
                    .map(new CompactChangeAnalysisViewService()::toView)
                    .orElseThrow();
        }
    }
}
