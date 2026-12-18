package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.composition.CompositionCandidate;
import com.morpheus.application.composition.CompositionConflict;
import com.morpheus.application.composition.CompositionEntityType;
import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionResolution;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reading the composition state of a snapshot costs a number of prepared statements that depends neither on the
 * conflicts nor on the candidates each carries.
 *
 * <p>The read ran one statement for the candidates of every conflict, inside the loop over the rows of the conflict
 * query: three statements plus one per conflict, on every governance coverage rule and every composition surface. The
 * count is compared between a small and a large state, never against a timer.</p>
 *
 * <p>Planted violation, run once and reverted: restoring the read of the candidates of each conflict inside the loop
 * of {@code readConflicts} made {@link #fewAndManyConflictsPrepareTheSameStatements} fail with
 * {@code 2 conflicts=6 statements, 300 conflicts=304 statements}.</p>
 */
class SqliteCompositionStateReadCostTest {
    private static final Instant T0 = Instant.parse("2026-12-17T09:00:00Z");
    private static final ProviderId OPENSPEC = new ProviderId("openspec");
    private static final ProviderId MARKDOWN = new ProviderId("markdown");
    private static final ProviderId SYNTHETIC = new ProviderId("synthetic");
    private static final int SMALL = 2;
    private static final int LARGE = 300;
    /** The header, the providers, the conflicts, the candidates. */
    private static final int STATEMENTS_OF_A_STORED_STATE = 4;

    @TempDir
    Path tempDir;

    @Test
    void fewAndManyConflictsPrepareTheSameStatements() throws Exception {
        Path database = tempDir.resolve("composition-read-cost.db");
        KnowledgeSnapshotId smallSnapshot = snapshot(database);
        KnowledgeSnapshotId largeSnapshot = snapshot(database);
        CompositionSnapshotState small = state(smallSnapshot, SMALL, 2);
        CompositionSnapshotState large = state(largeSnapshot, LARGE, 3);
        try (SqliteCompositionStateStore writer = new SqliteCompositionStateStore(database)) {
            writer.save(small);
            writer.save(large);
        }

        Counted<Optional<CompositionSnapshotState>> readSmall = counting(database, store -> store.find(smallSnapshot));
        Counted<Optional<CompositionSnapshotState>> readLarge = counting(database, store -> store.find(largeSnapshot));

        assertEquals(Optional.of(small), readSmall.result());
        assertEquals(Optional.of(large), readLarge.result());
        assertEquals(readSmall.statements(), readLarge.statements(), SMALL + " conflicts=" + readSmall.statements()
                + " statements, " + LARGE + " conflicts=" + readLarge.statements() + " statements");
        assertEquals(STATEMENTS_OF_A_STORED_STATE, readLarge.statements(),
                "a stored state prepares the header, the providers, the conflicts and the candidates, nothing else");
        assertEquals(0, readSmall.changesMade() + readLarge.changesMade(), "a read writes nothing");
    }

    @Test
    void aSnapshotWithoutCompositionStateReadsNoChildTable() throws Exception {
        Path database = tempDir.resolve("composition-read-none.db");
        KnowledgeSnapshotId snapshot = snapshot(database);

        Counted<Optional<CompositionSnapshotState>> none = counting(database, store -> store.find(snapshot));

        assertEquals(Optional.empty(), none.result());
        assertEquals(1, none.statements(), "only the header is read: no provider, conflict or candidate table");
    }

    @Test
    void everyCandidateComesBackUnderItsOwnConflictInCandidateOrder() throws Exception {
        Path database = tempDir.resolve("composition-read-values.db");
        KnowledgeSnapshotId first = snapshot(database);
        KnowledgeSnapshotId second = snapshot(database);
        CompositionConflict title = conflict(CompositionEntityType.REQUIREMENT, "REQ-2", "title", 3);
        CompositionConflict description = conflict(CompositionEntityType.REQUIREMENT, "REQ-1", "description", 2);
        CompositionConflict task = conflict(CompositionEntityType.TASK, "TASK-1", "description", 3);
        CompositionSnapshotState firstState = new CompositionSnapshotState(
                first, OPENSPEC, providers(), List.of(task, title, description));
        CompositionSnapshotState secondState = new CompositionSnapshotState(
                second, OPENSPEC, providers(), List.of(conflict(CompositionEntityType.REQUIREMENT, "REQ-1", "title", 2)));
        try (SqliteCompositionStateStore writer = new SqliteCompositionStateStore(database)) {
            writer.save(secondState);
            writer.save(firstState);
        }

        try (SqliteCompositionStateStore reader = new SqliteCompositionStateStore(database)) {
            CompositionSnapshotState read = reader.find(first).orElseThrow();

            assertEquals(firstState, read);
            assertEquals(List.of("REQ-1", "REQ-2", "TASK-1"),
                    read.conflicts().stream().map(CompositionConflict::logicalKey).toList(),
                    "the conflicts keep the order of the conflict query, not the order they were saved in");
            assertEquals(List.of(2, 3, 3), read.conflicts().stream().map(found -> found.candidates().size()).toList());
            assertEquals(Optional.of(secondState), reader.find(second), "a snapshot reads only its own conflicts");
        }
    }

    private record Counted<T>(T result, int statements, long changesMade) {
    }

    private static CompositionSnapshotState state(KnowledgeSnapshotId snapshotId, int conflicts, int candidates) {
        List<CompositionConflict> all = new ArrayList<>();
        for (int index = 0; index < conflicts; index++) {
            all.add(conflict(CompositionEntityType.REQUIREMENT, "REQ-" + index, "title", candidates));
        }
        return new CompositionSnapshotState(snapshotId, OPENSPEC, providers(), all);
    }

    private static List<CompositionProviderState> providers() {
        return List.of(
                new CompositionProviderState(OPENSPEC, 30, true, true, 0),
                new CompositionProviderState(MARKDOWN, 20, false, true, 1),
                new CompositionProviderState(SYNTHETIC, 10, false, true, 0));
    }

    private static CompositionConflict conflict(CompositionEntityType type, String key, String field, int candidates) {
        List<ProviderId> providers = List.of(OPENSPEC, MARKDOWN, SYNTHETIC);
        List<CompositionCandidate> found = new ArrayList<>();
        for (int index = 0; index < candidates; index++) {
            found.add(new CompositionCandidate(
                    providers.get(index), 30 - 10 * index, index == 1 ? "" : key + "/" + field + "/" + index,
                    "source/" + key + "/" + index, "evidence-" + key + "-" + index));
        }
        return new CompositionConflict(
                type, key, field, found, CompositionResolution.PRECEDENCE_RECORDED, Optional.of(OPENSPEC),
                "openspec ranks first");
    }

    private static <T> Counted<T> counting(Path database, Function<SqliteCompositionStateStore, T> read)
            throws Exception {
        AtomicInteger prepared = new AtomicInteger();
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            Connection counting = (Connection) Proxy.newProxyInstance(
                    Connection.class.getClassLoader(),
                    new Class<?>[] {Connection.class},
                    (proxy, method, arguments) -> {
                        if (method.getName().equals("prepareStatement")) {
                            prepared.incrementAndGet();
                        }
                        try {
                            return method.invoke(real, arguments);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
            T result = read.apply(new SqliteCompositionStateStore(counting));
            try (Statement statement = real.createStatement();
                 ResultSet changes = statement.executeQuery("SELECT total_changes()")) {
                assertTrue(changes.next());
                return new Counted<>(result, prepared.get(), changes.getLong(1));
            }
        }
    }

    private static KnowledgeSnapshotId snapshot(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database)) {
            snapshots.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
            snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.READY,
                    Optional.of("revision"), T0));
        }
        return snapshotId;
    }
}
