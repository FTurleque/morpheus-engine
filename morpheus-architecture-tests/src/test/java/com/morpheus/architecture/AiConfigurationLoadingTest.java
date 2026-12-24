package com.morpheus.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * How the AI configuration is loaded: one common page, one Claude Code page that imports it, and rule pages that load
 * only when a file of their domain is read.
 *
 * <p>{@code AGENTS.md} is the page every agent reads. Claude Code ignores it as soon as a {@code CLAUDE.md} exists, so
 * {@code .claude/CLAUDE.md} imports it; a second copy of the text would drift without a check. A rule page declares its
 * domain in a {@code paths} header, which three mistakes cancel in silence: no header, an {@code @} import from an
 * always-loaded page, and a pattern that matches nothing. Each is refused here, on the repository and on a planted
 * corpus.</p>
 */
@CoherenceCheck
class AiConfigurationLoadingTest {
    private static final String COMMON_PAGE = "AGENTS.md";
    private static final String CLAUDE_PAGE = ".claude/CLAUDE.md";
    private static final String RULES = ".claude/rules/";
    private static final String COMMON_IMPORT = "@../" + COMMON_PAGE;
    /** The length Claude Code's documentation asks an always-loaded page to stay under. */
    private static final int ALWAYS_LOADED_LINES = 200;
    /** Shorter lines are table rules, fences and headings two pages may share without copying a text. */
    private static final int COPIED_LINE_LENGTH = 40;
    /** An import as Claude Code reads one: {@code @path} at the start of a word, outside a code span. */
    private static final Pattern IMPORT = Pattern.compile("(?m)(?<![\\w`/.-])@[\\w./~-]*[\\w-]\\.md\\b");
    private static final Pattern CODE = Pattern.compile("(?s)```.*?```|`[^`\\n]*`");
    private static final Pattern HEADER = Pattern.compile("\\A---\\npaths:\\n((?:  - \"[^\"\\n]+\"\\n)+)---\\n");
    private static final Pattern HEADER_ENTRY = Pattern.compile("  - \"([^\"\\n]+)\"");
    private static final Pattern NAMED_RULE = Pattern.compile("`([a-z-]+\\.md)`");

    @Test
    void theRepositoryLoadsOneCommonPageAndEveryRuleOnDemand() throws Exception {
        Path root = RepositoryRoot.locate();
        assertEquals(List.of(), problems(root, TrackedFiles.list(root)));
    }

    @Test
    void aWellFormedConfigurationIsAccepted(@TempDir Path root) throws IOException {
        assertEquals(List.of(), problems(root, corpus(root)));
    }

    @Test
    void aSecondEntryPageOrAMissingOneIsRefused(@TempDir Path root) throws IOException {
        List<String> tracked = new ArrayList<>(corpus(root));
        tracked.addAll(List.of("CLAUDE.md", ".github/copilot-instructions.md", "morpheus-api/AGENTS.md"));
        assertEquals(List.of("a second instruction page would be a second copy: .github/copilot-instructions.md, CLAUDE.md, "
                + "morpheus-api/AGENTS.md"), problems(root, tracked));

        Files.delete(root.resolve(COMMON_PAGE));
        assertEquals(List.of(COMMON_PAGE + " is missing"), problems(root, corpusNames()));
    }

    @Test
    void aClaudePageThatDoesNotImportTheCommonPageOrImportsARuleIsRefused(@TempDir Path root) throws IOException {
        List<String> tracked = corpus(root);
        String expected = CLAUDE_PAGE + " must import " + COMMON_IMPORT + " and nothing else, it imports ";

        write(root, CLAUDE_PAGE, "# Claude\n`" + COMMON_IMPORT + "` in a code span is not an import.\n");
        assertEquals(List.of(expected + "[]"), problems(root, tracked));

        write(root, CLAUDE_PAGE, COMMON_IMPORT + "\n\nVoir @rules/build.md\n");
        assertEquals(List.of(expected + "[" + COMMON_IMPORT + ", @rules/build.md]"), problems(root, tracked));

        write(root, CLAUDE_PAGE, COMMON_IMPORT + "\n");
        write(root, COMMON_PAGE, "| un POM | `build.md` |\n@.claude/rules/build.md\n");
        assertEquals(List.of(COMMON_PAGE + " is itself imported: it must import nothing, it imports "
                + "[@.claude/rules/build.md]"), problems(root, tracked));
    }

