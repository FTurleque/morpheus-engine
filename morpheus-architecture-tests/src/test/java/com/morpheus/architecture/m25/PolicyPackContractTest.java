package com.morpheus.architecture.m25;

import com.morpheus.application.policy.PolicyConfiguration;
import com.morpheus.application.policy.PolicyConflictException;
import com.morpheus.application.policy.PolicyEvaluation;
import com.morpheus.application.policy.PolicyEvaluationService;
import com.morpheus.application.policy.PolicyIds;
import com.morpheus.application.policy.PolicyPack;
import com.morpheus.application.policy.PolicyPackService;
import com.morpheus.application.policy.PolicyRule;
import com.morpheus.application.policy.PolicyScope;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.RegisteredProjects;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.memory.MemoryPolicyPackStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyPackContractTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-29T10:00:00Z"), ZoneOffset.UTC);

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final MemorySpecificationKnowledgeStore projects = new MemorySpecificationKnowledgeStore();

    @BeforeEach
    void registerTheProject() {
        projects.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), new ProviderId("openspec")));
    }

    @Test
    void versionsAreImmutableAndStaleCasIsRejected() {
        MemoryPolicyPackStore store = new MemoryPolicyPackStore();
        PolicyPackService service = new PolicyPackService(store, CLOCK);
        var first = service.create("Governance", List.of(rule()), "alice", "initial policy");
        var firstVersion = service.versions(first.id()).getFirst();

        var second = service.update(first.id(), 1, "Governance v2", List.of(rule()), "alice", "tighten policy");

        assertEquals(2, second.revision());
        assertEquals(2, second.latestVersionNumber());
        assertEquals(2, service.versions(first.id()).size());
        assertEquals("Governance", service.version(first.id(), firstVersion.versionId()).name());
        assertThrows(PolicyConflictException.class,
                () -> service.update(first.id(), 1, "stale", List.of(rule()), "bob", "stale write"));
    }

    @Test
    void unknownRemainsUnknownUnlessExplicitOverrideForcesBlock() {
        MemoryPolicyPackStore store = new MemoryPolicyPackStore();
        PolicyPackService service = new PolicyPackService(store, CLOCK);
        var definition = service.create("Governance", List.of(rule()), "alice", "initial policy");
        var version = service.versions(definition.id()).getFirst();
        PolicyScope scope = new PolicyScope.Project(projectId);
        service.activate(scope, definition.id(), version.versionId(), 0, "alice", "enable policy");

        PolicyEvaluationService evaluation = new PolicyEvaluationService(
                store,
                (ignoredScope, ignoredRule) -> PolicyEvaluation.Fact.unknown("missing evidence", List.of("evidence:missing")),
                new RegisteredProjects(projects));

        var before = evaluation.evaluatePack(scope, definition.id());
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, before.decision());
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, before.rules().getFirst().originalDecision());
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, before.rules().getFirst().effectiveDecision());

        service.putOverride(
                scope,
                definition.id(),
                version.rules().getFirst().id(),
                PolicyConfiguration.OverrideMode.FORCE_BLOCK,
                0,
                "security-owner",
                "explicit governance exception");

        var after = evaluation.evaluatePack(scope, definition.id());
        assertEquals(PolicyEvaluation.Decision.BLOCK, after.decision());
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, after.rules().getFirst().originalDecision());
        assertEquals(PolicyEvaluation.Decision.BLOCK, after.rules().getFirst().effectiveDecision());
        assertTrue(after.rules().getFirst().reason().contains("explicit governance exception"));
    }

    @Test
    void dryRunDoesNotWriteActivationOverrideOrAudit() {
        MemoryPolicyPackStore store = new MemoryPolicyPackStore();
        PolicyPackService service = new PolicyPackService(store, CLOCK);
        var definition = service.create("Governance", List.of(rule()), "alice", "initial policy");
        var version = service.versions(definition.id()).getFirst();
        PolicyScope scope = new PolicyScope.Project(projectId);
        int auditBefore = service.audit(definition.id(), PageRequest.first(PageRequest.MAX_LIMIT)).totalMatches();

        PolicyEvaluationService evaluation = new PolicyEvaluationService(
                store,
                (ignoredScope, ignoredRule) -> PolicyEvaluation.Fact.pass("observed", List.of("fact:1")),
                new RegisteredProjects(projects));
        var report = evaluation.dryRun(scope, definition.id(), version.versionId());

        assertTrue(report.dryRun());
        assertEquals(PolicyEvaluation.Decision.PASS, report.decision());
        assertTrue(service.activations(scope).isEmpty());
        assertTrue(service.overrides(scope).isEmpty());
        assertEquals(auditBefore, service.audit(definition.id(), PageRequest.first(PageRequest.MAX_LIMIT)).totalMatches());
    }

    @Test
    void updateAfterBackwardWallClockStepIsAcceptedWithoutRewindingRevisionTime() {
        Instant createdAt = Instant.parse("2026-07-29T10:00:00Z");
        SteppableClock clock = new SteppableClock(createdAt);
        PolicyPackService service = new PolicyPackService(new MemoryPolicyPackStore(), clock);
        var first = service.create("Governance", List.of(rule()), "alice", "initial policy");

        clock.set(createdAt.minusMillis(1_500));
        var second = service.update(first.id(), 1, "Governance v2", List.of(rule()), "alice", "tighten policy");
        clock.set(createdAt.minusSeconds(30));
        var third = service.update(first.id(), 2, "Governance v3", List.of(rule()), "alice", "tighten again");

        assertEquals(2, second.revision());
        assertEquals(createdAt, second.createdAt());
        assertEquals(createdAt, second.updatedAt());
        assertEquals(3, third.revision());
        assertEquals(createdAt, third.updatedAt());

        clock.set(createdAt.plusSeconds(60));
        var fourth = service.update(first.id(), 3, "Governance v4", List.of(rule()), "alice", "clock recovered");
        assertEquals(createdAt.plusSeconds(60), fourth.updatedAt());
    }

    @Test
    void persistedDefinitionWhoseUpdateTimePrecedesCreationStaysRejected() {
        Instant createdAt = Instant.parse("2026-07-29T10:00:00Z");

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () -> new PolicyPack.Definition(
                PolicyIds.PackId.generate(), "Corrupt", 2, 2, createdAt, createdAt.minusNanos(1)));

        assertEquals("updatedAt must not precede createdAt", failure.getMessage());
    }

    private PolicyRule rule() {
        return new PolicyRule(
                PolicyIds.RuleId.generate(),
                "No explicit blockers",
                PolicyRule.Kind.CONSTRAINT_GUARD,
                PolicyRule.Severity.BLOCKER,
                new PolicyRule.ConstraintGuard(ChangeId.generate(), ChangeLifecycleState.IMPLEMENTING));
    }

    private static final class SteppableClock extends Clock {
        private Instant instant;

        private SteppableClock(Instant instant) {
            this.instant = instant;
        }

        private void set(Instant next) {
            instant = next;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}