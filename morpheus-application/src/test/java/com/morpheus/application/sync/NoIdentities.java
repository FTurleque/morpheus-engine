package com.morpheus.application.sync;

import com.morpheus.application.identity.EntityIdentityBinding;
import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.domain.identity.DomainIdentity;

import java.util.Collection;
import java.util.Optional;

/** An identity store that knows none, for a reader that resolves none. */
final class NoIdentities implements EntityIdentityStore {
    @Override
    public Optional<DomainIdentity> find(EntityIdentityKey key) {
        return Optional.empty();
    }

    @Override
    public void putAll(Collection<EntityIdentityBinding> bindings) {
        throw new UnsupportedOperationException("the scripted reader resolves no identity");
    }
}
