package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The order helper refuses an absent anchor on either side and a reversed order, and accepts the right order. */
@CoherenceCheck
class TextOrderTest {

    private static final String TEXT = "alpha then beta then alpha again";

    @Test
    void anchorsInTheRightOrderPass() {
        assertDoesNotThrow(() -> TextOrder.assertBefore("sample.txt", TEXT, "alpha", "beta", "alpha precedes beta"));
    }

    @Test
    void aMissingLeftAnchorFailsByNamingItInsteadOfPassingOnMinusOne() {
        AssertionError failure = assertThrows(AssertionError.class,
                () -> TextOrder.assertBefore("sample.txt", TEXT, "gamma", "beta", "gamma precedes beta"));

        assertTrue(failure.getMessage().contains("\"gamma\""), failure.getMessage());
        assertTrue(failure.getMessage().contains("sample.txt"), failure.getMessage());
    }

    @Test
    void aMissingRightAnchorFailsByNamingIt() {
        AssertionError failure = assertThrows(AssertionError.class,
                () -> TextOrder.assertBefore("sample.txt", TEXT, "alpha", "gamma", "alpha precedes gamma"));

        assertTrue(failure.getMessage().contains("\"gamma\""), failure.getMessage());
    }

    @Test
    void aReversedOrderFailsWithTheMessageOfTheSite() {
        AssertionError failure = assertThrows(AssertionError.class,
                () -> TextOrder.assertBefore("sample.txt", TEXT, "beta", "alpha", "beta precedes the first alpha"));

        assertEquals("beta precedes the first alpha", failure.getMessage().replaceAll(" ==> .*", ""));
    }
}
