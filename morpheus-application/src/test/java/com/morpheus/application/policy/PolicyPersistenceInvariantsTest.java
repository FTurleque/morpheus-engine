package com.morpheus.application.policy;

import com.morpheus.application.store.EntityStateException;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The rules a policy write obeys whatever the storage: both stores ask the types, none writes them again. */
class PolicyPersistenceInvariantsTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final PolicyIds.PackId packId = PolicyIds.PackId.generate();
    private final PolicyIds.RuleId ruleId = PolicyIds.RuleId.generate();
    private final PolicyScope scope = new PolicyScope.Project(ProjectSpecificationId.generate());

    @Test
    void aFirstVersionOfAnotherPackIsRefusedAtCreation() {
        PolicyPack.Definition definition = definition(packId, 1, 1);

        assertDoesNotThrow(() -> definition.requireCreatedWith(version(packId, 1)));
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> definition.requireCreatedWith(version(PolicyIds.PackId.generate(), 1)));
        assertEquals("policy create identity mismatch", refusal.getMessage());
    }

    @Test
    void aReplacementOfAnotherPackIsRefusedAtUpdate() {
        PolicyPack.Definition replacement = definition(packId, 2, 2);

        assertDoesNotThrow(() -> replacement.requireReplacementOf(packId, version(packId, 2)));
        assertEquals("policy update identity mismatch", assertThrows(IllegalArgumentException.class,
                () -> replacement.requireReplacementOf(PolicyIds.PackId.generate(), version(packId, 2))).getMessage());
        assertEquals("policy update identity mismatch", assertThrows(IllegalArgumentException.class,
                () -> replacement.requireReplacementOf(packId, version(PolicyIds.PackId.generate(), 2))).getMessage());
    }

    @Test
    void anUpdateMustAdvanceRevisionAndVersionByExactlyOne() {
        PolicyPack.Definition current = definition(packId, 1, 1);
        String refusal = "policy update must advance revision and version by exactly one";

        assertDoesNotThrow(() -> current.requireNextStep(definition(packId, 2, 2), version(packId, 2)));
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> current.requireNextStep(definition(packId, 3, 2), version(packId, 2))).getMessage());
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> current.requireNextStep(definition(packId, 2, 3), version(packId, 3))).getMessage());
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> current.requireNextStep(definition(packId, 2, 2), version(packId, 3))).getMessage());
    }

    @Test
    void anActivationReplacementMustKeepScopeAndPackAndAdvanceByOne() {
        PolicyConfiguration.Activation replacement = activation(scope, packId, 3);
        String refusal = "policy activation replacement mismatch";

        assertDoesNotThrow(() -> replacement.requireReplacementOf(scope, packId, 2));
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> replacement.requireReplacementOf(scope, packId, 1)).getMessage());
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> replacement.requireReplacementOf(scope, PolicyIds.PackId.generate(), 2)).getMessage());
        assertEquals(refusal, assertThrows(IllegalArgumentException.class, () -> replacement.requireReplacementOf(
                new PolicyScope.Project(ProjectSpecificationId.generate()), packId, 2)).getMessage());
    }

    @Test
    void anOverrideReplacementMustKeepScopePackAndRuleAndAdvanceByOne() {
        PolicyConfiguration.Override replacement = override(2);
        String refusal = "policy override replacement mismatch";

        assertDoesNotThrow(() -> replacement.requireReplacementOf(scope, packId, ruleId, 1));
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> replacement.requireReplacementOf(scope, packId, ruleId, 2)).getMessage());
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> replacement.requireReplacementOf(scope, packId, PolicyIds.RuleId.generate(), 1)).getMessage());
    }

    @Test
    void anOverrideNeedsTheActivationItWasReadAgainst() {
        PolicyConfiguration.Activation active = activation(scope, packId, 1);

        assertSame(active, PolicyConfiguration.Activation.requireActiveForOverride(Optional.of(active), packId));
        EntityStateException refusal = assertThrows(EntityStateException.class,
                () -> PolicyConfiguration.Activation.requireActiveForOverride(Optional.empty(), packId));
        assertEquals("policy pack must be active before adding an override: " + packId, refusal.getMessage());
    }

    @Test
    void anAuditRecordMustTargetTheWriteItAccompanies() {
        PolicyConfiguration.AuditRecord audit = audit(PolicyConfiguration.AuditAction.UPDATE, Optional.of(versionId()));

        assertDoesNotThrow(() -> PolicyConfiguration.requireAuditTarget(
                audit, PolicyConfiguration.AuditAction.UPDATE, packId, Optional.empty(), Optional.empty()));
        assertEquals("policy audit target mismatch for ACTIVATE", assertThrows(IllegalArgumentException.class,
                () -> PolicyConfiguration.requireAuditTarget(audit, PolicyConfiguration.AuditAction.ACTIVATE,
                        packId, Optional.empty(), Optional.empty())).getMessage());
        assertEquals("policy audit target mismatch for UPDATE", assertThrows(IllegalArgumentException.class,
                () -> PolicyConfiguration.requireAuditTarget(audit, PolicyConfiguration.AuditAction.UPDATE,
                        PolicyIds.PackId.generate(), Optional.empty(), Optional.empty())).getMessage());
        assertEquals("policy audit target mismatch for UPDATE", assertThrows(IllegalArgumentException.class,
                () -> PolicyConfiguration.requireAuditTarget(audit, PolicyConfiguration.AuditAction.UPDATE,
                        packId, Optional.of(ruleId), Optional.empty())).getMessage());
        assertEquals("policy audit target mismatch for UPDATE", assertThrows(IllegalArgumentException.class,
                () -> PolicyConfiguration.requireAuditTarget(audit, PolicyConfiguration.AuditAction.UPDATE,
                        packId, Optional.empty(), Optional.of(scope))).getMessage());
        assertEquals("audit", assertThrows(NullPointerException.class, () -> PolicyConfiguration.requireAuditTarget(
                null, PolicyConfiguration.AuditAction.UPDATE, packId, Optional.empty(), Optional.empty())).getMessage());
    }

    @Test
    void anAuditRecordMustNameTheVersionTheWriteTouches() {
        PolicyIds.VersionId version = versionId();
        PolicyConfiguration.AuditRecord audit = audit(PolicyConfiguration.AuditAction.ACTIVATE, Optional.of(version));

        assertDoesNotThrow(() -> PolicyConfiguration.requireAuditVersion(audit, Optional.of(version)));
        assertEquals("policy audit version mismatch for ACTIVATE", assertThrows(IllegalArgumentException.class,
                () -> PolicyConfiguration.requireAuditVersion(audit, Optional.of(versionId()))).getMessage());
        assertEquals("policy audit version mismatch for ACTIVATE", assertThrows(IllegalArgumentException.class,
                () -> PolicyConfiguration.requireAuditVersion(audit, Optional.empty())).getMessage());
    }

    @Test
    void aScopeRefusesAnActivationBeyondItsBudgetOnly() {
        assertDoesNotThrow(() -> PolicyBudgets.requireRoomForActivation(PolicyBudgets.MAX_ACTIVE_PACKS_PER_SCOPE - 1));
        assertEquals("policy scope exceeds active pack budget: " + PolicyBudgets.MAX_ACTIVE_PACKS_PER_SCOPE,
                assertThrows(IllegalArgumentException.class,
                        () -> PolicyBudgets.requireRoomForActivation(PolicyBudgets.MAX_ACTIVE_PACKS_PER_SCOPE))
                        .getMessage());
        assertEquals("policy scope exceeds active pack budget: " + PolicyBudgets.MAX_ACTIVE_PACKS_PER_SCOPE,
                PolicyBudgets.activePackBudgetExceeded().getMessage());
    }

    @Test
    void aScopeRefusesAnOverrideBeyondItsBudgetOnly() {
        assertDoesNotThrow(() -> PolicyBudgets.requireRoomForOverride(PolicyBudgets.MAX_OVERRIDES_PER_SCOPE - 1));
        assertEquals("policy scope exceeds override budget: " + PolicyBudgets.MAX_OVERRIDES_PER_SCOPE,
                assertThrows(IllegalArgumentException.class,
                        () -> PolicyBudgets.requireRoomForOverride(PolicyBudgets.MAX_OVERRIDES_PER_SCOPE))
                        .getMessage());
        assertEquals("policy scope exceeds override budget: " + PolicyBudgets.MAX_OVERRIDES_PER_SCOPE,
                PolicyBudgets.overrideBudgetExceeded().getMessage());
    }

    private PolicyIds.VersionId versionId() {
        return PolicyIds.VersionId.generate();
    }

    private PolicyPack.Definition definition(PolicyIds.PackId id, long revision, long latestVersionNumber) {
        return new PolicyPack.Definition(id, "pack", revision, latestVersionNumber, NOW, NOW);
    }

    private PolicyPack.Version version(PolicyIds.PackId id, long number) {
        PolicyRule rule = new PolicyRule(ruleId, "threshold", PolicyRule.Kind.QUALITY_THRESHOLD,
                PolicyRule.Severity.WARNING, new PolicyRule.QualityThreshold(
                        PolicyRule.QualityMetric.FINDINGS,
                        PolicyRule.Comparison.GTE, 1.0d));
        return new PolicyPack.Version(id, versionId(), number, "pack", List.of(rule), NOW);
    }

    private PolicyConfiguration.Activation activation(PolicyScope target, PolicyIds.PackId id, long revision) {
        return new PolicyConfiguration.Activation(target, id, versionId(), revision, "actor", NOW);
    }

    private PolicyConfiguration.Override override(long revision) {
        return new PolicyConfiguration.Override(scope, packId, ruleId,
                PolicyConfiguration.OverrideMode.DISABLE, "reason", "actor", revision, NOW);
    }

    private PolicyConfiguration.AuditRecord audit(
            PolicyConfiguration.AuditAction action,
            Optional<PolicyIds.VersionId> version) {
        return new PolicyConfiguration.AuditRecord(
                DomainIdentity.generate(), action, packId, version, Optional.empty(), Optional.empty(),
                "actor", "reason", NOW);
    }
}
