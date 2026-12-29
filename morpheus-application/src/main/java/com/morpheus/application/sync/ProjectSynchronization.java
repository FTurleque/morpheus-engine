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
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The one synchronization of a project, whatever surface asks for it: scan the sources, plan, read them through the
 * provider of the project, publish them in full, and close the plan.
 *
 * <p>A synchronization that finds no source changed publishes nothing and answers the ACTIVE snapshot. An incomplete
 * scan is refused by an {@link IncompleteSourceScanException} before anything is read. Every failure that follows the
 * plan closes it in failure and leaves the ACTIVE snapshot in place; a plan that cannot be closed does not replace
 * the failure that made it necessary, which carries it as a suppressed one.</p>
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
        try {
            SourceInventory inventory = scan.inventory().orElseThrow(() -> new IncompleteSourceScanException(scan));
            int sourceCount = inventory.entries().size();
            return plan.mode() == SyncPlan.SyncMode.INCREMENTAL
                    ? describeActive(plan, sourceCount)
                    : publish(plan, sourceCount, provider, workspace, sourceRevision);
        } catch (RuntimeException failure) {
            closeInFailure(plan, failure);
            throw failure;
        }
    }

    private ProjectSynchronizationReceipt describeActive(SyncPlan plan, int sourceCount) {
        planner.complete(plan, clock.instant());
        KnowledgeSnapshotId active = snapshots.activeSnapshot(plan.projectId()).orElseThrow().id();
        return new ProjectSynchronizationReceipt(
                plan.projectId(),
                active,
                plan.mode(),
                plan.fullRebuildReason(),
                sourceCount,
                requirements.countCurrentRequirementVersions(active),
                traceability.linksBetweenKinds(active, Set.of(), Set.of(), Set.of()).size(),
                content.findArchivedChangesLeftOut(active),
                List.of(),
                false);
    }

    private ProjectSynchronizationReceipt publish(
            SyncPlan plan,
            int sourceCount,
            PublishableProvider provider,
            Path workspace,
            Optional<String> sourceRevision) {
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
                sourceCount,
                imported.requirementCount(),
                imported.traceabilityLinkCount(),
                read.archivedChangesLeftOut(),
                imported.diagnostics(),
                true);
    }

    private void closeInFailure(SyncPlan plan, RuntimeException failure) {
        try {
            planner.fail(plan, clock.instant());
        } catch (RuntimeException unclosed) {
            failure.addSuppressed(unclosed);
        }
    }
}
