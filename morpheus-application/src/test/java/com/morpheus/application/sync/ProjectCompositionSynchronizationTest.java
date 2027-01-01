package com.morpheus.application.sync;

import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateView;
import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.operability.OperationalEventSink;
import com.morpheus.application.operability.OperationalMetrics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.FixedPublishableProvider;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.store.InMemorySnapshotStores;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderProbeStatus;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One synchronization through several providers, and what each interruption leaves behind. */
class ProjectCompositionSynchronizationTest {
    private static final Instant AT = Instant.parse("2026-12-26T08:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final InMemorySnapshotStores stores = new InMemorySnapshotStores();
    private final ComposedSnapshots compositions = new ComposedSnapshots();
    private final RevisionedSyncState state = new RevisionedSyncState(projectId);
    private final OperationalMetrics metrics = new OperationalMetrics();
    private final OperationalRecorder recorder = new OperationalRecorder(OperationalEventSink.noop(), metrics);
    private final ScriptedReader first = new ScriptedReader("first", projectId);
    private final ScriptedReader second = new ScriptedReader("second", projectId);
    private final ProjectCompositionSynchronization synchronization = new ProjectCompositionSynchronization(
            stores, stores, stores, stores, new NoIdentities(), compositions, state, recorder, CLOCK);

    @TempDir
    private Path workspace;

    @BeforeEach
    void aWorkspaceWithOneSourcePerProvider() throws IOException {
        for (String directory : List.of("first", "second", "elsewhere")) {
            Files.createDirectories(workspace.resolve(directory));
            Files.writeString(workspace.resolve(directory).resolve("auth.md"), directory);
        }
    }

    @Test
    void aCompositionPublishesItsStateWithItsSnapshotAndClosesItsPlan() {
        first.archivedChangesLeftOut = 2;
        second.archivedChangesLeftOut = 3;

        CompositionStateView view = compose(Optional.of("C"));

        KnowledgeSnapshotId active = activeSnapshot();
        CompositionSnapshotState stored = compositions.find(active).orElseThrow();
        assertEquals(active.toString(), view.snapshotId());
        assertEquals("first", view.primaryProviderId(), "the highest priority");
        assertEquals(List.of("first", "second"), stored.providers().stream()
                .filter(CompositionProviderState::available).map(provider -> provider.providerId().value()).toList());
        assertEquals(CompositionStateView.from(stored, 5), view);
        assertEquals(5, stores.findArchivedChangesLeftOut(active));
        assertEquals(1, compositions.saved);
        assertEquals(Optional.of("C"), stores.activeSnapshot(projectId).orElseThrow().sourceRevision());
        assertEquals(Optional.of("C"), state.current.sourceRevision());
        assertEquals(2, state.current.currentSourceCount(), "one source per provider, and nothing else of the workspace");
        assertEquals(SyncFreshness.State.FRESH, freshness());
        assertEquals(1L, metrics.snapshot().counters().get("snapshot.publish.success"));
    }

    /** A provider that states no directory reads the whole workspace, so the whole of it is observed. */
    @Test
    void oneProviderWithoutSourceDirectoriesMakesTheWholeWorkspaceObserved() {
        synchronization.synchronize(projectId, new PublishableProviderCatalog(List.of(
                provider(first, 9, List.of(Path.of("first"))), provider(second, 1, List.of()))),
                workspace, Optional.empty());

        assertEquals(3, state.current.currentSourceCount());
    }

    @Test
    void aSecondCompositionPublishesAgainAndTheFirstKeepsItsState() {
        compose(Optional.empty());
        KnowledgeSnapshotId replaced = activeSnapshot();

        compose(Optional.empty());

        assertNotEquals(replaced, activeSnapshot());
        assertTrue(compositions.find(replaced).isPresent());
        assertTrue(compositions.find(activeSnapshot()).isPresent());
    }

    @Test
    void aWorkspaceNoProviderSupportsIsRefusedBeforeAnythingIsWritten() {
        PublishableProviderCatalog none = new PublishableProviderCatalog(
                List.of(FixedPublishableProvider.unsupported("first").publishedAt(1)));

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> synchronization.synchronize(projectId, none, workspace, Optional.empty()));

        assertEquals("no supported real provider detected in workspace: " + workspace, refused.getMessage());
        assertEquals(0L, state.current.revision());
        assertEquals(Optional.empty(), stores.activeSnapshot(projectId));
    }

