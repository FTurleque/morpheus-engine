package com.morpheus.application.sync;

import com.morpheus.application.identity.EntityIdentityBinding;
import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.operability.OperationalEventSink;
import com.morpheus.application.operability.OperationalMetrics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.FixedPublishableProvider;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategoryReport;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.store.InMemorySnapshotStores;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One synchronization, whatever its outcome: what it publishes, what it answers and the state it leaves. */
class ProjectSynchronizationTest {
    private static final Instant AT = Instant.parse("2026-12-26T08:00:00Z");
    private static final Optional<String> NO_REVISION = Optional.empty();
    private static final SyncPlan.Trigger FORCED = SyncPlan.Trigger.manual().forced();
    private static final SyncPlan.Trigger ON_CHANGE = SyncPlan.Trigger.manual();
    private static final Diagnostic WARNING =
            Diagnostic.warning(DiagnosticCode.PARTIAL_INGESTION, "one heading was skipped", Map.of());

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final InMemorySnapshotStores stores = new InMemorySnapshotStores();
    private final RevisionedSyncState state = new RevisionedSyncState();
    private final OperationalMetrics metrics = new OperationalMetrics();
    private final ScriptedReader reader = new ScriptedReader();
    private final ProjectSynchronization synchronization = new ProjectSynchronization(
            stores, stores, stores, stores, new NoIdentities(), state,
            new OperationalRecorder(OperationalEventSink.noop(), metrics), Clock.fixed(AT, ZoneOffset.UTC));

    @TempDir
    private Path workspace;

    @BeforeEach
    void aWorkspaceWithOneSource() throws IOException {
        Files.createDirectories(workspace.resolve("sources"));
        Files.writeString(source(), "Sessions expire.");
    }

    @Test
    void aForcedSynchronizationPublishesAndSaysWhatItPublished() {
        ProjectSynchronizationReceipt receipt = synchronize(FORCED);

        KnowledgeSnapshotId active = activeSnapshot();
        assertEquals(new ProjectSynchronizationReceipt(projectId, active, SyncPlan.SyncMode.FULL_REBUILD,
                Optional.of(SyncPlan.FullRebuildReason.FORCED), 1, 1, linkCount(active), 0, List.of(WARNING), true),
                receipt);
        assertTrue(receipt.traceabilityLinkCount() > 0, "the fixture publishes at least one link");
        assertEquals(2L, state.current.revision(), "one attempt, one commit");
        assertEquals(Optional.empty(), state.current.pendingFullRebuildReason());
        assertEquals(1L, counter("snapshot.publish.success"));
        assertEquals(1L, counter("snapshot.publish.requirement_count"));
    }

    @Test
    void aSynchronizationWithoutChangeAnswersTheActiveSnapshotAndItsCountsWithoutReadingTheSources() {
        ProjectSynchronizationReceipt published = synchronize(FORCED);

        ProjectSynchronizationReceipt unchanged = synchronize(ON_CHANGE);

        assertEquals(new ProjectSynchronizationReceipt(projectId, published.snapshotId(), SyncPlan.SyncMode.INCREMENTAL,
                Optional.empty(), 1, published.requirementCount(), published.traceabilityLinkCount(), 0, List.of(),
                false), unchanged);
        assertEquals(1, reader.reads);
        assertEquals(1L, counter("snapshot.publish.started"));
        assertEquals(Optional.of(SyncPlan.SyncMode.INCREMENTAL), state.current.lastSuccessfulMode());
    }

    /** The cost of an answer that publishes nothing: a constant number of reads, whatever the snapshot holds. */
    @Test
    void aSynchronizationWithoutChangeReadsTheSnapshotStoresFiveTimesAndWritesNothingToThem() {
        synchronize(FORCED);
        List<String> calls = new ArrayList<>();
        ProjectSynchronization counted = new ProjectSynchronization(
                recorded(SpecificationKnowledgeStore.class, calls), recorded(VersionedRequirementStore.class, calls),
                recorded(SnapshotBusinessContentStore.class, calls), recorded(TraceabilityStore.class, calls),
                new NoIdentities(), state, OperationalRecorder.noop(), Clock.fixed(AT, ZoneOffset.UTC));

        counted.synchronize(projectId, provider(), workspace, NO_REVISION, ON_CHANGE);

        assertEquals(List.of("activeSnapshot", "activeSnapshot", "countCurrentRequirementVersions", "linksBetweenKinds",
                "findArchivedChangesLeftOut"), calls);
    }

