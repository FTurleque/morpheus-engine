package com.morpheus.application.store;

import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.specification.SpecificationId;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * What a page of CURRENT requirements keeps: the requirements of one specification, or all of them, whose lexical
 * corpus contains every term.
 *
 * <p>The corpus of a requirement is its key, title and statement, and the {@linkplain #scenarioText text} of every
 * scenario of the same snapshot that references it, joined by a space and normalized by {@link #normalize(String)}. A
 * scenario that references no requirement belongs to no corpus, and the order of the scenarios changes no answer. A
 * term is a normalized word without whitespace and matches only as a substring of the corpus: no character of it is a
 * wildcard, and it never spans two fields.</p>
 *
 * <p>A match has a rank, which says where its terms are written and not how often: {@code 1} when the title and the key
 * hold every term, {@code 2} when the title, the key and the statement do, {@code 3} for the other matches. A
 * requirement that does not match has the rank {@link #NO_MATCH}. {@link #rank(Optional, String, String, List, List)} is
 * the one definition of a match and of its rank: a store that evaluates them itself calls it.</p>
 */
public record RequirementPageCriteria(Optional<SpecificationId> specificationId, List<String> terms) {
    /** The rank of a requirement the criteria do not match. */
    public static final int NO_MATCH = 0;
    private static final int IN_TITLE_OR_KEY = 1;
    private static final int IN_STATEMENT = 2;
    private static final int IN_SCENARIOS = 3;

    public RequirementPageCriteria {
        Objects.requireNonNull(specificationId, "specificationId");
        terms = List.copyOf(Objects.requireNonNull(terms, "terms"));
        for (String term : terms) {
            if (term.isEmpty() || !term.equals(normalize(term)) || term.codePoints().anyMatch(Character::isWhitespace)) {
                throw new IllegalArgumentException(
                        "a requirement page term must be a normalized word without whitespace: '" + term + "'");
            }
        }
    }

    public static RequirementPageCriteria all() {
        return new RequirementPageCriteria(Optional.empty(), List.of());
    }

    public static RequirementPageCriteria lexical(List<String> terms) {
        return new RequirementPageCriteria(Optional.empty(), terms);
    }

    public static RequirementPageCriteria ofSpecification(SpecificationId specificationId) {
        return new RequirementPageCriteria(Optional.of(specificationId), List.of());
    }

    /**
     * The rank of a requirement for these criteria, {@link #NO_MATCH} for one of another specification;
     * {@code scenarioTexts} are the texts of the scenarios that reference it. Without a term every rank is the same.
     */
    public int rank(Requirement requirement, List<String> scenarioTexts) {
        Objects.requireNonNull(requirement, "requirement");
        Objects.requireNonNull(scenarioTexts, "scenarioTexts");
        if (specificationId.isPresent() && !specificationId.get().equals(requirement.specificationId())) {
            return NO_MATCH;
        }
        return rank(requirement.key(), requirement.title(), requirement.statement(), scenarioTexts, terms);
    }

    /**
     * The rank of a text for terms already normalized. Each part of the corpus is normalized at most once, and only
     * while a term is still to be found.
     */
    public static int rank(
            Optional<String> key, String title, String statement, List<String> scenarioTexts, List<String> terms) {
        if (terms.isEmpty()) {
            return IN_TITLE_OR_KEY;
        }
        List<String> missing = missingFrom(key.orElse("") + " " + title, terms);
        if (missing.isEmpty()) {
            return IN_TITLE_OR_KEY;
        }
        missing = missingFrom(statement, missing);
        if (missing.isEmpty()) {
            return IN_STATEMENT;
        }
        return missingFrom(String.join(" ", scenarioTexts), missing).isEmpty() ? IN_SCENARIOS : NO_MATCH;
    }

    private static List<String> missingFrom(String text, List<String> terms) {
        String normalized = normalize(text);
        return terms.stream().filter(term -> !normalized.contains(term)).toList();
    }

    /** What a scenario adds to the corpus of its requirement: its title, action and expected outcome. */
    public static String scenarioText(Scenario scenario) {
        return String.join(" ", scenario.title(), scenario.action(), scenario.expectedOutcome());
    }

    /**
     * The one folding of a searched text and of the text it is searched in: diacritics dropped, lower case, no
     * whitespace at either end. A letter Unicode does not decompose into a base letter and a mark keeps its form
     * ({@code œ}, {@code ß}). Normalizing a normalized text returns it unchanged. The result only serves to compare.
     */
    public static String normalize(String value) {
        return DiacriticFolding.withoutDiacritics(value).toLowerCase(Locale.ROOT).strip();
    }
}
