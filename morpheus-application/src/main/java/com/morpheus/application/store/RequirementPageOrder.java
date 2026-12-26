package com.morpheus.application.store;

import java.util.Comparator;

/**
 * The order of a page of CURRENT requirements. Each order is total: two versions the named key does not separate are
 * ordered by their entity version identity, so two pages of one read never repeat or skip a requirement.
 */
public enum RequirementPageOrder {
    REQUIREMENT_ID(false, Comparator.comparing(record -> record.entityVersion().content().id())),
    ENTITY_IDENTITY(false, Comparator.comparing(record -> record.entityVersion().entityIdentity())),
    /** The {@linkplain RequirementPageCriteria#rank rank} of a match, then the order of {@link #REQUIREMENT_ID}. */
    RELEVANCE(true, Comparator.comparing(record -> record.entityVersion().content().id()));

    private final boolean byRank;
    private final Comparator<RequirementVersionRecord> comparator;

    RequirementPageOrder(boolean byRank, Comparator<RequirementVersionRecord> key) {
        this.byRank = byRank;
        this.comparator = key.thenComparing(record -> record.entityVersion().id());
    }

    /** Whether the rank of a match comes before {@link #comparator()}. */
    public boolean byRank() {
        return byRank;
    }

    /** The order of the matches, or of those of one rank when the order is {@linkplain #byRank() by rank}. */
    public Comparator<RequirementVersionRecord> comparator() {
        return comparator;
    }
}
