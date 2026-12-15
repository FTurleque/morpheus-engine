package com.morpheus.provider.openspec;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The cost of recognizing a line is counted in characters the matcher reads, not in seconds: a count does not depend on
 * the machine that runs the build. A line is a heading followed by a long run of spaces and one more character, the
 * shape on which a lazy capture followed by trailing whitespace re-reads the run once per position.
 */
class OpenSpecLineReadingCostTest {
    private static final int SHORT_RUN = 4_000;
    private static final int LONG_RUN = 8_000;
    private static final int READS_PER_CHARACTER = 6;

    private record Recognizer(String name, Pattern pattern, String prefix, int titleGroup, boolean trimmedInput) {
    }

    private static final List<Recognizer> RECOGNIZERS = List.of(
            new Recognizer("current requirement heading", OpenSpecCurrentSpecificationReader.REQUIREMENT_HEADING,
                    "### Requirement: a", 1, false),
            new Recognizer("current scenario heading", OpenSpecCurrentSpecificationReader.SCENARIO_HEADING,
                    "#### Scenario: a", 1, false),
            new Recognizer("current scenario step", OpenSpecCurrentSpecificationReader.SCENARIO_STEP,
                    "- **GIVEN** a", 2, true),
            new Recognizer("delta requirement heading", OpenSpecRequirementDeltaReader.REQUIREMENT_HEADING,
                    "### Requirement: a", 1, false),
            new Recognizer("delta scenario heading", OpenSpecRequirementDeltaReader.SCENARIO_HEADING,
                    "#### Scenario: a", 1, false),
            new Recognizer("delta scenario step", OpenSpecRequirementDeltaReader.SCENARIO_STEP,
                    "- **WHEN** a", 2, true),
            new Recognizer("proposal title", OpenSpecChangeMetadataReader.PROPOSAL_TITLE,
                    "# Proposal: a", 1, false),
            new Recognizer("design decision heading", OpenSpecChangeMetadataReader.DECISION_HEADING,
                    "### a", 1, false),
            new Recognizer("task", OpenSpecChangeMetadataReader.TASK,
                    "- [ ] a", 2, true));

    @Test
    void everyLineRecognizerReadsALineOfSpacesInTimeLinearInItsLength() {
        for (Recognizer recognizer : RECOGNIZERS) {
            String shortLine = recognizer.prefix() + " ".repeat(SHORT_RUN) + "b";
            String longLine = recognizer.prefix() + " ".repeat(LONG_RUN) + "b";

            long shortReads = readsToMatch(recognizer, shortLine);
            long longReads = readsToMatch(recognizer, longLine);

            assertTrue(shortReads <= READS_PER_CHARACTER * shortLine.length(),
                    recognizer.name() + " read " + shortReads + " characters for a line of " + shortLine.length());
            assertTrue(longReads <= READS_PER_CHARACTER * longLine.length(),
                    recognizer.name() + " read " + longReads + " characters for a line of " + longLine.length());
        }
    }

    @Test
    void everyLineRecognizerRefusesALineEndingInALineTerminatorInTimeLinearInItsLength() {
        for (Recognizer recognizer : RECOGNIZERS) {
            String line = recognizer.prefix() + " ".repeat(LONG_RUN) + " ";
            CountingText text = new CountingText(line);

            assertFalse(recognizer.pattern().matcher(text).matches(), recognizer.name());
            assertTrue(text.reads() <= READS_PER_CHARACTER * line.length(),
                    recognizer.name() + " read " + text.reads() + " characters for a line of " + line.length());
        }
    }

    @Test
    void everyLineRecognizerYieldsTheTitleTrimmedAtBothEnds() {
        for (Recognizer recognizer : RECOGNIZERS) {
            String line = recognizer.prefix() + "   b  " + (recognizer.trimmedInput() ? "" : "   ");
            Matcher matcher = recognizer.pattern().matcher(recognizer.trimmedInput() ? line.trim() : line);

            assertTrue(matcher.matches(), recognizer.name());
            assertEquals("a   b", matcher.group(recognizer.titleGroup()).trim(), recognizer.name());
        }
    }

    @Test
    void aHeadingWithoutAnyTitleIsNotRecognized() {
        for (Recognizer recognizer : RECOGNIZERS) {
            String empty = recognizer.prefix().substring(0, recognizer.prefix().length() - 1).stripTrailing();

            assertFalse(recognizer.pattern().matcher(empty).matches(), recognizer.name() + " on '" + empty + "'");
        }
    }

    private static long readsToMatch(Recognizer recognizer, String line) {
        CountingText text = new CountingText(line);
        Matcher matcher = recognizer.pattern().matcher(text);

        assertTrue(matcher.matches(), recognizer.name());
        assertEquals("a" + " ".repeat(line.length() - recognizer.prefix().length() - 1) + "b",
                matcher.group(recognizer.titleGroup()).trim(), recognizer.name());
        return text.reads();
    }

    private static final class CountingText implements CharSequence {
        private final String text;
        private long reads;

        private CountingText(String text) {
            this.text = text;
        }

        long reads() {
            return reads;
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public char charAt(int index) {
            reads++;
            return text.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return text.subSequence(start, end);
        }

        @Override
        public String toString() {
            return text;
        }
    }
}