    @Test
    void aLineWrittenOnBothPagesAndAPageThatOutgrowsItsBudgetAreRefused(@TempDir Path root) throws IOException {
        List<String> tracked = corpus(root);
        String copied = "Une consigne commune, assez longue pour être une vraie phrase copiée.";
        write(root, CLAUDE_PAGE, COMMON_IMPORT + "\n" + copied + "\n");
        write(root, COMMON_PAGE, "`build.md`\n" + copied + "\n" + "x\n".repeat(ALWAYS_LOADED_LINES));
        assertEquals(List.of(
                CLAUDE_PAGE + " copies a line of " + COMMON_PAGE + ": " + copied,
                COMMON_PAGE + " has 202 lines, an always-loaded page stays under " + ALWAYS_LOADED_LINES),
                problems(root, tracked));
    }

    @Test
    void aRuleWithoutAReadableHeaderOrWithAPatternThatMatchesNothingIsRefused(@TempDir Path root) throws IOException {
        List<String> tracked = corpus(root);
        write(root, RULES + "build.md", "# Build\n");
        String unscoped = RULES + "build.md must open with a paths header, one quoted pattern per line: without it the "
                + "page loads in every session";
        assertEquals(List.of(unscoped), problems(root, tracked));

        write(root, RULES + "build.md", "---\npaths:\n  - \"morpheus-*/pom.xml\"\n  - \"gone/**\"\n---\n\n# Build\n");
        assertEquals(List.of(RULES + "build.md: no tracked file matches gone/**"), problems(root, tracked));
    }

    @Test
    void aRuleTheCommonPageDoesNotNameAndANameWithoutARuleAreRefused(@TempDir Path root) throws IOException {
        List<String> tracked = corpus(root);
        write(root, COMMON_PAGE, "# Commun\n| un POM | `retired.md` |\n");
        assertEquals(List.of(COMMON_PAGE + " names the rule pages [retired.md], .claude/rules holds [build.md]"),
                problems(root, tracked));
    }

    private static List<String> corpus(Path root) throws IOException {
        write(root, COMMON_PAGE, "# Commun\n| un POM | `build.md` |\n");
        write(root, CLAUDE_PAGE, COMMON_IMPORT + "\n\n# Claude\n");
        write(root, RULES + "build.md", "---\npaths:\n  - \"morpheus-*/pom.xml\"\n---\n\n# Build\n");
        return corpusNames();
    }

    private static List<String> corpusNames() {
        return List.of(COMMON_PAGE, CLAUDE_PAGE, RULES + "build.md", "morpheus-api/pom.xml");
    }

