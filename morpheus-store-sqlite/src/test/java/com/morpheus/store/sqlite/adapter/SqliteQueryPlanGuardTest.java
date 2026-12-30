package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.RequirementPageOrder;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs {@code EXPLAIN QUERY PLAN}, through the driver the product ships, on the text of every guarded read statement
 * and refuses a plan that scans a table of the schema or sorts in a temporary b-tree, unless the statement is listed
 * with the reason it may. The plans are judged by shape, never compared with a recorded text: a driver bump that
 * rewords a line must not fail the build, one that brings a sort back must.
 */
class SqliteQueryPlanGuardTest {

    /**
     * A guarded statement. {@code excuse} is the reason its plan may scan or sort, or null when it may not;
     * {@code searchTerm} is a fragment some line of the plan must carry, or null when none is required.
     */
    record Guarded(String name, String sql, String excuse, String searchTerm) {
        Guarded {
            if (excuse != null && excuse.isBlank()) {
                throw new IllegalArgumentException("guarded statement " + name + " is excused without a reason");
            }
        }

        Guarded(String name, String sql, String excuse) {
            this(name, sql, excuse, null);
        }

        static Guarded served(String name, String sql) {
            return new Guarded(name, sql, null, null);
        }

        static Guarded searching(String name, String sql, String searchTerm) {
            return new Guarded(name, sql, null, searchTerm);
        }
    }

    private static final Pattern COMMON_TABLE = Pattern.compile(
            "(?i)(?:\\bWITH\\s+(?:RECURSIVE\\s+)?|,\\s*)(\\w+)\\s*(?:\\([^()]*\\)\\s*)?AS\\s+(?:(?:NOT\\s+)?MATERIALIZED\\s*)?\\(");
    private static final Pattern SUBQUERY_ALIAS = Pattern.compile("(?i)\\)\\s+AS\\s+(\\w+)");
    private static final Pattern SOURCE_ALIAS = Pattern.compile("(?i)\\b(?:FROM|JOIN)\\s+(\\w+)\\s+(?:AS\\s+)?(\\w+)");
    private static final String ENDPOINT_GROUPED_BY_TYPE =
            "the endpoint index returns links grouped by relation type, so the order by link id sorts the links of one "
                    + "endpoint kept by the filter";

