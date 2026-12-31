package com.morpheus.provider.openspec;

import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.security.ServerLocationDisclosure;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * How the readers of this provider take the text of a source: its lines, read within the ingestion budget, the
 * level-two headings that cut it into sections, and the content of a section, joined from the lines that are neither blank
 * nor a heading.
 */
final class OpenSpecSourceText {
    private static final String UPSTREAM_WHITESPACE_CHARACTERS = "\t\n\u000B\f\r \u00A0\u1680"
            + "\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF";
    /** One whitespace character as upstream OpenSpec reads it: JavaScript's {@code \s}, wider than Java's. */
    static final String UPSTREAM_WHITESPACE = "[" + UPSTREAM_WHITESPACE_CHARACTERS + "]";
    private static final String SECTION_MARK = "##";
    private static final Pattern SECTION_HEADING = Pattern.compile("^" + SECTION_MARK + UPSTREAM_WHITESPACE);

    private OpenSpecSourceText() {
    }

    static List<String> readAllLines(Path workspaceRoot, Path source, ProviderIngestionBudget.Session budget) {
        try {
            return budget.readDocument(workspaceRoot.relativize(source))
                    .lines()
                    .toList();
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot read OpenSpec source: " + ServerLocationDisclosure.relayableText(exception), exception);
        }
    }

    /** Whether the line is a level-two heading as upstream OpenSpec reads one: {@code ##} at column 0, then whitespace. */
    static boolean isSectionHeading(String line) {
        return SECTION_HEADING.matcher(line).lookingAt();
    }

    static String sectionTitle(String heading) {
        return strip(heading.substring(SECTION_MARK.length()));
    }

    /** Whether the line, whatever its indentation, is the section of that title. */
    static boolean isSectionNamed(String line, String title) {
        String heading = strip(line);
        return isSectionHeading(heading) && sectionTitle(heading).equals(title);
    }

    /** The text without the whitespace at both ends, as JavaScript's {@code trim} leaves it. */
    static String strip(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isUpstreamWhitespace(text.charAt(start))) {
            start++;
        }
        while (end > start && isUpstreamWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean isUpstreamWhitespace(char character) {
        return UPSTREAM_WHITESPACE_CHARACTERS.indexOf(character) >= 0;
    }

    static String joinContent(List<String> lines, int startInclusive, int endExclusive) {
        List<String> content = new ArrayList<>();
        for (int index = startInclusive; index < endExclusive; index++) {
            String line = lines.get(index).trim();
            if (!line.isEmpty() && !line.startsWith("#")) {
                content.add(line);
            }
        }
        return String.join(" ", content).trim();
    }
}
