package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.reference.ExternalReference;
import com.morpheus.domain.reference.ExternalReferenceId;
import com.morpheus.domain.reference.ExternalReferenceResolutionReason;
import com.morpheus.domain.reference.ExternalReferenceResolutionState;
import com.morpheus.domain.reference.ExternalReferenceTarget;
import com.morpheus.domain.reference.ResolvedExternalTarget;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reading the external references of an owner costs a number of prepared statements that depends neither on the
 * references nor on how many of them are resolved nor on the length of their history.
 *
 * <p>The read ran one statement for the history of every reference and one for the attributes of every resolved
 * reference, inside the loop over the rows of the parent query: two statements plus one or two per reference, on every
 * orchestration state and every live resolution. The count is compared between a small and a large read, never
 * against a timer.</p>
 *
 * <p>Planted violation, run once and reverted: restoring the read of the history of each reference in
 * the loop of {@code findByOwner} made {@link #fewAndManyReferencesPrepareTheSameStatements} fail with
 * {@code 2 references=6 statements, 200 references=204 statements}.</p>
 */
class SqliteExternalReferenceReadCostTest {
    private static final Instant T0 = Instant.parse("2026-12-17T09:00:00Z");
    private static final int SMALL = 2;
    private static final int LARGE = 200;
    /** The snapshot, the references of the owner, their attributes, their history. */
    private static final int STATEMENTS_OF_A_READ = 4;

    @TempDir
    Path tempDir;

    @Test
    void fewAndManyReferencesPrepareTheSameStatements() throws Exception {
        Path database = tempDir.resolve("reference-read-cost.db");
        KnowledgeSnapshotId snapshot = snapshot(database);
        DomainIdentity smallOwner = DomainIdentity.generate();
        DomainIdentity largeOwner = DomainIdentity.generate();
        try (SqliteExternalReferenceStore writer = new SqliteExternalReferenceStore(database)) {
            for (ExternalReference reference : references(smallOwner, SMALL, 1)) {
                writer.putReference(snapshot, reference);
            }
            for (ExternalReference reference : references(largeOwner, LARGE, 2)) {
                writer.putReference(snapshot, reference);
            }
        }

        Counted<List<ExternalReference>> small = counting(database, store -> store.findByOwner(snapshot, smallOwner));
        Counted<List<ExternalReference>> large = counting(database, store -> store.findByOwner(snapshot, largeOwner));

        assertEquals(SMALL, small.result().size());
        assertEquals(LARGE, large.result().size());
        assertEquals(small.statements(), large.statements(), SMALL + " references=" + small.statements()
                + " statements, " + LARGE + " references=" + large.statements() + " statements");
        assertEquals(STATEMENTS_OF_A_READ, large.statements(),
                "a read checks the snapshot, then reads the references, their attributes and their history");
        assertEquals(0, small.changesMade() + large.changesMade(), "a read writes nothing");
    }

    @Test
    void anOwnerWithoutReferencesPreparesTheSameStatementsAsAnyOtherAndAnUnknownSnapshotIsRefused() throws Exception {
        Path database = tempDir.resolve("reference-read-empty.db");
        KnowledgeSnapshotId snapshot = snapshot(database);
        KnowledgeSnapshotId unknown = KnowledgeSnapshotId.generate();

        Counted<List<ExternalReference>> none = counting(database,
                store -> store.findByOwner(snapshot, DomainIdentity.generate()));

        assertEquals(List.of(), none.result());
        assertEquals(STATEMENTS_OF_A_READ, none.statements());
        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                    () -> store.findByOwner(unknown, DomainIdentity.generate()));
            assertEquals("snapshot not found for external reference: " + unknown, refusal.getMessage());
        }
    }

    @Test
    void everyChildValueComesBackUnderItsOwnReferenceInItsStoredOrder() throws Exception {
        Path database = tempDir.resolve("reference-read-values.db");
        KnowledgeSnapshotId first = snapshot(database);
        KnowledgeSnapshotId second = snapshot(database);
        DomainIdentity owner = DomainIdentity.generate();
        DomainIdentity otherOwner = DomainIdentity.generate();
        ExternalReference leading = resolvedOnceMore(unvalidated(owner, "A-1"), Map.of("title", "A", "status", "Done"));
        ExternalReference middle = unvalidated(owner, "B-2");
        ExternalReference withoutAttributes = unvalidated(owner, "C-3")
                .resolvedAs(new ResolvedExternalTarget(target("C-3"), Map.of()), T0);
        ExternalReference trailing = resolvedOnceMore(unvalidated(owner, "D-4"), Map.of("zeta", "z", "alpha", "a"));
        ExternalReference foreign = resolvedOnceMore(unvalidated(otherOwner, "E-5"), Map.of("title", "foreign"));
        ExternalReference otherSnapshot = resolvedOnceMore(unvalidated(owner, "F-6"), Map.of("title", "elsewhere"));
        List<ExternalReference> stored = new ArrayList<>(List.of(leading, middle, withoutAttributes, trailing));
        Collections.reverse(stored);
        try (SqliteExternalReferenceStore writer = new SqliteExternalReferenceStore(database)) {
            writer.putReference(first, foreign);
            for (ExternalReference reference : stored) {
                writer.putReference(first, reference);
            }
            writer.putReference(second, otherSnapshot);
        }

        try (SqliteExternalReferenceStore reader = new SqliteExternalReferenceStore(database)) {
            List<ExternalReference> read = reader.findByOwner(first, owner);

            assertEquals(byId(leading, middle, withoutAttributes, trailing), read);
            ExternalReference readMiddle = read.stream().filter(found -> found.id().equals(middle.id()))
                    .findFirst().orElseThrow();
            assertEquals(List.of(), readMiddle.history(), "a reference without history keeps an empty one");
            assertEquals(Optional.empty(), readMiddle.resolvedTarget());
            ExternalReference readTrailing = read.stream().filter(found -> found.id().equals(trailing.id()))
                    .findFirst().orElseThrow();
            assertEquals(Map.of("alpha", "a", "zeta", "z"), readTrailing.resolvedTarget().orElseThrow().attributes());
            assertEquals(trailing.history(), readTrailing.history(), "the history keeps its stored order");
            assertEquals(3, readTrailing.history().size());
            assertEquals(List.of(otherSnapshot), reader.findByOwner(second, owner));
            assertEquals(List.of(foreign), reader.findByOwner(first, otherOwner));
        }
    }

    private record Counted<T>(T result, int statements, long changesMade) {
    }

    /** {@code count} references of one owner, every other one resolved, with attributes and a history of events. */
    private static List<ExternalReference> references(DomainIdentity owner, int count, int firstResolvedAt) {
        List<ExternalReference> references = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            ExternalReference reference = unvalidated(owner, "REF-" + index);
            references.add(index % 2 == firstResolvedAt % 2
                    ? resolvedOnceMore(reference, Map.of("title", "t" + index, "status", "s", "owner", "o"))
                    : reference);
        }
        return references;
    }

    /** Resolved, lost, then resolved again: three events in the history, the last one with the attributes. */
    private static ExternalReference resolvedOnceMore(ExternalReference reference, Map<String, String> attributes) {
        return reference
                .resolvedAs(new ResolvedExternalTarget(reference.target(), Map.of("title", "first")), T0)
                .notFound(ExternalReferenceResolutionReason.TARGET_NOT_FOUND,
                        ExternalReferenceResolutionReason.TARGET_REMOVED, T0.plusSeconds(1))
                .resolvedAs(new ResolvedExternalTarget(reference.target(), attributes), T0.plusSeconds(2));
    }

    private static ExternalReference unvalidated(DomainIdentity owner, String externalId) {
        return new ExternalReference(ExternalReferenceId.generate(), owner, target(externalId),
                ExternalReferenceResolutionState.UNVALIDATED, ExternalReferenceResolutionReason.NOT_ATTEMPTED,
                Optional.empty(), Optional.empty(), List.of());
    }

    private static ExternalReferenceTarget target(String externalId) {
        return new ExternalReferenceTarget("jira", Optional.of("MORPH"), "issue", externalId, Optional.of("1"));
    }

    private static List<ExternalReference> byId(ExternalReference... references) {
        return List.of(references).stream().sorted(Comparator.comparing(found -> found.id().toString())).toList();
    }

    private static <T> Counted<T> counting(Path database, Function<SqliteExternalReferenceStore, T> read)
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
            T result = read.apply(new SqliteExternalReferenceStore(counting));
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
