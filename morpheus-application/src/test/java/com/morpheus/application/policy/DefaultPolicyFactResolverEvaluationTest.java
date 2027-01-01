package com.morpheus.application.policy;

import com.morpheus.application.composition.CompositionQueryService;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.application.orchestration.ChangeTransitionEvaluationService;
import com.morpheus.application.quality.AcceptanceQualityService;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.DecisionReferenceQualityService;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.RequirementQualityService;
import com.morpheus.application.quality.TaskQualityService;
import com.morpheus.application.query.ConstraintEvaluationQueryService;
import com.morpheus.application.query.PublishedSnapshotWorld;
import com.morpheus.application.query.dsl.ProjectQueryScope;
import com.morpheus.application.query.dsl.QueryDefinition;
import com.morpheus.application.query.dsl.QueryEntityType;
import com.morpheus.application.query.dsl.QueryExecutionService;
import com.morpheus.application.query.dsl.QueryPage;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.PortfolioStore;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.change.lifecycle.ChangeLifecycle;
import com.morpheus.domain.change.lifecycle.ChangeLifecyclePolicy;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The resolver an evaluation asks its facts of answers every rule as the resolver does when it is asked alone: the
 * reports its quality and lifecycle rules share are kept for the evaluation and change no fact.
 */
class DefaultPolicyFactResolverEvaluationTest {
    private static final ChangeLifecycleState TARGET = ChangeLifecycleState.VERIFYING;

    private final PublishedSnapshotWorld world = new PublishedSnapshotWorld();
    private final DefaultPolicyFactResolver resolver = resolver(world);
    private final PolicyScope scope = new PolicyScope.Project(world.projectId());

    @Test
    void anEvaluationAnswersEveryRuleAsTheResolverAnswersItAlone() {
        ChangeId changeId = world.change("one").id();
        world.change("two");
        List<PolicyRule> rules = List.of(
                quality(PolicyRule.QualityMetric.CHANGES, PolicyRule.Comparison.EQ, 2),
                quality(PolicyRule.QualityMetric.TASK_COVERAGE_PERCENT, PolicyRule.Comparison.GTE, 50),
                guard(changeId, ChangeLifecycleState.SPECIFIED),
                guard(changeId, ChangeLifecycleState.ABANDONED));

        PolicyFactResolver evaluation = resolver.forOneEvaluation();

        for (PolicyRule rule : rules) {
            assertEquals(resolver.resolve(scope, rule), evaluation.resolve(scope, rule), rule.description());
        }
        assertSame(evaluation, evaluation.forOneEvaluation());
    }

    @Test
    void aProjectWithoutAnActiveSnapshotIsUnknownForALifecycleGuard() {
        PolicyScope unpublished = new PolicyScope.Project(ProjectSpecificationId.generate());

        PolicyEvaluation.Fact fact = resolver.forOneEvaluation()
                .resolve(unpublished, guard(ChangeId.generate(), ChangeLifecycleState.SPECIFIED));

        assertEquals(PolicyEvaluation.FactState.UNKNOWN, fact.state());
        assertEquals("no ACTIVE snapshot is available for lifecycle evaluation", fact.reason());
    }

