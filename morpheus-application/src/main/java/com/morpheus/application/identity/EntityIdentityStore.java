package com.morpheus.application.identity;

import com.morpheus.domain.identity.DomainIdentity;

import java.util.Collection;
import java.util.Optional;

/** Technology-neutral persistence port for provider-scoped identity bindings. */
public interface EntityIdentityStore {
    Optional<DomainIdentity> find(EntityIdentityKey key);

    /**
     * Records the bindings in one transaction, all of them or none; the only way a binding is written. A binding
     * already recorded under the same identity is left as it is.
     *
     * @throws IdentityCollisionException when a key of the batch belongs to another identity, recorded or in the batch:
     *         nothing is recorded then
     * @throws com.morpheus.application.store.KnowledgeStoreException when the store fails: nothing is recorded then
     */
    void putAll(Collection<EntityIdentityBinding> bindings);
}
