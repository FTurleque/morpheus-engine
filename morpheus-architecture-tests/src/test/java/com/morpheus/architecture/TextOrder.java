package com.morpheus.architecture;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one place where the suite asserts that one text comes before another in a file.
 *
 * <p>Comparing two {@code indexOf} results is true whatever the order when the left anchor is absent, because
 * {@code -1} precedes every position. This helper refuses an absent anchor first, by name, and only then compares.
 * {@code AnEmptyArchitectureRuleFailsTest} refuses an assertion that compares such positions anywhere else.</p>
 */
public final class TextOrder {

    private TextOrder() {
    }

    /**
     * Asserts that {@code first} and {@code second} both occur in {@code text} and that the first occurrence of
     * {@code first} precedes the first occurrence of {@code second}.
     *
     * @param where  the file or section {@code text} was read from, named when an anchor is absent
     * @param what   what the order guarantees, named when the order is wrong
     */
    public static void assertBefore(String where, String text, String first, String second, String what) {
        int firstAt = text.indexOf(first);
        assertTrue(firstAt >= 0, () -> "the anchor \"" + first + "\" is absent from " + where + ": " + what);
        int secondAt = text.indexOf(second);
        assertTrue(secondAt >= 0, () -> "the anchor \"" + second + "\" is absent from " + where + ": " + what);
        assertTrue(firstAt < secondAt, what);
    }
}
