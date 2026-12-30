package com.morpheus.provider.openspec;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Where a level-two heading begins and stops being one. Ending the section before it follows upstream OpenSpec's
 * {@code ^##\s+}, with JavaScript's {@code \s}; being found by its name also ignores the indentation.
 */
class OpenSpecSourceTextTest {
    private record Line(String text, boolean endsASection, boolean isFoundAsNotes) {
    }

    private static final List<Line> LINES = List.of(
            new Line("## Notes", true, true),
            new Line("## Other", true, false),
            new Line("##", false, false),
            new Line("##\t", true, false),
            new Line("##Notes", false, false),
            new Line("### Notes", false, false),
            new Line("# Notes", false, false),
            new Line("   ## Notes", false, true),
            new Line("\u00A0## Notes", false, true),
            new Line("##  Notes", true, true),
            new Line("##\t\tNotes", true, true),
            new Line("## \tNotes \t", true, true),
            new Line("##\u00A0Notes", true, true),
            new Line("## \u00A0Notes\u00A0", true, true),
            new Line("##\u2003Notes", true, true),
            new Line("##\uFEFFNotes", true, true),
            new Line("##\u0085Notes", false, false),
            new Line("##\u200BNotes", false, false));

    @TestFactory
    Stream<DynamicTest> aLevelTwoHeadingIsReadAsUpstreamReadsIt() {
        assertFalse(LINES.isEmpty(), "no line to read");
        return LINES.stream().map(line -> DynamicTest.dynamicTest(shown(line.text()), () -> {
            assertEquals(line.endsASection(), OpenSpecSourceText.isSectionHeading(line.text()), "ends a section");
            assertEquals(line.isFoundAsNotes(), OpenSpecSourceText.isSectionNamed(line.text(), "Notes"), "found by name");
        }));
    }

    private static String shown(String text) {
        StringBuilder shown = new StringBuilder();
        text.chars().forEach(character -> shown.append(character >= ' ' && character < 0x7F
                ? String.valueOf((char) character)
                : String.format("<U+%04X>", character)));
        return shown.toString();
    }
}