    private static final List<Guarded> GUARDED = List.of(
            Guarded.served("requirement-versions.current", SqliteVersionedRequirementStore.LIST_CURRENT_SQL),
            Guarded.served("requirement-versions.count-current", SqliteVersionedRequirementStore.COUNT_CURRENT_SQL),
            new Guarded("requirement-versions.page-by-terms",
                    SqliteVersionedRequirementStore.pageSql(false, true, RequirementPageOrder.REQUIREMENT_ID),
                    "the texts of the scenarios are grouped by requirement in a temporary tree sized by the scenarios of "
                            + "the one snapshot searched, and no index holds them by requirement",
                    "idx_requirement_versions_current_by_requirement"),
            new Guarded("requirement-versions.page-by-relevance",
                    SqliteVersionedRequirementStore.pageSql(false, true, RequirementPageOrder.RELEVANCE),
                    "beside the groups of the scenario texts, the matches of the one snapshot searched are sorted on their "
                            + "rank, which depends on the terms so that no index holds it: the sort carries the rank and "
                            + "the order keys, and the versions of the page are read after it",
                    "requirement_versions USING INDEX idx_requirement_versions_current_"),
            Guarded.searching("requirement-versions.page-without-a-term",
                    SqliteVersionedRequirementStore.pageSql(false, false, RequirementPageOrder.REQUIREMENT_ID),
                    "idx_requirement_versions_current_by_requirement"),
            Guarded.searching("requirement-versions.page-of-a-specification",
                    SqliteVersionedRequirementStore.pageSql(true, false, RequirementPageOrder.REQUIREMENT_ID),
                    "idx_requirement_versions_current_by_requirement"),
            Guarded.searching("requirement-versions.page-by-entity-identity",
                    SqliteVersionedRequirementStore.pageSql(false, false, RequirementPageOrder.ENTITY_IDENTITY),
                    "idx_requirement_versions_current_by_identity"),
            Guarded.served("requirement-versions.current-bounded", SqliteVersionedRequirementStore.LIST_CURRENT_BOUNDED_SQL),
            Guarded.served("saved-views.list-by-scope", SqliteSavedViewStore.LIST_BY_SCOPE_SQL),
            Guarded.served("saved-views.insert-within-budget", SqliteSavedViewStore.INSERT_WITHIN_BUDGET_SQL),
            Guarded.served("saved-view-versions.list", SqliteSavedViewStore.LIST_VERSIONS_SQL),
            Guarded.served("policy-pack-activations.list", SqlitePolicyPackStore.LIST_ACTIVATIONS_SQL),
            Guarded.served("policy-overrides.list", SqlitePolicyPackStore.LIST_OVERRIDES_SQL),
            Guarded.searching("policy-audit.page", SqlitePolicyPackStore.AUDIT_PAGE_SQL,
                    "idx_policy_audit_pack_order"),
            Guarded.searching("policy-audit.count", SqlitePolicyPackStore.AUDIT_COUNT_SQL,
                    "idx_policy_audit_pack_order"),
            Guarded.served("sync-inventory-entries.read", SqliteSyncStateStore.READ_INVENTORY_ENTRIES_SQL),
            Guarded.searching("sync-source-archives.list", SqliteSyncStateStore.LIST_ARCHIVES_SQL,
                    "idx_sync_source_archives_project_order"),
            Guarded.served("sync-source-archives.count", SqliteSyncStateStore.COUNT_ARCHIVES_SQL),
            Guarded.searching("change-lifecycle-audit.page", SqliteChangeLifecycleMutationStore.AUDIT_PAGE_SQL,
                    "idx_change_lifecycle_audit_change"),
            Guarded.served("change-lifecycle-audit.count", SqliteChangeLifecycleMutationStore.AUDIT_COUNT_SQL),
            new Guarded("traceability.outgoing-unfiltered", SqliteTraceabilityStore.endpointSql(true, 0),
                    ENDPOINT_GROUPED_BY_TYPE, "source_identity_id=?"),
            Guarded.searching("traceability.outgoing-one-type",
                    SqliteTraceabilityStore.endpointSql(true, 1), "relation_type=?"),
            new Guarded("traceability.outgoing-several-types", SqliteTraceabilityStore.endpointSql(true, 3),
                    ENDPOINT_GROUPED_BY_TYPE, "relation_type=?"),
            Guarded.searching("traceability.incoming-one-type",
                    SqliteTraceabilityStore.endpointSql(false, 1), "relation_type=?"),
            new Guarded("traceability.incoming-several-types", SqliteTraceabilityStore.endpointSql(false, 3),
                    ENDPOINT_GROUPED_BY_TYPE, "relation_type=?"),
            Guarded.searching("traceability.outgoing-evidence-unfiltered",
                    SqliteTraceabilityStore.endpointEvidenceSql(true, 0), "source_identity_id=?"),
            Guarded.searching("traceability.outgoing-evidence-several-types",
                    SqliteTraceabilityStore.endpointEvidenceSql(true, 3), "relation_type=?"),
            Guarded.searching("traceability.incoming-evidence-unfiltered",
                    SqliteTraceabilityStore.endpointEvidenceSql(false, 0), "target_identity_id=?"),
            Guarded.searching("traceability.incoming-evidence-several-types",
                    SqliteTraceabilityStore.endpointEvidenceSql(false, 3), "relation_type=?"),
            Guarded.searching("traceability.kinds-unfiltered",
                    SqliteTraceabilityStore.linksBetweenKindsSql(0, 0, 0), "snapshot_id=?"),
            Guarded.searching("traceability.kinds-all-filters",
                    SqliteTraceabilityStore.linksBetweenKindsSql(1, 1, 1), "snapshot_id=?"),
            Guarded.searching("traceability.kinds-several-values",
                    SqliteTraceabilityStore.linksBetweenKindsSql(2, 3, 2), "snapshot_id=?"),
            Guarded.searching("traceability.kinds-evidence-unfiltered",
                    SqliteTraceabilityStore.linksBetweenKindsEvidenceSql(0, 0, 0), "snapshot_id=?"),
            Guarded.searching("traceability.kinds-evidence-all-filters",
                    SqliteTraceabilityStore.linksBetweenKindsEvidenceSql(1, 1, 1), "snapshot_id=?"),
            Guarded.searching("traceability.identities-with-any-link",
                    SqliteTraceabilityStore.IDENTITIES_WITH_ANY_LINK, "snapshot_id=?"),
            Guarded.searching("external-references.attributes-of-an-owner",
                    SqliteExternalReferenceStore.READ_ATTRIBUTES_OF_OWNER_SQL, "reference_id=?"),
            Guarded.searching("external-references.history-of-an-owner",
                    SqliteExternalReferenceStore.READ_HISTORY_OF_OWNER_SQL, "reference_id=?"),
            Guarded.searching("composition-state.candidates-of-a-snapshot",
                    SqliteCompositionStateStore.READ_CANDIDATES_SQL, "snapshot_id=?"),
            Guarded.searching("portfolio-references.page", SqlitePortfolioStore.REFERENCE_PAGE_SQL,
                    "idx_portfolio_reference_order"),
            Guarded.searching("portfolio-references.count", SqlitePortfolioStore.COUNT_REFERENCES_SQL,
                    "idx_portfolio_reference_order"),
            new Guarded("portfolio-references.page-of-a-project", SqlitePortfolioStore.PROJECT_REFERENCE_PAGE_SQL,
                    "each end's index returns the references of one project, sorted by identity so that the union "
                            + "merges them: the sort holds the references of the project, not those of the portfolio",
                    "idx_portfolio_reference_source"),
            new Guarded("portfolio-references.conflicting", SqlitePortfolioStore.CONFLICTING_REFERENCES_SQL,
                    "the relation is not a column of the source index, so the groups are formed in a temporary tree "
                            + "sized by the groups of one portfolio, and only the conflicting references are sorted",
                    "idx_portfolio_reference_source"),
            new Guarded("portfolio-references.find-observation", SqlitePortfolioStore.FIND_OBSERVATION_SQL,
                    "the source index returns the references of one source entity, and the sort holds the "
                            + "observations of that entity that match",
                    "idx_portfolio_reference_source"),
            Guarded.searching("knowledge-snapshots.unfinished-of-a-project",
                    SqliteSpecificationKnowledgeStore.LIST_UNFINISHED_SQL,
                    "idx_knowledge_snapshots_project_state"));

