package com.morpheus.application.policy;

/** Read-only bridge from declarative policy rules to already-owned MORPHEUS facts. */
@FunctionalInterface
public interface PolicyFactResolver {
    PolicyEvaluation.Fact resolve(PolicyScope scope, PolicyRule rule);

    /**
     * The resolver one evaluation asks all its facts of. An implementation that reads reports the rules of an
     * evaluation share keeps them for the evaluation and answers every rule from them; the default has nothing to
     * share and answers for itself. What it keeps ends with the evaluation: nothing survives to the next one.
     */
    default PolicyFactResolver forOneEvaluation() {
        return this;
    }
}