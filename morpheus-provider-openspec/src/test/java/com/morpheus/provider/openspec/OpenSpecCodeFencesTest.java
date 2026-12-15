package com.morpheus.provider.openspec;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenSpecCodeFencesTest {
    private static final List<String> CLOSED = List.of("# Title", "```", "### Not a heading", "```", "text");

    @Test
    void twoMasksOfTheSameLinesAreEqualWhateverTheirArrayIdentity() {
        OpenSpecCodeFences first = OpenSpecCodeFences.of(CLOSED);
        OpenSpecCodeFences second = OpenSpecCodeFences.of(CLOSED);

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    void masksOfDifferentLinesAreNotEqual() {
        OpenSpecCodeFences closed = OpenSpecCodeFences.of(CLOSED);
        OpenSpecCodeFences unclosed = OpenSpecCodeFences.of(List.of("# Title", "```", "### Not a heading"));

        assertNotEquals(closed, unclosed);
        assertNotEquals(closed, "not a mask");
    }

    @Test
    void theTextNamesTheMaskAndTheUnclosedFence() {
        OpenSpecCodeFences unclosed = OpenSpecCodeFences.of(List.of("text", "~~~~", "inside"));

        assertTrue(unclosed.hasUnclosedFence());
        assertFalse(unclosed.isFenced(0));
        assertEquals("OpenSpecCodeFences[fenced=[false, true, true], unclosedOpening=1, unclosedRun=~~~~]",
                unclosed.toString());
    }
}
