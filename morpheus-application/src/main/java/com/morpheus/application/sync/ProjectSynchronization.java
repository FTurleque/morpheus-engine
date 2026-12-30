package com.morpheus.application.sync;

import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.ingestion.ObservedProjectSnapshotPublisher;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.ingestion.ProjectSnapshotImportResult;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.ingestion.SnapshotPublicationSteps;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The one synchronization of a project through its provider alone, whatever surface asks for it: scan the sources,
 * plan, read them, publish them in full, and close the plan. {@link ProjectCompositionSynchronization} is the one that
 * reads several providers.
 *
 * <p>A synchronization that finds no source changed publishes nothing and answers the ACTIVE snapshot: the state
 * takes the revision of that snapshot, and the receipt names the requested one when it differs. An incomplete scan is
 * refused by an {@link IncompleteSourceScanException} before anything is read. Every failure that follows the plan
 * closes it in failure and leaves the ACTIVE snapshot in place; a plan that cannot be closed does not replace the
 * failure that made it necessary, which carries it as a suppressed one.</p>
 *
 * <p>An ACTIVE snapshot that holds the content of another provider is not replaced: a {@link ComposedSnapshotException}
 * refuses it before the scan, with nothing written, and again on the snapshot that is ACTIVE when the call answers or
 * publishes, since a composition may have been activated meanwhile. Only {@link #replaceComposition} lifts that
 * guard.</p>
 */
public final class ProjectSynchronization {
    private final SpecificationKnowledgeStore snapshots;
    private final VersionedRequirementStore requirements;
    private final SnapshotBusinessContentStore content;
    private final TraceabilityStore traceability;
    private final EntityIdentityStore identities;
    private final ComposedSnapshotGuard guard;
    private final IncrementalSyncService planner;
    private final SyncPlanClosure closure;
    private final OperationalRecorder recorder;
    private final Clock clock;

    public ProjectSynchronization(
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
        this.guard = new ComposedSnapshotGuard(compositions);
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.planner = new IncrementalSyncService(syncState, recorder);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.closure = new SyncPlanClosure(planner, clock);
    }

    /**
     * Synchronizes a registered project from {@code workspace}, a directory the caller has authorized.
     *
     * <p>{@code trigger} carries the policy of the caller: a forced one publishes even when no source changed. A
     * project that has no ACTIVE snapshot has nothing to answer without publishing, so its trigger must be forced.</p>
     *
     * @throws ComposedSnapshotException when the ACTIVE snapshot holds the content of another provider, forced or not
     * @throws IncompleteSourceScanException when a source could not be observed
     * @throws SyncStateConflictException when another synchronization of the project moved its state first
     */
    public ProjectSynchronizationReceipt synchronize(
            ProjectSpecificationId projectId,
            PublishableProvider provider,
            Path workspace,
            Optional<String> sourceRevision,
            SyncPlan.Trigger trigger) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(trigger, "trigger");
        Optional<KnowledgeSnapshotMetadata> active = snapshots.activeSnapshot(projectId);
        if (!trigger.forceFullRebuild() && active.isEmpty()) {
            throw new IllegalArgumentException(
                    "a project without an ACTIVE snapshot requires a forced synchronization: " + projectId);
        }
        guard.requireReplaceable(active, provider.id());
        return run(projectId, provider, workspace, sourceRevision, trigger, SnapshotPublicationSteps.beforeActivation(
                () -> guard.requireReplaceable(snapshots.activeSnapshot(projectId), provider.id())));
    }

    /**
     * Publishes the content of the project provider alone, whatever providers the ACTIVE snapshot was composed of. The
     * content of the others leaves the project; the composed snapshot stays in its history.
     *
     * @throws IncompleteSourceScanException when a source could not be observed
     * @throws SyncStateConflictException when another synchronization of the project moved its state first
     */
    public ProjectSynchronizationReceipt replaceComposition(
            ProjectSpecificationId projectId,
            PublishableProvider provider,
            Path workspace,
            Optional<String> sourceRevision) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(provider, "provider");
        return run(projectId, provider, workspace, sourceRevision, SyncPlan.Trigger.manual().forced(),
                SnapshotPublicationSteps.none());
    }

    private ProjectSynchronizationReceipt run(
            ProjectSpecificationId projectId,
            PublishableProvider provider,
            Path workspace,
            Optional<String> sourceRevision,
            SyncPlan.Trigger trigger,
            SnapshotPublicationSteps steps) {
        Instant attemptedAt = clock.instant();
        SourceInventoryScanResult scan = new LocalSourceInventoryScanner(recorder)
                .scan(workspace, projectId, sourceRevision, attemptedAt, provider.sourceDirectories());
        SyncPlan plan = planner.prepare(scan, trigger.withoutIncrementalExecutor(), attemptedAt);
        if (plan.mode() == SyncPlan.SyncMode.INCREMENTAL) {
            KnowledgeSnapshotMetadata active = closure.closingInFailure(plan, () -> describable(projectId, provider));
            SyncPlan unpublished = plan.withoutPublication(active.sourceRevision());
            return closure.closingInFailure(unpublished, () -> describeActive(unpublished, active, revisionOf(plan)));
        }
        return closure.closingInFailure(plan, () -> publish(plan, scan, provider, workspace, sourceRevision, steps));
    }

    /** The ACTIVE snapshot, which a receipt may describe as the result of this synchronization. */
    private KnowledgeSnapshotMetadata describable(ProjectSpecificationId projectId, PublishableProvider provider) {
        Optional<KnowledgeSnapshotMetadata> active = snapshots.activeSnapshot(projectId);
        guard.requireReplaceable(active, provider.id());
        return active.orElseThrow();
    }

    private ProjectSynchronizationReceipt describeActive(
            SyncPlan plan, KnowledgeSnapshotMetadata active, Optional<String> requestedRevision) {
        planner.complete(plan, clock.instant());
        return new ProjectSynchronizationReceipt(
                plan.projectId(),
                active.id(),
                plan.mode(),
                plan.fullRebuildReason(),
                requestedRevision.filter(requested -> !active.sourceRevision().equals(Optional.of(requested))),
                plan.currentInventory().orElseThrow().entries().size(),
                requirements.countCurrentRequirementVersions(active.id()),
                traceability.linksBetweenKinds(active.id(), Set.of(), Set.of(), Set.of()).size(),
                content.findArchivedChangesLeftOut(active.id()),
                List.of(),
                false);
    }

    private static Optional<String> revisionOf(SyncPlan plan) {
        return plan.currentInventory().flatMap(SourceInventory::sourceRevision);
    }

    private ProjectSynchronizationReceipt publish(
            SyncPlan plan,
            SourceInventoryScanResult scan,
            PublishableProvider provider,
            Path workspace,
            Optional<String> sourceRevision,
            SnapshotPublicationSteps steps) {
        SourceInventory inventory = scan.inventory().orElseThrow(() -> new IncompleteSourceScanException(scan));
        ProjectContentIngestion ingestion = new ProjectContentIngestion(provider.reader());
        var read = PersistentEntityIdentityResolver.readAndRecord(
                identities, resolver -> ingestion.read(workspace, plan.projectId(), resolver));
        ProjectSnapshotImportResult imported = new ObservedProjectSnapshotPublisher(
                new ProjectSnapshotImportService(snapshots, requirements, content, traceability), recorder)
                .publishFull(read, sourceRevision, clock.instant(), steps);
        planner.complete(plan, clock.instant());
        return new ProjectSynchronizationReceipt(
                plan.projectId(),
                imported.snapshot().id(),
                plan.mode(),
                plan.fullRebuildReason(),
                Optional.empty(),
                inventory.entries().size(),
                imported.requirementCount(),
                imported.traceabilityLinkCount(),
                read.archivedChangesLeftOut(),
                imported.diagnostics(),
                true);
    }
}
