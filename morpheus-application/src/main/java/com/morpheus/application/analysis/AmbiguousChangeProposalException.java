package com.morpheus.application.analysis;

import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.requirement.RequirementDelta;

import java.util.List;
import java.util.stream.Collectors;

/**
 * The change writes one requirement in more than one delta, so it proposes no single state of it to analyze. The
 * request is right and the workspace has to change: it is a refusal of state, which names the requirement by its key,
 * the one name a reader finds in the source.
 */
public final class AmbiguousChangeProposalException extends IllegalStateException {
    private static final long serialVersionUID = 1L;

    AmbiguousChangeProposalException(ChangeId changeId, List<RequirementDelta> deltasOfOneRequirement) {
        super("change " + changeId + " has more than one delta for the requirement "
                + nameOf(deltasOfOneRequirement.getFirst()) + deltasOfOneRequirement.stream()
                        .map(RequirementDelta::kind).sorted().map(Enum::name)
                        .collect(Collectors.joining(", ", " (", ")"))
                + "; write one");
    }

    static String nameOf(RequirementDelta delta) {
        return delta.key().orElseGet(() -> delta.requirementId().toString());
    }
}
