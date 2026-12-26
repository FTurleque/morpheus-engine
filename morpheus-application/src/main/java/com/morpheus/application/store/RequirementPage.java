package com.morpheus.application.store;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

/** One page of CURRENT requirements and the number of requirements the criteria match, read from one state. */
public record RequirementPage(List<RequirementVersionRecord> items, int totalMatches) {

    public RequirementPage {
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        if (totalMatches < items.size()) {
            throw new IllegalArgumentException("totalMatches must count at least the items of the page: "
                    + totalMatches + " < " + items.size());
        }
    }

    /**
     * The page that the criteria, the order, the offset and the limit cut out of the CURRENT versions of a snapshot, for
     * a store that holds them in memory. {@code scenarioTexts} gives the texts of the scenarios that reference a
     * requirement.
     */
    public static RequirementPage select(
            Stream<RequirementVersionRecord> current,
            Function<RequirementVersionRecord, List<String>> scenarioTexts,
            RequirementPageCriteria criteria,
            RequirementPageOrder order,
            int offset,
            int limit) {
        Comparator<Match> byVersion = Comparator.comparing(Match::version, order.comparator());
        List<RequirementVersionRecord> matches = current
                .map(version -> new Match(
                        version, criteria.rank(version.entityVersion().content(), scenarioTexts.apply(version))))
                .filter(match -> match.rank() != RequirementPageCriteria.NO_MATCH)
                .sorted(order.byRank() ? Comparator.comparingInt(Match::rank).thenComparing(byVersion) : byVersion)
                .map(Match::version)
                .toList();
        int from = Math.min(offset, matches.size());
        int to = (int) Math.min((long) from + limit, matches.size());
        return new RequirementPage(matches.subList(from, to), matches.size());
    }

    private record Match(RequirementVersionRecord version, int rank) {
    }

    public boolean hasMoreAfter(int offset) {
        return (long) offset + items.size() < totalMatches;
    }
}
