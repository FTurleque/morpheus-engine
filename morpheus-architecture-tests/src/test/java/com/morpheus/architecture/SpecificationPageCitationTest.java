package com.morpheus.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A test, a test method or an OpenSpec change that a specification page cites in a code span exists in the repository.
 *
 * <p>A page of {@code docs/developer/specifications/} gives for each scenario the test that proves it: a citation of a
 * test that was renamed leaves a requirement that only looks held. Four shapes are judged, and every other span is left
 * alone:</p>
 * <ul>
 *   <li>a <em>test class</em>, Java or Python, with the member written after it, which that class has to declare;</li>
 *   <li>a <em>member written against a link</em> to a test, which the linked test has to declare;</li>
 *   <li>a <em>member written alone</em> ({@code #name}, or the name of a Python test), which some test of the
 *       repository has to declare: a list of proofs does not always repeat its class;</li>
 *   <li>a <em>change</em>: a dated name is a folder of the archive, and a cell of a change column that calls a change
 *       active names a folder of {@code openspec/changes/}.</li>
 * </ul>
 *
 * <p>A fenced block is an example, not a span. A path written in code is not judged: many name a build output.</p>
 */
@CoherenceCheck
class SpecificationPageCitationTest {

    private static final String PAGES = "docs/developer/specifications/";
    private static final String CHANGES = "openspec/changes/";
    private static final String ARCHIVE = CHANGES + "archive/";
    private static final String PYTHON_TESTS = "scripts/tests/";
    private static final String JAVA_TESTS = "/src/test/java/";

    /** What a page writes in the shape of a citation without citing a test of the repository, with the reason. */
    private static final Map<Mention, String> MENTIONS = Map.of(
            new Mention("dead-code-refusal.md", "SourceScanPolicySymlinkTest"),
            "a test the page tells as removed, with the parameter it tested",
            new Mention("decision-record-source-citations.md", "m27/UnTest"),
            "an example of the shape of a test name",
            new Mention("gate-reachability.md", "TEST_METHOD = @(?:Test|ParameterizedTest|RepeatedTest)\\b"),
            "a regular expression over JUnit annotations",
            new Mention("gate-reachability.md", "M19ExampleGate"),
            "the class name a scenario of the specification invents",
            new Mention("sqlite-schema-history.md", "SqliteInitializationGate"),
            "a production class whose name ends like a gate's",
            new Mention("sqlite-schema-history.md", "R2UpgradeCompatibilityTest"),
            "a removed test the specification still names, told as a missing proof",
            new Mention("test-jvm-state-isolation.md", "TestsThatMutateTheJvmAreIsolatedArchitectureTest"),
            "a name the page reports as stale in three configuration files",
            new Mention("validator-self-test.md", "SkipTest"),
            "the exception of Python's unittest");

    private static final Pattern LINK_BEFORE = Pattern.compile("\\]\\(([^()\\s]++)\\)\\s*+$");
    private static final Pattern TEST_FILE = Pattern.compile("(?:^|/)(\\w+)\\.(java|py)$");
    private static final Pattern MEMBER_ALONE = Pattern.compile("#([A-Za-z_]\\w*+)(?:\\(\\))?+…?+");
    /** A short name in capitals a page gives a test class, to write its members after it. */
    private static final Pattern ALIAS_MEMBER = Pattern.compile("([A-Z]{1,4})#([A-Za-z_]\\w*+)(?:\\(\\))?+…?+");
    private static final Pattern ALIAS_DECLARATION =
            Pattern.compile("`([A-Z]{1,4})`\\s*+=\\s*+\\[?+`(\\w*(?:Test|Gate|IT))`");
    private static final Pattern PYTHON_TEST = Pattern.compile("test_\\w++");
    private static final Pattern PYTHON_FILE =
            Pattern.compile("(?:[\\w.-]++/)*+(test_\\w++\\.py)(?:(?:#|::)(\\w++))?+");
    private static final Pattern PYTHON_DECLARATION =
            Pattern.compile("^\\s*+(class|(?:async\\s++)?def)\\s++(\\w++)", Pattern.MULTILINE);
    private static final Pattern DATED_CHANGE =
            Pattern.compile("(?<![\\w-])\\d{4}-\\d{2}-\\d{2}-[a-z][a-z0-9]*+(?:-[a-z0-9]++)++(?![\\w-]|\\.\\w)");
    private static final Pattern ACTIVE = Pattern.compile("(?i)\\bactifs?\\b");
    private static final Pattern NAMES_AFTER_ACTIVE =
            Pattern.compile("\\G\\s*+(?:(?:,|et)\\s*+)?+`([^`]++)`");

    @Test
    void everyCitationOfASpecificationPageExistsOrIsAMentionWithItsReason() throws IOException {
        Path root = RepositoryRoot.locate();
        Survey survey = survey(root);

        assertAll(
                () -> assertEquals(List.of(), unread(survey)),
                () -> assertEquals(List.of(), refusals(survey, MENTIONS),
                        "a specification page cites something the repository does not hold: cite the test that carries "
                                + "the proof today, or give the mention its reason in MENTIONS when it cites no proof"));
    }

    @Test
    void aRenamedMemberIsRefusedAfterItsClassAndAfterALinkToIt(@TempDir Path root) throws IOException {
        plantKeptTest(root);
        plant(root, PAGES + "a.md", """
                # Titre

                `KeptTest`, `KeptTest#holds`, `morpheus/KeptTest.holds()` et
                [`KeptTest`](../../../module/src/test/java/com/morpheus/KeptTest.java)`#holds` existent.
                `KeptTest#renamed` ; [`G`](../../../module/src/test/java/com/morpheus/KeptTest.java)
                `#renamed` ; [`KeptTest`](../../../module/src/test/java/com/morpheus/KeptTest.java)`#elsewhere`.
                """);
        plant(root, "module/src/test/java/com/morpheus/OtherTest.java", "class OtherTest { void elsewhere() {} }\n");

        assertEquals(List.of(
                        PAGES + "a.md:5 `KeptTest#renamed` names no member KeptTest declares",
                        PAGES + "a.md:6 `#renamed` names no member KeptTest declares",
                        PAGES + "a.md:6 `#elsewhere` names no member KeptTest declares; OtherTest declares it"),
                refusals(survey(root), Map.of()));
    }

    @Test
    void aMemberWrittenAloneIsDeclaredBySomeJavaOrPythonTest(@TempDir Path root) throws IOException {
        plantKeptTest(root);
        plant(root, PYTHON_TESTS + "test_script.py", """
                class ScriptTest(unittest.TestCase):
                    def test_holds(self):
                        pass
                """);
        plant(root, PAGES + "a.md", """
                `#holds`, `#test_holds`, `test_holds`, `test_script.py`, `test_script.py#test_holds`,
                `ScriptTest#test_holds` et [`test_script.py`](../../../scripts/tests/test_script.py)`#test_holds`.
                `#gone` ; `#holds…` ; `test_gone` ; `ScriptTest#holds` ; `test_gone.py` ;
                [`test_script.py`](../../../scripts/tests/test_script.py)`#holds`.
                """);

        assertEquals(List.of(
                        PAGES + "a.md:3 `#gone` is declared by no test",
                        PAGES + "a.md:3 `test_gone` is declared by no test",
                        PAGES + "a.md:3 `ScriptTest#holds` names no member ScriptTest declares; KeptTest declares it",
                        PAGES + "a.md:3 `test_gone.py` names no Python test file",
                        PAGES + "a.md:4 `#holds` names no member test_script declares; KeptTest declares it"),
                refusals(survey(root), Map.of()));
    }

    @Test
    void aTestClassThatIsGoneIsRefusedWhileAFencedBlockAndAPathAreNotRead(@TempDir Path root) throws IOException {
        plantKeptTest(root);
        plant(root, PAGES + "a.md", """
                `KeptTest`, `module/target/RemovedTest.java` et `*RemovedTest`.

                ```java
                `RemovedTest#holds`
                ```
                `RemovedTest` ; [`R`](../../../module/src/test/java/com/morpheus/RemovedTest.java)`#holds`.
                """);

        assertEquals(List.of(
                        PAGES + "a.md:6 `RemovedTest` names no test class",
                        PAGES + "a.md:6 `#holds` names no test class"),
                refusals(survey(root), Map.of()));
        assertEquals(2, survey(root).classes());
    }

    @Test
    void aMentionIsAdmittedForItsOwnPageAndRefusedWhenItIsStaleOrHasNoReason(@TempDir Path root) throws IOException {
        plantKeptTest(root);
        plant(root, PAGES + "a.md", "`RemovedTest`, `KeptTest` et `LostTest`.\n");
        plant(root, PAGES + "b.md", "`RemovedTest`\n");
        Survey survey = survey(root);

        assertEquals(List.of(PAGES + "b.md:1 `RemovedTest` names no test class"),
                refusals(survey, Map.of(
                        new Mention("a.md", "RemovedTest"), "removed, told as such",
                        new Mention("a.md", "LostTest"), "an example of a name")));
        assertEquals(List.of(
                        "the mention a.md `KeptTest` is stale: the page does not carry it, or it resolves",
                        "the mention a.md `LostTest` has no reason"),
                refusals(survey, Map.of(
                        new Mention("a.md", "RemovedTest"), "removed, told as such",
                        new Mention("b.md", "RemovedTest"), "removed, told as such",
                        new Mention("a.md", "LostTest"), " ",
                        new Mention("a.md", "KeptTest"), "a test")));
    }

    @Test
    void pagesThatCiteNoTestAreRefusedAsAnEmptyScan(@TempDir Path root) throws IOException {
        plantKeptTest(root);
        plant(root, PAGES + "a.md", "`config/limits.properties`\n\n```text\n`KeptTest#holds`\n```\n");

        assertEquals(List.of(
                        "no test class was read in " + PAGES,
                        "no member written after its class was read in " + PAGES,
                        "no member written alone was read in " + PAGES,
                        "no dated change was read in " + PAGES,
                        "no change column was read in " + PAGES),
                unread(survey(root)));
    }

    @Test
    void aMemberWrittenAfterAnAliasIsJudgedInTheClassThePageNamesForIt(@TempDir Path root) throws IOException {
        plantKeptTest(root);
        plant(root, PAGES + "a.md", """
                Abréviations : `K` = `KeptTest`, `L` =
                [`KeptTest`](../../../module/src/test/java/com/morpheus/KeptTest.java).

                `K#holds`, `L#holds` ; `K#renamed` ; `Z#holds`.
                """);
        plant(root, PAGES + "b.md", "`K#holds`\n");

        Survey survey = survey(root);
        assertEquals(List.of(
                        PAGES + "a.md:4 `K#renamed` names no member KeptTest declares",
                        PAGES + "a.md:4 `Z#holds` names an alias the page does not declare",
                        PAGES + "b.md:1 `K#holds` names an alias the page does not declare"),
                refusals(survey, Map.of()));
        assertEquals(3, survey.attached());
    }

    @Test
    void aChangeCalledActiveIsNamedAndIsInFolderOfActiveChanges(@TempDir Path root) throws IOException {
        plantKeptTest(root);
        plant(root, CHANGES + "kept-change/proposal.md", "\n");
        plant(root, CHANGES + "other-change/proposal.md", "\n");
        plant(root, ARCHIVE + "2026-01-02-done-change/proposal.md", "\n");
        plant(root, PAGES + "a.md", """
                | Exigence | Changement | Preuve |
                |---|---|---|
                | R1 | changement actif `kept-change` ; actifs `kept-change` et `other-change` | idem |
                | R2 | changement actif | idem |
                | R3 | actif `done-change` | idem |
                | R4 | changement actif `lost-change` | idem |
                | R5 | changement actif `2026-01-02-done-change` | idem |

                | Mode | Sens |
                |---|---|
                | actif | un changement actif se lit hors d'une colonne du changement |
                """);

        assertEquals(List.of(
                        PAGES + "a.md:4 `changement actif` calls a change active without naming it in code",
                        PAGES + "a.md:5 `done-change` is not an active change: it is archived as "
                                + "2026-01-02-done-change",
                        PAGES + "a.md:6 `lost-change` is not an active change",
                        PAGES + "a.md:7 `2026-01-02-done-change` is not an active change: it is archived"),
                refusals(survey(root), Map.of()));
    }

    @Test
    void aDatedChangeThatTheArchiveDoesNotHoldIsRefused(@TempDir Path root) throws IOException {
        plantKeptTest(root);
        plant(root, ARCHIVE + "2026-01-02-done-change/proposal.md", "\n");
        plant(root, PAGES + "a.md", """
                `2026-01-02-done-change`, `openspec/changes/archive/2026-01-02-done-change/design.md` et
                `docs/project/audits/2026-01-02/findings.md` existent ; `2026-01-03-done-change` non.
                """);

        Survey survey = survey(root);
        assertEquals(List.of(PAGES + "a.md:2 `2026-01-03-done-change` is no folder of " + ARCHIVE),
                refusals(survey, Map.of()));
        assertEquals(3, survey.datedChanges());
    }

    /** A citation as its page writes it. */
    private record Mention(String page, String citation) implements Comparable<Mention> {
        @Override
        public int compareTo(Mention other) {
            return toString().compareTo(other.toString());
        }

        @Override
        public String toString() {
            return page + " `" + citation + "`";
        }
    }

    /** A citation that does not resolve, its line and why. */
    private record Unresolved(Mention mention, int line, String reason) {
    }

    /** How many citations of each shape were judged, and those that do not resolve. */
    private record Survey(int classes, int attached, int alone, int datedChanges, int changeColumns,
            List<Unresolved> unresolved) {
    }

    /**
     * The tests of the repository, by the path of their file from the root, with a leading {@code /}: what each
     * declares, read once.
     */
    private record Tests(Map<String, Set<String>> members, Map<String, Set<String>> pythonClasses) {

        static Tests of(Path root) throws IOException {
            Map<String, Set<String>> members = new TreeMap<>();
            Map<String, Set<String>> pythonClasses = new TreeMap<>();
            for (Path file : RepositoryTree.files(root)) {
                String path = "/" + root.relativize(file).toString().replace('\\', '/');
                if (path.endsWith(".java") && path.contains(JAVA_TESTS)) {
                    members.put(path, CodeCitations.declaredMembers(TestSourceText.code(Files.readString(file))));
                } else if (path.endsWith(".py") && path.startsWith("/" + PYTHON_TESTS)) {
                    Set<String> functions = new TreeSet<>();
                    Set<String> classes = new TreeSet<>();
                    Matcher declaration = PYTHON_DECLARATION.matcher(Files.readString(file));
                    while (declaration.find()) {
                        (declaration.group(1).equals("class") ? classes : functions).add(declaration.group(2));
                    }
                    members.put(path, functions);
                    pythonClasses.put(path, classes);
                }
            }
            return new Tests(members, pythonClasses);
        }

        /** The files that hold the test class {@code name}, written after {@code folders}. */
        List<String> filesOf(String folders, String name) {
            return Stream.concat(
                            members.keySet().stream().filter(file -> file.endsWith("/" + folders + name + ".java")),
                            pythonClasses.entrySet().stream()
                                    .filter(entry -> folders.isEmpty() && entry.getValue().contains(name))
                                    .map(Map.Entry::getKey))
                    .toList();
        }

        List<String> filesNamed(String fileName) {
            return members.keySet().stream().filter(file -> file.endsWith("/" + fileName)).toList();
        }

        boolean declares(String member) {
            return members.values().stream().anyMatch(declared -> declared.contains(member));
        }

        /** Why none of {@code files} declares {@code member}, naming a test that does; empty when one does. */
        List<String> missing(List<String> files, String owner, String member) {
            if (files.stream().anyMatch(file -> members.get(file).contains(member))) {
                return List.of();
            }
            String elsewhere = members.entrySet().stream()
                    .filter(entry -> entry.getValue().contains(member))
                    .map(entry -> entry.getKey().substring(entry.getKey().lastIndexOf('/') + 1,
                            entry.getKey().lastIndexOf('.')))
                    .findFirst()
                    .map(other -> "; " + other + " declares it")
                    .orElse("");
            return List.of("names no member " + owner + " declares" + elsewhere);
        }
    }

    /** The reading of one page after another: what was judged and what does not resolve. */
    private static final class Reading {
        private final Tests tests;
        private final Set<String> active;
        private final Set<String> archived;
        private final List<Unresolved> unresolved = new ArrayList<>();
        private int classes;
        private int attached;
        private int alone;
        private int datedChanges;
        private int changeColumns;
        private final Map<String, String> aliases = new TreeMap<>();

        private Reading(Path root) throws IOException {
            tests = Tests.of(root);
            active = folders(root.resolve(CHANGES));
            active.remove("archive");
            archived = folders(root.resolve(ARCHIVE));
        }

        void read(String page, List<String> lines) {
            aliases.clear();
            Matcher declaration = ALIAS_DECLARATION.matcher(String.join("\n", CodeCitations.outsideFences(lines)));
            while (declaration.find()) {
                aliases.put(declaration.group(1), declaration.group(2));
            }
            for (CodeCitations.Span span : CodeCitations.spans(lines)) {
                testReasons(span).forEach(reason -> refuse(page, span.line(), span.text(), reason));
                Matcher dated = DATED_CHANGE.matcher(span.text());
                while (dated.find()) {
                    datedChanges++;
                    if (!archived.contains(dated.group())) {
                        refuse(page, span.line(), dated.group(), "is no folder of " + ARCHIVE);
                    }
                }
            }
            MarkdownTables.tables(String.join("\n", CodeCitations.outsideFences(lines)))
                    .forEach(table -> readChangeColumn(page, table));
        }

        private List<String> testReasons(CodeCitations.Span span) {
            String text = span.text();
            Matcher member = MEMBER_ALONE.matcher(text);
            if (member.matches()) {
                return memberReasons(span, member.group(1));
            }
            Matcher alias = ALIAS_MEMBER.matcher(text);
            if (alias.matches()) {
                return aliasReasons(alias.group(1), alias.group(2));
            }
            Matcher python = PYTHON_FILE.matcher(text);
            if (python.matches()) {
                return pythonFileReasons(python.group(1), python.group(2));
            }
            if (PYTHON_TEST.matcher(text).matches()) {
                alone++;
                return tests.declares(text) ? List.of() : List.of("is declared by no test");
            }
            return text.contains("/") && text.endsWith(".java") ? List.of() : testNameReasons(text);
        }

        private List<String> testNameReasons(String text) {
            List<String> reasons = new ArrayList<>();
            for (MatchResult test : CodeCitations.TEST.matcher(text).results().toList()) {
                classes++;
                List<String> files = tests.filesOf(test.group(1), test.group(2));
                if (files.isEmpty()) {
                    reasons.add("names no test class");
                } else if (test.group(3) != null) {
                    attached++;
                    reasons.addAll(tests.missing(files, test.group(2), test.group(3)));
                }
            }
            return reasons;
        }

        /** A member written against a link to a test is that test's; any other is some test's. */
        private List<String> memberReasons(CodeCitations.Span span, String member) {
            Matcher link = LINK_BEFORE.matcher(span.before());
            if (link.find()) {
                Matcher file = TEST_FILE.matcher(link.group(1));
                if (file.find() && (link.group(1).contains(JAVA_TESTS) || link.group(1).contains(PYTHON_TESTS))) {
                    attached++;
                    List<String> files = tests.filesNamed(file.group(1) + "." + file.group(2));
                    return files.isEmpty()
                            ? List.of("names no test class")
                            : tests.missing(files, file.group(1), member);
                }
            }
            alone++;
            return tests.declares(member) ? List.of() : List.of("is declared by no test");
        }

        private List<String> aliasReasons(String alias, String member) {
            String name = aliases.get(alias);
            if (name == null) {
                return List.of("names an alias the page does not declare");
            }
            attached++;
            List<String> files = tests.filesOf("", name);
            return files.isEmpty() ? List.of("names no test class") : tests.missing(files, name, member);
        }

        private List<String> pythonFileReasons(String fileName, String member) {
            classes++;
            List<String> files = tests.filesNamed(fileName);
            if (files.isEmpty()) {
                return List.of("names no Python test file");
            }
            if (member == null) {
                return List.of();
            }
            attached++;
            return tests.missing(files, fileName.substring(0, fileName.length() - ".py".length()), member);
        }

        private void readChangeColumn(String page, MarkdownTables.Table table) {
            for (int column = 0; column < table.header().size(); column++) {
                if (!table.header().get(column).startsWith("Changement")) {
                    continue;
                }
                changeColumns++;
                for (MarkdownTables.Row row : table.rows()) {
                    if (column < row.cells().size()) {
                        judgeActive(page, row.line(), row.cells().get(column));
                    }
                }
            }
        }

        private void judgeActive(String page, int line, String cell) {
            Matcher claim = ACTIVE.matcher(cell);
            while (claim.find()) {
                Matcher name = NAMES_AFTER_ACTIVE.matcher(cell);
                name.region(claim.end(), cell.length());
                boolean named = false;
                while (name.find()) {
                    named = true;
                    judgeActiveName(page, line, name.group(1));
                }
                if (!named) {
                    refuse(page, line, cell, "calls a change active without naming it in code");
                }
            }
        }

        private void judgeActiveName(String page, int line, String name) {
            if (active.contains(name)) {
                return;
            }
            String dated = archived.stream()
                    .filter(folder -> folder.endsWith("-" + name) && DATED_CHANGE.matcher(folder).matches()
                            && folder.substring("0000-00-00-".length()).equals(name))
                    .findFirst()
                    .map(folder -> ": it is archived as " + folder)
                    .orElse(archived.contains(name) ? ": it is archived" : "");
            refuse(page, line, name, "is not an active change" + dated);
        }

        private void refuse(String page, int line, String citation, String reason) {
            unresolved.add(new Unresolved(new Mention(page, citation), line, reason));
        }

        private static Set<String> folders(Path directory) throws IOException {
            Set<String> names = new TreeSet<>();
            if (Files.isDirectory(directory)) {
                try (Stream<Path> children = Files.list(directory)) {
                    children.filter(Files::isDirectory)
                            .forEach(child -> names.add(child.getFileName().toString()));
                }
            }
            return names;
        }
    }

    private static Survey survey(Path root) throws IOException {
        Reading reading = new Reading(root);
        try (Stream<Path> pages = Files.list(root.resolve(PAGES))) {
            for (Path page : pages.filter(file -> file.toString().endsWith(".md")).sorted().toList()) {
                reading.read(page.getFileName().toString(), Files.readString(page).lines().toList());
            }
        }
        return new Survey(reading.classes, reading.attached, reading.alone, reading.datedChanges,
                reading.changeColumns, reading.unresolved);
    }

    /** The shapes of citation the scan read none of: a check that read nothing judged nothing. */
    private static List<String> unread(Survey survey) {
        Map<String, Integer> read = new LinkedHashMap<>();
        read.put("test class", survey.classes());
        read.put("member written after its class", survey.attached());
        read.put("member written alone", survey.alone());
        read.put("dated change", survey.datedChanges());
        read.put("change column", survey.changeColumns());
        return read.entrySet().stream()
                .filter(shape -> shape.getValue() == 0)
                .map(shape -> "no " + shape.getKey() + " was read in " + PAGES)
                .toList();
    }

    private static List<String> refusals(Survey survey, Map<Mention, String> mentions) {
        List<String> refusals = new ArrayList<>();
        Set<Mention> used = new TreeSet<>();
        for (Unresolved citation : survey.unresolved()) {
            Mention mention = citation.mention();
            if (mentions.containsKey(mention)) {
                used.add(mention);
            } else {
                refusals.add(PAGES + mention.page() + ":" + citation.line() + " `" + mention.citation() + "` "
                        + citation.reason());
            }
        }
        new TreeMap<>(mentions).forEach((mention, reason) -> {
            if (!used.contains(mention)) {
                refusals.add("the mention " + mention + " is stale: the page does not carry it, or it resolves");
            } else if (reason.isBlank()) {
                refusals.add("the mention " + mention + " has no reason");
            }
        });
        return refusals;
    }

    private static void plantKeptTest(Path root) throws IOException {
        plant(root, "module/src/test/java/com/morpheus/KeptTest.java", """
                class KeptTest {
                    @Test
                    void holds() {
                    }
                    // void renamed() {}
                }
                """);
    }

    private static void plant(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