    private static void write(Path root, String page, String content) throws IOException {
        Path file = root.resolve(page);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private static List<String> problems(Path root, List<String> tracked) throws IOException {
        for (String page : List.of(COMMON_PAGE, CLAUDE_PAGE)) {
            if (!Files.isRegularFile(root.resolve(page))) {
                return List.of(page + " is missing");
            }
        }
        String common = read(root, COMMON_PAGE);
        List<String> problems = new ArrayList<>();
        problems.addAll(secondPageProblems(tracked));
        problems.addAll(importProblems(common, read(root, CLAUDE_PAGE)));
        problems.addAll(copyProblems(common, read(root, CLAUDE_PAGE)));
        problems.addAll(lengthProblems(root));
        problems.addAll(ruleProblems(root, common, tracked));
        return problems;
    }

    private static List<String> secondPageProblems(List<String> tracked) {
        Set<String> second = tracked.stream()
                .filter(path -> path.matches("(.*/)?(AGENTS|AGENT|CLAUDE|copilot-instructions)\\.md"))
                .filter(path -> !path.equals(COMMON_PAGE) && !path.equals(CLAUDE_PAGE))
                .collect(Collectors.toCollection(TreeSet::new));
        return second.isEmpty() ? List.of()
                : List.of("a second instruction page would be a second copy: " + String.join(", ", second));
    }

    private static List<String> importProblems(String common, String claude) {
        List<String> problems = new ArrayList<>();
        List<String> commonImports = imports(common);
        if (!commonImports.isEmpty()) {
            problems.add(COMMON_PAGE + " is itself imported: it must import nothing, it imports " + commonImports);
        }
        List<String> imports = imports(claude);
        if (!imports.equals(List.of(COMMON_IMPORT))) {
            problems.add(CLAUDE_PAGE + " must import " + COMMON_IMPORT + " and nothing else, it imports " + imports);
        }
        return problems;
    }

    private static List<String> copyProblems(String common, String claude) {
        Set<String> commonLines = common.lines().map(String::strip).collect(Collectors.toSet());
        return claude.lines().map(String::strip)
                .filter(line -> line.length() >= COPIED_LINE_LENGTH && commonLines.contains(line))
                .map(line -> CLAUDE_PAGE + " copies a line of " + COMMON_PAGE + ": " + line)
                .toList();
    }

    private static List<String> lengthProblems(Path root) throws IOException {
        List<String> problems = new ArrayList<>();
        for (String page : List.of(COMMON_PAGE, CLAUDE_PAGE)) {
            long lines = read(root, page).lines().count();
            if (lines >= ALWAYS_LOADED_LINES) {
                problems.add(page + " has " + lines + " lines, an always-loaded page stays under " + ALWAYS_LOADED_LINES);
            }
        }
        return problems;
    }

    private static List<String> ruleProblems(Path root, String common, List<String> tracked) throws IOException {
        List<String> problems = new ArrayList<>();
        Set<String> rules = new TreeSet<>();
        for (Path rule : rulePages(root)) {
            String name = rule.getFileName().toString();
            rules.add(name);
            problems.addAll(headerProblems(RULES + name, read(root, RULES + name), tracked));
        }
        Set<String> named = new TreeSet<>();
        NAMED_RULE.matcher(common).results().forEach(found -> named.add(found.group(1)));
        if (!named.equals(rules)) {
            problems.add(COMMON_PAGE + " names the rule pages " + named + ", .claude/rules holds " + rules);
        }
        return problems;
    }

    private static List<String> imports(String page) {
        return IMPORT.matcher(CODE.matcher(page).replaceAll("")).results().map(found -> found.group()).toList();
    }

    /** Every page under the rules folder, at any depth: Claude Code discovers them recursively. */
    private static List<Path> rulePages(Path root) throws IOException {
        try (var files = Files.walk(root.resolve(RULES))) {
            return files.filter(file -> file.toString().endsWith(".md")).sorted().toList();
        }
    }

    private static List<String> headerProblems(String page, String content, List<String> tracked) {
        Matcher header = HEADER.matcher(content);
        if (!header.find()) {
            return List.of(page + " must open with a paths header, one quoted pattern per line: without it the page loads"
                    + " in every session");
        }
        List<String> problems = new ArrayList<>();
        HEADER_ENTRY.matcher(header.group(1)).results().map(found -> found.group(1)).forEach(pattern -> {
            PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
            if (tracked.stream().noneMatch(path -> matcher.matches(Path.of(path)))) {
                problems.add(page + ": no tracked file matches " + pattern);
            }
        });
        return problems;
    }

    private static String read(Path root, String page) throws IOException {
        return Files.readString(root.resolve(page)).replace("\r\n", "\n");
    }
}
