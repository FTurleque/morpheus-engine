package com.morpheus.application.identity;

import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provider.ProviderId;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Resolves the identities of one read without recording any: an entity the store knows keeps its identity, and one it
 * does not know receives an identity that lives as long as this resolver.
 *
 * <p>An instance serves one read. Within it a key always resolves to the same identity, so the relations between the
 * entities of that read hold; two reads give an unknown entity two identities, and only its external key names it from
 * one to the other.</p>
 */
public final class ReadOnlyEntityIdentityResolver implements EntityIdentityResolver {
    private final EntityIdentityStore store;
    private final Map<EntityIdentityKey, DomainIdentity> resolved = new HashMap<>();

    public ReadOnlyEntityIdentityResolver(EntityIdentityStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    @Override
    public DomainIdentity resolve(ProviderId providerId, String entityType, String externalId) {
        return resolved.computeIfAbsent(new EntityIdentityKey(providerId, entityType, externalId),
                key -> store.find(key).orElseGet(DomainIdentity::generate));
    }
}