    @Test
    void anIncompleteScanIsRefusedBeforeAnyProviderIsRead() throws IOException {
        compose(Optional.empty());
        KnowledgeSnapshotId active = activeSnapshot();
        Files.delete(workspace.resolve("second").resolve("auth.md"));
        Files.delete(workspace.resolve("second"));

        IncompleteSourceScanException refused =
                assertThrows(IncompleteSourceScanException.class, () -> compose(Optional.empty()));

        assertEquals(List.of(SourceInventoryScanResult.Failure.Code.SOURCE_ROOT_MISSING),
                refused.failures().stream().map(SourceInventoryScanResult.Failure::code).toList());
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.SCAN_INCOMPLETE), state.current.pendingFullRebuildReason());
        assertEquals(active, activeSnapshot());
        assertEquals(1, first.reads);
        assertEquals(1, second.reads);
        assertEquals(1, compositions.saved);
    }

    @Test
    void oneProviderThatDoesNotReadACategoryRefusesTheWholeComposition() {
        compose(Optional.empty());
        KnowledgeSnapshotId active = activeSnapshot();
        second.status = ReadCategoryStatus.FAILED;

        IncompleteProjectReadException refused =
                assertThrows(IncompleteProjectReadException.class, () -> compose(Optional.empty()));

        assertTrue(refused.getMessage().contains("provider second did not read "), refused.getMessage());
        assertTrue(refused.getMessage().contains("=FAILED"), refused.getMessage());
        assertFalse(refused.unreadCategories().isEmpty());
        assertEquals(active, activeSnapshot());
        assertEquals(1, compositions.saved);
        assertEquals(SyncFreshness.State.REBUILD_REQUIRED, freshness());
    }

    /** A partial read refuses the composition when a source was rejected, and only then. */
    @Test
    void aPartialReadRefusesTheCompositionOnlyWhenASourceWasRejected() {
        second.status = ReadCategoryStatus.PARTIAL;
        second.codes = List.of(DiagnosticCode.PARTIAL_INGESTION);
        compose(Optional.empty());
        KnowledgeSnapshotId active = activeSnapshot();
        second.codes = List.of(DiagnosticCode.PARTIAL_INGESTION, DiagnosticCode.INVALID_SOURCE);

        IncompleteProjectReadException refused =
                assertThrows(IncompleteProjectReadException.class, () -> compose(Optional.empty()));

        assertTrue(refused.getMessage().contains("provider second did not read "), refused.getMessage());
        assertTrue(refused.getMessage().contains("=PARTIAL"), refused.getMessage());
        assertEquals(active, activeSnapshot());
    }

    /** A provider that recognizes its sources without being able to read them must not vanish from the composition. */
    @Test
    void aProviderWhoseProbeIsUndecidedRefusesTheCompositionBeforeAnythingIsWritten() {
        compose(Optional.empty());
        KnowledgeSnapshotId active = activeSnapshot();
        ProjectSyncState before = state.current;

        for (ProviderProbeStatus undecided : List.of(ProviderProbeStatus.INVALID, ProviderProbeStatus.AMBIGUOUS,
                ProviderProbeStatus.UNSUPPORTED)) {
            PublishableProviderCatalog broken = new PublishableProviderCatalog(List.of(
                    FixedPublishableProvider.undecided("first", undecided, "its configuration is broken").publishedAt(9),
                    provider(second, 1, List.of(Path.of("second")))));

            IllegalStateException refused = assertThrows(IllegalStateException.class,
                    () -> synchronization.synchronize(projectId, broken, workspace, Optional.empty()));

            assertTrue(refused.getMessage().contains("first=" + undecided), refused.getMessage());
            assertTrue(refused.getMessage().contains("; first: its configuration is broken"), refused.getMessage());
            assertFalse(refused.getMessage().contains("second"), refused.getMessage());
        }
        assertEquals(before, state.current);
        assertEquals(active, activeSnapshot());
        assertEquals(1, compositions.saved);
        assertEquals(1, second.reads);
    }

    /** The sources of a provider that are gone are not a failure: the composition lists the providers it holds. */
    @Test
    void aProviderWhoseSourcesAreGoneLeavesTheComposition() throws IOException {
        compose(Optional.empty());
        Files.delete(workspace.resolve("first").resolve("auth.md"));
        Files.delete(workspace.resolve("first"));

        CompositionStateView view = synchronization.synchronize(
                projectId, firstNoLongerSupported(), workspace, Optional.empty());

        assertEquals(List.of("second"), view.providers().stream().map(CompositionStateView.ProviderView::providerId).toList());
    }

    /** A provider that stops supporting the workspace without a word keeps its place while its directory is there. */
    @Test
    void aContributorWhoseSourcesAreStillThereRefusesTheCompositionBeforeAnythingIsWritten() {
        compose(Optional.empty());
        KnowledgeSnapshotId active = activeSnapshot();
        ProjectSyncState before = state.current;

        PublishableProviderCatalog catalog = firstNoLongerSupported();
        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> synchronization.synchronize(projectId, catalog, workspace, Optional.empty()));

        assertEquals("nothing was composed: the ACTIVE composition holds the content of a provider that no longer "
                + "supports this workspace while its source directory is still there: first (first); restore what it "
                + "needs, or remove that directory to withdraw it", refused.getMessage());
        assertEquals(before, state.current);
        assertEquals(active, activeSnapshot());
        assertEquals(1, compositions.saved);
        assertEquals(1, second.reads);
    }

    /** The directory of a provider that never contributed says nothing: another tool may own it. */
    @Test
    void aProviderThatNeverContributedIsLeftOutEvenWhenItsDirectoryExists() {
        synchronization.synchronize(projectId, firstNoLongerSupported(), workspace, Optional.empty());

        CompositionStateView view = synchronization.synchronize(
                projectId, firstNoLongerSupported(), workspace, Optional.empty());

        assertEquals(List.of("second"), view.providers().stream().map(CompositionStateView.ProviderView::providerId).toList());
    }

    private PublishableProviderCatalog firstNoLongerSupported() {
        return new PublishableProviderCatalog(List.of(
                new PublishableProvider(
                        FixedPublishableProvider.unsupported("first"), first, List.of(Path.of("first")), 9),
                provider(second, 1, List.of(Path.of("second")))));
    }

    /** Interrupted before its state is stored: the candidate is abandoned, the ACTIVE snapshot and its state stay. */
    @Test
    void aStateThatCannotBeStoredActivatesNothing() {
        compose(Optional.empty());
        KnowledgeSnapshotId active = activeSnapshot();
        IllegalStateException refusal = new IllegalStateException("the composition state cannot be stored");
        List<KnowledgeSnapshotId> candidates = new ArrayList<>();
        compositions.beforeSave = refused -> {
            candidates.add(refused.snapshotId());
            throw refusal;
        };

        assertSame(refusal, assertThrows(IllegalStateException.class, () -> compose(Optional.empty())));

        assertEquals(KnowledgeSnapshotState.FAILED, stores.findSnapshot(candidates.getFirst()).orElseThrow().state());
        assertEquals(active, activeSnapshot());
        assertTrue(compositions.find(active).isPresent());
        assertEquals(SyncFreshness.State.REBUILD_REQUIRED, freshness());
    }

    /** Interrupted once its state is stored and before the activation: the state belongs to a snapshot never ACTIVE. */
    @Test
    void anActivationThatFailsLeavesTheStateOnACandidateThatWasNeverActive() {
        compose(Optional.empty());
        Optional<KnowledgeSnapshotId> replaced = Optional.of(activeSnapshot());
        KnowledgeSnapshotId concurrent = KnowledgeSnapshotId.generate();
        List<KnowledgeSnapshotId> candidates = new ArrayList<>();
        compositions.beforeSave = stored -> {
            candidates.add(stored.snapshotId());
            stores.putSnapshot(new KnowledgeSnapshotMetadata(
                    concurrent, projectId, replaced, KnowledgeSnapshotState.READY, Optional.empty(), AT));
            stores.activateSnapshot(concurrent, replaced);
        };

        assertThrows(KnowledgeStoreException.class, () -> compose(Optional.empty()));

        assertEquals(concurrent, activeSnapshot());
        assertTrue(compositions.find(candidates.getFirst()).isPresent());
        assertEquals(KnowledgeSnapshotState.READY, stores.findSnapshot(candidates.getFirst()).orElseThrow().state());
        assertEquals(SyncFreshness.State.REBUILD_REQUIRED, freshness());
    }

    /** Interrupted between the activation and the closure: what is ACTIVE has its state, and the project asks again. */
    @Test
    void aClosureThatFailsLeavesAnActiveSnapshotWithItsStateAndTheNextCompositionCompletesIt() {
        compose(Optional.empty());
        KnowledgeSnapshotId replaced = activeSnapshot();
        state.refusesEveryCommit = true;

        SyncBaselineInconsistentException refused =
                assertThrows(SyncBaselineInconsistentException.class, () -> compose(Optional.empty()));

        assertSame(state.refusal, refused.getCause());
        assertNotEquals(replaced, activeSnapshot());
        assertTrue(compositions.find(activeSnapshot()).isPresent());
        assertEquals(SyncFreshness.State.REBUILD_REQUIRED, freshness());

        state.refusesEveryCommit = false;
        compose(Optional.empty());

        assertTrue(compositions.find(activeSnapshot()).isPresent());
        assertEquals(SyncFreshness.State.FRESH, freshness());
    }

    @Test
    void aCompositionOvertakenByAnotherSynchronizationLeavesTheStateOfTheOther() {
        second.duringRead = () -> state.recordAttempt(projectId, 1L, AT, Optional.empty());

        SyncStateConflictException overtaken =
                assertThrows(SyncStateConflictException.class, () -> compose(Optional.empty()));

        assertEquals(1L, overtaken.expectedRevision());
        assertEquals(2L, state.current.revision(), "only the other synchronization wrote");
        assertEquals(Optional.empty(), state.current.pendingFullRebuildReason());
    }

    /** The revision a composition recorded is the one a synchronization of the project provider alone compares with. */
    @Test
    void theRevisionOfACompositionOfOneProviderIsKnownToTheNextSynchronization() {
        PublishableProvider alone = provider(first, 9, List.of(Path.of("first")));
        synchronization.synchronize(
                projectId, new PublishableProviderCatalog(List.of(alone)), workspace, Optional.of("C"));
        KnowledgeSnapshotId composed = activeSnapshot();

        ProjectSynchronizationReceipt unchanged = new ProjectSynchronization(
                stores, stores, stores, stores, new NoIdentities(), compositions, state, recorder, CLOCK)
                .synchronize(projectId, alone, workspace, Optional.of("C"), SyncPlan.Trigger.manual());

        assertFalse(unchanged.published());
        assertEquals(composed, unchanged.snapshotId());
        assertEquals(Optional.empty(), unchanged.unattachedRevision());
        assertEquals(Optional.of("C"), state.current.sourceRevision());
    }

    private CompositionStateView compose(Optional<String> revision) {
        return synchronization.synchronize(projectId, new PublishableProviderCatalog(List.of(
                provider(first, 9, List.of(Path.of("first"))), provider(second, 1, List.of(Path.of("second"))))),
                workspace, revision);
    }

    private static PublishableProvider provider(ScriptedReader reader, int priority, List<Path> directories) {
        return new PublishableProvider(FixedPublishableProvider.supporting(reader.providerId().value()), reader,
                directories, priority);
    }

    private KnowledgeSnapshotId activeSnapshot() {
        return stores.activeSnapshot(projectId).orElseThrow().id();
    }

    private SyncFreshness.State freshness() {
        return new SyncFreshnessService(state).assess(projectId, AT, Duration.ofHours(1)).state();
    }

    @Test
    void theIdentitiesOfEveryProviderAreRecordedInOneBatch() {
        RecordedIdentities identities = new RecordedIdentities();
        first.asks = List.of("one");
        second.asks = List.of("two");

        recording(identities).synchronize(projectId, both(), workspace, Optional.empty());

        assertEquals(List.of(List.of("one", "two")), identities.batches);
    }

    @Test
    void aProviderThatRefusesTheCompositionLeavesNoIdentityOfAnyProvider() {
        RecordedIdentities identities = new RecordedIdentities();
        first.asks = List.of("one");
        second.status = ReadCategoryStatus.FAILED;

        ProjectCompositionSynchronization recording = recording(identities);
        PublishableProviderCatalog catalog = both();
        assertThrows(IncompleteProjectReadException.class,
                () -> recording.synchronize(projectId, catalog, workspace, Optional.empty()));

        assertEquals(List.of(), identities.batches);
    }

    @Test
    void aRaceLostOnceComposesWithTheIdentityOfTheFirstWriter() {
        RecordedIdentities identities = new RecordedIdentities();
        DomainIdentity winner = DomainIdentity.generate();
        identities.beforeBatch = () -> identities.bindings.putIfAbsent(
                new EntityIdentityKey(new ProviderId("first"), "requirement", "R-1"), winner);
        first.requirementKey = Optional.of("R-1");

        recording(identities).synchronize(projectId, both(), workspace, Optional.empty());

        assertEquals(2, first.reads);
        assertEquals(2, second.reads);
        assertTrue(stores.currentRequirement(activeSnapshot(), winner).isPresent());
    }

    private ProjectCompositionSynchronization recording(RecordedIdentities identities) {
        return new ProjectCompositionSynchronization(
                stores, stores, stores, stores, identities, compositions, state, recorder, CLOCK);
    }

    private PublishableProviderCatalog both() {
        return new PublishableProviderCatalog(List.of(
                provider(first, 9, List.of(Path.of("first"))), provider(second, 1, List.of(Path.of("second")))));
    }
}
