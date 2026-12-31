package com.morpheus.application.sync;

import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.application.composition.CompositionStateView;
import com.morpheus.application.composition.MultiProviderCompositionResult;
import com.morpheus.application.composition.MultiProviderCompositionService;
import com.morpheus.application.composition.MultiProviderReadService;
import com.morpheus.application.composition.ProviderCompositionSource;
import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.ingestion.ObservedProjectSnapshotPublisher;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.ingestion.ProjectSnapshotImportResult;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.ingestion.SnapshotPublicationSteps;
import com.morpheus.application.operability.OperationalExecution;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The one synchronization of a project through every provider that supports its workspace: probe them, scan the sources
 * of all of them, plan, read each one, publish their merged content in full, and close the plan. It publishes at every
 * call.
 *
 * <p>The composition state is stored on the candidate before it is validated, so a snapshot this use case activates
 * always has one: when it cannot be stored, the candidate is FAILED and the ACTIVE snapshot stays. Each provider
 * satisfies the rule a publication of one provider satisfies ({@link ProjectContentIngestion}): one that does not
 * refuses the whole composition. An incomplete scan is refused before any provider is read. Every failure that follows
 * the plan closes it in failure, as {@link ProjectSynchronization} does.</p>
 */
public final class ProjectCompositionSynchronization {
    private final SpecificationKnowledgeStore snapshots;
    private final VersionedRequirementStore requirements;
    private final SnapshotBusinessContentStore content;
    private final TraceabilityStore traceability;
    private final EntityIdentityStore identities;
    private final CompositionStateStore compositions;
    private final IncrementalSyncService planner;
    private final SyncPlanClosure closure;
    private final OperationalRecorder recorder;
    private final Clock clock;

    public ProjectCompositionSynchronization(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore requirements,
            SnapshotBusinessContentStore content,
            TraceabilityStore traceability,
            EntityIdentityStore identities,
            CompositionStateStore compositions,
            SyncStateStore syncState,
            OperationalRecorder recorder,
            Clock clock) {
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.requirements = Objects.requireNonNull(requirements, "requirements");
        this.content = Objects.requireNonNull(content, "content");
        this.traceability = Objects.requireNonNull(traceability, "traceability");
        this.identities = Objects.requireNonNull(identities, "identities");
        this.compositions = Objects.requireNonNull(compositions, "compositions");
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.planner = new IncrementalSyncService(syncState, recorder);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.closure = new SyncPlanClosure(planner, clock);
    }

