package com.morpheus.application.sync;

import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.ingestion.ObservedProjectSnapshotPublisher;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.ingestion.ProjectSnapshotImportResult;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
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
import java.util.function.Supplier;

/**
 * The one synchronization of a project, whatever surface asks for it: scan the sources, plan, read them through the
 * provider of the project, publish them in full, and close the plan.
 *
 * <p>A synchronization that finds no source changed publishes nothing and answers the ACTIVE snapshot: the state
 * takes the revision of that snapshot, and the receipt names the requested one when it differs. An incomplete scan is
 * refused by an {@link IncompleteSourceScanException} before anything is read. Every failure that follows the plan
 * closes it in failure and leaves the ACTIVE snapshot in place; a plan that cannot be closed does not replace the
 * failure that made it necessary, which carries it as a suppressed one.</p>
 */
public final class ProjectSynchronization {
    private final SpecificationKnowledgeStore snapshots;
    private final VersionedRequirementStore requirements;
    private final SnapshotBusinessContentStore content;
    private final TraceabilityStore traceability;
    private final EntityIdentityStore identities;
    private final IncrementalSyncService planner;
    private final OperationalRecorder recorder;
    private final Clock clock;

    public ProjectSynchronization(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore requirements,
            SnapshotBusinessContentStore content,
            TraceabilityStore traceability,
            EntityIdentityStore identities,
            SyncStateStore syncState,
            OperationalRecorder recorder,
            Clock clock) {
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.requirements = Objects.requireNonNull(requirements, "requirements");
        this.content = Objects.requireNonNull(content, "content");
        this.traceability = Objects.requireNonNull(traceability, "traceability");
        this.identities = Objects.requireNonNull(identities, "identities");
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.planner = new IncrementalSyncService(syncState, recorder);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Synchronizes a registered project from {@code workspace}, a directory the caller has authorized.
     *
     * <p>{@code trigger} carries the policy of the caller: a forced one publishes even when no source changed. A
     * project that has no ACTIVE snapshot has nothing to answer without publishing, so its trigger must be forced.</p>
     *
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
        if (!trigger.forceFullRebuild() && snapshots.activeSnapshot(projectId).isEmpty()) {
            throw new IllegalArgumentException(
                    "a project without an ACTIVE snapshot requires a forced synchronization: " + projectId);
        }
        Instant attemptedAt = clock.instant();
        SourceInventoryScanResult scan = new LocalSourceInventoryScanner(recorder)
                .scan(workspace, projectId, sourceRevision, attemptedAt, provider.sourceDirectories());
        SyncPlan plan = planner.prepare(scan, trigger.withoutIncrementalExecutor(), attemptedAt);
        if (plan.mode() == SyncPlan.SyncMode.INCREMENTAL) {
            KnowledgeSnapshotMetadata active = closingInFailure(
                    plan, () -> snapshots.activeSnapshot(projectId).orElseThrow());
            SyncPlan unpublished = plan.withoutPublication(active.sourceRevision());
            return closingInFailure(unpublished, () -> describeActive(unpublished, active, revisionOf(plan)));
        }
        return closingInFailure(plan, () -> publish(plan, scan, provider, workspace, sourceRevision));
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
            Optional<String> sourceRevision) {
        SourceInventory inventory = scan.inventory().orElseThrow(() -> new IncompleteSourceScanException(scan));
        var read = new ProjectContentIngestion(provider.reader())
                .read(workspace, plan.projectId(), new PersistentEntityIdentityResolver(identities));
        ProjectSnapshotImportResult imported = new ObservedProjectSnapshotPublisher(
                new ProjectSnapshotImportService(snapshots, requirements, content, traceability), recorder)
                .publishFull(read, sourceRevision, clock.instant());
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

    /** Runs one step of an open plan; its failure closes the plan in failure and reaches the caller. */
    private <T> T closingInFailure(SyncPlan plan, Supplier<T> step) {
        try {
            return step.get();
        } catch (RuntimeException failure) {
            try {
                planner.fail(plan, clock.instant());
            } catch (RuntimeException unclosed) {
                failure.addSuppressed(unclosed);
            }
            throw failure;
        }
    }
}
