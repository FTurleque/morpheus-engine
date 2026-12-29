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
import com.morpheus.application.query.dsl.QueryExecutionService;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.PortfolioStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The resolver an evaluation asks its facts of answers every rule as the resolver does when it is asked alone: the
 * reports its quality and lifecycle rules share are kept for the evaluation and change no fact.
 */
class DefaultPolicyFactResolverEvaluationTest {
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

    @Test
    void aLifecycleGuardOnAChangeAbsentFromTheSnapshotIsRefusedByName() {
        PolicyFactResolver evaluation = resolver.forOneEvaluation();
        ChangeId absent = ChangeId.generate();

        KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                () -> evaluation.resolve(scope, guard(absent, ChangeLifecycleState.SPECIFIED)));

        assertEquals("change lifecycle references a change absent from snapshot " + world.active().id() + ": " + absent,
                refusal.getMessage());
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

    private static DefaultPolicyFactResolver resolver(PublishedSnapshotWorld world) {
        var snapshots = world.snapshots();
        var content = world.contentStore();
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
