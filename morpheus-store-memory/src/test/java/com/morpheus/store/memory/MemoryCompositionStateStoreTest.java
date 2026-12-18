package com.morpheus.store.memory;

import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MemoryCompositionStateStoreTest {
    private static final KnowledgeSnapshotId FIRST = new KnowledgeSnapshotId(identity(1));
    private static final KnowledgeSnapshotId SECOND = new KnowledgeSnapshotId(identity(2));
    private static final ProviderId OPENSPEC = new ProviderId("openspec");
    private static final ProviderId MARKDOWN = new ProviderId("markdown");

    @Test
    void aSavedStateIsReadBackForItsSnapshotWithItsProvidersInPriorityOrder() {
        MemoryCompositionStateStore store = storeHolding(FIRST, SECOND);
        CompositionSnapshotState state = new CompositionSnapshotState(FIRST, OPENSPEC, List.of(
                new CompositionProviderState(MARKDOWN, 10, false, true, 2),
                new CompositionProviderState(OPENSPEC, 100, true, true, 0)), List.of());

        store.save(state);

        CompositionSnapshotState read = store.find(FIRST).orElseThrow();
        assertEquals(state, read);
        assertEquals(List.of(OPENSPEC, MARKDOWN),
                read.providers().stream().map(CompositionProviderState::providerId).toList());
        assertEquals(Optional.empty(), store.find(SECOND));
    }

    @Test
    void aSecondSaveForTheSameSnapshotReplacesItsStateAndLeavesOtherSnapshotsAlone() {
        MemoryCompositionStateStore store = storeHolding(FIRST, SECOND);
        CompositionSnapshotState other = singleProvider(SECOND, MARKDOWN);
        store.save(singleProvider(FIRST, OPENSPEC));
        store.save(other);

        CompositionSnapshotState replacement = singleProvider(FIRST, MARKDOWN);
        store.save(replacement);

        assertEquals(replacement, store.find(FIRST).orElseThrow());
        assertEquals(other, store.find(SECOND).orElseThrow());
    }

    @Test
    void aStateForAnUnknownSnapshotIsRefusedByNameAndNotKept() {
        MemoryCompositionStateStore store = storeHolding(FIRST);
        CompositionSnapshotState kept = singleProvider(FIRST, OPENSPEC);
        store.save(kept);

        KnowledgeStoreException refused = assertThrows(
                KnowledgeStoreException.class, () -> store.save(singleProvider(SECOND, MARKDOWN)));

        assertEquals("snapshot not found for composition state: " + SECOND, refused.getMessage());
        assertEquals(Optional.empty(), store.find(SECOND));
        assertEquals(Optional.of(kept), store.find(FIRST));
    }

    @Test
    void anAbsentStateOrSnapshotIsRefusedByName() {
        MemoryCompositionStateStore store = storeHolding();

        NullPointerException missingState = assertThrows(NullPointerException.class, () -> store.save(null));
        NullPointerException missingSnapshot = assertThrows(NullPointerException.class, () -> store.find(null));

        assertEquals("state", missingState.getMessage());
        assertEquals("snapshotId", missingSnapshot.getMessage());
    }

    private static MemoryCompositionStateStore storeHolding(KnowledgeSnapshotId... snapshotIds) {
        MemorySpecificationKnowledgeStore snapshots = new MemorySpecificationKnowledgeStore();
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        snapshots.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), new ProviderId("openspec")));
        for (KnowledgeSnapshotId snapshotId : snapshotIds) {
            snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.BUILDING,
                    Optional.of("revision"), Instant.parse("2026-12-16T09:00:00Z")));
        }
        return new MemoryCompositionStateStore(snapshots);
    }

    private static CompositionSnapshotState singleProvider(KnowledgeSnapshotId snapshotId, ProviderId providerId) {
        return new CompositionSnapshotState(snapshotId, providerId,
                List.of(new CompositionProviderState(providerId, 1, true, true, 0)), List.of());
    }

    private static DomainIdentity identity(int number) {
        return DomainIdentity.parse("00000000-0000-7000-8000-%012d".formatted(number));
    }
}
