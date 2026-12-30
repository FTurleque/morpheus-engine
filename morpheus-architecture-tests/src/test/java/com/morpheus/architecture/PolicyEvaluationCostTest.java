package com.morpheus.architecture;

import com.morpheus.application.composition.CompositionQueryService;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.application.orchestration.ChangeTransitionEvaluationService;
import com.morpheus.application.policy.DefaultPolicyFactResolver;
import com.morpheus.application.policy.PolicyConfiguration;
import com.morpheus.application.policy.PolicyEvaluation;
import com.morpheus.application.policy.PolicyEvaluationService;
import com.morpheus.application.policy.PolicyIds;
import com.morpheus.application.policy.PolicyPack;
import com.morpheus.application.policy.PolicyPackService;
import com.morpheus.application.policy.PolicyPackStore;
import com.morpheus.application.policy.PolicyAuditPage;
import com.morpheus.application.policy.PolicyRule;
import com.morpheus.application.policy.PolicyScope;
import com.morpheus.application.quality.AcceptanceQualityService;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.DecisionReferenceQualityService;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.RequirementQualityService;
import com.morpheus.application.quality.TaskQualityService;
import com.morpheus.application.query.ConstraintEvaluationQueryService;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.dsl.QueryExecutionService;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.RegisteredProjects;
import com.morpheus.application.store.RequirementPage;
import com.morpheus.application.store.RequirementPageCriteria;
import com.morpheus.application.store.RequirementPageOrder;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;
import com.morpheus.domain.temporal.TemporalState;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityLinkOrigin;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import com.morpheus.domain.traceability.TraceabilityResolutionState;
import com.morpheus.domain.version.EntityVersion;
import com.morpheus.domain.version.EntityVersionId;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import com.morpheus.store.memory.MemoryCompositionStateStore;
import com.morpheus.store.memory.MemoryExternalReferenceStore;
import com.morpheus.store.memory.MemoryPolicyPackStore;
import com.morpheus.store.memory.MemoryPortfolioStore;
import com.morpheus.store.memory.MemorySnapshotBusinessContentStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.memory.MemoryTraceabilityStore;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A governance evaluation costs the reads of the reports its rules share, not one report per rule (AUD-PRF-22): the
 * overrides of its scope are read once, and the quality report, the composition state, the business content, the
 * current requirements and the completeness of a change are each computed once, whatever the number of rules of the
 * pack that read them. The proof is a count over the ports, so it needs neither a clock nor SQLite.
 *
 * <p>Rules broken once to prove they hold, each change reverted before the next: reading the override of each rule
 * ({@code findOverride} in the loop of {@code evaluateVersion}) turns {@link #manyRulesReadTheOverridesOfTheScopeOnce}
 * red, naming the override reads it counted; assessing the quality report again for each quality rule turns
 * {@link #aPackOfQualityRulesComputesOneReport} and {@link #manyPacksOfQualityRulesComputeOneReport} red, each naming
 * the two read counts it compared; opening the transition evaluations of the snapshot again for each lifecycle guard
 * turns {@link #lifecycleGuardsOnOneChangeShareTheirInputs} and
 * {@link #lifecycleGuardsOnTwoChangesReadTheContentAndTheRequirementsOnce} red; reading the standing of a change again for
 * each lifecycle guard turns {@link #lifecycleGuardsOnOneAbsentChangeReadItsStandingOnce} red.</p>
 */
class PolicyEvaluationCostTest {
    /** Registered in every world, and never synchronized. */
    private static final ProjectSpecificationId UNPUBLISHED = ProjectSpecificationId.generate();
    private static final Instant T0 = Instant.parse("2026-12-17T08:00:00Z");
    private static final String ACTOR = "operator";
    private static final String BECAUSE = "accepted risk";
    private static final List<ChangeLifecycleState> TARGETS = Arrays.stream(ChangeLifecycleState.values())
            .filter(state -> state != ChangeLifecycleState.PROPOSED)
            .toList();

    /** Ratios first: the first rule of a pack reads the composition state too, so a pack of one is a fair baseline. */
    private static final List<PolicyRule.QualityMetric> QUALITY_METRICS = Stream.concat(
                    Stream.of(PolicyRule.QualityMetric.REQUIREMENT_COVERAGE_PERCENT,
                            PolicyRule.QualityMetric.TASK_COVERAGE_PERCENT),
                    Arrays.stream(PolicyRule.QualityMetric.values())
                            .filter(metric -> metric != PolicyRule.QualityMetric.REQUIREMENT_COVERAGE_PERCENT
                                    && metric != PolicyRule.QualityMetric.TASK_COVERAGE_PERCENT))
            .toList();

    private final World world = World.build();

    @Test
    void manyRulesReadTheOverridesOfTheScopeOnce() {
        PolicyPack.Version first = world.activePack(qualityRules(8));
        PolicyPack.Version second = world.activePack(qualityRules(8));
        world.override(first, first.rules().get(0), PolicyConfiguration.OverrideMode.FORCE_WARN);
        world.override(second, second.rules().get(1), PolicyConfiguration.OverrideMode.DISABLE);
        PolicyPack.Version inactive = world.pack(qualityRules(8));
        PolicyScope scope = world.scope();

        PolicyReads whole = world.measure(() -> world.evaluation().evaluate(scope));
        PolicyReads onePack = world.measure(() -> world.evaluation().evaluatePack(scope, first.packId()));
        PolicyReads dryRun = world.measure(
                () -> world.evaluation().dryRun(scope, inactive.packId(), inactive.versionId()));

        for (PolicyReads reads : List.of(whole, onePack, dryRun)) {
            assertEquals(1, reads.overrideLists(),
                    "the overrides of a scope must be listed once per evaluation, whatever its rules: " + reads);
            assertEquals(0, reads.overrideFinds(),
                    "no override may be read for one rule: " + reads);
            assertEquals(0, reads.writes(), "an evaluation persists nothing: " + reads);
        }
    }

    @Test
    void eachRuleReceivesItsOwnOverride() {
        List<PolicyRule> shared = failingBlockers(3);
        PolicyPack.Version first = world.activePack(shared);
        PolicyPack.Version second = world.activePack(shared);
        world.override(first, shared.get(0), PolicyConfiguration.OverrideMode.FORCE_WARN);
        world.override(second, shared.get(0), PolicyConfiguration.OverrideMode.DISABLE);

        PolicyEvaluation.Report inFirst = world.evaluation().evaluatePack(world.scope(), first.packId());
        PolicyEvaluation.Report inSecond = world.evaluation().evaluatePack(world.scope(), second.packId());

        PolicyEvaluation.RuleResult warned = result(inFirst, shared.get(0));
        PolicyEvaluation.RuleResult disabled = result(inSecond, shared.get(0));
        assertEquals(PolicyEvaluation.Decision.BLOCK, warned.originalDecision());
        assertEquals(PolicyEvaluation.Decision.WARN, warned.effectiveDecision());
        assertTrue(warned.reason().endsWith("; override=FORCE_WARN by " + ACTOR + " because " + BECAUSE),
                warned::reason);
        assertEquals(PolicyEvaluation.Decision.BLOCK, disabled.originalDecision());
        assertEquals(PolicyEvaluation.Decision.PASS, disabled.effectiveDecision());
        assertTrue(disabled.reason().endsWith("; override=DISABLE by " + ACTOR + " because " + BECAUSE),
                disabled::reason);
        for (PolicyRule untouched : shared.subList(1, shared.size())) {
            for (PolicyEvaluation.Report report : List.of(inFirst, inSecond)) {
                PolicyEvaluation.RuleResult result = result(report, untouched);
                assertEquals(PolicyEvaluation.Decision.BLOCK, result.effectiveDecision());
                assertTrue(result.appliedOverride().isEmpty(), "a rule without override reports none");
            }
        }
    }

    @Test
    void aPackOfQualityRulesComputesOneReport() {
        PolicyPack.Version one = world.activePack(qualityRules(1));
        PolicyPack.Version many = world.activePack(qualityRules(32));

        StoreReads alone = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), one.packId()));
        StoreReads shared = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), many.packId()));

        assertTrue(alone.contentReads() > 0 && alone.requirementReads() > 0 && alone.traceabilityReads() > 0
                        && alone.compositionReads() > 0,
                "the baseline reads the report: " + alone);
        assertEquals(alone, shared,
                "the reads of a pack of quality rules must not grow with its rules: " + alone
                        + " for one rule, " + shared + " for " + many.rules().size());
    }

    @Test
    void manyPacksOfQualityRulesComputeOneReport() {
        PolicyPack.Version one = world.activePack(qualityRules(1));
        StoreReads alone = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), one.packId()));
        for (int pack = 0; pack < 4; pack++) {
            world.activePack(qualityRules(16));
        }

        StoreReads shared = world.measureStores(() -> world.evaluation().evaluate(world.scope()));

        assertEquals(alone, shared,
                "the reads of a scope must not grow with its packs and rules: " + alone
                        + " for one rule, " + shared + " for five packs");
    }

    @Test
    void lifecycleGuardsOnOneChangeShareTheirInputs() {
        PolicyPack.Version one = world.activePack(List.of(guard(world.changeA(), TARGETS.get(0))));
        PolicyPack.Version every = world.activePack(TARGETS.stream().map(target -> guard(world.changeA(), target)).toList());

        StoreReads alone = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), one.packId()));
        StoreReads shared = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), every.packId()));

        assertEquals(1, shared.contentReads(),
                "the business content must be read once for " + TARGETS.size() + " guards: " + shared);
        assertEquals(1, shared.requirementReads(),
                "the current requirements must be listed once for " + TARGETS.size() + " guards: " + shared);
        assertTrue(alone.traceabilityReads() > 0, "the baseline reads the traceability of the change: " + alone);
        assertEquals(alone, shared,
                "the reads of guards on one change must not grow with their target states: " + alone
                        + " for one guard, " + shared + " for " + TARGETS.size());
    }

    @Test
    void lifecycleGuardsOnTwoChangesReadTheContentAndTheRequirementsOnce() {
        PolicyPack.Version onlyA = world.activePack(List.of(guard(world.changeA(), TARGETS.get(0))));
        PolicyPack.Version onlyB = world.activePack(List.of(guard(world.changeB(), TARGETS.get(0))));
        StoreReads a = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), onlyA.packId()));
        StoreReads b = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), onlyB.packId()));
        List<PolicyRule> guards = new ArrayList<>();
        for (ChangeLifecycleState target : TARGETS) {
            guards.add(guard(world.changeA(), target));
            guards.add(guard(world.changeB(), target));
        }
        PolicyPack.Version both = world.activePack(guards);

        StoreReads shared = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), both.packId()));

        assertEquals(1, shared.contentReads(), "the business content is read once for two changes: " + shared);
        assertEquals(1, shared.requirementReads(), "the current requirements are listed once for two changes: " + shared);
        assertEquals(a.traceabilityReads() + b.traceabilityReads(), shared.traceabilityReads(),
                "the traceability is read once per change: " + a + " and " + b + " alone, " + shared + " together");
    }

    @Test
    void lifecycleGuardsOnOneAbsentChangeReadItsStandingOnce() {
        ChangeId absent = ChangeId.generate();
        PolicyPack.Version every = world.activePack(TARGETS.stream().map(target -> guard(absent, target)).toList());
        world.content.standingReads.set(0);

        StoreReads reads = world.measureStores(() -> world.evaluation().evaluatePack(world.scope(), every.packId()));

        assertEquals(1, world.content.standingReads.get(),
                "the standing of a change is read once for " + TARGETS.size() + " guards");
        assertEquals(1, reads.contentReads(), "the business content is read once: " + reads);
        assertEquals(0, reads.requirementReads() + reads.traceabilityReads(),
                "a change that is not evaluated reads neither requirements nor traceability: " + reads);
    }

    @Test
    void everyRuleOfASharedPackReportsWhatItReportsAlone() {
        List<PolicyRule> rules = new ArrayList<>(qualityRules(16));
        rules.add(guard(world.changeA(), ChangeLifecycleState.SPECIFIED));
        rules.add(guard(world.changeA(), ChangeLifecycleState.ABANDONED));
        rules.add(guard(world.changeB(), ChangeLifecycleState.DESIGNED));
        PolicyPack.Version together = world.activePack(rules);

        PolicyEvaluation.Report shared = world.evaluation().evaluatePack(world.scope(), together.packId());

        assertEquals(rules.size(), shared.rules().size());
        for (PolicyRule rule : rules) {
            PolicyPack.Version alone = world.activePack(List.of(rule));
            PolicyEvaluation.Report report = world.evaluation().evaluatePack(world.scope(), alone.packId());
            assertEquals(result(report, rule), result(shared, rule),
                    "rule " + rule.description() + " must report the same decision, value, reason and evidence"
                            + " in a shared pack and alone");
        }
        assertTrue(shared.rules().stream().anyMatch(result -> result.observedValue().isPresent()),
                "the equality is proven on rules that observe a value");
        assertTrue(shared.rules().stream().anyMatch(result -> result.kind() == PolicyRule.Kind.LIFECYCLE_GUARD
                        && !result.evidence().isEmpty()),
                "the equality is proven on a guard that carries evidence");
    }

    @Test
    void aProjectWithoutAnActiveSnapshotStaysUnknownForQualityAndLifecycleRules() {
        PolicyScope unpublished = new PolicyScope.Project(UNPUBLISHED);
        List<PolicyRule> rules = new ArrayList<>(qualityRules(4));
        rules.add(guard(ChangeId.generate(), ChangeLifecycleState.SPECIFIED));
        rules.add(guard(ChangeId.generate(), ChangeLifecycleState.DESIGNED));
        PolicyPack.Version version = world.activePack(unpublished, rules);

        PolicyEvaluation.Report pack = world.evaluation().evaluatePack(unpublished, version.packId());
        PolicyEvaluation.GovernanceReport governance = world.evaluation().evaluate(unpublished);

        assertEquals(PolicyEvaluation.Decision.UNKNOWN, pack.decision());
        assertEquals(PolicyEvaluation.Decision.UNKNOWN, governance.decision());
        for (PolicyEvaluation.RuleResult result : pack.rules()) {
            assertEquals(PolicyEvaluation.Decision.UNKNOWN, result.effectiveDecision(), result.reason());
            assertEquals(PolicyEvaluation.Applicability.UNKNOWN, result.applicability());
            assertEquals(result.kind() == PolicyRule.Kind.QUALITY_THRESHOLD
                            ? "no ACTIVE snapshot is available for quality evaluation"
                            : "no ACTIVE snapshot is available for lifecycle evaluation",
                    result.reason());
        }
    }

    @Test
    void aPortfolioScopeStillDoesNotApplyToQualityAndLifecycleRules() {
        PolicyScope portfolio = new PolicyScope.Portfolio(PortfolioId.generate());
        List<PolicyRule> rules = new ArrayList<>(qualityRules(2));
        rules.add(guard(world.changeA(), ChangeLifecycleState.SPECIFIED));
        PolicyPack.Version version = world.activePack(portfolio, rules);

        PolicyEvaluation.Report report = world.evaluation().evaluatePack(portfolio, version.packId());

        assertEquals(PolicyEvaluation.Decision.PASS, report.decision());
        for (PolicyEvaluation.RuleResult result : report.rules()) {
            assertEquals(PolicyEvaluation.Applicability.NOT_APPLICABLE, result.applicability(), result.reason());
        }
    }

    private static PolicyEvaluation.RuleResult result(PolicyEvaluation.Report report, PolicyRule rule) {
        return report.rules().stream()
                .filter(result -> result.ruleId().equals(rule.id()))
                .findFirst()
                .orElseThrow();
    }

    private static List<PolicyRule> qualityRules(int count) {
        List<PolicyRule.QualityMetric> metrics = QUALITY_METRICS;
        List<PolicyRule> rules = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            PolicyRule.QualityMetric metric = metrics.get(index % metrics.size());
            rules.add(new PolicyRule(
                    PolicyIds.RuleId.generate(), "Quality threshold " + index + " on " + metric,
                    PolicyRule.Kind.QUALITY_THRESHOLD, PolicyRule.Severity.WARNING,
                    new PolicyRule.QualityThreshold(metric, PolicyRule.Comparison.GTE, index)));
        }
        return rules;
    }

    private static List<PolicyRule> failingBlockers(int count) {
        List<PolicyRule> rules = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            rules.add(new PolicyRule(
                    PolicyIds.RuleId.generate(), "Blocker " + index, PolicyRule.Kind.QUALITY_THRESHOLD,
                    PolicyRule.Severity.BLOCKER,
                    new PolicyRule.QualityThreshold(
                            PolicyRule.QualityMetric.FINDINGS, PolicyRule.Comparison.GTE, 100_000)));
        }
        return rules;
    }

    private static PolicyRule guard(ChangeId changeId, ChangeLifecycleState target) {
        return new PolicyRule(
                PolicyIds.RuleId.generate(), "Guard " + changeId + " to " + target, PolicyRule.Kind.LIFECYCLE_GUARD,
                PolicyRule.Severity.BLOCKER,
                new PolicyRule.LifecycleGuard(changeId, ChangeLifecycleState.PROPOSED, target));
    }

    private record StoreReads(int contentReads, int requirementReads, int traceabilityReads, int compositionReads) {
        @Override
        public String toString() {
            return "content=" + contentReads + ", requirements=" + requirementReads
                    + ", traceability=" + traceabilityReads + ", composition=" + compositionReads;
        }
    }

    private record PolicyReads(int overrideLists, int overrideFinds, int writes) {
        @Override
        public String toString() {
            return "overrideLists=" + overrideLists + ", overrideFinds=" + overrideFinds + ", writes=" + writes;
        }
    }

    private static final class World {
        private final ProjectSpecificationId projectId;
        private final ChangeId changeA;
        private final ChangeId changeB;
        private final PolicyPackService packs;
        private final PolicyEvaluationService evaluation;
        private final CountingContentStore content;
        private final CountingRequirementStore requirements;
        private final CountingTraceabilityStore traceability;
        private final CountingCompositionStore compositions;
        private final CountingPolicyStore policies;

        private World(
                ProjectSpecificationId projectId,
                ChangeId changeA,
                ChangeId changeB,
                PolicyPackService packs,
                PolicyEvaluationService evaluation,
                CountingContentStore content,
                CountingRequirementStore requirements,
                CountingTraceabilityStore traceability,
                CountingCompositionStore compositions,
                CountingPolicyStore policies) {
            this.projectId = projectId;
            this.changeA = changeA;
            this.changeB = changeB;
            this.packs = packs;
            this.evaluation = evaluation;
            this.content = content;
            this.requirements = requirements;
            this.traceability = traceability;
            this.compositions = compositions;
            this.policies = policies;
        }

        static World build() {
            var core = new MemorySpecificationKnowledgeStore();
            var memoryContent = new MemorySnapshotBusinessContentStore(core, core);
            var memoryTraceability = new MemoryTraceabilityStore(core);
            var externalReferences = new MemoryExternalReferenceStore(core);
            ProjectSpecificationId projectId = ProjectSpecificationId.generate();
            KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
            SpecificationVersionId versionId = SpecificationVersionId.generate();
            SpecificationId specificationId = SpecificationId.generate();
            EvidenceId evidenceId = EvidenceId.generate();
            Provenance provenance = new Provenance(
                    new ProviderId("prf-22-test"), Optional.of("1"), SourceLocator.file("specs/core.md"),
                    Optional.of("PRF-22"), Optional.of("revision-1"), evidenceId);

            core.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-prf-22"), new ProviderId("openspec")));
            core.putProject(new ProjectStoreEntry(UNPUBLISHED, SourceLocator.file("workspace-unpublished"), new ProviderId("openspec")));
            core.putSpecificationVersion(new SpecificationVersion(
                    versionId, projectId, Optional.of(1L), Optional.of("provider-v1"), Optional.of("revision-1"), T0,
                    Optional.empty()));
            core.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.READY, Optional.of("revision-1"),
                    T0));
            core.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(snapshotId, versionId));

            ChangeId changeA = ChangeId.generate();
            ChangeId changeB = ChangeId.generate();
            List<ChangeProposal> changes = new ArrayList<>();
            List<ImplementationTask> tasks = new ArrayList<>();
            List<Constraint> constraints = new ArrayList<>();
            for (ChangeId changeId : List.of(changeA, changeB)) {
                String key = changeId.equals(changeA) ? "A" : "B";
                changes.add(ChangeProposal.notArchived(
                        changeId, projectId, Optional.of("CHG-PRF-22-" + key), "Change " + key, "Governed change",
                        List.of("requirements"), List.of(), List.of(), provenance));
                tasks.add(new ImplementationTask(
                        TaskId.generate(), changeId, Optional.of("TASK-PRF-22-" + key), "Count the reads", false,
                        provenance));
                constraints.add(Constraint.withUnknownSemantics(
                        ConstraintId.generate(), changeId, "Preserve auditability " + key, provenance));
                RequirementId requirementId = RequirementId.generate();
                requirement(core, snapshotId, versionId, specificationId, requirementId, provenance);
                memoryTraceability.putLink(snapshotId, link(
                        changeId, TraceabilityRelationType.AFFECTS, TraceabilityEntityKind.REQUIREMENT,
                        requirementId.value(), TraceabilityResolutionState.RESOLVED, evidenceId));
                memoryTraceability.putLink(snapshotId, link(
                        changeId, TraceabilityRelationType.LINKS_TO_TEST, TraceabilityEntityKind.EXTERNAL_REFERENCE,
                        DomainIdentity.generate(), TraceabilityResolutionState.UNRESOLVED, evidenceId));
            }
            memoryContent.putSnapshotContent(new SnapshotBusinessContent(
                    snapshotId, versionId,
                    List.of(new Specification(
                            specificationId, projectId, "prf-22", "PRF-22", Optional.empty(), provenance)),
                    List.of(), changes, constraints, List.of(), tasks, List.of(),
                    List.of(new Evidence(evidenceId, SourceLocator.file("specs/core.md"), Optional.empty(),
                            Optional.of("sha256:prf-22"))),
                            0, RequirementHistory.none()));
            core.activateSnapshot(snapshotId, Optional.empty());

            var content = new CountingContentStore(memoryContent);
            var requirements = new CountingRequirementStore(core);
            var traceability = new CountingTraceabilityStore(memoryTraceability);
            var compositions = new CountingCompositionStore(new MemoryCompositionStateStore(core));
            var memoryPolicies = new MemoryPolicyPackStore();
            var policies = new CountingPolicyStore(memoryPolicies);
            QualityReportService quality = new QualityReportService(
                    core,
                    new RequirementQualityService(core, requirements, traceability),
                    new TaskQualityService(core, content, requirements, traceability),
                    new AcceptanceQualityService(core, content),
                    new ChangeCompletenessService(core, content, requirements, traceability),
                    new DecisionReferenceQualityService(core, content, requirements, traceability, externalReferences));
            var resolver = new DefaultPolicyFactResolver(
                    new ConstraintEvaluationQueryService(core, content),
                    new ChangeTransitionEvaluationService(core, content, requirements, traceability),
                    quality,
                    new QueryExecutionService(core, requirements, content, new MemoryPortfolioStore()),
                    new CompositionQueryService(core, content, compositions));
            return new World(
                    projectId, changeA, changeB, new PolicyPackService(memoryPolicies),
                    new PolicyEvaluationService(policies, resolver, new RegisteredProjects(core)),
                    content, requirements, traceability, compositions, policies);
        }

        private static void requirement(
                MemorySpecificationKnowledgeStore core,
                KnowledgeSnapshotId snapshotId,
                SpecificationVersionId versionId,
                SpecificationId specificationId,
                RequirementId requirementId,
                Provenance provenance) {
            Requirement requirement = new Requirement(
                    requirementId, specificationId, Optional.of("REQ-" + requirementId), "Requirement",
                    "Requirement statement", provenance);
            core.putRequirementVersion(new RequirementVersionRecord(
                    snapshotId,
                    new EntityVersion<>(
                            EntityVersionId.generate(), requirementId.value(), versionId, TemporalState.CURRENT,
                            requirement)));
        }

        private static TraceabilityLink link(
                ChangeId changeId,
                TraceabilityRelationType relation,
                TraceabilityEntityKind targetKind,
                DomainIdentity target,
                TraceabilityResolutionState resolution,
                EvidenceId evidenceId) {
            return new TraceabilityLink(
                    TraceabilityLinkId.generate(),
                    new TraceabilityEntityRef(TraceabilityEntityKind.CHANGE, changeId.value()),
                    relation,
                    new TraceabilityEntityRef(targetKind, target),
                    TraceabilityLinkOrigin.EXPLICIT,
                    resolution,
                    Optional.empty(),
                    Set.of(evidenceId),
                    T0);
        }

        PolicyScope scope() {
            return new PolicyScope.Project(projectId);
        }

        ChangeId changeA() {
            return changeA;
        }

        ChangeId changeB() {
            return changeB;
        }

        PolicyEvaluationService evaluation() {
            return evaluation;
        }

        PolicyPack.Version pack(List<PolicyRule> rules) {
            PolicyPack.Definition definition = packs.create("pack", rules, ACTOR, BECAUSE);
            return packs.versions(definition.id()).get(0);
        }

        PolicyPack.Version activePack(List<PolicyRule> rules) {
            return activePack(scope(), rules);
        }

        PolicyPack.Version activePack(PolicyScope scope, List<PolicyRule> rules) {
            PolicyPack.Version version = pack(rules);
            packs.activate(scope, version.packId(), version.versionId(), 0, ACTOR, BECAUSE);
            return version;
        }

        void override(PolicyPack.Version version, PolicyRule rule, PolicyConfiguration.OverrideMode mode) {
            packs.putOverride(scope(), version.packId(), rule.id(), mode, 0, ACTOR, BECAUSE);
        }

        PolicyReads measure(Runnable evaluation) {
            policies.reset();
            evaluation.run();
            return policies.reads();
        }

        StoreReads measureStores(Runnable evaluation) {
            content.reads.set(0);
            requirements.reads.set(0);
            traceability.reads.set(0);
            compositions.reads.set(0);
            evaluation.run();
            return new StoreReads(
                    content.reads.get(), requirements.reads.get(), traceability.reads.get(), compositions.reads.get());
        }
    }

    private static final class CountingPolicyStore implements PolicyPackStore {
        private final PolicyPackStore delegate;
        private final AtomicInteger overrideLists = new AtomicInteger();
        private final AtomicInteger overrideFinds = new AtomicInteger();
        private final AtomicInteger writes = new AtomicInteger();

        private CountingPolicyStore(PolicyPackStore delegate) {
            this.delegate = delegate;
        }

        void reset() {
            overrideLists.set(0);
            overrideFinds.set(0);
            writes.set(0);
        }

        PolicyReads reads() {
            return new PolicyReads(overrideLists.get(), overrideFinds.get(), writes.get());
        }

        @Override
        public void create(
                PolicyPack.Definition definition,
                PolicyPack.Version initialVersion,
                PolicyConfiguration.AuditRecord audit) {
            writes.incrementAndGet();
            delegate.create(definition, initialVersion, audit);
        }

        @Override
        public Optional<PolicyPack.Definition> findDefinition(PolicyIds.PackId id) {
            return delegate.findDefinition(id);
        }

        @Override
        public List<PolicyPack.Definition> listDefinitions() {
            return delegate.listDefinitions();
        }

        @Override
        public Optional<PolicyPack.Version> findVersion(PolicyIds.PackId packId, PolicyIds.VersionId versionId) {
            return delegate.findVersion(packId, versionId);
        }

        @Override
        public List<PolicyPack.Version> listVersions(PolicyIds.PackId packId) {
            return delegate.listVersions(packId);
        }

        @Override
        public PolicyPack.Definition compareAndSetDefinition(
                PolicyIds.PackId packId,
                long expectedRevision,
                PolicyPack.Definition replacement,
                PolicyPack.Version newVersion,
                PolicyConfiguration.AuditRecord audit) {
            writes.incrementAndGet();
            return delegate.compareAndSetDefinition(packId, expectedRevision, replacement, newVersion, audit);
        }

        @Override
        public Optional<PolicyConfiguration.Activation> findActivation(PolicyScope scope, PolicyIds.PackId packId) {
            return delegate.findActivation(scope, packId);
        }

        @Override
        public List<PolicyConfiguration.Activation> listActivations(PolicyScope scope) {
            return delegate.listActivations(scope);
        }

        @Override
        public PolicyConfiguration.Activation compareAndSetActivation(
                PolicyScope scope,
                PolicyIds.PackId packId,
                long expectedRevision,
                PolicyConfiguration.Activation replacement,
                PolicyConfiguration.AuditRecord audit) {
            writes.incrementAndGet();
            return delegate.compareAndSetActivation(scope, packId, expectedRevision, replacement, audit);
        }

        @Override
        public void removeActivation(
                PolicyScope scope,
                PolicyIds.PackId packId,
                long expectedRevision,
                PolicyConfiguration.AuditRecord audit) {
            writes.incrementAndGet();
            delegate.removeActivation(scope, packId, expectedRevision, audit);
        }

        @Override
        public Optional<PolicyConfiguration.Override> findOverride(
                PolicyScope scope, PolicyIds.PackId packId, PolicyIds.RuleId ruleId) {
            overrideFinds.incrementAndGet();
            return delegate.findOverride(scope, packId, ruleId);
        }

        @Override
        public List<PolicyConfiguration.Override> listOverrides(PolicyScope scope) {
            overrideLists.incrementAndGet();
            return delegate.listOverrides(scope);
        }

        @Override
        public PolicyConfiguration.Override compareAndSetOverride(
                PolicyScope scope,
                PolicyIds.PackId packId,
                PolicyIds.RuleId ruleId,
                long expectedRevision,
                PolicyConfiguration.Override replacement,
                PolicyConfiguration.AuditRecord audit) {
            writes.incrementAndGet();
            return delegate.compareAndSetOverride(scope, packId, ruleId, expectedRevision, replacement, audit);
        }

        @Override
        public void removeOverride(
                PolicyScope scope,
                PolicyIds.PackId packId,
                PolicyIds.RuleId ruleId,
                long expectedRevision,
                PolicyConfiguration.AuditRecord audit) {
            writes.incrementAndGet();
            delegate.removeOverride(scope, packId, ruleId, expectedRevision, audit);
        }

        @Override
        public PolicyAuditPage listAudit(PolicyIds.PackId packId, PageRequest pageRequest) {
            return delegate.listAudit(packId, pageRequest);
        }
    }

    private static final class CountingCompositionStore implements CompositionStateStore {
        private final CompositionStateStore delegate;
        private final AtomicInteger reads = new AtomicInteger();

        private CountingCompositionStore(CompositionStateStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public void save(CompositionSnapshotState state) {
            delegate.save(state);
        }

        @Override
        public Optional<CompositionSnapshotState> find(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.find(snapshotId);
        }
    }

    private static final class CountingContentStore implements SnapshotBusinessContentStore {
        private final SnapshotBusinessContentStore delegate;
        private final AtomicInteger reads = new AtomicInteger();
        private final AtomicInteger standingReads = new AtomicInteger();

        private CountingContentStore(SnapshotBusinessContentStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public void putSnapshotContent(SnapshotBusinessContent content) {
            delegate.putSnapshotContent(content);
        }

        @Override
        public Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.findSnapshotContent(snapshotId);
        }

        @Override
        public NamedChangeStanding standingOf(KnowledgeSnapshotId snapshotId, ChangeId changeId) {
            standingReads.incrementAndGet();
            return delegate.standingOf(snapshotId, changeId);
        }
    }

    private static final class CountingRequirementStore implements VersionedRequirementStore {
        private final VersionedRequirementStore delegate;
        private final AtomicInteger reads = new AtomicInteger();

        private CountingRequirementStore(VersionedRequirementStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public void putSpecificationVersion(SpecificationVersion version) {
            delegate.putSpecificationVersion(version);
        }

        @Override
        public Optional<SpecificationVersion> findSpecificationVersion(SpecificationVersionId versionId) {
            return delegate.findSpecificationVersion(versionId);
        }

        @Override
        public void bindSnapshotVersion(SnapshotSpecificationVersionBinding binding) {
            delegate.bindSnapshotVersion(binding);
        }

        @Override
        public Optional<SnapshotSpecificationVersionBinding> findSnapshotVersion(KnowledgeSnapshotId snapshotId) {
            return delegate.findSnapshotVersion(snapshotId);
        }

        @Override
        public void putRequirementVersion(RequirementVersionRecord record) {
            delegate.putRequirementVersion(record);
        }

        @Override
        public Optional<RequirementVersionRecord> findRequirementVersion(EntityVersionId entityVersionId) {
            reads.incrementAndGet();
            return delegate.findRequirementVersion(entityVersionId);
        }

        @Override
        public List<RequirementVersionRecord> listRequirementVersions(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.listRequirementVersions(snapshotId);
        }

        @Override
        public List<RequirementVersionRecord> listCurrentRequirementVersions(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.listCurrentRequirementVersions(snapshotId);
        }

        @Override
        public List<RequirementVersionRecord> listCurrentRequirementVersions(
                KnowledgeSnapshotId snapshotId, int limit) {
            reads.incrementAndGet();
            return delegate.listCurrentRequirementVersions(snapshotId, limit);
        }

        @Override
        public RequirementPage pageCurrentRequirementVersions(
                KnowledgeSnapshotId snapshotId,
                RequirementPageCriteria criteria,
                RequirementPageOrder order,
                int offset,
                int limit) {
            reads.incrementAndGet();
            return delegate.pageCurrentRequirementVersions(snapshotId, criteria, order, offset, limit);
        }

        @Override
        public int countCurrentRequirementVersions(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.countCurrentRequirementVersions(snapshotId);
        }

        @Override
        public Optional<RequirementVersionRecord> currentRequirement(
                KnowledgeSnapshotId snapshotId, DomainIdentity entityIdentity) {
            reads.incrementAndGet();
            return delegate.currentRequirement(snapshotId, entityIdentity);
        }
    }

    private static final class CountingTraceabilityStore implements TraceabilityStore {
        private final TraceabilityStore delegate;
        private final AtomicInteger reads = new AtomicInteger();

        private CountingTraceabilityStore(TraceabilityStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public SortedSet<DomainIdentity> identitiesWithAnyLink(KnowledgeSnapshotId snapshotId, TraceabilityEntityKind kind) {
            reads.incrementAndGet();
            return delegate.identitiesWithAnyLink(snapshotId, kind);
        }

        @Override
        public List<TraceabilityLink> linksBetweenKinds(
                KnowledgeSnapshotId snapshotId,
                Set<TraceabilityEntityKind> sourceKinds,
                Set<TraceabilityRelationType> relationTypes,
                Set<TraceabilityEntityKind> targetKinds) {
            reads.incrementAndGet();
            return delegate.linksBetweenKinds(snapshotId, sourceKinds, relationTypes, targetKinds);
        }

        @Override
        public void putLink(KnowledgeSnapshotId snapshotId, TraceabilityLink link) {
            delegate.putLink(snapshotId, link);
        }

        @Override
        public void putLinks(KnowledgeSnapshotId snapshotId, List<TraceabilityLink> links) {
            delegate.putLinks(snapshotId, links);
        }

        @Override
        public Optional<TraceabilityLink> findLink(KnowledgeSnapshotId snapshotId, TraceabilityLinkId linkId) {
            reads.incrementAndGet();
            return delegate.findLink(snapshotId, linkId);
        }

        @Override
        public List<TraceabilityLink> outgoing(
                KnowledgeSnapshotId snapshotId, TraceabilityEntityRef source, Set<TraceabilityRelationType> types) {
            reads.incrementAndGet();
            return delegate.outgoing(snapshotId, source, types);
        }

        @Override
        public List<TraceabilityLink> incoming(
                KnowledgeSnapshotId snapshotId, TraceabilityEntityRef target, Set<TraceabilityRelationType> types) {
            reads.incrementAndGet();
            return delegate.incoming(snapshotId, target, types);
        }
    }
}
