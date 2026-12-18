package com.morpheus.application.query.saved;

import com.morpheus.application.query.dsl.QueryBudgets;
import com.morpheus.application.query.dsl.QueryDefinition;

import java.time.Instant;
import java.util.Objects;

/** Current persisted definition of one saved query view; results are never materialized here. */
public record SavedViewDefinition(
        SavedViewId id,
        String name,
        QueryDefinition query,
        long revision,
        SavedViewStatus status,
        Instant createdAt,
        Instant updatedAt) implements Comparable<SavedViewDefinition> {

    public SavedViewDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        name = name.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("saved view name must not be blank");
        }
        if (name.length() > QueryBudgets.MAX_SAVED_VIEW_NAME) {
            throw new IllegalArgumentException("saved view name exceeds " + QueryBudgets.MAX_SAVED_VIEW_NAME + " characters");
        }
        Objects.requireNonNull(query, "query");
        if (revision <= 0) {
            throw new IllegalArgumentException("revision must be greater than zero");
        }
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("updatedAt must not precede createdAt");
        }
    }

    public void requireRecordedBy(SavedViewVersion version) {
        if (!id.equals(version.id()) || revision != version.revision()) {
            throw new IllegalArgumentException("saved view definition/version identity or revision mismatch");
        }
    }

    public void requireReplacementOf(SavedViewId replacedId, SavedViewVersion version) {
        if (!id.equals(replacedId) || !version.id().equals(replacedId)) {
            throw new IllegalArgumentException("saved view replacement identity mismatch");
        }
    }

    /** This definition is the one stored; {@code replacement} must keep its scope. */
    public void requireSameScopeAs(SavedViewDefinition replacement) {
        if (!query.hasSameScopeAs(replacement.query())) {
            throw new IllegalArgumentException("saved view scope is immutable");
        }
    }

    /** This definition is the replacement of the revision {@code expectedRevision}. */
    public void requireNextRevision(long expectedRevision, SavedViewVersion version) {
        long nextRevision = expectedRevision + 1;
        if (revision != nextRevision || version.revision() != nextRevision) {
            throw new IllegalArgumentException("saved view replacement must advance revision by exactly one");
        }
    }

    @Override
    public int compareTo(SavedViewDefinition other) {
        int byName = name.compareToIgnoreCase(other.name);
        return byName != 0 ? byName : id.compareTo(other.id);
    }
}