    /**
     * Synchronizes a registered project from {@code workspace}, a directory the caller has authorized, and answers the
     * composition state of the snapshot it published.
     *
     * @throws IllegalStateException when no provider supports the workspace, when one recognizes it and cannot support
     *         it ({@link com.morpheus.application.provider.UndecidedProviderException}), or when one that contributed
     *         to the ACTIVE composition no longer does while its source directory is there: nothing is written then
     * @throws IncompleteSourceScanException when a source could not be observed
     * @throws com.morpheus.application.ingestion.IncompleteProjectReadException when a provider did not read a category
     *         a publication stores
     * @throws SyncStateConflictException when another synchronization of the project moved its state first
     */
    public CompositionStateView synchronize(
            ProjectSpecificationId projectId,
            PublishableProviderCatalog providers,
            Path workspace,
            Optional<String> sourceRevision) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(providers, "providers");
        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(sourceRevision, "sourceRevision");
        List<PublishableProvider> supporting = providers.supporting(workspace);
        requireNoContributorLeftBehind(projectId, providers, supporting, workspace);
        if (supporting.isEmpty()) {
            throw new IllegalStateException("no supported real provider detected in workspace: " + workspace);
        }
        Instant attemptedAt = clock.instant();
        SourceInventoryScanResult scan = new LocalSourceInventoryScanner(recorder)
                .scan(workspace, projectId, sourceRevision, attemptedAt, sourceDirectoriesOf(supporting));
        SyncPlan plan = planner.prepare(scan, SyncPlan.Trigger.manual().forced(), attemptedAt);
        return closure.closingInFailure(plan, () -> {
            if (!scan.complete()) {
                throw new IncompleteSourceScanException(scan);
            }
            MultiProviderCompositionResult composed = PersistentEntityIdentityResolver.readAndRecord(
                    identities, resolver -> read(projectId, supporting, workspace, resolver));
            CompositionStateView published = publish(composed, sourceRevision);
            planner.complete(plan, clock.instant());
            return published;
        });
    }

    /**
     * Refuses to leave out a provider whose content the ACTIVE composition holds while a directory it reads exists. Its
     * probe gave no reason, and answers the same for sources that are gone and for a configuration that is.
     */
    private void requireNoContributorLeftBehind(
            ProjectSpecificationId projectId,
            PublishableProviderCatalog providers,
            List<PublishableProvider> supporting,
            Path workspace) {
        List<String> leftBehind = snapshots.activeSnapshot(projectId)
                .flatMap(active -> compositions.find(active.id())).stream()
                .flatMap(composition -> composition.providers().stream())
                .filter(CompositionProviderState::available)
                .flatMap(contributor -> providers.find(contributor.providerId()).stream())
                .filter(contributor -> !supporting.contains(contributor))
                .flatMap(contributor -> contributor.sourceDirectories().stream()
                        .filter(directory -> SafeWorkspaceFileResolver.isExistingDirectory(workspace.resolve(directory)))
                        .map(directory -> contributor.id().value() + " (" + directory + ")"))
                .toList();
        if (!leftBehind.isEmpty()) {
            throw new IllegalStateException("nothing was composed: the ACTIVE composition holds the content of a "
                    + "provider that no longer supports this workspace while its source directory is still there: "
                    + String.join(", ", leftBehind)
                    + "; restore what it needs, or remove that directory to withdraw it");
        }
    }

    /** The directories of all the providers, or none, which is the whole workspace, as soon as one of them states none. */
    private static List<Path> sourceDirectoriesOf(List<PublishableProvider> supporting) {
        if (supporting.stream().anyMatch(provider -> provider.sourceDirectories().isEmpty())) {
            return List.of();
        }
        return supporting.stream().flatMap(provider -> provider.sourceDirectories().stream()).distinct().toList();
    }

    private MultiProviderCompositionResult read(
            ProjectSpecificationId projectId,
            List<PublishableProvider> supporting,
            Path workspace,
            EntityIdentityResolver identityResolver) {
        return new MultiProviderReadService(
                supporting.stream().map(provider -> new PublishableContentReader(provider.reader())).toList(),
                new MultiProviderCompositionService(),
                new OperationalExecution(recorder))
                .read(ProviderReadRequest.all(workspace, projectId),
                        identityResolver,
                        supporting.stream()
                                .map(provider -> new ProviderCompositionSource(provider.id(), provider.priority(), true))
                                .toList());
    }

    private CompositionStateView publish(MultiProviderCompositionResult composed, Optional<String> sourceRevision) {
        ProjectSnapshotImportResult imported = new ObservedProjectSnapshotPublisher(
                new ProjectSnapshotImportService(snapshots, requirements, content, traceability), recorder)
                .publishFull(composed.content(), sourceRevision, clock.instant(),
                        SnapshotPublicationSteps.beforeValidation(
                                candidate -> compositions.save(CompositionSnapshotState.from(candidate, composed))));
        return CompositionStateView.from(
                CompositionSnapshotState.from(imported.snapshot().id(), composed),
                composed.content().archivedChangesLeftOut());
    }

    /** The reader of one provider, whose result is refused when a publication of that provider would refuse it. */
    private record PublishableContentReader(SpecificationContentReader reader) implements SpecificationContentReader {
        @Override
        public ProviderId providerId() {
            return reader.providerId();
        }

        @Override
        public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identityResolver) {
            ProviderReadResult result = reader.read(request, identityResolver);
            return new ProviderReadResult(
                    result.providerId(),
                    Optional.of(ProjectContentIngestion.completeContentOf(result)),
                    result.categoryReports(),
                    result.diagnostics());
        }
    }
}
