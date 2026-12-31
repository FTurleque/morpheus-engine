package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.identity.EntityIdentityBinding;
import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SqliteEntityIdentityStoreTest {
    private static final ProviderId PROVIDER = new ProviderId("openspec");

    @TempDir
    Path tempDir;

    @Test
    void resolvedIdentitySurvivesStoreReopen() {
        Path database = tempDir.resolve("identity.db");
        ProviderId provider = new ProviderId("openspec");
        DomainIdentity first;

        try (var store = new SqliteEntityIdentityStore(database)) {
            first = PersistentEntityIdentityResolver.readAndRecord(
                    store, identities -> identities.resolve(provider, "requirement", "auth-session/session-expiration"));
        }

        try (var reopened = new SqliteEntityIdentityStore(database)) {
            DomainIdentity second = PersistentEntityIdentityResolver.readAndRecord(reopened,
                    identities -> identities.resolve(provider, "requirement", "auth-session/session-expiration"));
            assertEquals(first, second);
        }
    }

    @Test
    void aBatchIsRecordedAndReplayingItChangesNothing() {
        try (var store = new SqliteEntityIdentityStore(tempDir.resolve("batch.db"))) {
            List<EntityIdentityBinding> batch = List.of(binding("first"), binding("second"));

            store.putAll(List.of());
            store.putAll(batch);
            store.putAll(batch);

            batch.forEach(binding -> assertEquals(binding.identity(), store.find(binding.key()).orElseThrow()));
        }
    }

    @Test
    void aBatchThatCollidesInItsMiddleLeavesNothingOfItself() {
        try (var store = new SqliteEntityIdentityStore(tempDir.resolve("collision.db"))) {
            EntityIdentityBinding recorded = binding("taken");
            store.putAll(List.of(recorded));
            EntityIdentityBinding first = binding("first");
            EntityIdentityBinding last = binding("last");

            IdentityCollisionException refused = assertThrows(IdentityCollisionException.class,
                    () -> store.putAll(List.of(first, binding("taken"), last)));

            assertEquals("external identity key already belongs to another MORPHEUS identity: " + recorded.key(),
                    refused.getMessage());
            assertEquals(Optional.empty(), store.find(first.key()));
            assertEquals(Optional.empty(), store.find(last.key()));
            assertEquals(recorded.identity(), store.find(recorded.key()).orElseThrow());
        }
    }

    @Test
    void aBatchThatFailsOnItsLastBindingLeavesNone() throws SQLException {
        Path database = tempDir.resolve("failing.db");
        new SqliteEntityIdentityStore(database).close();
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             var statement = connection.createStatement()) {
            statement.execute("CREATE TRIGGER refuse_last BEFORE INSERT ON entity_identity_bindings "
                    + "WHEN NEW.external_id = 'last' BEGIN SELECT RAISE(ABORT, 'refused by the test'); END");
        }
        try (var store = new SqliteEntityIdentityStore(database)) {
            EntityIdentityBinding first = binding("first");

            KnowledgeStoreException failed = assertThrows(KnowledgeStoreException.class,
                    () -> store.putAll(List.of(first, binding("last"))));

            assertEquals("Cannot store entity identity bindings", failed.getMessage());
            assertEquals(Optional.empty(), store.find(first.key()));
        }
    }

    @Test
    void theSecondOfTwoConnectionsReadsAgainAndKeepsTheFirstBinding() {
        Path database = tempDir.resolve("race.db");
        try (var first = new SqliteEntityIdentityStore(database);
             var second = new SqliteEntityIdentityStore(database)) {
            AtomicInteger reads = new AtomicInteger();
            EntityIdentityBinding winner = binding("shared");

            DomainIdentity read = PersistentEntityIdentityResolver.readAndRecord(second, identities -> {
                DomainIdentity resolved = identities.resolve(PROVIDER, "requirement", "shared");
                if (reads.incrementAndGet() == 1) {
                    first.putAll(List.of(winner));
                }
                return resolved;
            });

            assertEquals(2, reads.get());
            assertEquals(winner.identity(), read);
            assertEquals(winner.identity(), first.find(winner.key()).orElseThrow());
        }
    }

    private static EntityIdentityBinding binding(String externalId) {
        return new EntityIdentityBinding(
                new EntityIdentityKey(PROVIDER, "requirement", externalId), DomainIdentity.generate());
    }
}
