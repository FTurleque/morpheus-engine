package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.query.dsl.PortfolioQueryScope;
import com.morpheus.application.query.dsl.ProjectQueryScope;
import com.morpheus.application.query.dsl.QueryDefinition;
import com.morpheus.application.query.dsl.QueryEntityType;
import com.morpheus.application.query.dsl.QueryPage;
import com.morpheus.application.query.saved.SavedViewConflictException;
import com.morpheus.application.query.saved.SavedViewDefinition;
import com.morpheus.application.query.saved.SavedViewEntry;
import com.morpheus.application.query.saved.SavedViewId;
import com.morpheus.application.query.saved.SavedViewStatus;
import com.morpheus.application.query.saved.SavedViewVersion;
import com.morpheus.application.store.EntityNotFoundException;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Saved views: the revision a writer expects is the only way to change or retire a view.
 *
 * <p>A view is replaced by compare-and-set and retired by archiving, and both refuse a writer that read a revision
 * which is no longer current. The ways it can be wrong are silent: an update that overwrites a newer revision, an
 * archive that leaves no version behind, a scope that moves under the same identity. Each is asserted against a
 * real database, with the revision history read back through a second store.</p>
 */
class SqliteSavedViewStoreRevisionTest {
    private static final Instant CREATED = Instant.parse("2026-11-17T09:00:00Z");
    private static final Instant LATER = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant EARLIER = Instant.parse("2026-11-17T08:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void aReplacementAdvancesTheRevisionByOneAndKeepsEveryRevisionInTheHistory() {
        Path database = tempDir.resolve("replace.db");
        ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
        SavedViewDefinition first = definition("open changes", scope, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
        SavedViewDefinition second = new SavedViewDefinition(
                first.id(), "all changes", query(scope, 25), 2L, SavedViewStatus.ACTIVE, CREATED, LATER);

        try (SqliteSavedViewStore store = new SqliteSavedViewStore(database)) {
            store.create(first, version(first));
            assertEquals(second, store.compareAndSet(first.id(), 1L, second, version(second)));
        }

        try (SqliteSavedViewStore reopened = new SqliteSavedViewStore(database)) {
            assertEquals(second, reopened.find(first.id()).orElseThrow());
            List<SavedViewVersion> versions = reopened.listVersions(first.id());
            assertEquals(List.of(1L, 2L), versions.stream().map(SavedViewVersion::revision).toList());
            assertEquals(List.of("open changes", "all changes"), versions.stream().map(SavedViewVersion::name).toList());
            assertEquals(1, reopened.count(scope));
        }
    }

    @Test
    void aWriterThatReadAnOlderRevisionIsRefusedAndTheCurrentRevisionIsKept() {
        try (SqliteSavedViewStore store = new SqliteSavedViewStore(tempDir.resolve("stale.db"))) {
            ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
            SavedViewDefinition first = definition("view", scope, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
            SavedViewDefinition second = definition(first.id(), "second", scope, 2L, LATER);
            SavedViewDefinition third = definition(first.id(), "third", scope, 2L, LATER);
            store.create(first, version(first));
            store.compareAndSet(first.id(), 1L, second, version(second));

            SavedViewConflictException conflict = assertThrows(SavedViewConflictException.class,
                    () -> store.compareAndSet(first.id(), 1L, third, version(third)));

            assertEquals("stale saved view revision: expected 1 but current is 2", conflict.getMessage());
            assertEquals("second", store.find(first.id()).orElseThrow().name());
            assertEquals(2, store.listVersions(first.id()).size(), "the refused writer left no version behind");
        }
    }

    @Test
    void aReplacementIsRefusedWhenItDoesNotNameTheViewItsScopeOrTheNextRevision() {
        try (SqliteSavedViewStore store = new SqliteSavedViewStore(tempDir.resolve("shape.db"))) {
            ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
            SavedViewDefinition first = definition("view", scope, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
            store.create(first, version(first));

            SavedViewDefinition otherView = definition(SavedViewId.generate(), "other", scope, 2L, LATER);
            assertEquals("saved view replacement identity mismatch", assertThrows(IllegalArgumentException.class,
                    () -> store.compareAndSet(first.id(), 1L, otherView, version(otherView))).getMessage());

            SavedViewDefinition skipped = definition(first.id(), "skipped", scope, 3L, LATER);
            assertEquals("saved view replacement must advance revision by exactly one",
                    assertThrows(IllegalArgumentException.class,
                            () -> store.compareAndSet(first.id(), 1L, skipped, version(skipped))).getMessage());

            SavedViewDefinition moved = definition(first.id(), "moved",
                    new ProjectQueryScope(ProjectSpecificationId.generate()), 2L, LATER);
            assertEquals("saved view scope is immutable", assertThrows(IllegalArgumentException.class,
                    () -> store.compareAndSet(first.id(), 1L, moved, version(moved))).getMessage());

            assertEquals(first, store.find(first.id()).orElseThrow(), "no refused replacement changed the view");
        }
    }

    @Test
    void replacingAViewThatDoesNotExistIsRefusedByItsIdentity() {
        try (SqliteSavedViewStore store = new SqliteSavedViewStore(tempDir.resolve("missing.db"))) {
            ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
            SavedViewDefinition unknown = definition("unknown", scope, 2L, SavedViewStatus.ACTIVE, CREATED, LATER);

            EntityNotFoundException refusal = assertThrows(EntityNotFoundException.class,
                    () -> store.compareAndSet(unknown.id(), 1L, unknown, version(unknown)));

            assertEquals("unknown saved view: " + unknown.id(), refusal.getMessage());
        }
    }

    @Test
    void archivingAViewRecordsTheArchivedRevisionAndRefusesEveryLaterArchive() {
        Path database = tempDir.resolve("archive.db");
        ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
        SavedViewDefinition first = definition("view", scope, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);

        try (SqliteSavedViewStore store = new SqliteSavedViewStore(database)) {
            store.create(first, version(first));

            SavedViewEntry archived = store.archive(first.id(), 1L, LATER);

            SavedViewDefinition readable = assertInstanceOf(SavedViewEntry.Readable.class, archived).definition();
            assertEquals(SavedViewStatus.ARCHIVED, readable.status());
            assertEquals(2L, readable.revision());
            assertEquals(LATER, readable.updatedAt());

            IllegalStateException again = assertThrows(IllegalStateException.class,
                    () -> store.archive(first.id(), 2L, LATER));
            assertEquals("saved view is archived: " + first.id(), again.getMessage());
        }

        try (SqliteSavedViewStore reopened = new SqliteSavedViewStore(database)) {
            List<SavedViewVersion> versions = reopened.listVersions(first.id());
            assertEquals(List.of(SavedViewStatus.ACTIVE, SavedViewStatus.ARCHIVED),
                    versions.stream().map(SavedViewVersion::status).toList());
            assertEquals(List.of(1L, 2L), versions.stream().map(SavedViewVersion::revision).toList());
        }
    }

    @Test
    void anArchiveStampedBeforeTheLastUpdateKeepsTheLastUpdateTime() {
        try (SqliteSavedViewStore store = new SqliteSavedViewStore(tempDir.resolve("clock.db"))) {
            ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
            SavedViewDefinition first = definition("view", scope, 1L, SavedViewStatus.ACTIVE, CREATED, LATER);
            store.create(first, version(first));

            SavedViewEntry archived = store.archive(first.id(), 1L, EARLIER);

            assertEquals(LATER, assertInstanceOf(SavedViewEntry.Readable.class, archived).definition().updatedAt(),
                    "updatedAt never moves backwards");
        }
    }

    @Test
    void archivingWithAStaleRevisionOrAnUnknownViewIsRefused() {
        try (SqliteSavedViewStore store = new SqliteSavedViewStore(tempDir.resolve("archive-refused.db"))) {
            ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
            SavedViewDefinition first = definition("view", scope, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
            store.create(first, version(first));

            SavedViewConflictException stale = assertThrows(SavedViewConflictException.class,
                    () -> store.archive(first.id(), 7L, LATER));
            assertEquals("stale saved view revision: expected 7 but current is 1", stale.getMessage());
            assertEquals(SavedViewStatus.ACTIVE, store.find(first.id()).orElseThrow().status());

            SavedViewId unknown = SavedViewId.generate();
            EntityNotFoundException missing = assertThrows(EntityNotFoundException.class,
                    () -> store.archive(unknown, 1L, LATER));
            assertEquals("unknown saved view: " + unknown, missing.getMessage());
        }
    }

    @Test
    void aViewThatAlreadyExistsOrWhoseVersionDisagreesIsNotCreated() {
        try (SqliteSavedViewStore store = new SqliteSavedViewStore(tempDir.resolve("create.db"))) {
            ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
            SavedViewDefinition first = definition("view", scope, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
            store.create(first, version(first));

            assertEquals("saved view already exists: " + first.id(), assertThrows(SavedViewConflictException.class,
                    () -> store.create(first, version(first))).getMessage());

            SavedViewDefinition other = definition("other", scope, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
            SavedViewVersion wrongRevision = new SavedViewVersion(
                    other.id(), 2L, other.name(), other.query(), other.status(), CREATED);
            assertEquals("saved view definition/version identity or revision mismatch",
                    assertThrows(IllegalArgumentException.class, () -> store.create(other, wrongRevision)).getMessage());
            assertEquals(Optional.empty(), store.find(other.id()));
        }
    }

    @Test
    void theViewsOfOneScopeAreListedAndCountedApartFromTheOthers() {
        try (SqliteSavedViewStore store = new SqliteSavedViewStore(tempDir.resolve("scopes.db"))) {
            ProjectQueryScope project = new ProjectQueryScope(ProjectSpecificationId.generate());
            PortfolioQueryScope portfolio = new PortfolioQueryScope(
                    com.morpheus.domain.portfolio.PortfolioId.generate());
            SavedViewDefinition inProject = definition("project view", project, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
            SavedViewDefinition inPortfolio = definition("portfolio view", portfolio, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
            store.create(inProject, version(inProject));
            store.create(inPortfolio, version(inPortfolio));

            assertEquals(1L, store.count(project));
            assertEquals(1L, store.count(portfolio));
            assertEquals(List.of(inProject.id()), ids(store.list(project)));
            assertEquals(List.of(inPortfolio.id()), ids(store.list(portfolio)));
            assertEquals(0L, store.count(new ProjectQueryScope(ProjectSpecificationId.generate())));
            assertEquals(List.of(), store.listVersions(SavedViewId.generate()));
        }
    }

    @Test
    void aRowWhoseDefinitionCannotBeDecodedIsListedAsUnreadableAndRefusedByFind() throws Exception {
        Path database = tempDir.resolve("unreadable.db");
        ProjectQueryScope scope = new ProjectQueryScope(ProjectSpecificationId.generate());
        SavedViewDefinition view = definition("view", scope, 1L, SavedViewStatus.ACTIVE, CREATED, CREATED);
        try (SqliteSavedViewStore store = new SqliteSavedViewStore(database)) {
            store.create(view, version(view));
        }
        try (java.sql.Connection raw = java.sql.DriverManager.getConnection("jdbc:sqlite:" + database);
             java.sql.PreparedStatement corrupt = raw.prepareStatement(
                     "UPDATE saved_views SET query_definition = ? WHERE id = ?")) {
            corrupt.setString(1, "{not a query definition");
            corrupt.setString(2, view.id().toString());
            corrupt.executeUpdate();
        }

        try (SqliteSavedViewStore reopened = new SqliteSavedViewStore(database)) {
            List<SavedViewEntry> entries = reopened.list(scope);
            assertEquals(1, entries.size());
            SavedViewEntry.Unreadable unreadable = assertInstanceOf(SavedViewEntry.Unreadable.class, entries.getFirst());
            assertEquals(view.id(), unreadable.id());
            assertEquals(1L, unreadable.revision());

            KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                    () -> reopened.find(view.id()));
            assertTrue(refusal.getMessage().startsWith("saved view " + view.id() + " revision 1 cannot be read ("),
                    refusal.getMessage());
            assertTrue(refusal.getMessage().endsWith("); archive it to retire it"), refusal.getMessage());
        }
    }

    @Test
    void aNullArgumentIsRefusedByItsNameAndAClosedStoreByItsState() {
        SqliteSavedViewStore store = new SqliteSavedViewStore(tempDir.resolve("null.db"));

        assertEquals("definition", assertThrows(NullPointerException.class, () -> store.create(null, null)).getMessage());
        assertEquals("id", assertThrows(NullPointerException.class, () -> store.find(null)).getMessage());
        assertEquals("scope", assertThrows(NullPointerException.class, () -> store.list(null)).getMessage());
        assertEquals("id", assertThrows(NullPointerException.class, () -> store.listVersions(null)).getMessage());
        assertEquals("scope", assertThrows(NullPointerException.class, () -> store.count(null)).getMessage());
        assertEquals("at", assertThrows(NullPointerException.class,
                () -> store.archive(SavedViewId.generate(), 1L, null)).getMessage());

        store.close();
        store.close();
        assertEquals("SQLite saved-view store is closed", assertThrows(
                KnowledgeStoreException.class, () -> store.find(SavedViewId.generate())).getMessage());
    }

    private static List<SavedViewId> ids(List<SavedViewEntry> entries) {
        return entries.stream()
                .map(entry -> assertInstanceOf(SavedViewEntry.Readable.class, entry).definition().id())
                .toList();
    }

    private static QueryDefinition query(com.morpheus.application.query.dsl.QueryScope scope, int pageSize) {
        return QueryDefinition.all(scope, QueryEntityType.CHANGE, QueryPage.first(pageSize));
    }

    private static SavedViewDefinition definition(
            String name, com.morpheus.application.query.dsl.QueryScope scope, long revision,
            SavedViewStatus status, Instant createdAt, Instant updatedAt) {
        return new SavedViewDefinition(
                SavedViewId.generate(), name, query(scope, 10), revision, status, createdAt, updatedAt);
    }

    private static SavedViewDefinition definition(
            SavedViewId id, String name, com.morpheus.application.query.dsl.QueryScope scope,
            long revision, Instant updatedAt) {
        return new SavedViewDefinition(
                id, name, query(scope, 10), revision, SavedViewStatus.ACTIVE, CREATED, updatedAt);
    }

    private static SavedViewVersion version(SavedViewDefinition definition) {
        return new SavedViewVersion(
                definition.id(), definition.revision(), definition.name(), definition.query(),
                definition.status(), definition.updatedAt());
    }
}
