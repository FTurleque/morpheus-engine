package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.domain.acceptance.AcceptanceCriterion;
import com.morpheus.domain.acceptance.AcceptanceCriterionId;
import com.morpheus.domain.acceptance.VerificationStatus;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintApplicability;
import com.morpheus.domain.constraint.ConstraintBlockingMode;
import com.morpheus.domain.constraint.ConstraintBlockingPolicy;
import com.morpheus.domain.constraint.ConstraintId;
import com.morpheus.domain.constraint.ConstraintSatisfaction;
import com.morpheus.domain.constraint.ConstraintSeverity;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.decision.DesignDecisionId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.scenario.ScenarioId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reading a snapshot's content costs a number of statements that does not depend on what the snapshot holds.
 *
 * <p>The reader ran one child query per parent row at seven places: the preconditions of each scenario; the scope,
 * out-of-scope and risks of each change; the blocking targets and supporting evidence of each constraint; the
 * verification evidence of each acceptance criterion. A read of a snapshot of two thousand changes prepared thousands
 * of statements, behind most read capabilities of the three transports. The count is asserted here, in the ordinary
 * suite, because the timing is only measured at night.</p>
 */
class SqliteSnapshotBusinessContentReadCostTest {
    private static final Instant T0 = Instant.parse("2026-10-13T12:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void theNumberOfStatementsOfAReadDoesNotGrowWithTheContent() throws Exception {
        Path database = tempDir.resolve("read-cost.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent small = content(projectId, 2);
        SnapshotBusinessContent large = content(projectId, 40);
        store(database, projectId, small);
        store(database, projectId, large);

        Read readOfSmall = read(database, small.snapshotId());
        Read readOfLarge = read(database, large.snapshotId());

        assertEquals(small, readOfSmall.content(), "the small snapshot is read back as it was stored");
        assertEquals(large, readOfLarge.content(), "the large snapshot is read back as it was stored");
        assertEquals(readOfSmall.statements(), readOfLarge.statements(), "a snapshot twenty times larger must not "
                + "cost more statements to read: small=" + readOfSmall.statements() + ", large="
                + readOfLarge.statements());
        assertTrue(readOfLarge.statements() <= 20, () -> "statements of one read: " + readOfLarge.statements());
    }

    /** An owner without any child value reads back with an empty list, not with its neighbour's values. */
    @Test
    void anOwnerWithoutChildValuesReadsBackEmptyBetweenTwoThatHaveSome() throws Exception {
        Path database = tempDir.resolve("sparse.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent full = content(projectId, 3);
        ChangeProposal middle = full.changes().get(1);
        List<ChangeProposal> changes = new ArrayList<>(full.changes());
        changes.set(1, ChangeProposal.notArchived(middle.id(), middle.projectId(), middle.key(), middle.title(),
                middle.intent(), List.of(), List.of(), List.of(), middle.provenance()));
        SnapshotBusinessContent sparse = new SnapshotBusinessContent(
                full.snapshotId(), full.specificationVersionId(), full.specifications(), full.scenarios(), changes,
                full.constraints(), full.designDecisions(), full.tasks(), full.acceptanceCriteria(), full.evidence(), 0, RequirementHistory.none());
        store(database, projectId, sparse);

        assertEquals(sparse, read(database, sparse.snapshotId()).content());
    }

    /**
     * A child row whose owner is not a parent of the snapshot is read and never used: the content read back is the one
     * that was stored. The row can only exist with foreign keys off, so it is written on a connection of its own.
     */
    @Test
    void aChildRowWithoutAParentIsReadAndNeverUsed() throws Exception {
        Path database = tempDir.resolve("orphan.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent stored = content(projectId, 3);
        store(database, projectId, stored);
        String orphanOwner = ChangeId.generate().toString();

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            try (var pragma = connection.createStatement()) {
                pragma.execute("PRAGMA foreign_keys = OFF");
            }
            try (var insert = connection.prepareStatement("INSERT INTO snapshot_change_scope "
                    + "(snapshot_id, change_id, ordinal, value) VALUES (?, ?, 0, 'scope of nobody')")) {
                insert.setString(1, stored.snapshotId().toString());
                insert.setString(2, orphanOwner);
                insert.executeUpdate();
            }
            try (var count = connection.prepareStatement(
                    "SELECT COUNT(*) FROM snapshot_change_scope WHERE snapshot_id = ? AND change_id = ?")) {
                count.setString(1, stored.snapshotId().toString());
                count.setString(2, orphanOwner);
                try (var result = count.executeQuery()) {
                    assertTrue(result.next() && result.getInt(1) == 1, "the child row without a parent is in the table");
                }
            }
        }

        assertEquals(stored, read(database, stored.snapshotId()).content(),
                "a value whose owner is not a parent of the snapshot changes nothing of what is read");
    }

    /**
     * Each of the seven grouped reads is served by the primary key of its table, in order, without a sort: the key
     * is (snapshot, owner, ordinal), which is exactly what the read asks for.
     */
    @Test
    void eachGroupedReadIsServedByThePrimaryKeyWithoutASort() throws Exception {
        Path database = tempDir.resolve("plans.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        store(database, projectId, content(projectId, 2));

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            for (String[] read : new String[][] {
                    {"snapshot_scenario_preconditions", "scenario_id", "value"},
                    {"snapshot_change_scope", "change_id", "value"},
                    {"snapshot_change_out_of_scope", "change_id", "value"},
                    {"snapshot_change_risks", "change_id", "value"},
                    {"snapshot_constraint_blocking_targets", "constraint_id", "value"},
                    {"snapshot_constraint_supporting_evidence", "constraint_id", "value"},
                    {"snapshot_acceptance_verification_evidence", "acceptance_criterion_id", "evidence_id"}}) {
                String plan = plan(connection, "SELECT " + read[1] + ", " + read[2] + " FROM " + read[0]
                        + " WHERE snapshot_id = ? ORDER BY " + read[1] + ", ordinal");

                assertTrue(plan.contains("USING") && plan.contains("snapshot_id=?"), () -> read[0] + ": " + plan);
                assertTrue(!plan.contains("TEMP B-TREE"), () -> read[0] + " is sorted after the read: " + plan);
            }
        }
    }

    /**
     * Where a change stands is one statement served by the primary key, whatever the snapshot holds. A change it does not hold
     * costs one more, which tells an absent change from a snapshot without content.
     */
    @Test
    void theStandingOfAChangeIsOneReadByPrimaryKey() throws Exception {
        Path database = tempDir.resolve("standing.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent stored = content(projectId, 40);
        store(database, projectId, stored);

        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            Meter meter = new Meter();
            SqliteSnapshotBusinessContentReader reader =
                    new SqliteSnapshotBusinessContentReader(metered(real, meter));

            assertEquals(NamedChangeStanding.UNARCHIVED,
                    reader.standingOf(stored.snapshotId(), stored.changes().get(20).id()));
            assertEquals(1, meter.prepared.size(), () -> "statements of one read: " + meter.prepared);
            assertEquals(NamedChangeStanding.ABSENT, reader.standingOf(stored.snapshotId(), ChangeId.generate()));
            assertEquals(3, meter.prepared.size(), () -> "statements of two reads: " + meter.prepared);
            String plan = plan(real, meter.prepared.getFirst());
            assertTrue(plan.startsWith("SEARCH snapshot_changes USING")
                    && plan.contains("(snapshot_id=? AND change_id=?)"), plan);
        }
    }

    /** A store that cannot be read says nothing about the change: it refuses instead of answering ABSENT. */
    @Test
    void anUnreadableStoreRefusesTheStandingInsteadOfAnsweringAbsent() throws Exception {
        Path database = tempDir.resolve("unreadable.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent stored = content(projectId, 1);
        store(database, projectId, stored);
        ChangeId changeId = stored.changes().getFirst().id();

        try (var store = new SqliteSnapshotBusinessContentStore(database)) {
            try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
                 var statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = OFF");
                statement.execute("DROP TABLE snapshot_changes");
            }

            KnowledgeStoreException refusal = assertThrows(
                    KnowledgeStoreException.class, () -> store.standingOf(stored.snapshotId(), changeId));
            assertEquals("Cannot read where change " + changeId + " stands in snapshot " + stored.snapshotId(),
                    refusal.getMessage());
            assertInstanceOf(SQLException.class, refusal.getCause());
        }
    }

    /** A read of the current content fetches what it returns, whatever the archive of the snapshot holds. */
    @Test
    void aReadOfTheCurrentContentCostsTheSameWithOneArchivedChangeAndWithAHundred() throws Exception {
        Path database = tempDir.resolve("archive.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent current = content(projectId, 3);
        SnapshotBusinessContent small = withArchive(current, 1);
        SnapshotBusinessContent large = withArchive(current, 100);
        store(database, projectId, small);
        store(database, projectId, large);

        Meter ofSmall = new Meter();
        Meter ofLarge = new Meter();
        assertEquals(small.withoutArchivedChanges(), unarchived(database, small.snapshotId(), ofSmall));
        assertEquals(large.withoutArchivedChanges(), unarchived(database, large.snapshotId(), ofLarge));

        assertEquals(ofSmall.rows, ofLarge.rows, "rows fetched with one archived change and with a hundred");
        assertEquals(ofSmall.executed, ofLarge.executed, "queries run with one archived change and with a hundred");
        assertEquals(ofSmall.prepared, ofLarge.prepared);
    }

    /** Without archive, the current content is the whole one, read at the same cost. */
    @Test
    void aSnapshotWithoutArchiveReadsItsCurrentContentAsItsWholeOne() throws Exception {
        Path database = tempDir.resolve("no-archive.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent stored = content(projectId, 3);
        store(database, projectId, stored);
        Meter whole = new Meter();
        Meter current = new Meter();

        assertEquals(stored, unarchived(database, stored.snapshotId(), current));
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            assertEquals(stored, new SqliteSnapshotBusinessContentStore(metered(real, whole))
                    .findSnapshotContent(stored.snapshotId()).orElseThrow());
        }
        assertEquals(whole.rows, current.rows);
        assertEquals(whole.executed, current.executed);
    }

    /** The evidence of an answer costs its own rows, and one execution per slice of identities, whatever the archive holds. */
    @Test
    void theEvidenceAskedForByIdentityIsTheOnlyOneRead() throws Exception {
        Path database = tempDir.resolve("evidence.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent stored = withArchive(content(projectId, 3), 300);
        store(database, projectId, stored);
        List<EvidenceId> held = stored.evidence().stream().map(Evidence::id).toList();

        Meter ofThree = new Meter();
        Meter ofMoreThanASlice = new Meter();
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            assertEquals(3, new SqliteSnapshotBusinessContentStore(metered(real, ofThree))
                    .findEvidence(stored.snapshotId(), Set.copyOf(held.subList(100, 103))).orElseThrow().size());
            int asked = SqliteSnapshotBusinessContentReader.LOOKUP_SLICE + 1;
            assertEquals(stored.evidence().subList(0, asked),
                    new SqliteSnapshotBusinessContentStore(metered(real, ofMoreThanASlice))
                            .findEvidence(stored.snapshotId(), Set.copyOf(held.subList(0, asked))).orElseThrow());
        }

        assertEquals(3, ofThree.rows);
        assertEquals(1, ofThree.executed);
        assertEquals(2, ofMoreThanASlice.executed);
        assertEquals(Set.of(ofThree.prepared.getFirst()), Set.copyOf(ofMoreThanASlice.prepared),
                "the statement is the same text whatever the number of identities asked for");
    }

    /** Evidence rows left behind by a content whose header is gone are not the evidence of a published content. */
    @Test
    void evidenceWithoutTheHeaderOfItsContentIsNotAnswered() throws Exception {
        Path database = tempDir.resolve("headless.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent stored = content(projectId, 2);
        store(database, projectId, stored);
        Set<EvidenceId> held = Set.of(stored.evidence().getFirst().id());

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            var content = new SqliteSnapshotBusinessContentStore(connection);
            assertEquals(1, content.findEvidence(stored.snapshotId(), held).orElseThrow().size());
            try (var statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = OFF");
                assertEquals(1, statement.executeUpdate("DELETE FROM snapshot_business_content"));
            }

            assertEquals(Optional.empty(), content.findEvidence(stored.snapshotId(), held));
            assertEquals(Optional.empty(), content.findUnarchivedContent(stored.snapshotId()));
        }
    }

    private static String plan(Connection connection, String sql) throws Exception {
        StringBuilder plan = new StringBuilder();
        try (var statement = connection.prepareStatement("EXPLAIN QUERY PLAN " + sql)) {
            statement.setString(1, "any-snapshot");
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    plan.append(result.getString("detail")).append(" | ");
                }
            }
        }
        return plan.toString();
    }

    /** What a connection was asked: the text of each statement prepared, the queries run and the rows they returned. */
    static final class Meter {
        final List<String> prepared = new ArrayList<>();
        int executed;
        int rows;
    }

    static Connection metered(Connection real, Meter meter) {
        return observed(Connection.class, real, (call, arguments, result) -> {
            if (!call.equals("prepareStatement")) {
                return result;
            }
            meter.prepared.add((String) arguments[0]);
            return observed(PreparedStatement.class, (PreparedStatement) result, (query, none, rows) -> {
                if (!query.equals("executeQuery")) {
                    return rows;
                }
                meter.executed++;
                return observed(ResultSet.class, (ResultSet) rows, (read, column, value) -> {
                    if (read.equals("next") && Boolean.TRUE.equals(value)) {
                        meter.rows++;
                    }
                    return value;
                });
            });
        });
    }

    private interface Observer {
        Object after(String method, Object[] arguments, Object result);
    }

    private static <T> T observed(Class<T> type, T real, Observer observer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, arguments) -> {
                    try {
                        return observer.after(method.getName(), arguments, method.invoke(real, arguments));
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                }));
    }

    private static SnapshotBusinessContent unarchived(Path database, KnowledgeSnapshotId snapshotId, Meter meter)
            throws Exception {
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            return new SqliteSnapshotBusinessContentStore(metered(real, meter))
                    .findUnarchivedContent(snapshotId).orElseThrow();
        }
    }

    private static Read read(Path database, KnowledgeSnapshotId snapshotId) throws Exception {
        Meter meter = new Meter();
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            SnapshotBusinessContent content =
                    new SqliteSnapshotBusinessContentReader(metered(real, meter)).find(snapshotId).orElseThrow();
            return new Read(content, meter.prepared.size());
        }
    }

    static void store(Path database, ProjectSpecificationId projectId, SnapshotBusinessContent content) {
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var store = new SqliteSnapshotBusinessContentStore(database)) {
            snapshots.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), new ProviderId("openspec")));
            snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                    content.snapshotId(), projectId, Optional.empty(), KnowledgeSnapshotState.READY,
                    Optional.of("revision-" + content.changes().size()), T0));
            versions.putSpecificationVersion(new SpecificationVersion(
                    content.specificationVersionId(), projectId, Optional.empty(),
                    Optional.of("provider-" + content.changes().size()),
                    Optional.of("revision-" + content.changes().size()), T0, Optional.empty()));
            versions.bindSnapshotVersion(
                    new SnapshotSpecificationVersionBinding(content.snapshotId(), content.specificationVersionId()));
            store.putSnapshotContent(content);
        }
    }

    /** A snapshot of {@code owners} scenarios, changes, constraints and criteria, each with several child values. */
    static SnapshotBusinessContent content(ProjectSpecificationId projectId, int owners) {
        Evidence evidence = new Evidence(
                EvidenceId.generate(), SourceLocator.file("specs/content.md"), Optional.empty(), Optional.empty());
        Evidence second = new Evidence(
                EvidenceId.generate(), SourceLocator.file("tests/content.txt"), Optional.empty(), Optional.empty());
        Provenance provenance = new Provenance(
                new ProviderId("test-provider"), Optional.of("1.0"), SourceLocator.file("specs/content.md"),
                Optional.of("SOURCE"), Optional.of("revision"), evidence.id());
        List<Scenario> scenarios = new ArrayList<>();
        List<ChangeProposal> changes = new ArrayList<>();
        List<Constraint> constraints = new ArrayList<>();
        List<AcceptanceCriterion> criteria = new ArrayList<>();
        for (int index = 0; index < owners; index++) {
            RequirementId requirementId = RequirementId.generate();
            scenarios.add(new Scenario(
                    ScenarioId.generate(), Optional.of(requirementId), "Scenario " + index,
                    List.of("precondition a of " + index, "precondition b of " + index, "precondition c of " + index),
                    "action " + index, "outcome " + index, provenance));
            ChangeProposal change = ChangeProposal.notArchived(
                    ChangeId.generate(), projectId, Optional.of("CHG-" + index), "Change " + index, "Intent " + index,
                    List.of("scope b of " + index, "scope a of " + index),
                    List.of("out of scope of " + index),
                    List.of("risk b of " + index, "risk a of " + index),
                    provenance);
            changes.add(change);
            constraints.add(new Constraint(
                    ConstraintId.generate(), change.id(), "Constraint " + index,
                    ConstraintApplicability.APPLICABLE, ConstraintSeverity.ERROR, ConstraintSatisfaction.UNKNOWN,
                    new ConstraintBlockingPolicy(ConstraintBlockingMode.BLOCK_WHEN_VIOLATED,
                            List.of(ChangeLifecycleState.SPECIFIED, ChangeLifecycleState.PROPOSED)),
                    List.of(second.id(), evidence.id()),
                    provenance));
            criteria.add(new AcceptanceCriterion(
                    AcceptanceCriterionId.generate(), Optional.of(requirementId), Optional.of(change.id()),
                    "Criterion " + index, "condition " + index, VerificationStatus.VERIFIED,
                    List.of(second.id(), evidence.id()), provenance));
        }
        return new SnapshotBusinessContent(
                KnowledgeSnapshotId.generate(),
                SpecificationVersionId.generate(),
                List.of(),
                sortedLikeTheStore(scenarios, scenario -> scenario.id().toString()),
                sortedLikeTheStore(changes, change -> change.id().toString()),
                sortedLikeTheStore(constraints, constraint -> constraint.id().toString()),
                List.of(),
                List.of(),
                sortedLikeTheStore(criteria, criterion -> criterion.id().toString()),
                sortedLikeTheStore(List.of(evidence, second), item -> item.id().toString()), 0, RequirementHistory.none());
    }

    /**
     * Another snapshot with the elements of {@code current} and {@code archived} archived changes, each owning one
     * element of every kind, citing an evidence of its own and one the current changes cite too.
     */
    static SnapshotBusinessContent withArchive(SnapshotBusinessContent current, int archived) {
        List<ChangeProposal> changes = new ArrayList<>(current.changes());
        List<Constraint> constraints = new ArrayList<>(current.constraints());
        List<DesignDecision> decisions = new ArrayList<>(current.designDecisions());
        List<ImplementationTask> tasks = new ArrayList<>(current.tasks());
        List<AcceptanceCriterion> criteria = new ArrayList<>(current.acceptanceCriteria());
        List<Evidence> evidence = new ArrayList<>(current.evidence());
        ProjectSpecificationId projectId = current.changes().getFirst().projectId();
        EvidenceId shared = current.evidence().getFirst().id();
        for (int index = 0; index < archived; index++) {
            Evidence own = new Evidence(EvidenceId.generate(), SourceLocator.file("archive/" + index + ".md"),
                    Optional.empty(), Optional.empty());
            evidence.add(own);
            Provenance provenance = new Provenance(
                    new ProviderId("test-provider"), Optional.of("1.0"), own.source(),
                    Optional.of("ARCHIVED-" + index), Optional.of("revision"), own.id());
            ChangeProposal change = new ChangeProposal(
                    ChangeId.generate(), projectId, Optional.of("OLD-" + index), "Archived " + index, "Intent",
                    List.of("scope"), List.of("out of scope"), List.of("risk"),
                    ChangeSourceFiling.archived(Optional.of(LocalDate.of(2026, 1, 1))), provenance);
            changes.add(change);
            constraints.add(new Constraint(
                    ConstraintId.generate(), change.id(), "Constraint",
                    ConstraintApplicability.APPLICABLE, ConstraintSeverity.ERROR, ConstraintSatisfaction.UNKNOWN,
                    new ConstraintBlockingPolicy(ConstraintBlockingMode.BLOCK_WHEN_VIOLATED,
                            List.of(ChangeLifecycleState.SPECIFIED)),
                    List.of(own.id(), shared), provenance));
            decisions.add(new DesignDecision(
                    DesignDecisionId.generate(), change.id(), "Decision", "Because", provenance));
            tasks.add(new ImplementationTask(
                    TaskId.generate(), change.id(), Optional.of("TASK"), "Task", true, provenance));
            criteria.add(new AcceptanceCriterion(
                    AcceptanceCriterionId.generate(), Optional.empty(), Optional.of(change.id()),
                    "Criterion", "condition", VerificationStatus.VERIFIED, List.of(own.id(), shared), provenance));
        }
        return new SnapshotBusinessContent(
                KnowledgeSnapshotId.generate(), SpecificationVersionId.generate(), current.specifications(),
                current.scenarios(), changes, constraints, decisions, tasks, criteria, evidence, 0, RequirementHistory.none());
    }

    /** The store returns each list in the order of its identifiers; the expected value is built in that order. */
    private static <T> List<T> sortedLikeTheStore(List<T> items, java.util.function.Function<T, String> identifier) {
        return items.stream().sorted(java.util.Comparator.comparing(identifier)).toList();
    }

    private record Read(SnapshotBusinessContent content, int statements) {
    }
}
