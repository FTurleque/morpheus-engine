package com.morpheus.application.policy;

import com.morpheus.application.store.EntityStateException;
import com.morpheus.domain.identity.DomainIdentity;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** Mutable governance configuration is explicit, CAS-versioned and separately audited. */
public final class PolicyConfiguration {
    private static final String FIELD_SCOPE = "scope";
    private static final String FIELD_PACK_ID = "packId";
    private static final String FIELD_ACTOR = "actor";

    private PolicyConfiguration() {
    }

    public record Activation(
            PolicyScope scope,
            PolicyIds.PackId packId,
            PolicyIds.VersionId versionId,
            long revision,
            String actor,
            Instant updatedAt) implements Comparable<Activation> {
        public Activation {
            Objects.requireNonNull(scope, FIELD_SCOPE);
            Objects.requireNonNull(packId, FIELD_PACK_ID);
            Objects.requireNonNull(versionId, "versionId");
            if (revision <= 0) {
                throw new IllegalArgumentException("activation revision must be positive");
            }
            actor = requireBounded(actor, FIELD_ACTOR, PolicyBudgets.MAX_ACTOR);
            Objects.requireNonNull(updatedAt, "updatedAt");
        }

        public void requireReplacementOf(PolicyScope expectedScope, PolicyIds.PackId expectedPackId, long expectedRevision) {
            if (!scope.equals(expectedScope) || !packId.equals(expectedPackId) || revision != expectedRevision + 1) {
                throw new IllegalArgumentException("policy activation replacement mismatch");
            }
        }

        /** The activation an override is written against, read by the caller; absent, the pack is not active. */
        public static Activation requireActiveForOverride(Optional<Activation> active, PolicyIds.PackId packId) {
            return active.orElseThrow(() -> new EntityStateException(
                    "policy pack must be active before adding an override: " + packId));
        }

        @java.lang.Override
        public int compareTo(Activation other) {
            int scopeCompare = scopeKey(scope).compareTo(scopeKey(other.scope));
            return scopeCompare != 0 ? scopeCompare : packId.compareTo(other.packId);
        }
    }

    public record Override(
            PolicyScope scope,
            PolicyIds.PackId packId,
            PolicyIds.RuleId ruleId,
            OverrideMode mode,
            String reason,
            String actor,
            long revision,
            Instant updatedAt) implements Comparable<Override> {
        public Override {
            Objects.requireNonNull(scope, FIELD_SCOPE);
            Objects.requireNonNull(packId, FIELD_PACK_ID);
            Objects.requireNonNull(ruleId, "ruleId");
            Objects.requireNonNull(mode, "mode");
            reason = requireBounded(reason, "reason", PolicyBudgets.MAX_REASON);
            actor = requireBounded(actor, FIELD_ACTOR, PolicyBudgets.MAX_ACTOR);
            if (revision <= 0) {
                throw new IllegalArgumentException("override revision must be positive");
            }
            Objects.requireNonNull(updatedAt, "updatedAt");
        }

        public void requireReplacementOf(
                PolicyScope expectedScope,
                PolicyIds.PackId expectedPackId,
                PolicyIds.RuleId expectedRuleId,
                long expectedRevision) {
            if (!scope.equals(expectedScope) || !packId.equals(expectedPackId)
                    || !ruleId.equals(expectedRuleId) || revision != expectedRevision + 1) {
                throw new IllegalArgumentException("policy override replacement mismatch");
            }
        }

        @java.lang.Override
        public int compareTo(Override other) {
            int scopeCompare = scopeKey(scope).compareTo(scopeKey(other.scope));
            if (scopeCompare != 0) {
                return scopeCompare;
            }
            int packCompare = packId.compareTo(other.packId);
            return packCompare != 0 ? packCompare : ruleId.compareTo(other.ruleId);
        }
    }

    public enum OverrideMode {
        DISABLE,
        FORCE_WARN,
        FORCE_BLOCK
    }

    public enum AuditAction {
        CREATE,
        UPDATE,
        ACTIVATE,
        DEACTIVATE,
        PUT_OVERRIDE,
        REMOVE_OVERRIDE
    }

    public record AuditRecord(
            DomainIdentity id,
            AuditAction action,
            PolicyIds.PackId packId,
            Optional<PolicyIds.VersionId> versionId,
            Optional<PolicyIds.RuleId> ruleId,
            Optional<PolicyScope> scope,
            String actor,
            String reason,
            Instant at) implements Comparable<AuditRecord> {
        public AuditRecord {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(packId, FIELD_PACK_ID);
            Objects.requireNonNull(versionId, "versionId");
            Objects.requireNonNull(ruleId, "ruleId");
            Objects.requireNonNull(scope, FIELD_SCOPE);
            actor = requireBounded(actor, FIELD_ACTOR, PolicyBudgets.MAX_ACTOR);
            reason = requireBounded(reason, "reason", PolicyBudgets.MAX_REASON);
            Objects.requireNonNull(at, "at");
        }

        @java.lang.Override
        public int compareTo(AuditRecord other) {
            int atCompare = at.compareTo(other.at);
            return atCompare != 0 ? atCompare : id.compareTo(other.id);
        }
    }

    public static void requireAuditTarget(
            AuditRecord audit,
            AuditAction action,
            PolicyIds.PackId packId,
            Optional<PolicyIds.RuleId> ruleId,
            Optional<PolicyScope> scope) {
        Objects.requireNonNull(audit, "audit");
        if (audit.action() != action
                || !audit.packId().equals(packId)
                || !audit.ruleId().equals(ruleId)
                || !audit.scope().equals(scope)) {
            throw new IllegalArgumentException("policy audit target mismatch for " + action);
        }
    }

    public static void requireAuditVersion(AuditRecord audit, Optional<PolicyIds.VersionId> versionId) {
        if (!audit.versionId().equals(versionId)) {
            throw new IllegalArgumentException("policy audit version mismatch for " + audit.action());
        }
    }

    static String scopeKey(PolicyScope scope) {
        return scope.type() + ":" + scope.identity();
    }

    private static String requireBounded(String value, String name, int maxLength) {
        Objects.requireNonNull(value, name);
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(name + " exceeds " + maxLength + " characters");
        }
        return normalized;
    }
}
