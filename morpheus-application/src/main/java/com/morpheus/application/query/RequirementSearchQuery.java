package com.morpheus.application.query;

import com.morpheus.application.store.RequirementPageCriteria;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Deterministic lexical query over the corpus of a requirement: its key, title and statement, and the texts of its
 * scenarios, without regard to case or diacritics. A requirement matches when its corpus holds every term, so a
 * repeated term adds nothing and the number of distinct terms is bounded: each term is one more substring search per
 * requirement read.
 */
public record RequirementSearchQuery(String text) {
    public static final int MAX_TERMS = 32;

    public RequirementSearchQuery {
        Objects.requireNonNull(text, "text");
        text = RequirementPageCriteria.normalize(text);
        if (distinctTerms(text).size() > MAX_TERMS) {
            throw new IllegalArgumentException(
                    "a requirement search accepts at most " + MAX_TERMS + " distinct terms");
        }
    }

    public static RequirementSearchQuery all() {
        return new RequirementSearchQuery("");
    }

    /** The distinct terms, in the order of their first appearance. */
    public List<String> terms() {
        return distinctTerms(text);
    }

    private static List<String> distinctTerms(String normalizedText) {
        if (normalizedText.isEmpty()) {
            return List.of();
        }
        return List.copyOf(Arrays.stream(normalizedText.split("\\p{javaWhitespace}+"))
                .filter(term -> !term.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new)));
    }
}
