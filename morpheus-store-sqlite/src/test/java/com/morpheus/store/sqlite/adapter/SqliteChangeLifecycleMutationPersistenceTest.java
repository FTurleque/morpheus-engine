package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationAttempt;
import com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationAuditPage;
import com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationAuditRecord;
import com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationPersistenceResult;
import com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationPersistenceState;
import com.morpheus.application.lifecycle.mutation.ChangeLifecycleOperationalState;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeAbandonmentReason;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleIdempotencyKey;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleMutationId;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleRevision;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Lifecycle mutations: the revision and the state a writer expects decide whether a change moves, and the journal
 * keeps what happened.
 *
 * <p>A mutation is applied once, replayed under its idempotency key, or refused as a conflict, and a refusal must
 * leave the stored state and the journal exactly as they were. Each outcome is asserted against a real database,
 * with the state and the journal read back through a second store on the same file.</p>
 */
class SqliteChangeLifecycleMutationPersistenceTest {
    private static final Instant FIRST_AT = Instant.parse("2026-11-17T09:00:00Z");
    private static final Instant SECOND_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final ProviderId PROVIDER = new ProviderId("openspec");

    @TempDir
    Path tempDir;

    @Test
    void aFirstMutationCreatesTheStateAtRevisionOneAndJournalsIt() {
        Path database = tempDir.resolve("first.db");
        ProjectSpecificationId project = project(database);
        ChangeId change = ChangeId.generate();
        ChangeLifecycleMutationAttempt attempt = attempt(project, change, "key-1", "fp-1",
                ChangeLifecycleState.DRAFT, ChangeLifecycleState.PROPOSED, 0L, FIRST_AT);

        try (SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(database)) {
            assertEquals(Optional.empty(), store.findState(project, change));

            ChangeLifecycleMutationPersistenceResult result = store.apply(attempt);

            assertEquals(ChangeLifecycleMutationPersistenceState.APPLIED, result.state());
            assertEquals("Lifecycle mutation applied", result.reason());
            assertEquals(1L, result.lifecycleState().orElseThrow().revision().value());
        }

        try (SqliteChangeLifecycleMutationStore reopened = new SqliteChangeLifecycleMutationStore(database)) {
            ChangeLifecycleOperationalState state = reopened.findState(project, change).orElseThrow();
            assertEquals(ChangeLifecycleState.PROPOSED, state.lifecycle().state());
            assertEquals(Optional.of(FIRST_AT), state.updatedAt());
            assertEquals(Optional.of(attempt.mutationId()), state.lastMutationId());
            ChangeLifecycleMutationAuditRecord audit = reopened
                    .findByIdempotencyKey(project, new ChangeLifecycleIdempotencyKey("key-1")).orElseThrow();
            assertEquals(attempt.mutationId(), audit.mutationId());
            assertEquals(0L, audit.fromRevision().value());
            assertEquals(1L, audit.toRevision().value());
            assertEquals(ChangeLifecycleState.PROPOSED, audit.targetState());
        }
    }

    @Test
    void aFollowingMutationAdvancesTheRevisionAndAnAbandonmentKeepsItsReason() {
        Path database = tempDir.resolve("follow.db");
        ProjectSpecificationId project = project(database);
        ChangeId change = ChangeId.generate();

        try (SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(database)) {
            store.apply(attempt(project, change, "k1", "f1",
                    ChangeLifecycleState.DRAFT, ChangeLifecycleState.PROPOSED, 0L, FIRST_AT));
            ChangeLifecycleMutationPersistenceResult abandoned = store.apply(abandon(
                    project, change, "k2", "f2", 1L, ChangeAbandonmentReason.DUPLICATE, SECOND_AT));

            assertEquals(ChangeLifecycleMutationPersistenceState.APPLIED, abandoned.state());
            ChangeLifecycleOperationalState state = store.findState(project, change).orElseThrow();
            assertEquals(2L, state.revision().value());
            assertEquals(ChangeLifecycleState.ABANDONED, state.lifecycle().state());
            assertEquals(Optional.of(ChangeAbandonmentReason.DUPLICATE), state.lifecycle().abandonmentReason());
            assertEquals(Optional.of(ChangeAbandonmentReason.DUPLICATE),
                    store.findByIdempotencyKey(project, new ChangeLifecycleIdempotencyKey("k2")).orElseThrow()
                            .targetAbandonmentReason());
        }
    }

