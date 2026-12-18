package com.morpheus.store.memory;

import com.morpheus.application.policy.PolicyAuditPage;
import com.morpheus.application.policy.PolicyBudgets;
import com.morpheus.application.policy.PolicyConfiguration;
import com.morpheus.application.policy.PolicyConflictException;
import com.morpheus.application.policy.PolicyIds;
import com.morpheus.application.policy.PolicyPack;
import com.morpheus.application.policy.PolicyScope;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.store.EntityNotFoundException;
import com.morpheus.application.policy.PolicyPackStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Thread-safe deterministic in-memory M25 policy adapter with immutable version/audit history. */
public final class MemoryPolicyPackStore implements PolicyPackStore {
    private final Map<PolicyIds.PackId, PolicyPack.Definition> definitions = new TreeMap<>();
    private final Map<PolicyIds.PackId, List<PolicyPack.Version>> versions = new TreeMap<>();
    private final Map<String, PolicyConfiguration.Activation> activations = new TreeMap<>();
    private final Map<String, PolicyConfiguration.Override> overrides = new TreeMap<>();
    private final Map<PolicyIds.PackId, List<PolicyConfiguration.AuditRecord>> audits = new TreeMap<>();

    @Override
    public synchronized void create(
            PolicyPack.Definition definition,
            PolicyPack.Version initialVersion,
            PolicyConfiguration.AuditRecord audit) {
        definition.requireCreatedWith(initialVersion);
        PolicyConfiguration.requireAuditTarget(
                audit,
                PolicyConfiguration.AuditAction.CREATE,
                definition.id(),
                Optional.empty(),
                Optional.empty());
        PolicyConfiguration.requireAuditVersion(audit, Optional.of(initialVersion.versionId()));
        if (definitions.containsKey(definition.id())) {
            throw new PolicyConflictException("policy pack already exists: " + definition.id());
        }
        definitions.put(definition.id(), definition);
        versions.put(definition.id(), new ArrayList<>(List.of(initialVersion)));
        audits.put(definition.id(), new ArrayList<>(List.of(audit)));
    }

    @Override
    public synchronized Optional<PolicyPack.Definition> findDefinition(PolicyIds.PackId id) {
        return Optional.ofNullable(definitions.get(id));
    }

    @Override
    public synchronized List<PolicyPack.Definition> listDefinitions() {
        return List.copyOf(definitions.values());
    }

    @Override
    public synchronized Optional<PolicyPack.Version> findVersion(
            PolicyIds.PackId packId,
            PolicyIds.VersionId versionId) {
        return versions.getOrDefault(packId, List.of()).stream()
                .filter(version -> version.versionId().equals(versionId))
                .findFirst();
    }

    @Override
    public synchronized List<PolicyPack.Version> listVersions(PolicyIds.PackId packId) {
        return List.copyOf(versions.getOrDefault(packId, List.of()));
    }

    @Override
    public synchronized PolicyPack.Definition compareAndSetDefinition(
            PolicyIds.PackId packId,
            long expectedRevision,
            PolicyPack.Definition replacement,
            PolicyPack.Version newVersion,
            PolicyConfiguration.AuditRecord audit) {
        replacement.requireReplacementOf(packId, newVersion);
        PolicyConfiguration.requireAuditTarget(
                audit,
                PolicyConfiguration.AuditAction.UPDATE,
                packId,
                Optional.empty(),
                Optional.empty());
        PolicyConfiguration.requireAuditVersion(audit, Optional.of(newVersion.versionId()));
        PolicyPack.Definition current = requireDefinition(packId);
        if (current.revision() != expectedRevision) {
            throw conflict("policy pack", expectedRevision, current.revision());
        }
        current.requireNextStep(replacement, newVersion);
        definitions.put(packId, replacement);
        versions.computeIfAbsent(packId, ignored -> new ArrayList<>()).add(newVersion);
        appendAudit(audit);
        return replacement;
    }

    @Override
    public synchronized Optional<PolicyConfiguration.Activation> findActivation(
            PolicyScope scope,
            PolicyIds.PackId packId) {
        return Optional.ofNullable(activations.get(activationKey(scope, packId)));
    }