    @TempDir
    Path tempDir;

    @Test
    void everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase() throws Exception {
        Path database = tempDir.resolve("migrated.db");
        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // The constructor applies every migration.
        }

        List<String> problems = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            SqliteVersionedRequirementStore.registerRankFunction(connection);
            for (Guarded guarded : GUARDED) {
                problems.addAll(problems(connection, guarded));
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void aSearchReadsTheScenariosOnceAndSortsNothingButTheirGroupsAndTheRanks() throws Exception {
        Path database = tempDir.resolve("search-plan.db");
        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // The constructor applies every migration.
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            SqliteVersionedRequirementStore.registerRankFunction(connection);
            for (RequirementPageOrder order : RequirementPageOrder.values()) {
                List<String> plan = new ArrayList<>();
                try (ResultSet rows = statement.executeQuery(
                        "EXPLAIN QUERY PLAN " + SqliteVersionedRequirementStore.pageSql(false, true, order))) {
                    while (rows.next()) {
                        plan.add(rows.getString("detail"));
                    }
                }
                assertEquals(order == RequirementPageOrder.RELEVANCE
                                ? List.of("USE TEMP B-TREE FOR GROUP BY", "USE TEMP B-TREE FOR ORDER BY")
                                : List.of("USE TEMP B-TREE FOR GROUP BY"),
                        plan.stream().filter(line -> line.contains("USE TEMP B-TREE")).toList(),
                        "a page by identity keeps the order of its index, a page by relevance sorts its ranks once: "
                                + plan);
                if (order == RequirementPageOrder.RELEVANCE) {
                    assertTrue(plan.stream().anyMatch(
                            line -> line.startsWith("SEARCH page ") && line.contains("entity_version_id=?")),
                            "the versions of the page are read by their key, after the sort: " + plan);
                }
                assertEquals(1, plan.stream().filter(line -> line.equals("MATERIALIZE matches")).count(),
                        "the total and the page read one evaluation of the search: " + plan);
                assertEquals(1, plan.stream().filter(line -> line.startsWith("SEARCH snapshot_scenarios")).count(),
                        "the scenarios are searched once, by the snapshot: " + plan);
                assertTrue(plan.stream().filter(line -> line.contains("scenario_texts"))
                        .noneMatch(line -> line.startsWith("SCAN")),
                        "the grouped texts are found by requirement, not walked for each one: " + plan);
            }
        }
    }