    @Test
    void replayingTheSameCommandUnderItsKeyIsAlreadyAppliedAndChangesNothing() {
        Path database = tempDir.resolve("replay.db");
        ProjectSpecificationId project = project(database);
        try (SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(database)) {
            ChangeId change = ChangeId.generate();
            ChangeLifecycleMutationAttempt attempt = attempt(project, change, "key", "fp",
                    ChangeLifecycleState.DRAFT, ChangeLifecycleState.PROPOSED, 0L, FIRST_AT);
            store.apply(attempt);

            ChangeLifecycleMutationPersistenceResult replay = store.apply(attempt);

            assertEquals(ChangeLifecycleMutationPersistenceState.ALREADY_APPLIED, replay.state());
            assertEquals("Idempotent lifecycle mutation was already applied", replay.reason());
            assertEquals(attempt.mutationId(), replay.audit().orElseThrow().mutationId());
            assertEquals(1L, replay.lifecycleState().orElseThrow().revision().value());
            assertEquals(1, store.listAudit(project, change, PageRequest.first(10)).totalMatches());
        }
    }

    @Test
    void theSameKeyForADifferentCommandIsAConflictAndLeavesTheStateAlone() {
        Path database = tempDir.resolve("fingerprint.db");
        ProjectSpecificationId project = project(database);
        ChangeId change = ChangeId.generate();
        try (SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(database)) {
            store.apply(attempt(project, change, "key", "fp-a",
                    ChangeLifecycleState.DRAFT, ChangeLifecycleState.PROPOSED, 0L, FIRST_AT));

            ChangeLifecycleMutationPersistenceResult conflict = store.apply(attempt(project, change, "key", "fp-b",
                    ChangeLifecycleState.DRAFT, ChangeLifecycleState.PROPOSED, 0L, SECOND_AT));

            assertEquals(ChangeLifecycleMutationPersistenceState.CONFLICT, conflict.state());
            assertEquals("Idempotency key already belongs to a different command", conflict.reason());
            assertEquals(Optional.empty(), conflict.audit());
            assertEquals(1L, conflict.lifecycleState().orElseThrow().revision().value());
            assertEquals(1, store.listAudit(project, change, PageRequest.first(10)).totalMatches());
        }
    }

    @Test
    void aStaleRevisionOrAWrongStateIsAConflictThatNamesWhatDiffers() {
        Path database = tempDir.resolve("cas.db");
        ProjectSpecificationId project = project(database);
        ChangeId change = ChangeId.generate();
        try (SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(database)) {
            store.apply(attempt(project, change, "k1", "f1",
                    ChangeLifecycleState.DRAFT, ChangeLifecycleState.PROPOSED, 0L, FIRST_AT));

            ChangeLifecycleMutationPersistenceResult stale = store.apply(attempt(project, change, "k2", "f2",
                    ChangeLifecycleState.PROPOSED, ChangeLifecycleState.SPECIFIED, 0L, SECOND_AT));
            ChangeLifecycleMutationPersistenceResult wrongState = store.apply(attempt(project, change, "k3", "f3",
                    ChangeLifecycleState.DRAFT, ChangeLifecycleState.SPECIFIED, 1L, SECOND_AT));

            assertEquals(ChangeLifecycleMutationPersistenceState.CONFLICT, stale.state());
            assertEquals("Expected revision 0 does not match 1", stale.reason());
            assertEquals(ChangeLifecycleMutationPersistenceState.CONFLICT, wrongState.state());
            assertEquals("Expected lifecycle state DRAFT does not match PROPOSED", wrongState.reason());
            assertEquals(ChangeLifecycleState.PROPOSED, wrongState.lifecycleState().orElseThrow().lifecycle().state());
            assertEquals(1, store.listAudit(project, change, PageRequest.first(10)).totalMatches(),
                    "a refused mutation is not journaled");
        }
    }

    @Test
    void aMutationIdAlreadyJournaledUnderAnotherKeyIsAConflict() {
        Path database = tempDir.resolve("mutation-id.db");
        ProjectSpecificationId project = project(database);
        ChangeId change = ChangeId.generate();
        ChangeLifecycleMutationId reused = ChangeLifecycleMutationId.generate();
        try (SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(database)) {
            store.apply(withMutationId(reused, project, change, "k1", "f1",
                    ChangeLifecycleState.DRAFT, ChangeLifecycleState.PROPOSED, 0L, FIRST_AT));

            ChangeLifecycleMutationPersistenceResult conflict = store.apply(withMutationId(
                    reused, project, change, "k2", "f2",
                    ChangeLifecycleState.PROPOSED, ChangeLifecycleState.SPECIFIED, 1L, SECOND_AT));

            assertEquals(ChangeLifecycleMutationPersistenceState.CONFLICT, conflict.state());
            assertEquals("Mutation id already exists", conflict.reason());
        }
    }

