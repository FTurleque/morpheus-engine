package com.morpheus.application.store;

import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.specification.SpecificationId;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What a page of CURRENT requirements keeps: the requirements of one specification, or all of them, whose lexical
 * corpus contains every term.
 *
 * <p>The corpus of a requirement is its key, title and statement, and the {@linkplain #scenarioText text} of every
 * scenario of the same snapshot that references it, joined by a space and normalized by {@link #normalize(String)}. A
 * scenario that references no requirement belongs to no corpus, and the order of the scenarios changes no answer. A
 * term is a normalized word without whitespace and matches only as a substring of the corpus: no character of it is a
 * wildcard. A store that evaluates the match itself must give the same answer as {@link #matches(Requirement, List)},
 * which is the definition, by calling {@link #corpusHoldsEveryTerm}.</p>
 */
public record RequirementPageCriteria(Optional<SpecificationId> specificationId, List<String> terms) {
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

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

    /** The definition of a match; {@code scenarioTexts} are the texts of the scenarios that reference the requirement. */
    public boolean matches(Requirement requirement, List<String> scenarioTexts) {
        Objects.requireNonNull(requirement, "requirement");
        Objects.requireNonNull(scenarioTexts, "scenarioTexts");
        if (specificationId.isPresent() && !specificationId.get().equals(requirement.specificationId())) {
            return false;
        }
        if (terms.isEmpty()) {
            return true;
        }
        return corpusHoldsEveryTerm(
                corpus(requirement.key(), requirement.title(), requirement.statement(), scenarioTexts), terms);
    }

    /** The one definition of a match: every term is a substring of the corpus. A store that matches itself calls it. */
    public static boolean corpusHoldsEveryTerm(String corpus, List<String> terms) {
        Objects.requireNonNull(corpus, "corpus");
        return Objects.requireNonNull(terms, "terms").stream().allMatch(corpus::contains);
    }

    /** The normalized text a term is searched in; a missing key contributes an empty field. */
    public static String corpus(Optional<String> key, String title, String statement, List<String> scenarioTexts) {
        return normalize(Stream.concat(Stream.of(key.orElse(""), title, statement), scenarioTexts.stream())
                .collect(Collectors.joining(" ")));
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
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT).strip();
    }
}
