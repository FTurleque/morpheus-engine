package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.policy.PolicyAuditPage;
import com.morpheus.application.policy.PolicyConfiguration;
import com.morpheus.application.policy.PolicyIds;
import com.morpheus.application.policy.PolicyPackService;
import com.morpheus.application.policy.PolicyRule;
import com.morpheus.application.query.PageRequest;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A page of the policy audit is read at the store (AUD-PRF-04): the database follows an index in the order the journal
 * is read in, and the store builds only the records of the page.
 */
class SqlitePolicyAuditPageTest {
    private static final int RECORDS = 30;

    @TempDir
    Path tempDir;

    @Test
    void aPageHoldsOnlyItsRecordsAndSaysHowManyFollow() {
        Path database = tempDir.resolve("page.db");
        try (SqlitePolicyPackStore store = new SqlitePolicyPackStore(database)) {
            PolicyIds.PackId packId = journal(store, RECORDS);

            PolicyAuditPage first = store.listAudit(packId, new PageRequest(0, 10));
            PolicyAuditPage last = store.listAudit(packId, new PageRequest(25, 10));
            PolicyAuditPage beyond = store.listAudit(packId, new PageRequest(500, 10));

            assertEquals(10, first.items().size());
            assertEquals(RECORDS, first.totalMatches());
            assertTrue(first.hasMore());
            assertEquals(5, last.items().size(), "the last page holds what is left");
            assertFalse(last.hasMore());
            assertEquals(List.of(), beyond.items(), "a page past the end is empty, not an error");
            assertEquals(RECORDS, beyond.totalMatches());
            assertFalse(beyond.hasMore());
        }
    }

    @Test
    void pagesConcatenateToTheNaturalOrderAcrossEveryBoundary() {
        Path database = tempDir.resolve("concatenation.db");
        try (SqlitePolicyPackStore store = new SqlitePolicyPackStore(database)) {
            PolicyIds.PackId packId = journal(store, RECORDS);
            List<PolicyConfiguration.AuditRecord> concatenated = new ArrayList<>();
            for (int offset = 0; offset < RECORDS; offset += 7) {
                concatenated.addAll(store.listAudit(packId, new PageRequest(offset, 7)).items());
            }

            assertEquals(RECORDS, concatenated.size());
            assertEquals(concatenated.stream().sorted().toList(), concatenated,
                    "the database order is the natural order of the records");
            assertEquals(RECORDS, concatenated.stream().map(PolicyConfiguration.AuditRecord::id).distinct().count(),
                    "no record is read twice or skipped at a boundary");
        }
    }

    @Test
    void theQueryFollowsTheOrderIndexAndSortsNothing() throws Exception {
        Path database = tempDir.resolve("plan.db");
        try (SqlitePolicyPackStore store = new SqlitePolicyPackStore(database)) {
            journal(store, 3);
        }
        String plan = queryPlan(database);

        assertTrue(plan.contains("idx_policy_audit_pack_order"), plan);
        assertFalse(plan.contains("TEMP B-TREE"), "the database must not sort what the index already orders: " + plan);
    }