    /** Every statement of a read of the current content, and the one of a read by identity, as the store prepares them. */
    @Test
    void everyStatementOfAReadThatLeavesTheArchiveOutSearchesTheSnapshotByItsKey() throws Exception {
        Path database = tempDir.resolve("current-content.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SnapshotBusinessContent stored = SqliteSnapshotBusinessContentReadCostTest.withArchive(
                SqliteSnapshotBusinessContentReadCostTest.content(projectId, 2), 2);
        SqliteSnapshotBusinessContentReadCostTest.store(database, projectId, stored);

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            var meter = new SqliteSnapshotBusinessContentReadCostTest.Meter();
            var store = new SqliteSnapshotBusinessContentStore(
                    SqliteSnapshotBusinessContentReadCostTest.metered(connection, meter));
            store.findUnarchivedContent(stored.snapshotId());
            store.findEvidence(stored.snapshotId(), Set.of(stored.evidence().getFirst().id()));

            List<String> problems = new ArrayList<>();
            for (String sql : meter.prepared) {
                problems.addAll(problems(connection, Guarded.searching(sql, sql, "snapshot_id=?")));
            }
            assertEquals(List.of(), problems);
            assertTrue(meter.prepared.size() > 10, () -> "statements judged: " + meter.prepared);
        }
    }

    @Test
    void aStatementThatScansATableIsReportedWithItsPlanLine() throws Exception {
        try (Connection connection = scratch()) {
            List<String> problems = problems(connection,
                    Guarded.served("items.by-owner", "SELECT * FROM items WHERE label = ?"));

            assertEquals(1, problems.size(), problems.toString());
            assertTrue(problems.getFirst().startsWith("items.by-owner: SCAN items"), problems.getFirst());
        }
    }

    /** SQLite names the alias in the plan, not the table: a scan must not hide behind one. */
    @Test
    void aStatementThatScansATableUnderAnAliasIsReportedWithItsPlanLine() throws Exception {
        try (Connection connection = scratch()) {
            for (String planted : List.of(
                    "SELECT cited.id FROM items cited WHERE cited.label = ?",
                    "SELECT cited.id FROM unrelated AS other JOIN items AS cited ON cited.owner = other.owner",
                    "SELECT 1 WHERE ? IN (SELECT cited.id FROM items cited WHERE cited.label = 'x')")) {
                List<String> problems = problems(connection, Guarded.served("items.planted", planted));

                assertEquals(1, problems.size(), planted + " -> " + problems);
                assertTrue(problems.getFirst().matches("items.planted: SCAN (cited|other)\\b.*"), problems.getFirst());
            }
        }
    }

    /** A walk over rows the statement itself has already selected reads no table whole. */
    @Test
    void aWalkOverADerivedTableIsNotReported() throws Exception {
        try (Connection connection = scratch()) {
            assertEquals(List.of(), problems(connection, Guarded.served("items.derived",
                    "WITH kept AS MATERIALIZED (SELECT id, label FROM items WHERE owner = ?) "
                            + "SELECT k.id FROM kept AS k")));
        }
    }

    @Test
    void aStatementThatSortsInATemporaryTreeIsReportedWithItsPlanLine() throws Exception {
        try (Connection connection = scratch()) {
            List<String> problems = problems(connection,
                    Guarded.served("items.by-owner-ordered", "SELECT * FROM items WHERE owner = ? ORDER BY label COLLATE NOCASE"));

            assertEquals(1, problems.size(), problems.toString());
            assertTrue(problems.getFirst().contains("USE TEMP B-TREE FOR ORDER BY"), problems.getFirst());
        }
    }

    @Test
    void aStatementServedByAnIndexInItsOrderIsNotReported() throws Exception {
        try (Connection connection = scratch()) {
            assertEquals(List.of(), problems(connection,
                    Guarded.served("items.by-owner-label", "SELECT * FROM items WHERE owner = ? ORDER BY label, id")));
        }
    }

    @Test
    void anExcusedSortCarriesItsReasonAndPasses() throws Exception {
        try (Connection connection = scratch()) {
            assertEquals(List.of(), problems(connection, new Guarded("items.by-owner-ordered",
                    "SELECT * FROM items WHERE owner = ? ORDER BY label COLLATE NOCASE",
                    "the rows of one owner are bounded by the per-owner budget")));
        }
    }

    @Test
    void anExcuseWithoutAReasonIsRefused() {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> new Guarded("items.by-owner-ordered", "SELECT 1", " "));

        assertTrue(refusal.getMessage().contains("without a reason"), refusal.getMessage());
    }

    @Test
    void anExcuseForAStatementThatNoLongerSortsIsReportedAsStale() throws Exception {
        try (Connection connection = scratch()) {
            List<String> problems = problems(connection, new Guarded("items.by-owner-label",
                    "SELECT * FROM items WHERE owner = ? ORDER BY label, id", "sorts rows it holds in memory"));

            assertEquals(1, problems.size(), problems.toString());
            assertTrue(problems.getFirst().contains("no longer scans or sorts"), problems.getFirst());
        }
    }

    private static Connection scratch() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE items (id TEXT PRIMARY KEY, owner TEXT NOT NULL, label TEXT NOT NULL)");
            statement.execute("CREATE INDEX idx_items_owner_label ON items(owner, label, id)");
            statement.execute("CREATE TABLE unrelated (owner TEXT)");
        }
        return connection;
    }

    static List<String> problems(Connection connection, Guarded guarded) throws SQLException {
        Set<String> tables = tables(connection);
        Set<String> derived = derivedNames(guarded.sql());
        List<String> flagged = new ArrayList<>();
        boolean searchTermSeen = guarded.searchTerm() == null;
        try (Statement statement = connection.createStatement();
             ResultSet plan = statement.executeQuery("EXPLAIN QUERY PLAN " + guarded.sql())) {
            while (plan.next()) {
                String detail = plan.getString("detail");
                if (scansATable(detail, tables, derived) || detail.contains("USE TEMP B-TREE")) {
                    flagged.add(detail);
                }
                searchTermSeen |= guarded.searchTerm() != null
                        && detail.startsWith("SEARCH ") && detail.contains(guarded.searchTerm());
            }
        }
        if (!searchTermSeen) {
            return List.of(guarded.name() + ": no line of the plan searches on " + guarded.searchTerm());
        }
        if (guarded.excuse() == null) {
            return flagged.stream().map(detail -> guarded.name() + ": " + detail).toList();
        }
        return flagged.isEmpty()
                ? List.of(guarded.name() + ": the plan no longer scans or sorts, remove its excuse: " + guarded.excuse())
                : List.of();
    }

    /**
     * Whether the line walks something the statement did not select itself: a table, or an alias of one, which the plan
     * names in its place. An unknown name counts as a table. The catalogue of SQLite has no index to be searched by.
     */
    private static boolean scansATable(String detail, Set<String> tables, Set<String> derived) {
        if (!detail.startsWith("SCAN ")) {
            return false;
        }
        String target = detail.substring("SCAN ".length()).split("[ (]")[0];
        boolean noTableOfTheSchema = target.isEmpty() || target.equals("CONSTANT") || target.equals("sqlite_master");
        return !noTableOfTheSchema && (tables.contains(target) || !derived.contains(target));
    }

    /** The common tables and the aliased subqueries of the statement, and the aliases of the former; no alias of a table. */
    private static Set<String> derivedNames(String sql) {
        Set<String> selected = new HashSet<>();
        COMMON_TABLE.matcher(sql).results().forEach(match -> selected.add(match.group(1)));
        Set<String> names = new HashSet<>(selected);
        SUBQUERY_ALIAS.matcher(sql).results().forEach(match -> names.add(match.group(1)));
        SOURCE_ALIAS.matcher(sql).results().filter(match -> selected.contains(match.group(1)))
                .forEach(match -> names.add(match.group(2)));
        SOURCE_ALIAS.matcher(sql).results().filter(match -> !selected.contains(match.group(1)))
                .forEach(match -> names.remove(match.group(2)));
        return names;
    }

    private static Set<String> tables(Connection connection) throws SQLException {
        Set<String> tables = new HashSet<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'")) {
            while (rows.next()) {
                tables.add(rows.getString(1));
            }
        }
        return tables;
    }
}
