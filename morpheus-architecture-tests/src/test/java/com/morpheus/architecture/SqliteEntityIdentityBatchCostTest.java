package com.morpheus.architecture;

import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.read.ProviderProjectRoot;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.ProjectSynchronization;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;
import com.morpheus.store.memory.MemoryCompositionStateStore;
import com.morpheus.store.memory.MemorySnapshotBusinessContentStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.memory.MemorySyncStateStore;
import com.morpheus.store.memory.MemoryTraceabilityStore;
import com.morpheus.store.sqlite.adapter.SqliteEntityIdentityStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a publication costs the identity store, in transactions, and what a refused one leaves in it.
 *
 * <p>The identities live in a database of their own, so its file change counter, which SQLite increments once per
 * committed write transaction in a rollback journal mode, counts the identity transactions and nothing else.</p>
 */
class SqliteEntityIdentityBatchCostTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-30T08:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void aFirstSynchronizationRecordsItsIdentitiesInOneTransactionWhateverTheirNumber() throws Exception {
        Project small = project("small", 2);
        Project large = project("large", 200);

        assertEquals(1, small.transactionsOf(SyncPlan.Trigger.manual().forced()));
        assertEquals(1, large.transactionsOf(SyncPlan.Trigger.manual().forced()));
        assertTrue(large.bindings().size() > 50 * small.bindings().size(),
                large.bindings().size() + " bindings against " + small.bindings().size());
    }

    @Test
    void aSecondSynchronizationWritesOnlyTheNewBindingAndKeepsEveryIdentity() throws Exception {
        Project project = project("grown", 2);
        project.transactionsOf(SyncPlan.Trigger.manual().forced());
        Map<String, String> before = project.bindings();

        project.requirements(3);

        assertEquals(1, project.transactionsOf(SyncPlan.Trigger.manual()));
        Map<String, String> after = project.bindings();
        before.forEach((key, identity) -> assertEquals(identity, after.get(key), key));
        assertTrue(after.size() > before.size(), "the added requirement has a binding");
    }

    @Test
    void aForcedSynchronizationWithoutANewIdentityOpensNoIdentityTransaction() throws Exception {
        Project project = project("unchanged", 2);
        project.transactionsOf(SyncPlan.Trigger.manual().forced());

        assertEquals(0, project.transactionsOf(SyncPlan.Trigger.manual().forced()));
    }

    @Test
    void aRejectedSourceRecordsNoIdentityInSqliteOrInMemory() throws Exception {
        Project project = project("rejected", 2);
        project.transactionsOf(SyncPlan.Trigger.manual().forced());
        Map<String, String> before = project.bindings();
        project.requirements(5);
        project.specification("zz-broken", "## Requirements\n\n### Requirement: Untitled\nThe system SHALL reject it.\n");

        assertThrows(IncompleteProjectReadException.class,
                () -> project.transactionsOf(SyncPlan.Trigger.manual().forced()));

        assertEquals(before, project.bindings());

        MemorySpecificationKnowledgeStore memory = new MemorySpecificationKnowledgeStore();
        List<String> writes = new ArrayList<>();
        EntityIdentityStore counted = recordingWrites(memory, writes);
        Stores stores = new Stores(memory);
        stores.register(project);
        assertThrows(IncompleteProjectReadException.class,
                () -> stores.synchronize(project, counted, SyncPlan.Trigger.manual().forced()));
        assertEquals(List.of(), writes);
    }

    /** The identity store of {@code memory}, each of whose writing calls is named in {@code writes}. */
    private static EntityIdentityStore recordingWrites(MemorySpecificationKnowledgeStore memory, List<String> writes) {
        return (EntityIdentityStore) Proxy.newProxyInstance(EntityIdentityStore.class.getClassLoader(),
                new Class<?>[] {EntityIdentityStore.class}, (proxy, method, arguments) -> {
                    if (method.getName().startsWith("put")) {
                        writes.add(method.getName());
                    }
                    return method.invoke(memory, arguments);
                });
    }

    private Project project(String name, int requirements) throws IOException {
        Path workspace = tempDir.resolve(name);
        Files.createDirectories(workspace.resolve("openspec"));
        Files.writeString(workspace.resolve("openspec").resolve("config.yaml"), "schema: spec-driven\n");
        Project project = new Project(workspace, tempDir.resolve(name + "-identities.db"));
        project.requirements(requirements);
        return project;
    }

    private final class Project {
        private final ProjectSpecificationId id = ProjectSpecificationId.generate();
        private final Path workspace;
        private final Path database;
        private Stores stores;

        private Project(Path workspace, Path database) {
            this.workspace = workspace;
            this.database = database;
        }

        void requirements(int count) throws IOException {
            StringBuilder body = new StringBuilder(
                    "# Sessions Specification\n\n## Purpose\n\nSessions.\n\n## Requirements\n");
            for (int index = 0; index < count; index++) {
                body.append("""

                        ### Requirement: Session rule %d

                        The system SHALL apply rule %d.

                        #### Scenario: Apply rule %d

                        - **WHEN** rule %d is due
                        - **THEN** the system SHALL apply it
                        """.formatted(index, index, index, index));
            }
            specification("sessions", body.toString());
        }

        void specification(String name, String content) throws IOException {
            Path directory = workspace.resolve("openspec").resolve("specs").resolve(name);
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("spec.md"), content);
        }

        /** Synchronizes, and answers the number of write transactions the identity database committed meanwhile. */
        int transactionsOf(SyncPlan.Trigger trigger) throws IOException {
            if (stores == null) {
                stores = new Stores(new MemorySpecificationKnowledgeStore());
                stores.register(this);
            }
            try (SqliteEntityIdentityStore identities = new SqliteEntityIdentityStore(database)) {
                int before = changeCounter();
                stores.synchronize(this, identities, trigger);
                return changeCounter() - before;
            }
        }

        private int changeCounter() throws IOException {
            try (RandomAccessFile header = new RandomAccessFile(database.toFile(), "r")) {
                header.seek(24);
                return header.readInt();
            }
        }

        Map<String, String> bindings() throws SQLException {
            Map<String, String> bindings = new LinkedHashMap<>();
            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
                 var statement = connection.prepareStatement(
                         "SELECT entity_type, external_id, domain_identity FROM entity_identity_bindings"
                                 + " ORDER BY entity_type, external_id");
                 var rows = statement.executeQuery()) {
                while (rows.next()) {
                    bindings.put(rows.getString(1) + ' ' + rows.getString(2), rows.getString(3));
                }
            }
            return bindings;
        }
    }

    private static final class Stores {
        private final MemorySpecificationKnowledgeStore core;
        private final MemorySnapshotBusinessContentStore content;
        private final MemoryTraceabilityStore traceability;
        private final MemoryCompositionStateStore compositions;
        private final MemorySyncStateStore syncState;

        private Stores(MemorySpecificationKnowledgeStore core) {
            this.core = core;
            this.content = new MemorySnapshotBusinessContentStore(core, core);
            this.traceability = new MemoryTraceabilityStore(core);
            this.compositions = new MemoryCompositionStateStore(core);
            this.syncState = new MemorySyncStateStore(core);
        }

        void register(Project project) {
            core.putProject(new ProjectStoreEntry(project.id,
                    ProviderProjectRoot.locator(project.workspace), OpenSpecSpecificationProvider.ID));
        }

        void synchronize(Project project, EntityIdentityStore identities, SyncPlan.Trigger trigger) {
            new ProjectSynchronization(core, core, content, traceability, identities, compositions, syncState,
                    OperationalRecorder.noop(), CLOCK)
                    .synchronize(project.id, new PublishableProvider(new OpenSpecSpecificationProvider(),
                                    new OpenSpecSpecificationContentReader(),
                                    OpenSpecSpecificationProvider.SOURCE_DIRECTORIES, 0),
                            project.workspace, Optional.empty(),
                            core.activeSnapshot(project.id).isEmpty() ? trigger.forced() : trigger);
        }
    }
}
