package com.morpheus.architecture;

import com.morpheus.application.identity.EntityIdentityBinding;
import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteEntityIdentityStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.AbstractCollection;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EntityIdentityStoreContractTest {

    @TempDir
    Path tempDir;

    @Test
    void sameBindingIsIdempotentAndReadableAcrossBackends() {
        assertOnEachBackend("idempotent.db", store -> {
            EntityIdentityKey key = new EntityIdentityKey(
                    new ProviderId("openspec"), "requirement", "auth-session/session-expiration");
            DomainIdentity identity = DomainIdentity.generate();
            EntityIdentityBinding binding = new EntityIdentityBinding(key, identity);

            store.putAll(List.of(binding));
            store.putAll(List.of(binding));

            assertEquals(identity, store.find(key).orElseThrow());
        });
    }

    @Test
    void sameExternalKeyCannotPointToTwoDomainIdentitiesAcrossBackends() {
        assertOnEachBackend("collision.db", store -> {
            EntityIdentityKey key = new EntityIdentityKey(
                    new ProviderId("openspec"), "requirement", "auth-session/session-expiration");
            store.putAll(List.of(new EntityIdentityBinding(key, DomainIdentity.generate())));

            assertThrows(
                    IdentityCollisionException.class,
                    () -> store.putAll(List.of(new EntityIdentityBinding(key, DomainIdentity.generate()))));
        });
    }

    @Test
    void multipleExplicitAliasesMayPointToSameDomainIdentityAcrossBackends() {
        assertOnEachBackend("aliases.db", store -> {
            ProviderId provider = new ProviderId("openspec");
            DomainIdentity identity = DomainIdentity.generate();
            EntityIdentityKey oldKey = new EntityIdentityKey(provider, "requirement", "old-key");
            EntityIdentityKey newKey = new EntityIdentityKey(provider, "requirement", "new-key");

            store.putAll(List.of(new EntityIdentityBinding(oldKey, identity)));
            store.putAll(List.of(new EntityIdentityBinding(newKey, identity)));

            assertEquals(identity, store.find(oldKey).orElseThrow());
            assertEquals(identity, store.find(newKey).orElseThrow());
        });
    }

    @Test
    void anEmptyBatchAndAReplayedBatchAreAcceptedAcrossBackends() {
        assertOnEachBackend("batch-replay.db", store -> {
            List<EntityIdentityBinding> batch = List.of(binding("first"), binding("second"));

            store.putAll(List.of());
            store.putAll(batch);
            store.putAll(batch);

            batch.forEach(binding -> assertEquals(binding.identity(), store.find(binding.key()).orElseThrow()));
        });
    }

    @Test
    void aCollisionInTheMiddleOfABatchRecordsNoneOfItAcrossBackends() {
        assertOnEachBackend("batch-collision.db", store -> {
            store.putAll(List.of(binding("taken")));
            EntityIdentityBinding first = binding("first");
            EntityIdentityBinding last = binding("last");

            assertThrows(IdentityCollisionException.class,
                    () -> store.putAll(List.of(first, binding("taken"), last)));

            assertEquals(Optional.empty(), store.find(first.key()));
            assertEquals(Optional.empty(), store.find(last.key()));
        });
    }

    /**
     * The batch fails while it is read, which the SQLite store does before it opens its transaction. A failure inside
     * that transaction is proved by {@code SqliteEntityIdentityStoreTest.aBatchThatFailsOnItsLastBindingLeavesNone}.
     */
    @Test
    void aFailureInTheMiddleOfABatchRecordsNoneOfItAcrossBackends() {
        assertOnEachBackend("batch-failure.db", store -> {
            EntityIdentityBinding first = binding("first");
            IllegalStateException failure = new IllegalStateException("the batch cannot be read further");

            var batch = failingAfter(first, failure);
            assertSame(failure, assertThrows(IllegalStateException.class, () -> store.putAll(batch)));

            assertEquals(Optional.empty(), store.find(first.key()));
        });
    }

    private static EntityIdentityBinding binding(String externalId) {
        return new EntityIdentityBinding(
                new EntityIdentityKey(new ProviderId("openspec"), "requirement", externalId),
                DomainIdentity.generate());
    }

    /** A batch of two bindings whose second one cannot be read. */
    private static Collection<EntityIdentityBinding> failingAfter(
            EntityIdentityBinding first, IllegalStateException failure) {
        return new AbstractCollection<>() {
            @Override
            public Iterator<EntityIdentityBinding> iterator() {
                return Stream.concat(Stream.of(first), Stream.<EntityIdentityBinding>generate(() -> {
                    throw failure;
                }).limit(1)).iterator();
            }

            @Override
            public int size() {
                return 2;
            }
        };
    }

    private void assertOnEachBackend(String databaseName, Consumer<EntityIdentityStore> assertion) {
        assertion.accept(new MemorySpecificationKnowledgeStore());
        try (var sqlite = new SqliteEntityIdentityStore(tempDir.resolve(databaseName))) {
            assertion.accept(sqlite);
        }
    }
}
