package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.requirement.RequirementWriting;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/** A requirement writing with what names the archived change that declares it, as a snapshot holds both. */
public record FiledRequirementWriting(
        RequirementWriting writing,
        Optional<String> changeKey,
        String changeTitle,
        Optional<LocalDate> archivedOn) {

    public FiledRequirementWriting {
        Objects.requireNonNull(writing, "writing");
        Objects.requireNonNull(changeKey, "changeKey");
        Objects.requireNonNull(changeTitle, "changeTitle");
        Objects.requireNonNull(archivedOn, "archivedOn");
    }

    /** The writing as filed under {@code change}, the change that declares it. */
    public static FiledRequirementWriting of(RequirementWriting writing, ChangeProposal change) {
        return new FiledRequirementWriting(writing, change.key(), change.title(), change.filing().archivedOn());
    }
}
