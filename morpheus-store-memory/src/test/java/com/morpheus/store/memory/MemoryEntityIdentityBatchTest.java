package com.morpheus.store.memory;

import com.morpheus.application.identity.EntityIdentityBinding;
import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MemoryEntityIdentityBatchTest {
    private final MemorySpecificationKnowledgeStore store = new MemorySpecificationKnowledgeStore();

    @Test
    void aBatchIsRecordedAndReplayingItChangesNothing() {
        List<EntityIdentityBinding> batch = List.of(binding("first"), binding("second"));

        store.putAll(List.of());
        store.putAll(batch);
        store.putAll(batch);

        batch.forEach(binding -> assertEquals(binding.identity(), store.find(binding.key()).orElseThrow()));
    }

    @Test
    void aBatchThatCollidesWithARecordedKeyOrWithItselfLeavesNothingOfItself() {
        EntityIdentityBinding recorded = binding("taken");
        store.putAll(List.of(recorded));
        EntityIdentityBinding first = binding("first");

        IdentityCollisionException withTheStore = assertThrows(IdentityCollisionException.class,
                () -> store.putAll(List.of(first, binding("taken"))));
        IdentityCollisionException withItself = assertThrows(IdentityCollisionException.class,
                () -> store.putAll(List.of(first, binding("first"))));

        assertEquals("external identity key already belongs to another MORPHEUS identity: " + recorded.key(),
                withTheStore.getMessage());
        assertEquals("external identity key already belongs to another MORPHEUS identity: " + first.key(),
                withItself.getMessage());
        assertEquals(Optional.empty(), store.find(first.key()));
    }

    private static EntityIdentityBinding binding(String externalId) {
        return new EntityIdentityBinding(
                new EntityIdentityKey(new ProviderId("openspec"), "requirement", externalId),
                DomainIdentity.generate());
    }
}
