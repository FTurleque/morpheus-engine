package com.morpheus.application.identity;

import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** The identities of one read, over a store that refuses every write. */
class ReadOnlyEntityIdentityResolverTest {
    private static final ProviderId PROVIDER = new ProviderId("openspec");

    private final DomainIdentity recorded = DomainIdentity.generate();
    private final EntityIdentityStore store = new EntityIdentityStore() {
        @Override
        public Optional<DomainIdentity> find(EntityIdentityKey key) {
            return key.externalId().equals("known") ? Optional.of(recorded) : Optional.empty();
        }

        @Override
        public void putAll(Collection<EntityIdentityBinding> bindings) {
            throw new AssertionError("a read recorded " + bindings);
        }
    };

    @Test
    void anEntityTheStoreKnowsKeepsItsIdentity() {
        assertEquals(recorded, new ReadOnlyEntityIdentityResolver(store).resolve(PROVIDER, "requirement", "known"));
    }

    @Test
    void anEntityTheStoreDoesNotKnowHasOneIdentityWithinTheReadAndAnotherInTheNext() {
        ReadOnlyEntityIdentityResolver read = new ReadOnlyEntityIdentityResolver(store);

        DomainIdentity first = read.resolve(PROVIDER, "requirement", "unknown");

        assertEquals(first, read.resolve(PROVIDER, "requirement", "unknown"));
        assertNotEquals(first, read.resolve(PROVIDER, "scenario", "unknown"));
        assertNotEquals(first, new ReadOnlyEntityIdentityResolver(store).resolve(PROVIDER, "requirement", "unknown"));
    }
}