    /** Zero rows of a project never read are not an observation: the assertion that expects them must not hold. */
    @Test
    void aQueryAssertionOnAProjectWithoutAnActiveSnapshotIsUnknownAndLeavesTheOtherRulesTheirDecision() {
        ProjectSpecificationId unpublished = ProjectSpecificationId.generate();
        PolicyScope unpublishedScope = new PolicyScope.Project(unpublished);
        PolicyRule noRow = noChangeIn(unpublished);

        assertUnknown("no ACTIVE snapshot is available for query evaluation", resolver.resolve(unpublishedScope, noRow));

        HandWrittenPolicyPackStore store = new HandWrittenPolicyPackStore();
        PolicyRule elsewhere = noChangeIn(world.projectId());
        PolicyPack.Version version = new PolicyPack.Version(PolicyIds.PackId.generate(), PolicyIds.VersionId.generate(),
                1, "pack", List.of(noRow, elsewhere), PublishedSnapshotWorld.CREATED_AT);
        store.putVersion(version);
        store.putActivation(new PolicyConfiguration.Activation(unpublishedScope, version.packId(), version.versionId(), 1,
                "operator", PublishedSnapshotWorld.CREATED_AT));
        PolicyEvaluation.GovernanceReport report =
                new PolicyEvaluationService(store, resolver, RegisteredProjectsOf.these(unpublished))
                        .evaluate(unpublishedScope);

        assertEquals(PolicyEvaluation.Decision.UNKNOWN, decision(report, noRow));
        assertEquals(PolicyEvaluation.Decision.PASS, decision(report, elsewhere));
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, report.decision());
    }

    @Test
    void aQueryAssertionOnAPublishedProjectStillConcludesFromTheRowsItCounts() {
        assertEquals(PolicyEvaluation.FactState.PASS, resolver.resolve(scope, noChangeIn(world.projectId())).state());

        world.change("one");

        assertEquals(PolicyEvaluation.FactState.FAIL, resolver.resolve(scope, noChangeIn(world.projectId())).state());
    }

    @Test
    void aConstraintGuardOnAnAbsentChangeIsUnknownWithoutEvidence() {
        ChangeId absent = ChangeId.generate();

        assertUnknown("change " + absent + " is absent from the ACTIVE snapshot: its constraints were not observed",
                resolver.resolve(scope, constraintGuard(absent)));
    }

    @Test
    void aConstraintGuardOnAnArchivedChangeIsUnknownWhateverItsConstraints() {
        ChangeId withConstraint = archived("blocked");
        world.blockingConstraint(withConstraint, TARGET);
        ChangeId withoutConstraint = archived("free");

        for (ChangeId changeId : List.of(withConstraint, withoutConstraint)) {
            assertUnknown("change " + changeId
                            + " is archived in the ACTIVE snapshot: an archived change is not evaluated as current work",
                    resolver.resolve(scope, constraintGuard(changeId)));
        }
    }

    @Test
    void aConstraintGuardOnACurrentChangeWithoutConstraintStillPasses() {
        archived("old");
        ChangeId current = world.change("current").id();

        PolicyEvaluation.Fact fact = resolver.resolve(scope, constraintGuard(current));

        assertEquals(PolicyEvaluation.Fact.pass("no explicit blocking constraint observed", List.of()), fact);
    }

    @Test
    void aLifecycleGuardOnAnAbsentChangeIsUnknownWithoutEvidence() {
        ChangeId absent = ChangeId.generate();

        assertUnknown("change " + absent + " is absent from the ACTIVE snapshot: its transition was not evaluated",
                resolver.resolve(scope, guard(absent, ChangeLifecycleState.SPECIFIED)));
    }

    @Test
    void aLifecycleGuardOnAnArchivedChangeIsUnknownWithoutEvidence() {
        ChangeId archived = archived("old");
        world.constraint(archived);

        assertUnknown("change " + archived
                        + " is archived in the ACTIVE snapshot: an archived change is not evaluated as current work",
                resolver.resolve(scope, guard(archived, ChangeLifecycleState.SPECIFIED)));
    }

    /** The change may be one of those the publication left out, so the reason says how many are missing. */
    @Test
    void aConstraintGuardOnAnAbsentChangeSaysHowManyArchivedChangesTheSnapshotLacks() {
        world.leaveOutArchivedChanges(3);
        ChangeId absent = ChangeId.generate();

        assertUnknown("change " + absent + " is absent from the ACTIVE snapshot: its constraints were not observed"
                        + "; archived changes left out of this snapshot: 3",
                resolver.resolve(scope, constraintGuard(absent)));
    }

    @Test
    void aLifecycleGuardOnAnAbsentChangeSaysHowManyArchivedChangesTheSnapshotLacks() {
        world.leaveOutArchivedChanges(3);
        ChangeId absent = ChangeId.generate();

        assertUnknown("change " + absent + " is absent from the ACTIVE snapshot: its transition was not evaluated"
                        + "; archived changes left out of this snapshot: 3",
                resolver.resolve(scope, guard(absent, ChangeLifecycleState.SPECIFIED)));
    }

    /** A store that contradicts the content it gave is a defect: no guard may conclude from it. */
    @Test
    void aStoreThatHoldsAsCurrentAChangeItsContentLacksIsAnErrorForBothGuards() {
        ChangeId missing = ChangeId.generate();
        DefaultPolicyFactResolver contradicted = resolver(world, answering(() -> NamedChangeStanding.UNARCHIVED));

        for (PolicyRule rule : List.of(constraintGuard(missing), guard(missing, ChangeLifecycleState.SPECIFIED))) {
            KnowledgeStoreException failure = assertThrows(
                    KnowledgeStoreException.class, () -> contradicted.resolve(scope, rule));
            assertEquals("snapshot " + world.active().id() + " holds change " + missing
                    + " as current work, but the content read from it lacks that change", failure.getMessage());
        }
    }

    /** A read that fails says nothing about the change: the evaluation ends with the error, never with a fact. */
    @Test
    void aStandingThatCannotBeReadIsAnErrorForBothGuards() {
        ChangeId archived = archived("old");
        DefaultPolicyFactResolver unreadable = resolver(world, answering(() -> {
            throw new KnowledgeStoreException("the store is closed");
        }));

        for (PolicyRule rule : List.of(constraintGuard(archived), guard(archived, ChangeLifecycleState.SPECIFIED))) {
            KnowledgeStoreException failure = assertThrows(
                    KnowledgeStoreException.class, () -> unreadable.resolve(scope, rule));
            assertEquals("the store is closed", failure.getMessage());
        }
    }

    /** Only the explicit override blocks: the origin still says that nothing was observed. */
    @Test
    void anOverrideOnAGuardWhoseChangeIsArchivedKeepsUnknownAsTheOriginalDecision() {
        PolicyRule guard = constraintGuard(archived("old"));
        HandWrittenPolicyPackStore store = new HandWrittenPolicyPackStore();
        PolicyPack.Version version = activate(store, guard);
        store.putOverride(new PolicyConfiguration.Override(scope, version.packId(), guard.id(),
                PolicyConfiguration.OverrideMode.FORCE_BLOCK, "accepted risk", "operator", 1,
                PublishedSnapshotWorld.CREATED_AT));

        PolicyEvaluation.GovernanceReport report =
                new PolicyEvaluationService(store, resolver, RegisteredProjectsOf.these(world.projectId())).evaluate(scope);

        PolicyEvaluation.RuleResult forced = report.packs().getFirst().rules().getFirst();
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, forced.originalDecision());
        assertEquals(PolicyEvaluation.Decision.BLOCK, forced.effectiveDecision());
        assertEquals(PolicyEvaluation.Decision.BLOCK, report.decision());
    }

    /** A guard names what is missing; a caller that asks for the transition itself is still refused. */
    @Test
    void theTransitionOfAnAbsentChangeIsStillRefusedByName() {
        ChangeId absent = ChangeId.generate();
        var evaluations = new ChangeTransitionEvaluationService(
                world.snapshots(), world.contentStore(), world.requirementStore(), world.traceabilityStore())
                .onSnapshot(world.active());

        ChangeLifecycle lifecycle = ChangeLifecycle.of(absent, ChangeLifecycleState.PROPOSED);
        ChangeLifecyclePolicy policy = ChangeLifecyclePolicy.forwardOnly();
        ProjectEntityNotFoundException refusal = assertThrows(
                ProjectEntityNotFoundException.class, () -> evaluations.evaluate(
                lifecycle, ChangeLifecycleState.SPECIFIED, policy, Optional.empty()));

        assertEquals("change not found: " + absent,
                refusal.getMessage());
    }

    @Test
    void aGuardWhoseChangeIsAbsentLeavesEveryOtherRuleOfEveryPackItsDecision() {
        ChangeId current = world.change("current").id();
        world.blockingConstraint(current, TARGET);
        PolicyRule missing = guard(ChangeId.generate(), ChangeLifecycleState.SPECIFIED);
        PolicyRule held = quality(PolicyRule.QualityMetric.CHANGES, PolicyRule.Comparison.EQ, 1);
        PolicyRule violated = constraintGuard(current);
        PolicyRule heldInTheOtherPack = quality(PolicyRule.QualityMetric.CHANGES, PolicyRule.Comparison.GTE, 1);
        HandWrittenPolicyPackStore store = new HandWrittenPolicyPackStore();
        activate(store, missing, held, violated);
        activate(store, heldInTheOtherPack);

        PolicyEvaluation.GovernanceReport report =
                new PolicyEvaluationService(store, resolver, RegisteredProjectsOf.these(world.projectId())).evaluate(scope);

        assertEquals(List.of(1, 3), report.packs().stream().map(pack -> pack.rules().size()).sorted().toList());
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, decision(report, missing));
        assertEquals(PolicyEvaluation.Decision.PASS, decision(report, held));
        assertEquals(PolicyEvaluation.Decision.BLOCK, decision(report, violated));
        assertEquals(PolicyEvaluation.Decision.PASS, decision(report, heldInTheOtherPack));
        assertEquals(PolicyEvaluation.Decision.BLOCK, report.decision());
    }

    @Test
    void anUnknownGuardAmongRulesThatHoldMakesTheWholeUnknown() {
        ChangeId archived = archived("old");
        PolicyRule unknown = constraintGuard(archived);
        PolicyRule held = constraintGuard(world.change("current").id());
        PolicyRule measured = quality(PolicyRule.QualityMetric.CHANGES, PolicyRule.Comparison.EQ, 1);

        PolicyEvaluation.GovernanceReport report = governance(unknown, held, measured);

        assertEquals(PolicyEvaluation.Decision.UNKNOWN, decision(report, unknown));
        assertEquals(PolicyEvaluation.Decision.PASS, decision(report, held));
        assertEquals(PolicyEvaluation.Decision.PASS, decision(report, measured));
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, report.decision());
    }

    @Test
    void aResolverWithNothingToShareIsItsOwnEvaluation() {
        PolicyFactResolver plain = (anyScope, rule) -> PolicyEvaluation.Fact.pass("held", List.of());

        assertSame(plain, plain.forOneEvaluation());
    }

    private static PolicyRule quality(PolicyRule.QualityMetric metric, PolicyRule.Comparison comparison, double threshold) {
        return new PolicyRule(PolicyIds.RuleId.generate(), "threshold " + metric, PolicyRule.Kind.QUALITY_THRESHOLD,
                PolicyRule.Severity.WARNING, new PolicyRule.QualityThreshold(metric, comparison, threshold));
    }

    private static PolicyRule guard(ChangeId changeId, ChangeLifecycleState target) {
        return new PolicyRule(PolicyIds.RuleId.generate(), "guard to " + target, PolicyRule.Kind.LIFECYCLE_GUARD,
                PolicyRule.Severity.BLOCKER,
                new PolicyRule.LifecycleGuard(changeId, ChangeLifecycleState.PROPOSED, target));
    }

    private static PolicyRule constraintGuard(ChangeId changeId) {
        return new PolicyRule(PolicyIds.RuleId.generate(), "no blocker of " + changeId, PolicyRule.Kind.CONSTRAINT_GUARD,
                PolicyRule.Severity.BLOCKER, new PolicyRule.ConstraintGuard(changeId, TARGET));
    }

    private static PolicyRule noChangeIn(ProjectSpecificationId projectId) {
        return new PolicyRule(PolicyIds.RuleId.generate(), "no change in " + projectId, PolicyRule.Kind.QUERY_ASSERTION,
                PolicyRule.Severity.BLOCKER, new PolicyRule.QueryAssertion(
                        QueryDefinition.all(new ProjectQueryScope(projectId), QueryEntityType.CHANGE, QueryPage.first(1)),
                        PolicyRule.Comparison.EQ, 0));
    }

    private ChangeId archived(String key) {
        return world.change(key, ChangeSourceFiling.archived(Optional.empty()), world.definition()).id();
    }

    private static void assertUnknown(String reason, PolicyEvaluation.Fact fact) {
        assertEquals(PolicyEvaluation.Fact.unknown(reason, List.of()), fact);
    }

    /** What the scope reports when the given rules are its only active pack. */
    private PolicyEvaluation.GovernanceReport governance(PolicyRule... rules) {
        HandWrittenPolicyPackStore store = new HandWrittenPolicyPackStore();
        activate(store, rules);
        return new PolicyEvaluationService(store, resolver, RegisteredProjectsOf.these(world.projectId())).evaluate(scope);
    }

    private PolicyPack.Version activate(HandWrittenPolicyPackStore store, PolicyRule... rules) {
        PolicyPack.Version version = new PolicyPack.Version(PolicyIds.PackId.generate(), PolicyIds.VersionId.generate(),
                1, "pack", List.of(rules), PublishedSnapshotWorld.CREATED_AT);
        store.putVersion(version);
        store.putActivation(new PolicyConfiguration.Activation(
                scope, version.packId(), version.versionId(), 1, "operator", PublishedSnapshotWorld.CREATED_AT));
        return version;
    }

    private static PolicyEvaluation.Decision decision(PolicyEvaluation.GovernanceReport report, PolicyRule rule) {
        return report.packs().stream().flatMap(pack -> pack.rules().stream())
                .filter(result -> result.ruleId().equals(rule.id()))
                .findFirst().orElseThrow().effectiveDecision();
    }

    /** The content of the world, in a store that answers the standing of a change its own way. */
    private SnapshotBusinessContentStore answering(Supplier<NamedChangeStanding> standing) {
        SnapshotBusinessContentStore readable = world.contentStore();
        return new SnapshotBusinessContentStore() {
            @Override
            public void putSnapshotContent(SnapshotBusinessContent content) {
                throw new UnsupportedOperationException("a fact only reads");
            }

            @Override
            public Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId) {
                return readable.findSnapshotContent(snapshotId);
            }

            @Override
            public NamedChangeStanding standingOf(KnowledgeSnapshotId snapshotId, ChangeId changeId) {
                return standing.get();
            }
        };
    }

    private static DefaultPolicyFactResolver resolver(PublishedSnapshotWorld world) {
        return resolver(world, world.contentStore());
    }

    private static DefaultPolicyFactResolver resolver(
            PublishedSnapshotWorld world, SnapshotBusinessContentStore content) {
        var snapshots = world.snapshots();
        var requirements = world.requirementStore();
        var links = world.traceabilityStore();
        QualityReportService quality = new QualityReportService(
                snapshots,
                new RequirementQualityService(snapshots, requirements, links),
                new TaskQualityService(snapshots, content, requirements, links),
                new AcceptanceQualityService(snapshots, content),
                new ChangeCompletenessService(snapshots, content, requirements, links),
                new DecisionReferenceQualityService(snapshots, content, requirements, links, world.referenceStore()));
        return new DefaultPolicyFactResolver(
                new ConstraintEvaluationQueryService(snapshots, content),
                new ChangeTransitionEvaluationService(snapshots, content, requirements, links),
                quality,
                new QueryExecutionService(snapshots, requirements, content, unusedPortfolios()),
                new CompositionQueryService(snapshots, content, new NoComposition()));
    }

    private static PortfolioStore unusedPortfolios() {
        return (PortfolioStore) Proxy.newProxyInstance(
                DefaultPolicyFactResolverEvaluationTest.class.getClassLoader(), new Class<?>[]{PortfolioStore.class},
                (proxy, method, args) -> {
                    throw new AssertionError("a lifecycle or quality fact must not read PortfolioStore." + method.getName());
                });
    }

    private static final class NoComposition implements CompositionStateStore {
        @Override
        public void save(CompositionSnapshotState state) {
            throw new UnsupportedOperationException("a fact only reads");
        }

        @Override
        public Optional<CompositionSnapshotState> find(KnowledgeSnapshotId snapshotId) {
            return Optional.empty();
        }
    }
}
