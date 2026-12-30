package com.morpheus.api;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.IncompleteSourceScanException;
import com.morpheus.application.sync.ProjectSynchronization;
import com.morpheus.application.sync.ProjectSynchronizationPublicView;
import com.morpheus.application.sync.ProjectSynchronizationReceipt;
import com.morpheus.application.sync.SyncFreshnessPublicView;
import com.morpheus.application.sync.SyncFreshnessService;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.lang.Object;
import java.lang.String;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Authorizes the workspace of a project, asks the application to synchronize it, and owns the synchronization API views. */
public final class MorpheusProjectSyncApiService {
    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final Optional<AllowedWorkspaceRoots> allowedWorkspaceRoots;
    private final PublishableProviderCatalog providers;

    MorpheusProjectSyncApiService(
            Path databasePath,
            OperationalRecorder recorder,
            Optional<AllowedWorkspaceRoots> allowedWorkspaceRoots,
            PublishableProviderCatalog providers) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.allowedWorkspaceRoots = Objects.requireNonNull(allowedWorkspaceRoots, "allowedWorkspaceRoots");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    public Map<String, Object> sync(String projectIdValue, Optional<String> revision) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        Optional<String> normalizedRevision = Objects.requireNonNull(revision, "revision")
                .map(String::trim)
                .filter(value -> !value.isEmpty());
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            ProjectStoreEntry project = runtime.projects().requireProject(projectId);
            PublishableProvider provider = providers.providerOf(project);
            Path workspace = ApiProjectWorkspace.of(project, allowedWorkspaceRoots);
            ProjectSynchronizationReceipt receipt = new ProjectSynchronization(
                    runtime.snapshots(),
                    runtime.requirements(),
                    runtime.content(),
                    runtime.traceability(),
                    runtime.identities(),
                    runtime.compositions(),
                    runtime.syncState(),
                    recorder,
                    Clock.systemUTC())
                    .synchronize(projectId, provider, workspace, normalizedRevision, SyncPlan.Trigger.manual().forced());
            return ProjectSynchronizationPublicView.remote(receipt);
        } catch (IncompleteSourceScanException incomplete) {
            // The public projection, never failures(): a scan failure carries the pathname the platform put in it,
            // and this route is reachable remotely by a WRITE caller who supplied none of the server's layout.
            throw ApiFailure.conflict("source scan is incomplete: " + incomplete.publicFailures());
        }
    }

    public Map<String, Object> syncStatus(String projectIdValue, long maxAgeMinutes) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        requireRange("maxAgeMinutes", maxAgeMinutes, 1L, MorpheusApiService.MAX_MAX_AGE_MINUTES);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            runtime.projects().requireProject(projectId);
            return SyncFreshnessPublicView.of(new SyncFreshnessService(runtime.syncState())
                    .assess(projectId, Instant.now(), Duration.ofMinutes(maxAgeMinutes)));
        }
    }

    private void requireRange(String name, long value, long minimum, long maximum) {
        if (value < minimum || value > maximum) {
            throw ApiFailure.badRequest(name + " must be between " + minimum + " and " + maximum);
        }
    }
}