    @Test
    void theAuditOfAChangeIsPagedInRevisionOrderAndTellsWhetherMoreFollows() {
        Path database = tempDir.resolve("audit.db");
        ProjectSpecificationId project = project(database);
        ChangeId change = ChangeId.generate();
        ChangeId other = ChangeId.generate();
        try (SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(database)) {
            store.apply(attempt(project, change, "a1", "f", ChangeLifecycleState.DRAFT,
                    ChangeLifecycleState.PROPOSED, 0L, FIRST_AT));
            store.apply(attempt(project, change, "a2", "f", ChangeLifecycleState.PROPOSED,
                    ChangeLifecycleState.SPECIFIED, 1L, FIRST_AT));
            store.apply(attempt(project, change, "a3", "f", ChangeLifecycleState.SPECIFIED,
                    ChangeLifecycleState.DESIGNED, 2L, SECOND_AT));
            store.apply(attempt(project, other, "b1", "f", ChangeLifecycleState.DRAFT,
                    ChangeLifecycleState.PROPOSED, 0L, FIRST_AT));

            ChangeLifecycleMutationAuditPage first = store.listAudit(project, change, new PageRequest(0, 2));
            ChangeLifecycleMutationAuditPage second = store.listAudit(project, change, new PageRequest(2, 2));

            assertEquals(3, first.totalMatches());
            assertEquals(List.of(1L, 2L), first.items().stream().map(item -> item.toRevision().value()).toList());
            assertTrue(first.hasMore());
            assertEquals(List.of(3L), second.items().stream().map(item -> item.toRevision().value()).toList());
            assertEquals(false, second.hasMore());
            assertEquals(1, store.listAudit(project, other, PageRequest.first(10)).totalMatches());
        }
    }

    @Test
    void aProjectThatIsNotStoredRefusesTheMutationByName() {
        Path database = tempDir.resolve("no-project.db");
        project(database);
        ProjectSpecificationId unknown = ProjectSpecificationId.generate();
        ChangeLifecycleMutationAttempt attempt = attempt(unknown, ChangeId.generate(), "k", "f",
                ChangeLifecycleState.DRAFT, ChangeLifecycleState.PROPOSED, 0L, FIRST_AT);

        try (SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(database)) {
            KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class, () -> store.apply(attempt));

            assertEquals("project not found for lifecycle mutation: " + unknown, refusal.getMessage());
        }
    }

    @Test
    void aNullArgumentIsRefusedByItsNameAndAClosedStoreByItsState() {
        SqliteChangeLifecycleMutationStore store = new SqliteChangeLifecycleMutationStore(tempDir.resolve("null.db"));
        ProjectSpecificationId project = ProjectSpecificationId.generate();

        assertEquals("attempt", assertThrows(NullPointerException.class, () -> store.apply(null)).getMessage());
        assertEquals("projectId", assertThrows(NullPointerException.class,
                () -> store.findState(null, ChangeId.generate())).getMessage());
        assertEquals("changeId", assertThrows(NullPointerException.class,
                () -> store.findState(project, null)).getMessage());
        assertEquals("idempotencyKey", assertThrows(NullPointerException.class,
                () -> store.findByIdempotencyKey(project, null)).getMessage());
        assertEquals("pageRequest", assertThrows(NullPointerException.class,
                () -> store.listAudit(project, ChangeId.generate(), null)).getMessage());

        store.close();
        store.close();
        assertEquals("SQLite lifecycle mutation store is closed", assertThrows(KnowledgeStoreException.class,
                () -> store.findState(project, ChangeId.generate())).getMessage());
    }

    private ProjectSpecificationId project(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
            store.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
        }
        return projectId;
    }

    private static ChangeLifecycleMutationAttempt attempt(
            ProjectSpecificationId project, ChangeId change, String key, String fingerprint,
            ChangeLifecycleState from, ChangeLifecycleState target, long expectedRevision, Instant at) {
        return withMutationId(ChangeLifecycleMutationId.generate(), project, change, key, fingerprint,
                from, target, expectedRevision, at);
    }

    private static ChangeLifecycleMutationAttempt withMutationId(
            ChangeLifecycleMutationId id, ProjectSpecificationId project, ChangeId change, String key,
            String fingerprint, ChangeLifecycleState from, ChangeLifecycleState target, long expectedRevision,
            Instant at) {
        return new ChangeLifecycleMutationAttempt(
                id, new ChangeLifecycleIdempotencyKey(key), fingerprint, project, change, from, target,
                Optional.empty(), new ChangeLifecycleRevision(expectedRevision), "maintainer", PROVIDER, "test", at);
    }

    private static ChangeLifecycleMutationAttempt abandon(
            ProjectSpecificationId project, ChangeId change, String key, String fingerprint,
            long expectedRevision, ChangeAbandonmentReason reason, Instant at) {
        return new ChangeLifecycleMutationAttempt(
                ChangeLifecycleMutationId.generate(), new ChangeLifecycleIdempotencyKey(key), fingerprint, project,
                change, ChangeLifecycleState.PROPOSED, ChangeLifecycleState.ABANDONED, Optional.of(reason),
                new ChangeLifecycleRevision(expectedRevision), "maintainer", PROVIDER, "test", at);
    }
}
