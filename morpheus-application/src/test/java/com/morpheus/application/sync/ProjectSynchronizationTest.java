package com.morpheus.application.sync;

import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.operability.OperationalEventSink;
import com.morpheus.application.operability.OperationalMetrics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.FixedPublishableProvider;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.store.InMemorySnapshotStores;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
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
import java.util.function.Consumer;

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
    static final Diagnostic WARNING =
            Diagnostic.warning(DiagnosticCode.PARTIAL_INGESTION, "one heading was skipped", Map.of());

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final InMemorySnapshotStores stores = new InMemorySnapshotStores();
    private final RevisionedSyncState state = new RevisionedSyncState(projectId);
    private final ComposedSnapshots compositions = new ComposedSnapshots();
    private final OperationalMetrics metrics = new OperationalMetrics();
    private final ScriptedReader reader = new ScriptedReader("scripted", projectId);
    private final ProjectSynchronization synchronization = new ProjectSynchronization(
            stores, stores, stores, stores, new NoIdentities(), compositions, state,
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
                Optional.of(SyncPlan.FullRebuildReason.FORCED), Optional.empty(), 1, 1, linkCount(active), 0, List.of(WARNING), true),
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
                Optional.empty(), Optional.empty(), 1, published.requirementCount(), published.traceabilityLinkCount(), 0, List.of(),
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
                new NoIdentities(), compositions, state, OperationalRecorder.noop(), Clock.fixed(AT, ZoneOffset.UTC));

        counted.synchronize(projectId, provider(), workspace, NO_REVISION, ON_CHANGE);

        assertEquals(List.of("activeSnapshot", "activeSnapshot", "countCurrentRequirementVersions", "linksBetweenKinds",
                "findArchivedChangesLeftOut"), calls);
    }

    private <T> T recorded(Class<T> port, List<String> calls) {
        return observed(port, calls::add);
    }

    /** The in-memory stores behind one port, each call announced by its name before it runs. */
    private <T> T observed(Class<T> port, Consumer<String> beforeCall) {
        return port.cast(Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[] {port}, (proxy, method, arguments) -> {
            beforeCall.accept(method.getName());
            try {
                return method.invoke(stores, arguments);
            } catch (InvocationTargetException refused) {
                throw refused.getCause();
            }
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
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> new ProjectSynchronizationReceipt(projectId, snapshotId,
                        SyncPlan.SyncMode.INCREMENTAL, Optional.empty(), Optional.empty(), 1, 1, 1, -1, List.of(), false));

        assertEquals("archivedChangesLeftOut must be >= 0", refused.getMessage());
    }

    // The revision: the state, the ACTIVE snapshot, the requested one and the sources ----------------------------

    @Test
    void aDifferentRevisionWithoutAChangedSourceIsNotRecordedAndTheReceiptNamesIt() {
        ProjectSynchronizationReceipt published = synchronize("A", FORCED);

        ProjectSynchronizationReceipt unchanged = synchronize("B", ON_CHANGE);
        ProjectSynchronizationReceipt repeated = synchronize("B", ON_CHANGE);

        assertFalse(unchanged.published());
        assertEquals(Optional.of("B"), unchanged.unattachedRevision());
        assertEquals(published.snapshotId(), activeSnapshot());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("A"));
        assertEquals(unchanged, repeated);
    }

    @Test
    void theRevisionOfTheActiveSnapshotLeavesNothingToSay() {
        synchronize("A", FORCED);

        ProjectSynchronizationReceipt unchanged = synchronize(" A ", ON_CHANGE);

        assertFalse(unchanged.published());
        assertEquals(Optional.empty(), unchanged.unattachedRevision());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("A"));
    }

    @Test
    void aFirstRevisionGivenToAProjectPublishedWithoutOneIsNotAttached() {
        synchronize(FORCED);

        ProjectSynchronizationReceipt unchanged = synchronize("B", ON_CHANGE);

        assertFalse(unchanged.published());
        assertEquals(Optional.of("B"), unchanged.unattachedRevision());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.empty());
    }

    @Test
    void aKnownRevisionThatIsOmittedStillPublishesOnce() {
        synchronize("A", FORCED);

        ProjectSynchronizationReceipt omitted = synchronize(ON_CHANGE);

        assertEquals(Optional.of(SyncPlan.FullRebuildReason.REVISION_SIGNAL_LOST), omitted.fullRebuildReason());
        assertEquals(Optional.empty(), omitted.unattachedRevision());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.empty());
        assertFalse(synchronize(ON_CHANGE).published());
    }

    @Test
    void aDifferentRevisionWithAChangedSourceIsPublished() throws IOException {
        synchronize("A", FORCED);
        Files.writeString(source(), "Sessions expire after an hour.");

        ProjectSynchronizationReceipt changed = synchronize("B", ON_CHANGE);

        assertTrue(changed.published());
        assertEquals(Optional.empty(), changed.unattachedRevision());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("B"));
    }

    @Test
    void aForcedSynchronizationAttachesItsRevisionWithoutAChangedSource() {
        synchronize("A", FORCED);

        ProjectSynchronizationReceipt forced = synchronize("B", FORCED);

        assertTrue(forced.published());
        assertEquals(Optional.empty(), forced.unattachedRevision());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("B"));
    }

    @Test
    void aStateThatNamesAnotherRevisionThanTheActiveSnapshotIsRealignedWhateverRevisionIsRequested() {
        synchronize("A", FORCED);

        for (String requested : List.of("A", "B", "C")) {
            state.nameRevision(Optional.of("B"));

            ProjectSynchronizationReceipt realigned = synchronize(requested, ON_CHANGE);

            assertFalse(realigned.published());
            assertEquals(Optional.of(requested).filter(revision -> !revision.equals("A")),
                    realigned.unattachedRevision());
            assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("A"));
        }
    }

    @Test
    void aStateThatNamesAnotherRevisionThanTheActiveSnapshotPublishesOnceWhenNoneIsRequested() {
        synchronize("A", FORCED);
        state.nameRevision(Optional.of("B"));

        ProjectSynchronizationReceipt omitted = synchronize(ON_CHANGE);

        assertEquals(Optional.of(SyncPlan.FullRebuildReason.REVISION_SIGNAL_LOST), omitted.fullRebuildReason());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.empty());
    }

    /** A database {@code composition sync} of a version up to 1.2.5 wrote: the snapshot names C, the state nothing. */
    @Test
    void aRevisionThatAnotherPublicationAttachedIsTakenByTheStateThenPublishedAwayOnceItIsOmittedAgain() {
        synchronize("C", FORCED);
        state.nameRevision(Optional.empty());

        ProjectSynchronizationReceipt aligned = synchronize(ON_CHANGE);

        assertFalse(aligned.published());
        assertEquals(Optional.empty(), aligned.unattachedRevision());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("C"));
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.REVISION_SIGNAL_LOST),
                synchronize(ON_CHANGE).fullRebuildReason());
    }

    /** A project only {@code composition sync} of a version up to 1.2.5 published: it recorded no inventory. */
    @Test
    void aProjectThatOnlyACompositionPublishedIsPublishedByItsFirstSynchronizationWhateverTheRevision() {
        for (Optional<String> requested : List.of(Optional.of("C"), NO_REVISION)) {
            synchronize("C", FORCED);
            state.current = ProjectSyncState.empty(projectId);
            state.inventory = Optional.empty();

            ProjectSynchronizationReceipt first = synchronization.synchronize(
                    projectId, provider(), workspace, requested, ON_CHANGE);

            assertEquals(Optional.of(SyncPlan.FullRebuildReason.NO_BASELINE), first.fullRebuildReason());
            assertEquals(Optional.empty(), first.unattachedRevision());
            assertRevisionOfTheStateAndOfTheActiveSnapshot(requested);
        }
    }

    /** The unattached revision left no trace: changed bytes under the published revision are an inconsistency. */
    @Test
    void aChangedSourceIsComparedWithTheRevisionOfTheActiveSnapshotAfterAnUnattachedOne() throws IOException {
        synchronize("A", FORCED);
        synchronize("B", ON_CHANGE);
        Files.writeString(source(), "Sessions expire after an hour.");

        ProjectSynchronizationReceipt changed = synchronize("A", ON_CHANGE);

        assertEquals(Optional.of(SyncPlan.FullRebuildReason.REVISION_INCONSISTENCY), changed.fullRebuildReason());
    }

    @Test
    void theRetryOfAClosureWithoutPublicationRecordsTheRevisionOfTheActiveSnapshot() {
        synchronize("A", FORCED);
        state.commits = 0;
        state.commitRefusedBeforeWriting = 1;

        ProjectSynchronizationReceipt unchanged = synchronize("B", ON_CHANGE);

        assertEquals(Optional.of("B"), unchanged.unattachedRevision());
        assertEquals(2, state.commits, "one refused commit, one retry");
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("A"));
    }

    @Test
    void aClosureWithoutPublicationThatFailsOnceWrittenIsRecognizedAndNotRepeated() {
        synchronize("A", FORCED);
        state.commits = 0;
        state.commitRefusedOnceWritten = 1;

        ProjectSynchronizationReceipt unchanged = synchronize("B", ON_CHANGE);

        assertEquals(Optional.of("B"), unchanged.unattachedRevision());
        assertEquals(1, state.commits);
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("A"));
    }

    /** The state is already closed in success when the receipt cannot be counted: that failure must not reopen it. */
    @Test
    void aReceiptThatCannotBeCountedLeavesTheClosedStateInSuccess() {
        synchronize("A", FORCED);
        IllegalStateException unreadable = new IllegalStateException("the requirements cannot be counted");
        ProjectSynchronization uncounted = over(stores, observed(VersionedRequirementStore.class, call -> {
            throw unreadable;
        }));

        PublishableProvider provider = provider();
        Optional<String> revision = Optional.of("B");
        assertSame(unreadable, assertThrows(IllegalStateException.class,
                () -> uncounted.synchronize(projectId, provider, workspace, revision, ON_CHANGE)));

        assertEquals(0, unreadable.getSuppressed().length);
        assertEquals(Optional.empty(), state.current.pendingFullRebuildReason());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("A"));
    }

    @Test
    void aClosureWithoutPublicationOvertakenByAnotherSynchronizationWritesNothing() {
        synchronize("A", FORCED);
        List<String> reads = new ArrayList<>();
        ProjectSynchronization overtaken = over(observed(SpecificationKnowledgeStore.class, call -> {
            reads.add(call);
            if (reads.size() == 2) {
                state.recordAttempt(projectId, state.current.revision(), AT, Optional.empty());
            }
        }), stores);

        PublishableProvider provider = provider();
        Optional<String> revision = Optional.of("B");
        SyncStateConflictException refused = assertThrows(SyncStateConflictException.class,
                () -> overtaken.synchronize(projectId, provider, workspace, revision, ON_CHANGE));

        assertEquals(refused.expectedRevision() + 1, state.current.revision(), "only the other synchronization wrote");
        assertEquals(Optional.empty(), state.current.pendingFullRebuildReason());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("A"));
    }

    @Test
    void anActiveSnapshotThatCannotBeReadClosesThePlanInFailure() {
        synchronize("A", FORCED);
        IllegalStateException unreadable = new IllegalStateException("the ACTIVE snapshot cannot be read");
        List<String> reads = new ArrayList<>();
        ProjectSynchronization unread = over(observed(SpecificationKnowledgeStore.class, call -> {
            reads.add(call);
            if (reads.size() == 2) {
                throw unreadable;
            }
        }), stores);

        PublishableProvider provider = provider();
        Optional<String> revision = Optional.of("B");
        assertSame(unreadable, assertThrows(IllegalStateException.class,
                () -> unread.synchronize(projectId, provider, workspace, revision, ON_CHANGE)));

        assertEquals(Optional.of(SyncPlan.FullRebuildReason.EXECUTION_FAILED), state.current.pendingFullRebuildReason());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("A"));
    }

    @Test
    void aPlanThatRebuildsIsNotClosedWithoutPublication() {
        SourceInventory inventory = new SourceInventory(projectId, Optional.of("A"), AT, List.of());
        SyncPlan rebuild = new IncrementalSyncService(state, OperationalRecorder.noop())
                .prepare(SourceInventoryScanResult.complete(inventory), FORCED, AT);

        Optional<String> revision = Optional.of("A");
        IllegalStateException refused =
                assertThrows(IllegalStateException.class, () -> rebuild.withoutPublication(revision));

        assertEquals("only an INCREMENTAL plan without source change is closed without publication", refused.getMessage());
    }

    private void assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional<String> expected) {
        assertEquals(expected, stores.activeSnapshot(projectId).orElseThrow().sourceRevision());
        assertEquals(expected, state.current.sourceRevision());
        assertEquals(expected, state.inventory.orElseThrow().sourceRevision());
    }

    private ProjectSynchronization over(SpecificationKnowledgeStore snapshots, VersionedRequirementStore requirements) {
        return new ProjectSynchronization(snapshots, requirements, stores, stores, new NoIdentities(), compositions, state,
                OperationalRecorder.noop(), Clock.fixed(AT, ZoneOffset.UTC));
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

    @Test
    void aPublishedReceiptCannotNameAnUnattachedRevision() {
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        Optional<SyncPlan.FullRebuildReason> reason = Optional.of(SyncPlan.FullRebuildReason.FORCED);
        Optional<String> revision = Optional.of("B");
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> new ProjectSynchronizationReceipt(projectId, snapshotId,
                        SyncPlan.SyncMode.FULL_REBUILD, reason, revision, 1, 1, 1, 0, List.of(), true));

        assertEquals("a published receipt attached the requested revision to its snapshot", refused.getMessage());
    }

    private String refusal(KnowledgeSnapshotId snapshotId, SyncPlan.SyncMode mode,
            Optional<SyncPlan.FullRebuildReason> reason, List<Diagnostic> diagnostics, boolean published) {
        return assertThrows(IllegalArgumentException.class, () -> new ProjectSynchronizationReceipt(
                projectId, snapshotId, mode, reason, Optional.empty(), 1, 1, 1, 0, diagnostics, published)).getMessage();
    }

    // An ACTIVE snapshot composed of several providers -----------------------------------------------------------

    /** Nothing is read but what the refusal needs, whatever the trigger and the revision, and nothing is written. */
    @Test
    void aCompositionOfAnotherProviderIsRefusedBeforeAnythingIsScannedReadOrWritten() {
        KnowledgeSnapshotId composed = synchronize("C", FORCED).snapshotId();
        compositions.composedOf(composed, "scripted", "other");
        ProjectSyncState before = state.current;
        List<String> calls = new ArrayList<>();
        ProjectSynchronization counted = new ProjectSynchronization(
                recorded(SpecificationKnowledgeStore.class, calls), recorded(VersionedRequirementStore.class, calls),
                recorded(SnapshotBusinessContentStore.class, calls), recorded(TraceabilityStore.class, calls),
                new NoIdentities(), compositions, state, OperationalRecorder.noop(), Clock.fixed(AT, ZoneOffset.UTC));

        for (SyncPlan.Trigger trigger : List.of(ON_CHANGE, FORCED)) {
            for (Optional<String> revision : List.of(NO_REVISION, Optional.of("C"), Optional.of("D"))) {
                calls.clear();

                PublishableProvider provider = provider();
                ComposedSnapshotException refused = assertThrows(ComposedSnapshotException.class,
                        () -> counted.synchronize(projectId, provider, workspace, revision, trigger));

                assertEquals(new ProviderId("scripted"), refused.projectProvider());
                assertTrue(refused.getMessage().contains("other"), refused.getMessage());
                assertTrue(refused.getMessage().contains("morpheus composition sync --project " + projectId),
                        refused.getMessage());
                assertFalse(refused.getMessage().contains(workspace.toString()), refused.getMessage());
                assertEquals(List.of("activeSnapshot"), calls);
            }
        }
        assertSame(before, state.current);
        assertEquals(1, reader.reads);
        assertEquals(composed, activeSnapshot());
        assertEquals(1, compositions.saved);
    }

    @Test
    void aCompositionOfTheProjectProviderAloneIsSynchronizedLikeAnyOtherSnapshot() {
        KnowledgeSnapshotId composed = synchronize(FORCED).snapshotId();
        compositions.composedOf(composed, "scripted");

        ProjectSynchronizationReceipt unchanged = synchronize(ON_CHANGE);
        ProjectSynchronizationReceipt forced = synchronize(FORCED);

        assertFalse(unchanged.published());
        assertEquals(composed, unchanged.snapshotId());
        assertTrue(forced.published());
        assertEquals(Optional.empty(), compositions.find(forced.snapshotId()));
    }

    /** A provider that contributed nothing has nothing to lose. */
    @Test
    void aCompositionWhoseOtherProviderWasAbsentIsReplaced() {
        KnowledgeSnapshotId composed = synchronize(FORCED).snapshotId();
        compositions.composedWithAnAbsent(composed, "scripted", "other");

        assertTrue(synchronize(FORCED).published());
    }

    @Test
    void aCompositionIsReplacedOnlyByTheOperationThatSaysSo() {
        KnowledgeSnapshotId composed = synchronize("C", FORCED).snapshotId();
        compositions.composedOf(composed, "scripted", "other");

        ProjectSynchronizationReceipt replaced = synchronization.replaceComposition(
                projectId, provider(), workspace, Optional.of("D"));

        assertTrue(replaced.published());
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.FORCED), replaced.fullRebuildReason());
        assertEquals(replaced.snapshotId(), activeSnapshot());
        assertEquals(Optional.empty(), compositions.find(replaced.snapshotId()));
        assertTrue(compositions.find(composed).isPresent());
        assertEquals(KnowledgeSnapshotState.RETIRED, stores.findSnapshot(composed).orElseThrow().state());
        assertRevisionOfTheStateAndOfTheActiveSnapshot(Optional.of("D"));
        assertFalse(synchronize("D", ON_CHANGE).published());
    }

    /** The composition is activated while the provider reads: it is the ACTIVE snapshot this publication would retire. */
    @Test
    void aCompositionActivatedDuringTheReadIsKept() {
        synchronize(FORCED);
        List<KnowledgeSnapshotId> composed = new ArrayList<>();
        reader.duringRead = () -> composed.add(activateComposition());

        assertThrows(ComposedSnapshotException.class, () -> synchronize(FORCED));

        assertEquals(composed, List.of(activeSnapshot()));
        assertTrue(compositions.find(activeSnapshot()).isPresent());
        assertTrue(state.current.pendingFullRebuildReason().isPresent());
    }

    /** The composition is activated once the publication has begun, before its candidate is activated. */
    @Test
    void aCompositionActivatedDuringThePublicationIsKept() {
        synchronize(FORCED);
        List<KnowledgeSnapshotId> composed = new ArrayList<>();
        ProjectSynchronization overtaken = over(stores, observed(VersionedRequirementStore.class, call -> {
            if (call.equals("putRequirementVersions")) {
                composed.add(activateComposition());
            }
        }));

        PublishableProvider provider = provider();
        assertThrows(ComposedSnapshotException.class,
                () -> overtaken.synchronize(projectId, provider, workspace, NO_REVISION, FORCED));

        assertEquals(composed, List.of(activeSnapshot()));
    }

    /** What remains after the guard is the activation itself, which only replaces the snapshot it was prepared from. */
    @Test
    void aCompositionActivatedAfterTheGuardIsKeptByTheActivation() {
        synchronize(FORCED);
        List<KnowledgeSnapshotId> composed = new ArrayList<>();
        ProjectSynchronization overtaken = over(observed(SpecificationKnowledgeStore.class, call -> {
            if (call.equals("activateSnapshot")) {
                composed.add(activateComposition());
            }
        }), stores);

        PublishableProvider provider = provider();
        assertThrows(KnowledgeStoreException.class,
                () -> overtaken.synchronize(projectId, provider, workspace, NO_REVISION, FORCED));

        assertEquals(composed, List.of(activeSnapshot()));
    }

    /** No receipt describes a composition as the result of this synchronization, even one that arrived meanwhile. */
    @Test
    void aCompositionActivatedWhileNothingChangedIsNotDescribed() {
        synchronize(FORCED);
        List<String> reads = new ArrayList<>();
        ProjectSynchronization overtaken = over(observed(SpecificationKnowledgeStore.class, call -> {
            reads.add(call);
            if (reads.size() == 2) {
                activateComposition();
            }
        }), stores);

        PublishableProvider provider = provider();
        assertThrows(ComposedSnapshotException.class,
                () -> overtaken.synchronize(projectId, provider, workspace, NO_REVISION, ON_CHANGE));

        assertTrue(compositions.find(activeSnapshot()).isPresent());
        assertEquals(1, reader.reads);
    }

    private KnowledgeSnapshotId activateComposition() {
        KnowledgeSnapshotId composed = KnowledgeSnapshotId.generate();
        Optional<KnowledgeSnapshotId> previous = Optional.of(activeSnapshot());
        stores.putSnapshot(new KnowledgeSnapshotMetadata(
                composed, projectId, previous, KnowledgeSnapshotState.READY, NO_REVISION, AT));
        compositions.composedOf(composed, "scripted", "other");
        stores.activateSnapshot(composed, previous);
        return composed;
    }


    private ProjectSynchronizationReceipt synchronize(SyncPlan.Trigger trigger) {
        return synchronization.synchronize(projectId, provider(), workspace, NO_REVISION, trigger);
    }

    private ProjectSynchronizationReceipt synchronize(String revision, SyncPlan.Trigger trigger) {
        return synchronization.synchronize(projectId, provider(), workspace, Optional.of(revision), trigger);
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

    // The identities of the read ---------------------------------------------------------------------------------

    @Test
    void theIdentitiesOfAReadAreRecordedInOneBatchBeforeThePublication() {
        RecordedIdentities identities = new RecordedIdentities();
        reader.asks = List.of("first", "second", "first");
        List<Integer> batchesBeforeThePublication = new ArrayList<>();
        ProjectSynchronization recording = recording(identities, observed(VersionedRequirementStore.class, call -> {
            if (call.equals("putRequirementVersions")) {
                batchesBeforeThePublication.add(identities.batches.size());
            }
        }));

        recording.synchronize(projectId, provider(), workspace, NO_REVISION, FORCED);

        assertEquals(List.of(List.of("first", "second")), identities.batches);
        assertEquals(List.of(1), batchesBeforeThePublication);
    }

    @Test
    void aRefusedReadRecordsNoIdentity() {
        RecordedIdentities identities = new RecordedIdentities();
        reader.asks = List.of("first");
        reader.status = ReadCategoryStatus.FAILED;
        ProjectSynchronization recording = recording(identities, stores);

        PublishableProvider provider = provider();
        assertThrows(IncompleteProjectReadException.class,
                () -> recording.synchronize(projectId, provider, workspace, NO_REVISION, FORCED));

        assertEquals(List.of(), identities.batches);
    }

    @Test
    void aBatchThatCannotBeRecordedPublishesNothingAndClosesThePlanInFailure() {
        KnowledgeSnapshotId active = synchronize(FORCED).snapshotId();
        RecordedIdentities identities = new RecordedIdentities();
        KnowledgeStoreException unwritable = new KnowledgeStoreException("the identities cannot be written");
        identities.beforeBatch = () -> {
            throw unwritable;
        };
        reader.asks = List.of("first");
        List<String> writes = new ArrayList<>();
        ProjectSynchronization recording = recording(
                identities, recorded(SpecificationKnowledgeStore.class, writes), stores);

        PublishableProvider provider = provider();
        assertSame(unwritable, assertThrows(KnowledgeStoreException.class,
                () -> recording.synchronize(projectId, provider, workspace, NO_REVISION, FORCED)));

        assertFalse(writes.contains("putSnapshot"), writes.toString());
        assertEquals(active, activeSnapshot());
        assertTrue(state.current.pendingFullRebuildReason().isPresent());
    }

    @Test
    void aRaceLostOncePublishesTheIdentityOfTheFirstWriter() {
        RecordedIdentities identities = new RecordedIdentities();
        EntityIdentityKey key = new EntityIdentityKey(new ProviderId("scripted"), "requirement", "R-1");
        DomainIdentity winner = DomainIdentity.generate();
        identities.beforeBatch = () -> identities.bindings.putIfAbsent(key, winner);
        reader.requirementKey = Optional.of("R-1");

        recording(identities, stores).synchronize(projectId, provider(), workspace, NO_REVISION, FORCED);

        assertEquals(2, reader.reads);
        assertEquals(1, stores.listCurrentRequirementVersions(activeSnapshot()).size());
        assertTrue(stores.currentRequirement(activeSnapshot(), winner).isPresent());
    }

    @Test
    void aRaceLostTwicePublishesNothing() {
        RecordedIdentities identities = new RecordedIdentities();
        identities.beforeBatch = () -> identities.bindings.put(
                new EntityIdentityKey(new ProviderId("scripted"), "requirement", "first"), DomainIdentity.generate());
        reader.asks = List.of("first");
        reader.duringRead = identities.bindings::clear;
        List<String> writes = new ArrayList<>();
        ProjectSynchronization recording = recording(
                identities, recorded(SpecificationKnowledgeStore.class, writes), stores);

        PublishableProvider provider = provider();
        assertThrows(IdentityCollisionException.class,
                () -> recording.synchronize(projectId, provider, workspace, NO_REVISION, FORCED));

        assertEquals(2, reader.reads);
        assertFalse(writes.contains("putSnapshot"), writes.toString());
        assertEquals(Optional.empty(), stores.activeSnapshot(projectId));
        assertTrue(state.current.pendingFullRebuildReason().isPresent());
    }

    private ProjectSynchronization recording(RecordedIdentities identities, VersionedRequirementStore requirements) {
        return recording(identities, stores, requirements);
    }

    private ProjectSynchronization recording(RecordedIdentities identities, SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore requirements) {
        return new ProjectSynchronization(snapshots, requirements, stores, stores, identities, compositions, state,
                OperationalRecorder.noop(), Clock.fixed(AT, ZoneOffset.UTC));
    }
}