    @Test
    void theTextOfTheInstantDoesNotGiveTheOrderTheKeyDoes() throws Exception {
        Path database = tempDir.resolve("text-order.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE audit(id TEXT, at TEXT)");
            statement.execute("INSERT INTO audit VALUES ('a', '2026-10-09T14:30:00Z')");
            statement.execute("INSERT INTO audit VALUES ('b', '2026-10-09T14:30:00.500Z')");
            statement.execute("INSERT INTO audit VALUES ('c', '2026-10-09T14:30:00.500100Z')");
            StringBuilder byText = new StringBuilder();
            try (ResultSet rows = statement.executeQuery("SELECT id FROM audit ORDER BY at, id")) {
                while (rows.next()) {
                    byText.append(rows.getString(1));
                }
            }
            assertEquals("cba", byText.toString(),
                    "ordered by the text of the instant the earliest record comes last: the key exists for this");
        }
    }

    @Test
    void anUpgradedDatabaseLosesTheUnreadIndexAndKeepsEveryPageAndCount() throws Exception {
        Path database = tempDir.resolve("upgrade.db");
        PolicyIds.PackId first;
        PolicyIds.PackId second;
        try (SqlitePolicyPackStore store = new SqlitePolicyPackStore(database)) {
            first = journal(store, RECORDS);
            second = journal(store, 11);
        }
        Reading before = Reading.of(database, first, second);
        String url = "jdbc:sqlite:" + database.toAbsolutePath();
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE INDEX IF NOT EXISTS idx_policy_audit_pack ON policy_audit(pack_id, at, id)");
            statement.execute("DELETE FROM schema_migrations WHERE version = 27");
        }
        assertTrue(indexExists(url, "idx_policy_audit_pack"), "the database stands at the level before the removal");
        Reading after = Reading.of(database, first, second);

        assertFalse(indexExists(url, "idx_policy_audit_pack"), "opening the database applies the removal");
        assertTrue(indexExists(url, "idx_policy_audit_pack_order"));
        assertEquals(RECORDS, after.firstPages().size());
        assertEquals(11, after.secondPages().size());
        assertEquals(before, after, "the pages and the counts are the same before and after the removal");
    }

    @Test
    void anAuditRecordOfAPackThatDoesNotExistIsStillRefused() throws Exception {
        Path database = tempDir.resolve("foreign-key.db");
        PolicyIds.PackId packId;
        try (SqlitePolicyPackStore store = new SqlitePolicyPackStore(database)) {
            packId = journal(store, 3);
        }
        String url = "jdbc:sqlite:" + database.toAbsolutePath();
        try (Connection connection = DriverManager.getConnection(url);
             Statement pragma = connection.createStatement()) {
            pragma.execute("PRAGMA foreign_keys = ON");
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO policy_audit(id, action, pack_id, actor, reason, at, at_key) "
                            + "VALUES ('orphan', 'CREATE', 'absent-pack', 'alice', 'reason', "
                            + "'2026-10-09T14:30:00Z', '0000001791037800.000000000')")) {
                SQLException refusal = assertThrows(SQLException.class, insert::executeUpdate);

                assertTrue(refusal.getMessage().contains("FOREIGN KEY constraint failed"), refusal.getMessage());
            }
        }
        try (SqlitePolicyPackStore store = new SqlitePolicyPackStore(database)) {
            assertEquals(3, store.listAudit(packId, new PageRequest(0, 10)).totalMatches());
        }
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM policy_audit")) {
            rows.next();
            assertEquals(3, rows.getInt(1), "the journal gained no record");
        }
    }

    /** Every page of the audit of two packs, and their counts, read in pages of seven. */
    private record Reading(List<PolicyConfiguration.AuditRecord> firstPages, int firstTotal,
                           List<PolicyConfiguration.AuditRecord> secondPages, int secondTotal) {
        static Reading of(Path database, PolicyIds.PackId first, PolicyIds.PackId second) {
            try (SqlitePolicyPackStore store = new SqlitePolicyPackStore(database)) {
                return new Reading(
                        pages(store, first), store.listAudit(first, new PageRequest(0, 1)).totalMatches(),
                        pages(store, second), store.listAudit(second, new PageRequest(0, 1)).totalMatches());
            }
        }

        private static List<PolicyConfiguration.AuditRecord> pages(SqlitePolicyPackStore store, PolicyIds.PackId pack) {
            List<PolicyConfiguration.AuditRecord> records = new ArrayList<>();
            PolicyAuditPage page;
            int offset = 0;
            do {
                page = store.listAudit(pack, new PageRequest(offset, 7));
                records.addAll(page.items());
                offset += 7;
            } while (page.hasMore());
            return records;
        }
    }

    private static boolean indexExists(String url, String name) throws SQLException {
        try (Connection connection = DriverManager.getConnection(url);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT 1 FROM sqlite_master WHERE type = 'index' AND name = ?")) {
            statement.setString(1, name);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    private String queryPlan(Path database) throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "EXPLAIN QUERY PLAN " + SqlitePolicyPackStore.AUDIT_PAGE_SQL.replace("?", "'p'"))) {
            StringBuilder plan = new StringBuilder();
            while (rows.next()) {
                plan.append(rows.getString("detail")).append('\n');
            }
            return plan.toString();
        }
    }

    private static PolicyIds.PackId journal(SqlitePolicyPackStore store, int records) {
        PolicyPackService service = new PolicyPackService(store, Clock.systemUTC());
        var definition = service.create("Governance", List.of(rule()), "alice", "write-0");
        for (int index = 1; index < records; index++) {
            service.update(definition.id(), index, "Governance", List.of(rule()), "alice", "write-" + index);
        }
        return definition.id();
    }

    private static PolicyRule rule() {
        return new PolicyRule(
                PolicyIds.RuleId.generate(),
                "Lifecycle guard",
                PolicyRule.Kind.LIFECYCLE_GUARD,
                PolicyRule.Severity.WARNING,
                new PolicyRule.LifecycleGuard(
                        ChangeId.generate(), ChangeLifecycleState.PROPOSED, ChangeLifecycleState.SPECIFIED));
    }
}
