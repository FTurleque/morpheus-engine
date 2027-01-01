package com.morpheus.architecture;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How a Markdown page cites a source in its code spans, for the gates that resolve those citations: where the spans are,
 * the shape of a test name, and whether a source declares a member.
 */
final class CodeCitations {

    /**
     * A test class name, with the folders written before it (group 1), the name (group 2) and the member written after
     * it (group 3).
     */
    static final Pattern TEST = Pattern.compile("(?<![\\w*…])((?:[\\w.-]++/)*+)"
            + "([A-Z]\\w*(?:Test|Gate|[a-z0-9]IT))(?![\\w*])(?:\\.java|\\.class)?+(?:[.#](\\w++))?");

    private static final Pattern FENCE = Pattern.compile("^\\s*+(?:```|~~~)");
    /** Two runs of backticks around text; a closing run longer than the opening one closes nothing. */
    private static final Pattern CODE_SPAN = Pattern.compile("(?<!`)(``*+)([^`]++)(`++)");
    /** Only the word before the name is consumed, so every position of the source is tried. */
    private static final Pattern DECLARATION = Pattern.compile(
            "(\\b\\w++|[>\\]])(?=\\s++(\\w++)\\s*+(?:[(=;<{]|extends\\b|implements\\b))");
    private static final Set<String> NOT_A_TYPE =
            Set.of("return", "new", "throw", "else", "case", "yield", "assert", "package", "import");

    private CodeCitations() {
    }

    /** A code span: its line, counted from one, its text, and what its paragraph writes before it. */
    record Span(int line, String text, String before) {
    }

    /** The code spans of a page, paragraph by paragraph: an unpaired backtick does not shift the spans after it. */
    static List<Span> spans(List<String> lines) {
        List<Span> spans = new ArrayList<>();
        StringBuilder paragraph = new StringBuilder();
        List<String> prose = outsideFences(lines);
        int first = 1;
        for (int index = 0; index <= prose.size(); index++) {
            String line = index < prose.size() ? prose.get(index) : "";
            if (line.isBlank()) {
                addSpans(paragraph.toString(), first, spans);
                paragraph.setLength(0);
                first = index + 2;
            } else {
                paragraph.append(line).append('\n');
            }
        }
        return spans;
    }

    /** The lines of a page with every fenced block, its fences included, left blank: an example is not a citation. */
    static List<String> outsideFences(List<String> lines) {
        List<String> prose = new ArrayList<>();
        boolean fenced = false;
        for (String line : lines) {
            boolean fence = FENCE.matcher(line).find();
            prose.add(fence || fenced ? "" : line);
            fenced ^= fence;
        }
        return prose;
    }

    /** The names {@code code}, a Java source without its comments and strings, declares. */
    static Set<String> declaredMembers(String code) {
        Set<String> members = new TreeSet<>();
        Matcher declaration = DECLARATION.matcher(code);
        while (declaration.find()) {
            if (!NOT_A_TYPE.contains(declaration.group(1))) {
                members.add(declaration.group(2));
            }
        }
        return members;
    }

    private static void addSpans(String paragraph, int first, List<Span> spans) {
        Matcher span = CODE_SPAN.matcher(paragraph);
        int from = 0;
        while (span.find(from)) {
            int closing = span.group(3).length();
            if (closing > span.group(1).length()) {
                from = span.start(3);
            } else {
                // A shorter closing run is matched by the last backticks of the opening one.
                String before = paragraph.substring(0, span.start(2) - closing);
                int line = first + (int) before.chars().filter(c -> c == '\n').count();
                spans.add(new Span(line, span.group(2).strip(), before));
                from = span.end();
            }
        }
    }
}
