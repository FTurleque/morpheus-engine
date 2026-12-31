package com.morpheus.application.policy;

import com.morpheus.application.store.EntityNotFoundException;
import com.morpheus.application.store.EntityStateException;
import com.morpheus.application.store.RegisteredProjects;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/** Deterministic read-only M25 governance evaluator. Evaluation and dry-run never perform mutation. */
public final class PolicyEvaluationService {
    private final PolicyPackStore store;
    private final PolicyFactResolver facts;
    private final RegisteredProjects projects;

    public PolicyEvaluationService(PolicyPackStore store, PolicyFactResolver facts, RegisteredProjects projects) {
        this.store = Objects.requireNonNull(store, "store");
        this.facts = Objects.requireNonNull(facts, "facts");
        this.projects = Objects.requireNonNull(projects, "projects");
    }

    public PolicyEvaluation.GovernanceReport evaluate(PolicyScope scope) {
        requireScope(scope);
        List<PolicyConfiguration.Activation> activations = store.listActivations(scope).stream().sorted().toList();
        if (activations.size() > PolicyBudgets.MAX_ACTIVE_PACKS_PER_SCOPE) {
            throw new IllegalStateException("persisted active policy packs exceed configured budget");
        }
        int totalRules = activations.stream()
                .map(activation -> requireVersion(activation.packId(), activation.versionId()))
                .mapToInt(version -> version.rules().size())
                .sum();
        if (totalRules > PolicyBudgets.MAX_DRY_RUN_EVALUATIONS) {
            throw new IllegalArgumentException(
                    "policy evaluation exceeds rule budget: " + PolicyBudgets.MAX_DRY_RUN_EVALUATIONS);
        }
        Evaluation evaluation = new Evaluation(scope);
        List<PolicyEvaluation.Report> reports = activations.stream()
                .map(activation -> evaluateVersion(
                        evaluation, requireVersion(activation.packId(), activation.versionId()), false))
                .sorted()
                .toList();
        return new PolicyEvaluation.GovernanceReport(scope, reports, aggregateReports(reports));
    }

    public PolicyEvaluation.Report evaluatePack(PolicyScope scope, PolicyIds.PackId packId) {
        requireScope(scope);
        PolicyConfiguration.Activation activation = store.findActivation(scope, packId)
                .orElseThrow(() -> new EntityStateException("policy pack is not active in scope: " + packId));
        return evaluateVersion(new Evaluation(scope), requireVersion(packId, activation.versionId()), false);
    }

    public PolicyEvaluation.Report dryRun(
            PolicyScope scope,
            PolicyIds.PackId packId,
            PolicyIds.VersionId versionId) {
        requireScope(scope);
        PolicyPack.Version version = requireVersion(packId, versionId);
        if (version.rules().size() > PolicyBudgets.MAX_DRY_RUN_EVALUATIONS) {
            throw new IllegalArgumentException(
                    "dry-run exceeds rule budget: " + PolicyBudgets.MAX_DRY_RUN_EVALUATIONS);
        }
        return evaluateVersion(new Evaluation(scope), version, true);
    }

    /**
     * No rule is evaluated for a project that does not exist: a scope without an active pack would read as PASS. A project
     * that published nothing exists, and its rules say what they could not observe.
     */
    private void requireScope(PolicyScope scope) {
        if (scope instanceof PolicyScope.Project project) {
            projects.requireProject(project.projectId());
        }
    }

    private PolicyEvaluation.Report evaluateVersion(
            Evaluation evaluation,
            PolicyPack.Version version,
            boolean dryRun) {
        List<PolicyEvaluation.RuleResult> results = new ArrayList<>(version.rules().size());
        for (PolicyRule rule : version.rules()) {
            PolicyEvaluation.Fact fact = evaluation.facts.resolve(evaluation.scope, rule);
            PolicyEvaluation.Decision original = sourceDecision(rule, fact);
            Optional<PolicyConfiguration.Override> override = evaluation.override(version.packId(), rule.id());
            PolicyEvaluation.Decision effective = applyOverride(original, override);
            String reason = fact.reason();
            if (override.isPresent()) {
                PolicyConfiguration.Override applied = override.orElseThrow();
                reason = reason + "; override=" + applied.mode() + " by " + applied.actor()
                        + " because " + applied.reason();
            }
            results.add(new PolicyEvaluation.RuleResult(
                    rule.id(),
                    rule.kind(),
                    rule.severity(),
                    fact.applicability(),
                    original,
                    effective,
                    reason,
                    override,
                    fact.observedValue(),
                    fact.evidence()));
        }
        List<PolicyEvaluation.RuleResult> ordered = results.stream().sorted().toList();
        return new PolicyEvaluation.Report(
                evaluation.scope,
                version.packId(),
                version.versionId(),
                version.versionNumber(),
                dryRun,
                aggregateRules(ordered),
                ordered);
    }

