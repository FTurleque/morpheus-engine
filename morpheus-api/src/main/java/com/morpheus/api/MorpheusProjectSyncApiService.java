package com.morpheus.api;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.api.transport.BoundaryFailureMessage;
import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.ingestion.BoundedDiagnostics;
import com.morpheus.application.ingestion.ObservedProjectSnapshotPublisher;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.ingestion.ProjectSnapshotImportResult;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.ProviderNotPackagedException;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.IncrementalSyncService;
import com.morpheus.application.sync.LocalSourceInventoryScanner;
import com.morpheus.application.sync.SyncFreshness;
import com.morpheus.application.sync.SyncFreshnessService;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.application.sync.SyncStateConflictException;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.lang.Object;
import java.lang.String;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Owns project synchronization orchestration and synchronization API views. */
public final class MorpheusProjectSyncApiService {
    private static final String UNKNOWN_VALUE = "unknown";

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
            ProjectStoreEntry project = requireProject(runtime, projectId);
            PublishableProvider provider = registeredProvider(project);
            Path workspace = projectWorkspace(project);
            Instant attemptedAt = Instant.now();
            var scan = new LocalSourceInventoryScanner(recorder).scan(
                    workspace,
                    projectId,
                    normalizedRevision,
                    attemptedAt,
                    provider.sourceDirectories());
            IncrementalSyncService syncService = new IncrementalSyncService(runtime.syncState(), recorder);
            SyncPlan plan = syncService.prepare(scan, SyncPlan.Trigger.manual().forced(), attemptedAt);
            if (!scan.complete()) {
                syncService.fail(plan, Instant.now());
                // The public projection, never scan.failures(): a scan failure carries the pathname the
                // platform put in it, and this route is reachable remotely by a WRITE caller who supplied
                // none of the server's layout.
                throw ApiFailure.conflict("source scan is incomplete: " + scan.publicFailures());
            }

            try {
                var normalized = new ProjectContentIngestion(provider.reader()).read(
                        workspace,
                        projectId,
                        new PersistentEntityIdentityResolver(runtime.identities()));
                ProjectSnapshotImportResult imported = new ObservedProjectSnapshotPublisher(
                        new ProjectSnapshotImportService(
                                runtime.snapshots(),
                                runtime.requirements(),
                                runtime.content(),
                                runtime.traceability()),
                        recorder)
                        .publishFull(normalized, normalizedRevision, Instant.now());
                syncService.complete(plan, Instant.now());
                return PayloadMap.of(
                        "projectId", projectId.toString(),
                        "snapshotId", imported.snapshot().id().toString(),
                        "mode", plan.mode().name(),
                        "fullRebuildReason", plan.fullRebuildReason().map(Enum::name).orElse("none"),
                        "sourceCount", scan.inventory().orElseThrow().entries().size(),
                        "requirementCount", imported.requirementCount(),
                        "traceabilityLinkCount", imported.traceabilityLinkCount(),
                        "diagnosticCount", imported.diagnostics().size(),
                        "published", true,
                        "diagnostics", BoundedDiagnostics.remote(imported.diagnostics()));
            } catch (RuntimeException failure) {
                syncService.fail(plan, Instant.now());
                throw failure;
            }
        } catch (SyncStateConflictException overtaken) {
            // Another sync of this project moved the state first; this one must not overwrite it.
            throw ApiFailure.conflict(BoundaryFailureMessage.safe(overtaken));
        }
    }

    public Map<String, Object> syncStatus(String projectIdValue, long maxAgeMinutes) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        requireRange("maxAgeMinutes", maxAgeMinutes, 1L, MorpheusApiService.MAX_MAX_AGE_MINUTES);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            requireProject(runtime, projectId);
            SyncFreshness freshness = new SyncFreshnessService(runtime.syncState())
                    .assess(projectId, Instant.now(), Duration.ofMinutes(maxAgeMinutes));
            return PayloadMap.of(
                    "projectId", projectId.toString(),
                    "state", freshness.state().name(),
                    "lastSuccessfulSyncAt", freshness.lastSuccessfulSyncAt().map(Instant::toString).orElse(UNKNOWN_VALUE),
                    "ageSeconds", freshness.ageSinceSuccessfulSync().map(Duration::toSeconds).map(Object::toString).orElse(UNKNOWN_VALUE),
                    "lastObservedChangeAt", freshness.lastObservedChangeAt().map(Instant::toString).orElse(UNKNOWN_VALUE),
                    "sourceRevision", freshness.sourceRevision().orElse(UNKNOWN_VALUE),
                    "lastSuccessfulMode", freshness.lastSuccessfulMode().map(Enum::name).orElse(UNKNOWN_VALUE),
                    "pendingFullRebuildReason", freshness.pendingFullRebuildReason().map(Enum::name).orElse("none"),
                    "currentSourceCount", freshness.currentSourceCount());
        }
    }

    private ProjectStoreEntry requireProject(ApiRuntime runtime, ProjectSpecificationId projectId) {
        return runtime.snapshots().findProject(projectId)
                .orElseThrow(() -> ApiFailure.notFound("project not found: " + projectId));
    }

    /** The provider the project was registered with; one this launcher does not package is refused before any scan. */
    private PublishableProvider registeredProvider(ProjectStoreEntry project) {
        try {
            return providers.providerOf(project);
        } catch (ProviderNotPackagedException notPackaged) {
            throw ApiFailure.conflict(BoundaryFailureMessage.safe(notPackaged));
        }
    }

    private Path projectWorkspace(ProjectStoreEntry project) {
        ProjectSpecificationId projectId = project.id();
        if (!project.rootLocator().scheme().equals("file")) {
            throw ApiFailure.conflict("local headless sync requires a file: project root");
        }
        Path workspace = Path.of(project.rootLocator().value()).toAbsolutePath().normalize();
        Path authorizedWorkspace = allowedWorkspaceRoots
                .map(policy -> policy.requireAllowedDirectory(workspace))
                .orElse(workspace);
        if (!Files.isDirectory(authorizedWorkspace)) {
            // The workspace comes from the stored project, not from this request, so naming it would hand a remote
            // caller a pathname it never supplied -- including for a project the operator registered locally. The
            // route already identifies the project, which is what the caller can act on.
            throw ApiFailure.conflict("project workspace is no longer a directory: " + projectId);
        }
        return authorizedWorkspace;
    }

    private void requireRange(String name, long value, long minimum, long maximum) {
        if (value < minimum || value > maximum) {
            throw ApiFailure.badRequest(name + " must be between " + minimum + " and " + maximum);
        }
    }
}
