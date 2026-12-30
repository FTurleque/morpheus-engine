package com.morpheus.application.identity;

import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PersistentEntityIdentityResolverTest {
    private static final ProviderId PROVIDER = new ProviderId("openspec");

    @Test
    void sameExternalKeyKeepsIdentityAcrossReads() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();

        DomainIdentity first = resolved(store, "openspec", "auth-session/session-expiration");
        DomainIdentity second = resolved(store, "openspec", "auth-session/session-expiration");

        assertEquals(first, second);
    }

    @Test
    void providerNamespaceKeepsEqualExternalIdsIndependent() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();

        DomainIdentity openSpec = resolved(store, "openspec", "shared-id");
        DomainIdentity synthetic = resolved(store, "synthetic", "shared-id");

        assertNotEquals(openSpec, synthetic);
    }

    @Test
    void explicitContinuityAddsNewExternalIdAsAlias() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();

        DomainIdentity before = resolved(store, "openspec", "old-key");
        DomainIdentity after = continued(store, "old-key", "new-key");

        assertEquals(before, after);
        assertEquals(before, resolved(store, "openspec", "new-key"));
        assertEquals(before, continued(store, "old-key", "new-key"));
    }

    @Test
    void explicitContinuityRejectsConflictingOwnedNewKey() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();
        resolved(store, "openspec", "old-key");
        resolved(store, "openspec", "already-owned-key");

        assertThrows(IdentityCollisionException.class, () -> continued(store, "old-key", "already-owned-key"));
    }

    @Test
    void explicitContinuityRequiresPreviouslyKnownExternalIdentity() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();

        assertThrows(IdentityContinuityException.class, () -> continued(store, "unknown-old-key", "new-key"));
        assertEquals(Optional.empty(), store.find(key("unknown-old-key")));
        assertEquals(Optional.empty(), store.find(key("new-key")));
    }

    @Test
    void aReadRecordsItsNewIdentitiesInOneBatchOnceItReturned() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();

        List<DomainIdentity> read = PersistentEntityIdentityResolver.readAndRecord(store, identities -> {
            List<DomainIdentity> asked = List.of(
                    identities.resolve(PROVIDER, "requirement", "first"),
                    identities.resolve(PROVIDER, "requirement", "second"));
            assertEquals(Map.of(), store.identities, "nothing is recorded while the read runs");
            return asked;
        });

        assertEquals(List.of(List.of(key("first"), key("second"))), store.batches);
        assertEquals(read, List.of(store.find(key("first")).orElseThrow(), store.find(key("second")).orElseThrow()));
    }

    @Test
    void aKeyAskedTwiceByAReadGetsOneIdentityAndOneBinding() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();

        PersistentEntityIdentityResolver.readAndRecord(store, identities -> {
            assertEquals(identities.resolve(PROVIDER, "requirement", "first"),
                    identities.resolve(PROVIDER, "requirement", "first"));
            return true;
        });

        assertEquals(List.of(List.of(key("first"))), store.batches);
    }

    @Test
    void aReadThatAsksOnlyForRecordedIdentitiesWritesNothing() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();
        DomainIdentity recorded = DomainIdentity.generate();
        store.identities.put(key("first"), recorded);

        DomainIdentity read = PersistentEntityIdentityResolver.readAndRecord(
                store, identities -> identities.resolve(PROVIDER, "requirement", "first"));

        assertEquals(recorded, read);
        assertEquals(List.of(), store.batches);
    }

    @Test
    void aRefusedReadRecordsNothing() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();
        IllegalStateException refusal = new IllegalStateException("the read is refused");

        assertSame(refusal, assertThrows(IllegalStateException.class,
                () -> PersistentEntityIdentityResolver.readAndRecord(store, identities -> {
                    identities.resolve(PROVIDER, "requirement", "first");
                    throw refusal;
                })));

        assertEquals(Map.of(), store.identities);
    }

    @Test
    void aRaceLostOnceReadsAgainWithTheRecordedBinding() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();
        DomainIdentity winner = DomainIdentity.generate();
        store.beforeBatch = () -> store.identities.putIfAbsent(key("first"), winner);
        AtomicInteger reads = new AtomicInteger();

        DomainIdentity read = PersistentEntityIdentityResolver.readAndRecord(store, identities -> {
            reads.incrementAndGet();
            return identities.resolve(PROVIDER, "requirement", "first");
        });

        assertEquals(winner, read);
        assertEquals(2, reads.get());
        assertEquals(Map.of(key("first"), winner), store.identities);
    }

    @Test
    void aRaceLostTwiceIsRefusedWithoutAThirdRead() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();
        AtomicInteger reads = new AtomicInteger();
        store.beforeBatch = () -> store.identities.put(key("round-" + reads.get()), DomainIdentity.generate());

        IdentityCollisionException refused = assertThrows(IdentityCollisionException.class,
                () -> PersistentEntityIdentityResolver.readAndRecord(store, identities -> identities.resolve(
                        PROVIDER, "requirement", "round-" + reads.incrementAndGet())));

        assertEquals(2, reads.get());
        assertEquals("another writer recorded identities of this read twice, nothing of it was recorded: "
                + "identity collision: " + key("round-2"), refused.getMessage());
    }

    @Test
    void aSecondReadThatFailsKeepsTheCollisionThatCalledForIt() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();
        store.beforeBatch = () -> store.identities.put(key("first"), DomainIdentity.generate());
        IllegalStateException failure = new IllegalStateException("the second read is refused");
        AtomicInteger reads = new AtomicInteger();

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> PersistentEntityIdentityResolver.readAndRecord(store, identities -> {
                    identities.resolve(PROVIDER, "requirement", "first");
                    if (reads.incrementAndGet() == 2) {
                        throw failure;
                    }
                    return true;
                }));

        assertSame(failure, refused);
        assertEquals(List.of(IdentityCollisionException.class),
                Arrays.stream(refused.getSuppressed()).map(Object::getClass).toList());
    }

    @Test
    void aContinuityDeclaredByAReadIsRecordedWithItsBatch() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();
        DomainIdentity old = DomainIdentity.generate();
        store.identities.put(key("old"), old);

        PersistentEntityIdentityResolver.readAndRecord(store, identities -> {
            assertEquals(old, identities.continueIdentity(PROVIDER, "requirement", "old", "new"));
            assertEquals(old, identities.continueIdentity(PROVIDER, "requirement", "old", "new"));
            assertEquals(old, identities.resolve(PROVIDER, "requirement", "new"));
            DomainIdentity pending = identities.resolve(PROVIDER, "requirement", "pending");
            assertEquals(pending, identities.continueIdentity(PROVIDER, "requirement", "pending", "renamed"));
            assertEquals(Optional.empty(), store.find(key("new")));
            return true;
        });

        assertEquals(List.of(List.of(key("new"), key("pending"), key("renamed"))), store.batches);
        assertEquals(old, store.find(key("new")).orElseThrow());
        assertEquals(store.find(key("pending")), store.find(key("renamed")));
    }

    @Test
    void aContinuityAReadCannotProveOrThatConflictsRecordsNothing() {
        InMemoryIdentityStore store = new InMemoryIdentityStore();

        IdentityContinuityException unknown = assertThrows(IdentityContinuityException.class,
                () -> PersistentEntityIdentityResolver.readAndRecord(store,
                        identities -> identities.continueIdentity(PROVIDER, "requirement", "unknown", "new")));
        IdentityCollisionException owned = assertThrows(IdentityCollisionException.class,
                () -> PersistentEntityIdentityResolver.readAndRecord(store, identities -> {
                    identities.resolve(PROVIDER, "requirement", "first");
                    identities.resolve(PROVIDER, "requirement", "second");
                    return identities.continueIdentity(PROVIDER, "requirement", "first", "second");
                }));

        assertEquals("previous external identity is not known and cannot prove continuity: " + key("unknown"),
                unknown.getMessage());
        assertEquals("external identity key already belongs to another MORPHEUS identity: " + key("second"),
                owned.getMessage());
        assertEquals(List.of(), store.batches);
    }

    /** One read that asks for one identity, and records it. */
    private static DomainIdentity resolved(EntityIdentityStore store, String providerId, String externalId) {
        return PersistentEntityIdentityResolver.readAndRecord(
                store, identities -> identities.resolve(new ProviderId(providerId), "requirement", externalId));
    }

    private static DomainIdentity continued(EntityIdentityStore store, String previousId, String newId) {
        return PersistentEntityIdentityResolver.readAndRecord(
                store, identities -> identities.continueIdentity(PROVIDER, "requirement", previousId, newId));
    }

    private static EntityIdentityKey key(String externalId) {
        return new EntityIdentityKey(PROVIDER, "requirement", externalId);
    }

    private static final class InMemoryIdentityStore implements EntityIdentityStore {
        private final Map<EntityIdentityKey, DomainIdentity> identities = new HashMap<>();
        private final List<List<EntityIdentityKey>> batches = new ArrayList<>();
        private Runnable beforeBatch = () -> { };

        @Override
        public void putAll(Collection<EntityIdentityBinding> bindings) {
            beforeBatch.run();
            for (EntityIdentityBinding binding : bindings) {
                DomainIdentity existing = identities.get(binding.key());
                if (existing != null && !existing.equals(binding.identity())) {
                    throw new IdentityCollisionException("identity collision: " + binding.key());
                }
            }
            bindings.forEach(binding -> identities.put(binding.key(), binding.identity()));
            batches.add(bindings.stream().map(EntityIdentityBinding::key).toList());
        }

        @Override
        public Optional<DomainIdentity> find(EntityIdentityKey key) {
            return Optional.ofNullable(identities.get(key));
        }
    }
}