    /**
     * What one public call reads once and shares between its rules: the fact resolver's session and the overrides of
     * its scope, listed when the first rule asks for one. It ends with the call.
     */
    private final class Evaluation {
        private final PolicyScope scope;
        private final PolicyFactResolver facts = PolicyEvaluationService.this.facts.forOneEvaluation();
        private Map<PolicyIds.PackId, Map<PolicyIds.RuleId, PolicyConfiguration.Override>> overrides;

        private Evaluation(PolicyScope scope) {
            this.scope = Objects.requireNonNull(scope, "scope");
        }

        private Optional<PolicyConfiguration.Override> override(PolicyIds.PackId packId, PolicyIds.RuleId ruleId) {
            if (overrides == null) {
                overrides = new TreeMap<>();
                for (PolicyConfiguration.Override stored : store.listOverrides(scope)) {
                    overrides.computeIfAbsent(stored.packId(), pack -> new TreeMap<>()).put(stored.ruleId(), stored);
                }
            }
            return Optional.ofNullable(overrides.getOrDefault(packId, Map.of()).get(ruleId));
        }
    }

    private PolicyPack.Version requireVersion(PolicyIds.PackId packId, PolicyIds.VersionId versionId) {
        return store.findVersion(packId, versionId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "unknown policy pack version: " + packId + "/" + versionId));
    }

    private PolicyEvaluation.Decision sourceDecision(PolicyRule rule, PolicyEvaluation.Fact fact) {
        return switch (fact.state()) {
            case PASS, NOT_APPLICABLE -> PolicyEvaluation.Decision.PASS;
            case UNKNOWN -> PolicyEvaluation.Decision.UNKNOWN;
            case FAIL -> rule.severity() == PolicyRule.Severity.BLOCKER
                    ? PolicyEvaluation.Decision.BLOCK
                    : PolicyEvaluation.Decision.WARN;
        };
    }

    private PolicyEvaluation.Decision applyOverride(
            PolicyEvaluation.Decision original,
            Optional<PolicyConfiguration.Override> override) {
        if (override.isEmpty()) {
            return original;
        }
        return switch (override.orElseThrow().mode()) {
            case DISABLE -> PolicyEvaluation.Decision.PASS;
            case FORCE_WARN -> PolicyEvaluation.Decision.WARN;
            case FORCE_BLOCK -> PolicyEvaluation.Decision.BLOCK;
        };
    }

    private PolicyEvaluation.Decision aggregateRules(List<PolicyEvaluation.RuleResult> rules) {
        if (rules.stream().anyMatch(rule -> rule.effectiveDecision() == PolicyEvaluation.Decision.BLOCK)) {
            return PolicyEvaluation.Decision.BLOCK;
        }
        if (rules.stream().anyMatch(rule -> rule.effectiveDecision() == PolicyEvaluation.Decision.UNKNOWN)) {
            return PolicyEvaluation.Decision.UNKNOWN;
        }
        if (rules.stream().anyMatch(rule -> rule.effectiveDecision() == PolicyEvaluation.Decision.WARN)) {
            return PolicyEvaluation.Decision.WARN;
        }
        return PolicyEvaluation.Decision.PASS;
    }

    private PolicyEvaluation.Decision aggregateReports(List<PolicyEvaluation.Report> reports) {
        if (reports.stream().anyMatch(report -> report.decision() == PolicyEvaluation.Decision.BLOCK)) {
            return PolicyEvaluation.Decision.BLOCK;
        }
        if (reports.stream().anyMatch(report -> report.decision() == PolicyEvaluation.Decision.UNKNOWN)) {
            return PolicyEvaluation.Decision.UNKNOWN;
        }
        if (reports.stream().anyMatch(report -> report.decision() == PolicyEvaluation.Decision.WARN)) {
            return PolicyEvaluation.Decision.WARN;
        }
        return PolicyEvaluation.Decision.PASS;
    }
}