    private <T> T recorded(Class<T> port, List<String> calls) {
        return port.cast(Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[] {port}, (proxy, method, arguments) -> {
            calls.add(method.getName());
            return method.invoke(stores, arguments);
        }));
    }

    /** A synchronization that publishes nothing still answers for the snapshot it leaves active. */
    @Test
    void theReceiptSaysHowManyArchivedChangesTheSnapshotLacksWhetherOrNotItPublished() {
        reader.archivedChangesLeftOut = 3;

        ProjectSynchronizationReceipt published = synchronize(FORCED);
        ProjectSynchronizationReceipt unchanged = synchronize(ON_CHANGE);

        assertTrue(published.published());
        assertEquals(3, published.archivedChangesLeftOut());
        assertFalse(unchanged.published());
        assertEquals(3, unchanged.archivedChangesLeftOut());
        assertEquals(List.of(), unchanged.diagnostics());
    }

    @Test
    void aReceiptCannotLackANegativeNumberOfArchivedChanges() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> new ProjectSynchronizationReceipt(projectId, KnowledgeSnapshotId.generate(),
                        SyncPlan.SyncMode.INCREMENTAL, Optional.empty(), 1, 1, 1, -1, List.of(), false));

        assertEquals("archivedChangesLeftOut must be >= 0", refused.getMessage());
    }

    @Test
    void aForcedSynchronizationWithoutChangePublishesAgain() {
        ProjectSynchronizationReceipt first = synchronize(FORCED);

        ProjectSynchronizationReceipt second = synchronize(FORCED);

        assertTrue(second.published());
        assertFalse(first.snapshotId().equals(second.snapshotId()));
        assertEquals(second.snapshotId(), activeSnapshot());
    }

    /** No surface has an incremental executor, so a change is published in full whatever the caller's trigger says. */
    @Test
    void aChangedSourceIsPublishedInFullBecauseNoIncrementalExecutorExists() throws IOException {
        synchronize(FORCED);
        Files.writeString(source(), "Sessions expire after an hour.");

        ProjectSynchronizationReceipt changed = synchronize(ON_CHANGE);

        assertTrue(changed.published());
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.INCREMENTAL_EXECUTOR_UNAVAILABLE), changed.fullRebuildReason());
    }

    @Test
    void anUnforcedSynchronizationOfAProjectNeverPublishedIsRefusedBeforeAnythingIsWritten() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> synchronize(ON_CHANGE));

        assertEquals("a project without an ACTIVE snapshot requires a forced synchronization: " + projectId,
                refused.getMessage());
        assertEquals(0L, state.current.revision());
        assertEquals(0, reader.reads);
    }

    @Test
    void anIncompleteScanClosesThePlanInFailureAndReadsNothing() throws IOException {
        KnowledgeSnapshotId active = synchronize(FORCED).snapshotId();
        Files.delete(source());
        Files.delete(source().getParent());

        IncompleteSourceScanException refused =
                assertThrows(IncompleteSourceScanException.class, () -> synchronize(FORCED));

        assertEquals("source scan is incomplete, nothing was published", refused.getMessage());
        assertEquals(List.of(SourceInventoryScanResult.Failure.Code.SOURCE_ROOT_MISSING),
                refused.failures().stream().map(SourceInventoryScanResult.Failure::code).toList());
        assertEquals(4L, state.current.revision(), "the attempt and its closure are both recorded");
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.SCAN_INCOMPLETE), state.current.pendingFullRebuildReason());
        assertEquals(active, activeSnapshot());
        assertEquals(1, reader.reads);
    }

    @Test
    void anIncompleteScanOffersALocalAndAPublicProjectionOfItsFailures() {
        String serverPath = "/srv/morpheus/workspaces/secret/openspec/a.md";
        SourceInventoryScanResult scan = SourceInventoryScanResult.incomplete(projectId,
                List.of(new SourceInventoryScanResult.Failure(Optional.of("openspec/a.md"),
                        SourceInventoryScanResult.Failure.Code.SOURCE_UNREADABLE, serverPath)));

        IncompleteSourceScanException refused = new IncompleteSourceScanException(scan);

        assertEquals(scan.failures(), refused.failures());
        assertTrue(refused.failures().toString().contains(serverPath));
        assertEquals(scan.publicFailures(), refused.publicFailures());
        assertFalse(refused.publicFailures().toString().contains(serverPath), refused.publicFailures().toString());
        assertFalse(refused.getMessage().contains(serverPath), refused.getMessage());
    }

    @Test
    void aReadThatFailsClosesThePlanAndLeavesTheActiveSnapshot() {
        KnowledgeSnapshotId active = synchronize(FORCED).snapshotId();
        reader.status = ReadCategoryStatus.FAILED;

        IncompleteProjectReadException refused =
                assertThrows(IncompleteProjectReadException.class, () -> synchronize(FORCED));

        assertEquals(0, refused.getSuppressed().length);
        assertEquals(4L, state.current.revision());
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.BASELINE_INCONSISTENT),
                state.current.pendingFullRebuildReason());
        assertEquals(active, activeSnapshot());
    }

    @Test
    void aPlanThatCannotBeClosedDoesNotHideTheFailureThatClosesIt() {
        reader.status = ReadCategoryStatus.FAILED;
        state.refusedAttempt = 2;

        IncompleteProjectReadException refused =
                assertThrows(IncompleteProjectReadException.class, () -> synchronize(FORCED));

        assertEquals(1, refused.getSuppressed().length);
        assertSame(state.refusal, refused.getSuppressed()[0]);
    }

    @Test
    void aSynchronizationOvertakenByAnotherLeavesTheStateOfTheOther() {
        reader.duringRead = () -> state.recordAttempt(projectId, 1L, AT, Optional.empty());

        SyncStateConflictException overtaken =
                assertThrows(SyncStateConflictException.class, () -> synchronize(FORCED));

        assertEquals(1L, overtaken.expectedRevision());
        assertEquals(2L, state.current.revision());
        assertEquals(Optional.empty(), state.current.pendingFullRebuildReason());
    }

    @Test
    void aReceiptThatPublishedNothingIsNeitherAFullRebuildNorDiagnosed() {
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        String publication = "a receipt is published exactly when it is a full rebuild with its reason";

        assertEquals(publication, refusal(snapshotId, SyncPlan.SyncMode.FULL_REBUILD, Optional.empty(), List.of(), false));
        assertEquals(publication, refusal(snapshotId, SyncPlan.SyncMode.INCREMENTAL, Optional.empty(), List.of(), true));
        assertEquals(publication, refusal(snapshotId, SyncPlan.SyncMode.FULL_REBUILD, Optional.empty(), List.of(), true));
        assertEquals(publication, refusal(snapshotId, SyncPlan.SyncMode.INCREMENTAL,
                Optional.of(SyncPlan.FullRebuildReason.FORCED), List.of(), false));
        assertEquals("a receipt that publishes nothing has read nothing to diagnose",
                refusal(snapshotId, SyncPlan.SyncMode.INCREMENTAL, Optional.empty(), List.of(WARNING), false));
    }

    private String refusal(KnowledgeSnapshotId snapshotId, SyncPlan.SyncMode mode,
            Optional<SyncPlan.FullRebuildReason> reason, List<Diagnostic> diagnostics, boolean published) {
        return assertThrows(IllegalArgumentException.class, () -> new ProjectSynchronizationReceipt(
                projectId, snapshotId, mode, reason, 1, 1, 1, 0, diagnostics, published)).getMessage();
    }

    private ProjectSynchronizationReceipt synchronize(SyncPlan.Trigger trigger) {
        return synchronization.synchronize(projectId, provider(), workspace, NO_REVISION, trigger);
    }

    private PublishableProvider provider() {
        PublishableProvider described = FixedPublishableProvider.supporting("scripted").publishedAt(0);
        return new PublishableProvider(described.provider(), reader, described.sourceDirectories(), 0);
    }

    private Path source() {
        return workspace.resolve("sources").resolve("auth.md");
    }

    private KnowledgeSnapshotId activeSnapshot() {
        return stores.activeSnapshot(projectId).orElseThrow().id();
    }

    private int linkCount(KnowledgeSnapshotId snapshotId) {
        return stores.linksBetweenKinds(snapshotId, Set.of(), Set.of(), Set.of()).size();
    }

    private long counter(String name) {
        return metrics.snapshot().counters().getOrDefault(name, 0L);
    }

    /** Answers one requirement; {@code status} fails the read, {@code duringRead} runs while the plan is open. */
    private final class ScriptedReader implements SpecificationContentReader {
        private ReadCategoryStatus status = ReadCategoryStatus.READ;
        private Runnable duringRead = () -> { };
        private int reads;
        private int archivedChangesLeftOut;

        @Override
        public ProviderId providerId() {
            return new ProviderId("scripted");
        }

        @Override
        public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identityResolver) {
            reads++;
            duringRead.run();
            List<ReadCategoryReport> reports = ProjectContentIngestion.PUBLISHED_CATEGORIES.stream()
                    .map(category -> new ReadCategoryReport(category, status, 0, List.of(), Optional.empty()))
                    .toList();
            return new ProviderReadResult(providerId(), Optional.of(content()), reports, List.of());
        }

        private NormalizedProjectContent content() {
            Evidence evidence = new Evidence(
                    EvidenceId.generate(), SourceLocator.file("sources/auth.md"), Optional.empty(), Optional.of("sha256:a"));
            Provenance provenance = new Provenance(providerId(), Optional.of("1"),
                    SourceLocator.file("sources/auth.md"), Optional.of("auth"), Optional.empty(), evidence.id());
            Specification specification = new Specification(
                    SpecificationId.generate(), projectId, "auth", "Authentication", Optional.empty(), provenance);
            Requirement requirement = new Requirement(RequirementId.generate(), specification.id(), Optional.of("R-1"),
                    "Session expiry", "Sessions expire.", provenance);
            return new NormalizedProjectContent(
                    new ProjectSpecification(projectId, "synchronized", SourceLocator.file("workspace")),
                    List.of(specification), List.of(requirement), List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of(), List.of(), List.of(evidence), List.of(WARNING), archivedChangesLeftOut);
        }
    }

    private static final class NoIdentities implements EntityIdentityStore {
        @Override
        public Optional<DomainIdentity> find(EntityIdentityKey key) {
            return Optional.empty();
        }

        @Override
        public void put(EntityIdentityBinding binding) {
            throw new UnsupportedOperationException("the scripted reader resolves no identity");
        }
    }

    /** The revision rule of the port, and one attempt that can be refused. */
    private final class RevisionedSyncState implements SyncStateStore {
        private final RuntimeException refusal = new IllegalStateException("the sync state cannot be written");
        private ProjectSyncState current = ProjectSyncState.empty(projectId);
        private Optional<SourceInventory> inventory = Optional.empty();
        private int attempts;
        private int refusedAttempt;

        @Override
        public Optional<ProjectSyncState> findSyncState(ProjectSpecificationId id) {
            return Optional.of(current);
        }

        @Override
        public Optional<SourceInventory> findCurrentInventory(ProjectSpecificationId id) {
            return inventory;
        }

        @Override
        public SourceArchivePage listArchives(ProjectSpecificationId id, PageRequest pageRequest) {
            return SourceArchivePage.of(List.of(), pageRequest);
        }

        @Override
        public long recordAttempt(ProjectSpecificationId id, long expectedRevision, Instant attemptedAt,
                Optional<SyncPlan.FullRebuildReason> pending) {
            if (++attempts == refusedAttempt) {
                throw refusal;
            }
            requireRevision(expectedRevision);
            current = new ProjectSyncState(id, Optional.of(attemptedAt), current.lastSuccessfulSyncAt(),
                    current.lastObservedChangeAt(), current.sourceRevision(), current.lastSuccessfulMode(), pending,
                    current.currentSourceCount(), expectedRevision + 1);
            return current.revision();
        }

        @Override
        public long commitSuccessfulSync(SourceInventory committed, long expectedRevision, SyncPlan.SyncMode mode,
                Instant attemptedAt, Instant completedAt, Optional<Instant> lastObservedChangeAt,
                List<SourceArchiveRecord> newArchives) {
            requireRevision(expectedRevision);
            inventory = Optional.of(committed);
            current = new ProjectSyncState(committed.projectId(), Optional.of(attemptedAt), Optional.of(completedAt),
                    lastObservedChangeAt, committed.sourceRevision(), Optional.of(mode), Optional.empty(),
                    committed.entries().size(), expectedRevision + 1);
            return current.revision();
        }

        private void requireRevision(long expectedRevision) {
            if (current.revision() != expectedRevision) {
                throw new SyncStateConflictException(projectId.toString(), expectedRevision, current.revision());
            }
        }
    }
}
