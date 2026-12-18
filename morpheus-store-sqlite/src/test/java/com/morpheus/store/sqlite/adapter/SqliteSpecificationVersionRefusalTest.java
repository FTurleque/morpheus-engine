package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Specification versions and their bindings to snapshots: what the store refuses, and what it leaves behind when it
 * does.
 *
 * <p>A version names a project and may name a predecessor; a snapshot is bound to one version of its own project and
 * only one. The ways it can be wrong are silent: a version stored for a project that does not exist, a predecessor
 * from another project, a second definition under the same identity, a snapshot rebound to another version. Each is
 * refused by name against a real database, and the first definition is read back unchanged.</p>
 */
class SqliteSpecificationVersionRefusalTest {
    private static final Instant NOW = Instant.parse("2026-11-17T09:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void aVersionIsStoredOnceReadBackAndStoringItAgainChangesNothing() {
        Path database = tempDir.resolve("version.db");
        ProjectSpecificationId project = project(database);
        SpecificationVersion first = version(project, 1L, Optional.empty());
        SpecificationVersion second = version(project, 2L, Optional.of(first.id()));

        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            store.putSpecificationVersion(first);
            store.putSpecificationVersion(first);
            store.putSpecificationVersion(second);

            assertEquals(Optional.of(first), store.findSpecificationVersion(first.id()));
            assertEquals(Optional.of(second), store.findSpecificationVersion(second.id()));
            assertEquals(Optional.empty(), store.findSpecificationVersion(SpecificationVersionId.generate()));
            assertEquals(3L, store.nextSpecificationVersionSequence(project));
        }
    }

    @Test
    void aVersionForAProjectThatDoesNotExistIsRefusedByName() {
        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(tempDir.resolve("no-project.db"))) {
            ProjectSpecificationId unknown = ProjectSpecificationId.generate();

            KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                    () -> store.putSpecificationVersion(version(unknown, 1L, Optional.empty())));

            assertEquals("project not found for specification version: " + unknown, refusal.getMessage());
        }
    }

    @Test
    void aPredecessorThatIsMissingOrBelongsToAnotherProjectIsRefused() {
        Path database = tempDir.resolve("predecessor.db");
        ProjectSpecificationId project = project(database);
        ProjectSpecificationId other = project(database);
        SpecificationVersion foreign = version(other, 1L, Optional.empty());
        SpecificationVersionId missing = SpecificationVersionId.generate();

        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            store.putSpecificationVersion(foreign);

            assertEquals("specification version predecessor not found: " + missing, assertThrows(
                    KnowledgeStoreException.class,
                    () -> store.putSpecificationVersion(version(project, 2L, Optional.of(missing)))).getMessage());
            assertEquals("specification version predecessor belongs to another project", assertThrows(
                    KnowledgeStoreException.class,
                    () -> store.putSpecificationVersion(version(project, 2L, Optional.of(foreign.id())))).getMessage());
            assertEquals(1L, store.nextSpecificationVersionSequence(project), "nothing was stored for the project");
        }
    }

    @Test
    void aDifferentDefinitionUnderAnExistingIdentityIsRefusedAndTheStoredOneIsKept() {
        Path database = tempDir.resolve("collision.db");
        ProjectSpecificationId project = project(database);
        SpecificationVersion stored = version(project, 1L, Optional.empty());
        SpecificationVersion different = new SpecificationVersion(
                stored.id(), project, Optional.of(2L), Optional.empty(), Optional.of("other"), NOW, Optional.empty());

        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            store.putSpecificationVersion(stored);

            assertEquals("specification version identity collision: " + stored.id(), assertThrows(
                    KnowledgeStoreException.class, () -> store.putSpecificationVersion(different)).getMessage());
            assertEquals(Optional.of(stored), store.findSpecificationVersion(stored.id()));
        }
    }

    @Test
    void aSnapshotIsBoundToOneVersionOfItsOwnProjectAndOnlyOne() {
        Path database = tempDir.resolve("binding.db");
        ProjectSpecificationId project = project(database);
        ProjectSpecificationId other = project(database);
        KnowledgeSnapshotId snapshot = snapshot(database, project);
        SpecificationVersion first = version(project, 1L, Optional.empty());
        SpecificationVersion second = version(project, 2L, Optional.of(first.id()));
        SpecificationVersion foreign = version(other, 1L, Optional.empty());
        SnapshotSpecificationVersionBinding binding = new SnapshotSpecificationVersionBinding(snapshot, first.id());

        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            store.putSpecificationVersion(first);
            store.putSpecificationVersion(second);
            store.putSpecificationVersion(foreign);
            assertEquals(Optional.empty(), store.findSnapshotVersion(snapshot));

            store.bindSnapshotVersion(binding);
            store.bindSnapshotVersion(binding);

            assertEquals(Optional.of(binding), store.findSnapshotVersion(snapshot));
            assertEquals("snapshot already bound to another specification version", assertThrows(
                    KnowledgeStoreException.class, () -> store.bindSnapshotVersion(
                            new SnapshotSpecificationVersionBinding(snapshot, second.id()))).getMessage());
            assertEquals("snapshot and specification version belong to different projects", assertThrows(
                    KnowledgeStoreException.class, () -> store.bindSnapshotVersion(
                            new SnapshotSpecificationVersionBinding(snapshot, foreign.id()))).getMessage());
            assertEquals(Optional.of(binding), store.findSnapshotVersion(snapshot), "the first binding is kept");
        }
    }

    @Test
    void aBindingToASnapshotOrAVersionThatDoesNotExistIsRefusedByName() {
        Path database = tempDir.resolve("binding-missing.db");
        ProjectSpecificationId project = project(database);
        KnowledgeSnapshotId snapshot = snapshot(database, project);
        SpecificationVersion version = version(project, 1L, Optional.empty());
        KnowledgeSnapshotId unknownSnapshot = KnowledgeSnapshotId.generate();
        SpecificationVersionId unknownVersion = SpecificationVersionId.generate();

        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            store.putSpecificationVersion(version);

            assertEquals("snapshot not found: " + unknownSnapshot, assertThrows(KnowledgeStoreException.class,
                    () -> store.bindSnapshotVersion(
                            new SnapshotSpecificationVersionBinding(unknownSnapshot, version.id()))).getMessage());
            assertEquals("specification version not found: " + unknownVersion, assertThrows(
                    KnowledgeStoreException.class, () -> store.bindSnapshotVersion(
                            new SnapshotSpecificationVersionBinding(snapshot, unknownVersion))).getMessage());
            assertEquals(Optional.empty(), store.findSnapshotVersion(snapshot));
        }
    }

    @Test
    void aNullArgumentIsRefusedByItsNameAndAClosedStoreByItsState() {
        SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(tempDir.resolve("null.db"));

        assertEquals("version", assertThrows(NullPointerException.class,
                () -> store.putSpecificationVersion(null)).getMessage());
        assertEquals("projectId", assertThrows(NullPointerException.class,
                () -> store.nextSpecificationVersionSequence(null)).getMessage());
        assertEquals("binding", assertThrows(NullPointerException.class,
                () -> store.bindSnapshotVersion(null)).getMessage());
        assertEquals("record", assertThrows(NullPointerException.class,
                () -> store.putRequirementVersion(null)).getMessage());

        store.close();
        store.close();
        assertEquals("SQLite versioned requirement store is closed", assertThrows(KnowledgeStoreException.class,
                () -> store.findSnapshotVersion(KnowledgeSnapshotId.generate())).getMessage());
    }

    private ProjectSpecificationId project(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
            store.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
        }
        return projectId;
    }

    private KnowledgeSnapshotId snapshot(Path database, ProjectSpecificationId projectId) {
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
            store.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.BUILDING,
                    Optional.of("revision"), NOW));
        }
        return snapshotId;
    }

    private static SpecificationVersion version(
            ProjectSpecificationId projectId, long sequence, Optional<SpecificationVersionId> predecessor) {
        return new SpecificationVersion(
                SpecificationVersionId.generate(), projectId, Optional.of(sequence), Optional.empty(),
                Optional.of("rev-" + sequence), NOW.plusSeconds(sequence), predecessor);
    }
}
