package com.morpheus.application.identity;

import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provider.ProviderId;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Stable entity identities over an {@link EntityIdentityStore}, attributed during one read and recorded in one batch.
 *
 * <p>No title, path or content similarity participates in identity resolution. Continuity across an
 * external-id change must be declared explicitly through {@link EntityIdentityResolver#continueIdentity}.</p>
 */
public final class PersistentEntityIdentityResolver {
    private PersistentEntityIdentityResolver() {
    }

    /**
     * Runs a read and records the identities it attributed, all in one transaction, once it returned: a read that
     * throws records none. Within the read a key always has the same identity, and a recorded one keeps its own.
     *
     * <p>When another writer recorded a key of the read under another identity meanwhile, nothing is recorded and the
     * read, whose result holds the losing identity, runs once more over the recorded bindings.</p>
     *
     * <p>The resolver handed to the read belongs to the thread that runs it: it is not safe to share, and it is not to
     * be kept once the read returned.</p>
     *
     * @return the result of the read whose identities are recorded
     * @throws IdentityCollisionException when the second read loses the race too; a failure of the second read carries
     *         the first collision among its suppressed exceptions
     */
    public static <T> T readAndRecord(EntityIdentityStore store, Function<EntityIdentityResolver, T> read) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(read, "read");
        PendingIdentities pending = new PendingIdentities(store);
        T result = read.apply(pending);
        try {
            pending.record();
            return result;
        } catch (IdentityCollisionException lost) {
            try {
                return readOnceMore(store, read);
            } catch (RuntimeException failed) {
                failed.addSuppressed(lost);
                throw failed;
            }
        }
    }

    private static <T> T readOnceMore(EntityIdentityStore store, Function<EntityIdentityResolver, T> read) {
        PendingIdentities again = new PendingIdentities(store);
        T repeated = read.apply(again);
        try {
            again.record();
            return repeated;
        } catch (IdentityCollisionException lostAgain) {
            throw new IdentityCollisionException(
                    "another writer recorded identities of this read twice, nothing of it was recorded: "
                            + lostAgain.getMessage(),
                    lostAgain);
        }
    }

    /** The identities of one read: those the store holds, and the new ones, kept here until the read is recorded. */
    private static final class PendingIdentities implements EntityIdentityResolver {
        private final EntityIdentityStore store;
        private final Map<EntityIdentityKey, DomainIdentity> pending = new LinkedHashMap<>();

        private PendingIdentities(EntityIdentityStore store) {
            this.store = store;
        }

        @Override
        public DomainIdentity resolve(ProviderId providerId, String entityType, String externalId) {
            EntityIdentityKey key = new EntityIdentityKey(providerId, entityType, externalId);
            return known(key).orElseGet(() -> {
                DomainIdentity generated = DomainIdentity.generate();
                pending.put(key, generated);
                return generated;
            });
        }

        @Override
        public DomainIdentity continueIdentity(
                ProviderId providerId,
                String entityType,
                String previousExternalId,
                String newExternalId) {
            EntityIdentityKey previousKey = new EntityIdentityKey(providerId, entityType, previousExternalId);
            EntityIdentityKey newKey = new EntityIdentityKey(providerId, entityType, newExternalId);
            DomainIdentity identity = known(previousKey).orElseThrow(() -> new IdentityContinuityException(
                    "previous external identity is not known and cannot prove continuity: " + previousKey));
            Optional<DomainIdentity> existing = known(newKey);
            if (existing.isEmpty()) {
                pending.put(newKey, identity);
            } else if (!existing.orElseThrow().equals(identity)) {
                throw new IdentityCollisionException(
                        "external identity key already belongs to another MORPHEUS identity: " + newKey);
            }
            return identity;
        }

        private Optional<DomainIdentity> known(EntityIdentityKey key) {
            DomainIdentity attributed = pending.get(key);
            return attributed != null ? Optional.of(attributed) : store.find(key);
        }

        private void record() {
            if (!pending.isEmpty()) {
                store.putAll(pending.entrySet().stream()
                        .map(entry -> new EntityIdentityBinding(entry.getKey(), entry.getValue()))
                        .toList());
            }
        }
    }
}