    @Override
    public synchronized List<PolicyConfiguration.Activation> listActivations(PolicyScope scope) {
        String prefix = scopeKey(scope) + "|";
        return activations.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(prefix))
                .map(Map.Entry::getValue)
                .sorted()
                .toList();
    }

    @Override
    public synchronized PolicyConfiguration.Activation compareAndSetActivation(
            PolicyScope scope,
            PolicyIds.PackId packId,
            long expectedRevision,
            PolicyConfiguration.Activation replacement,
            PolicyConfiguration.AuditRecord audit) {
        replacement.requireReplacementOf(scope, packId, expectedRevision);
        PolicyConfiguration.requireAuditTarget(
                audit,
                PolicyConfiguration.AuditAction.ACTIVATE,
                packId,
                Optional.empty(),
                Optional.of(scope));
        PolicyConfiguration.requireAuditVersion(audit, Optional.of(replacement.versionId()));
        requireVersion(packId, replacement.versionId());
        String key = activationKey(scope, packId);
        long actual = Optional.ofNullable(activations.get(key))
                .map(PolicyConfiguration.Activation::revision)
                .orElse(0L);
        if (actual != expectedRevision) {
            throw conflict("policy activation", expectedRevision, actual);
        }
        if (expectedRevision == 0) {
            PolicyBudgets.requireRoomForActivation(countActivations(scope));
        }
        activations.put(key, replacement);
        appendAudit(audit);
        return replacement;
    }

    @Override
    public synchronized void removeActivation(
            PolicyScope scope,
            PolicyIds.PackId packId,
            long expectedRevision,
            PolicyConfiguration.AuditRecord audit) {
        PolicyConfiguration.requireAuditTarget(
                audit,
                PolicyConfiguration.AuditAction.DEACTIVATE,
                packId,
                Optional.empty(),
                Optional.of(scope));
        String key = activationKey(scope, packId);
        PolicyConfiguration.Activation current = activations.get(key);
        if (current == null) {
            throw new EntityNotFoundException("policy activation does not exist: " + packId);
        }
        if (current.revision() != expectedRevision) {
            throw conflict("policy activation", expectedRevision, current.revision());
        }
        PolicyConfiguration.requireAuditVersion(audit, Optional.of(current.versionId()));
        activations.remove(key);
        appendAudit(audit);
    }

    @Override
    public synchronized Optional<PolicyConfiguration.Override> findOverride(
            PolicyScope scope,
            PolicyIds.PackId packId,
            PolicyIds.RuleId ruleId) {
        return Optional.ofNullable(overrides.get(overrideKey(scope, packId, ruleId)));
    }

    @Override
    public synchronized List<PolicyConfiguration.Override> listOverrides(PolicyScope scope) {
        String prefix = scopeKey(scope) + "|";
        return overrides.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(prefix))
                .map(Map.Entry::getValue)
                .sorted()
                .toList();
    }

    @Override
    public synchronized PolicyConfiguration.Override compareAndSetOverride(
            PolicyScope scope,
            PolicyIds.PackId packId,
            PolicyIds.RuleId ruleId,
            long expectedRevision,
            PolicyConfiguration.Override replacement,
            PolicyConfiguration.AuditRecord audit) {
        replacement.requireReplacementOf(scope, packId, ruleId, expectedRevision);
        PolicyConfiguration.requireAuditTarget(
                audit,
                PolicyConfiguration.AuditAction.PUT_OVERRIDE,
                packId,
                Optional.of(ruleId),
                Optional.of(scope));
        PolicyConfiguration.Activation active = PolicyConfiguration.Activation.requireActiveForOverride(
                Optional.ofNullable(activations.get(activationKey(scope, packId))), packId);
        PolicyConfiguration.requireAuditVersion(audit, Optional.of(active.versionId()));
        String key = overrideKey(scope, packId, ruleId);
        long actual = Optional.ofNullable(overrides.get(key))
                .map(PolicyConfiguration.Override::revision)
                .orElse(0L);
        if (actual != expectedRevision) {
            throw conflict("policy override", expectedRevision, actual);
        }
        if (expectedRevision == 0) {
            PolicyBudgets.requireRoomForOverride(countOverrides(scope));
        }
        overrides.put(key, replacement);
        appendAudit(audit);
        return replacement;
    }

    @Override
    public synchronized void removeOverride(
            PolicyScope scope,
            PolicyIds.PackId packId,
            PolicyIds.RuleId ruleId,
            long expectedRevision,
            PolicyConfiguration.AuditRecord audit) {
        PolicyConfiguration.requireAuditTarget(
                audit,
                PolicyConfiguration.AuditAction.REMOVE_OVERRIDE,
                packId,
                Optional.of(ruleId),
                Optional.of(scope));
        PolicyConfiguration.requireAuditVersion(audit, Optional.empty());
        String key = overrideKey(scope, packId, ruleId);
        PolicyConfiguration.Override current = overrides.get(key);
        if (current == null) {
            throw new EntityNotFoundException("policy override does not exist: " + ruleId);
        }
        if (current.revision() != expectedRevision) {
            throw conflict("policy override", expectedRevision, current.revision());
        }
        overrides.remove(key);
        appendAudit(audit);
    }

    @Override
    public synchronized PolicyAuditPage listAudit(PolicyIds.PackId packId, PageRequest pageRequest) {
        return PolicyAuditPage.of(audits.getOrDefault(packId, List.of()).stream().sorted().toList(), pageRequest);
    }

    private PolicyPack.Definition requireDefinition(PolicyIds.PackId packId) {
        PolicyPack.Definition definition = definitions.get(packId);
        if (definition == null) {
            throw new EntityNotFoundException("unknown policy pack: " + packId);
        }
        return definition;
    }

    private PolicyPack.Version requireVersion(PolicyIds.PackId packId, PolicyIds.VersionId versionId) {
        return findVersion(packId, versionId)
                .orElseThrow(() -> new EntityNotFoundException("unknown policy version: " + versionId));
    }

    private void appendAudit(PolicyConfiguration.AuditRecord audit) {
        requireDefinition(audit.packId());
        audits.computeIfAbsent(audit.packId(), ignored -> new ArrayList<>()).add(audit);
    }

    private long countActivations(PolicyScope scope) {
        String prefix = scopeKey(scope) + "|";
        return activations.keySet().stream().filter(key -> key.startsWith(prefix)).count();
    }

    private long countOverrides(PolicyScope scope) {
        String prefix = scopeKey(scope) + "|";
        return overrides.keySet().stream().filter(key -> key.startsWith(prefix)).count();
    }

    private PolicyConflictException conflict(String target, long expected, long actual) {
        return new PolicyConflictException("stale " + target + " revision: expected " + expected + " but current is " + actual);
    }

    private String activationKey(PolicyScope scope, PolicyIds.PackId packId) {
        return scopeKey(scope) + "|" + packId;
    }

    private String overrideKey(PolicyScope scope, PolicyIds.PackId packId, PolicyIds.RuleId ruleId) {
        return scopeKey(scope) + "|" + packId + "|" + ruleId;
    }

    private String scopeKey(PolicyScope scope) {
        return scope.type() + ":" + scope.identity();
    }
}
