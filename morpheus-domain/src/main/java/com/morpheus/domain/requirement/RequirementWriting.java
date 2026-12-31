package com.morpheus.domain.requirement;

import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.source.SourceLocator;

import java.util.Objects;
import java.util.Optional;

/**
 * One requirement an archived change declares to have written: a value of the change, without identity, statement or
 * scenario of its own, whose provenance is the one of the change. It says nothing of whether the change was applied.
 * {@code ordinal} is its place among the writings of its change. A renaming, and it alone, carries the identity and the
 * title it renames.
 */
public record RequirementWriting(
        ChangeId changeId,
        int ordinal,
        RequirementWritingKind kind,
        RequirementId requirementId,
        Optional<RequirementId> previousRequirementId,
        Optional<String> previousTitle,
        String title,
        SourceLocator source) {

    public RequirementWriting {
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(requirementId, "requirementId");
        Objects.requireNonNull(source, "source");
        previousRequirementId = Objects.requireNonNull(previousRequirementId, "previousRequirementId");
        previousTitle = Objects.requireNonNull(previousTitle, "previousTitle").map(value -> requireText(value, "previousTitle"));
        title = requireText(title, "title");
        if (ordinal < 0) {
            throw new IllegalArgumentException("ordinal must be >= 0");
        }
        boolean renaming = kind == RequirementWritingKind.RENAMED;
        if (previousRequirementId.isPresent() != renaming || previousTitle.isPresent() != renaming) {
            throw new IllegalArgumentException(
                    "a requirement writing carries a former identity and title if and only if it renames: " + kind);
        }
        if (previousRequirementId.filter(requirementId::equals).isPresent()) {
            throw new IllegalArgumentException("a renaming changes the identity of the requirement: " + requirementId);
        }
    }

    private static String requireText(String value, String name) {
        String normalized = Objects.requireNonNull(value, name).trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return normalized;
    }
}
