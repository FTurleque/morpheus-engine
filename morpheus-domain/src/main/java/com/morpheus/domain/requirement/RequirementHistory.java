package com.morpheus.domain.requirement;

import com.morpheus.domain.provider.ProviderId;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * The writings the archived changes of one content declare, and how much of them each provider read. A provider absent
 * from {@code coverageByProvider} read no history, which is not the same as having found no writing.
 */
public record RequirementHistory(
        List<RequirementWriting> writings,
        Map<ProviderId, RequirementHistoryCoverage> coverageByProvider) {

    public RequirementHistory {
        writings = Objects.requireNonNull(writings, "writings").stream()
                .sorted(Comparator.comparing((RequirementWriting writing) -> writing.changeId().toString())
                        .thenComparingInt(RequirementWriting::ordinal))
                .toList();
        coverageByProvider = Collections.unmodifiableMap(
                new TreeMap<>(Objects.requireNonNull(coverageByProvider, "coverageByProvider")));
        coverageByProvider.values().forEach(value -> Objects.requireNonNull(value, "coverage"));
        Set<String> places = new HashSet<>();
        for (RequirementWriting writing : writings) {
            if (!places.add(writing.changeId() + "#" + writing.ordinal())) {
                throw new IllegalArgumentException("duplicate requirement writing of change " + writing.changeId()
                        + " at " + writing.ordinal());
            }
        }
    }

    /** A content whose source states no history: no writing, and no provider that read one. */
    public static RequirementHistory none() {
        return new RequirementHistory(List.of(), Map.of());
    }
}
