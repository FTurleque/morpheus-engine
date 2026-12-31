package com.morpheus.application.sync;

import com.morpheus.application.identity.EntityIdentityBinding;
import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.domain.identity.DomainIdentity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** An identity store that keeps the batches it was given; {@code beforeBatch} runs before each is judged. */
final class RecordedIdentities implements EntityIdentityStore {
    final Map<EntityIdentityKey, DomainIdentity> bindings = new LinkedHashMap<>();
    final List<List<String>> batches = new ArrayList<>();
    Runnable beforeBatch = () -> { };

    @Override
    public Optional<DomainIdentity> find(EntityIdentityKey key) {
        return Optional.ofNullable(bindings.get(key));
    }

    @Override
    public void putAll(Collection<EntityIdentityBinding> batch) {
        beforeBatch.run();
        for (EntityIdentityBinding binding : batch) {
            if (bindings.containsKey(binding.key()) && !bindings.get(binding.key()).equals(binding.identity())) {
                throw new IdentityCollisionException("identity collision: " + binding.key().externalId());
            }
        }
        batch.forEach(binding -> bindings.put(binding.key(), binding.identity()));
        batches.add(batch.stream().map(binding -> binding.key().externalId()).toList());
    }
}
