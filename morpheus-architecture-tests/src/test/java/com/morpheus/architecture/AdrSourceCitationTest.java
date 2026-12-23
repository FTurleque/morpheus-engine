package com.morpheus.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A file or a test that a decision record in force cites in a code span exists in the repository.
 *
 * <p>A record tells its reader where its rule is held, and {@code archgate review-context} hands that text to agents: a
 * citation of a file or a test that is gone sends them after a proof nobody runs. A Markdown link is resolved by
 * {@code RepositoryDocumentationCoherenceTest}; a code span is resolved here.</p>
 *
 * <p>Two shapes are judged, and every other span is left alone:</p>
 * <ul>
 *   <li>a <em>test</em> is a class name that ends in {@code Test}, {@code Gate} or {@code IT}, with the folders written
 *       before it and the member written after it, which that class has to declare;</li>
 *   <li>a <em>path</em> is two or more plain name segments separated by {@code /} that end in an extension or start with
 *       a folder of the root. A shortened path resolves when its segments, whole and in that order, close the path of a
 *       file or of a folder.</li>
 * </ul>
 *
 * <p>A path under {@code docs/project/} is a dated record and is not judged. A fenced block is an example, not a span.
 * Names are compared with their case, whatever the file system. A production class named without its path is not judged:
 * prose names an option that was set aside the same way.</p>
 */
@CoherenceCheck
class AdrSourceCitationTest {

    private static final String REGISTRY = "docs/architecture/adr/";
    private static final String DATED_RECORDS = "docs/project/";
    private static final String TEST_SOURCES = "/src/test/java/";

    /** What a record writes in the shape of a citation without naming a source of the repository, with the reason. */
    private static final Map<Mention, String> MENTIONS = Map.of(
            new Mention("BE-0028", "a/b/spec.md"),
            "an example of a source key, compared with its backslash form on Linux",
            new Mention("GEN-0185", "com/morpheus/mcp/server/MorpheusMcpServer.class"),
            "an entry the portable build requires inside the distributed JAR",
            new Mention("GEN-0185", "io/modelcontextprotocol/server/McpServer.class"),
            "an entry of a third-party library the portable build requires inside the distributed JAR",
            new Mention("GEN-0185", "com/morpheus/api/local/MorpheusHttpServer.class"),
            "an entry the portable build requires inside the distributed JAR");

    private static final Pattern RECORD_IN_FORCE = Pattern.compile("^([A-Z]+-\\d{4})-.*\\.md$");
    private static final Pattern FENCE = Pattern.compile("^\\s*+(?:```|~~~)");
    private static final Pattern CODE_SPAN = Pattern.compile("(`++)([^`]++)\\1(?!`)");
    private static final Pattern PATH = Pattern.compile("\\.?+\\w[\\w.-]*+(?:/\\.?+\\w[\\w.-]*+)++/?");
    private static final Pattern EXTENSION = Pattern.compile("\\.[A-Za-z]\\w*+$");
    private static final Pattern TEST = Pattern.compile("(?<![\\w*…])((?:[\\w.-]++/)*+)"
            + "([A-Z]\\w*(?:Test|Gate|[a-z0-9]IT))(?![\\w*])(?:\\.java|\\.class)?+(?:[.#](\\w++))?");
    private static final Set<String> NOT_A_TYPE =
            Set.of("return", "new", "throw", "else", "case", "yield", "assert", "package", "import");

    @Test
    void everySourceARecordInForceCitesExistsOrIsAMentionWithItsReason() throws IOException {
        Path root = RepositoryRoot.locate();
        Survey survey = survey(root);

        assertAll(
                () -> assertTrue(survey.paths() > 0, "no path was read in " + REGISTRY + ": the scan judged nothing"),
                () -> assertTrue(survey.tests() > 0, "no test was read in " + REGISTRY + ": the scan judged nothing"),
                () -> assertEquals(List.of(), refusals(survey, MENTIONS),
                        "a decision record in force cites a source that does not exist: cite the one that holds the rule "
                                + "today, or give the mention its reason in MENTIONS when it names no source"));
    }

    @Test
    void aPathThatNamesNothingIsRefusedWithItsRecordItsLineAndItsText(@TempDir Path root) throws IOException {
        plant(root, "config/limits.properties", "a=1\n");
        plant(root, "module/src/code/com/morpheus/Server.java", "class Server {}\n");
        plant(root, "docs/architecture/adr/ARCH-0001-a.md", """
                # Titre

                `config/limits.properties`, `module/src/`, `morpheus/Server.java` et `module/src/code` existent.
                `config/removed.properties` et `config/absent` non, pas plus que
                `com/Server.java` : ses segments ne se suivent pas ; `Config/limits.properties` diffère par la casse.
                """);

        assertEquals(List.of(
                        "docs/architecture/adr/ARCH-0001-a.md:4 `config/removed.properties` names no file or folder",
                        "docs/architecture/adr/ARCH-0001-a.md:4 `config/absent` names no file or folder",
                        "docs/architecture/adr/ARCH-0001-a.md:5 `com/Server.java` names no file or folder",
                        "docs/architecture/adr/ARCH-0001-a.md:5 `Config/limits.properties` names no file or folder"),
                refusals(survey(root), Map.of()));
        assertEquals(8, survey(root).paths());
    }

    @Test
    void aDatedRecordAFencedBlockAndASpanOfAnotherShapeAreNotJudged(@TempDir Path root) throws IOException {
        plant(root, "docs/architecture/adr/ARCH-0001-a.md", """
                `docs/project/audits/2026-01-01/findings.md`, `/api/v1`, `POST /api/v1/projects`, `tools/list`,
                `scripts/validate-m21.*`, `schemas/<nom>/schema.yaml`, `bin/java`, `module-info.java`, `EXPLICIT`,
                `*ArchitectureTest` et `a\\b/spec.md`.

                ```text
                config/removed.properties
                `RemovedTest`
                ```
                """);
        plant(root, "docs/architecture/adr/README.md", "`config/removed.properties`\n");
        plant(root, "docs/project/history/adr/ARCH-0002-b.md", "`config/removed.properties`\n");

        assertEquals(new Survey(0, 0, List.of()), survey(root));
    }

    @Test
    void aTestThatIsGoneOrDoesNotDeclareTheCitedMemberIsRefused(@TempDir Path root) throws IOException {
        plant(root, "module/src/test/java/com/morpheus/m22/KeptTest.java", """
                class KeptTest {
                    static final Set<String> NAMED = Set.of();
                    @Test
                    void holds() {
                        return called();
                    }
                    // void commented() {}
                    record Row(String name) {}
                }
                """);
        plant(root, "module/src/code/com/morpheus/ShippedGate.java", "class ShippedGate {}\n");
        plant(root, "docs/architecture/adr/ARCH-0001-a.md", """
                `KeptTest`, `KeptTest#holds`, `KeptTest.holds()`, `KeptTest.NAMED`, `KeptTest.Row`, `m22/KeptTest#holds`,
                `KeptTest.java` et `./mvnw test -Dtest=KeptTest` existent.
                `RemovedTest#holds` ; `KeptTest#renamed` ; `KeptTest#called` ;
                `KeptTest#commented` ; `m23/KeptTest` ; `ShippedGate`.
                """);

        assertEquals(List.of(
                        "docs/architecture/adr/ARCH-0001-a.md:3 `RemovedTest#holds` names no test class",
                        "docs/architecture/adr/ARCH-0001-a.md:3 `KeptTest#renamed` names no member KeptTest declares",
                        "docs/architecture/adr/ARCH-0001-a.md:3 `KeptTest#called` names no member KeptTest declares",
                        "docs/architecture/adr/ARCH-0001-a.md:4 `KeptTest#commented` names no member KeptTest declares",
                        "docs/architecture/adr/ARCH-0001-a.md:4 `m23/KeptTest` names no test class",
                        "docs/architecture/adr/ARCH-0001-a.md:4 `ShippedGate` names no test class"),
                refusals(survey(root), Map.of()));
        assertEquals(14, survey(root).tests());
    }

    @Test
    void theLineIsTheSameWhateverTheLineEndings(@TempDir Path root) throws IOException {
        plant(root, "docs/architecture/adr/ARCH-0001-a.md",
                "# Titre\r\n\r\n```text\r\n`\r\n```\r\n\r\n`un span\r\nsur deux lignes` puis `config/removed.md`\r\n");

        assertEquals(List.of("docs/architecture/adr/ARCH-0001-a.md:8 `config/removed.md` names no file or folder"),
                refusals(survey(root), Map.of()));
    }

    @Test
    void aMentionIsAdmittedForItsOwnRecordAndRefusedWhenItIsStaleOrHasNoReason(@TempDir Path root)
            throws IOException {
        plant(root, "config/kept.md", "Présent.\n");
        plant(root, "docs/architecture/adr/ARCH-0001-a.md", "`a/b/spec.md`, `config/kept.md` et `lib/x.class`.\n");
        plant(root, "docs/architecture/adr/ARCH-0002-b.md", "`a/b/spec.md`\n");
        Survey survey = survey(root);

        assertEquals(List.of("docs/architecture/adr/ARCH-0002-b.md:1 `a/b/spec.md` names no file or folder"),
                refusals(survey, Map.of(
                        new Mention("ARCH-0001", "a/b/spec.md"), "an example",
                        new Mention("ARCH-0001", "lib/x.class"), "an archive entry")));
        assertEquals(List.of(
                        "the mention ARCH-0001 `config/kept.md` is stale: the record does not carry it, or it resolves",
                        "the mention ARCH-0001 `lib/gone.class` is stale: the record does not carry it, or it resolves",
                        "the mention ARCH-0001 `lib/x.class` has no reason"),
                refusals(survey, Map.of(
                        new Mention("ARCH-0001", "a/b/spec.md"), "an example",
                        new Mention("ARCH-0002", "a/b/spec.md"), "an example",
                        new Mention("ARCH-0001", "lib/x.class"), " ",
                        new Mention("ARCH-0001", "lib/gone.class"), "an archive entry",
                        new Mention("ARCH-0001", "config/kept.md"), "a file")));
    }

    /** A citation as its record writes it. */
    private record Mention(String adr, String citation) implements Comparable<Mention> {
        @Override
        public int compareTo(Mention other) {
            return toString().compareTo(other.toString());
        }

        @Override
        public String toString() {
            return adr + " `" + citation + "`";
        }
    }

    /** A citation that does not resolve, where it is written and why. */
    private record Unresolved(Mention mention, String where, String reason) {
    }

    /** How many citations of each shape were judged, and those that do not resolve. */
    private record Survey(int paths, int tests, List<Unresolved> unresolved) {
    }

    /** The files of the repository: their paths from the root, and what a citation finds among them. */
    private record Sources(Path root, List<String> files, Set<String> rootFolders) {

        static Sources of(Path root) {
            List<String> files = RepositoryTree.files(root).stream()
                    .map(file -> root.relativize(file).toString().replace('\\', '/'))
                    .toList();
            Set<String> rootFolders = new TreeSet<>();
            files.stream().filter(file -> file.contains("/"))
                    .forEach(file -> rootFolders.add(file.substring(0, file.indexOf('/'))));
            return new Sources(root, files, rootFolders);
        }

        boolean isPath(String span) {
            return PATH.matcher(span).matches()
                    && (EXTENSION.matcher(span).find() || rootFolders.contains(span.substring(0, span.indexOf('/'))));
        }

        boolean holds(String path) {
            String segments = "/" + (path.endsWith("/") ? path : path + "/");
            return files.stream().anyMatch(file -> ("/" + file + "/").contains(segments));
        }

        /** The tests a span names; the path of a Java file is judged as a path. */
        List<MatchResult> testsCitedBy(String span) {
            return isPath(span) && span.endsWith(".java") ? List.of() : TEST.matcher(span).results().toList();
        }

        List<String> unresolvedTests(List<MatchResult> cited) throws IOException {
            List<String> reasons = new ArrayList<>();
            for (MatchResult test : cited) {
                List<String> testClasses = testClass(test.group(1), test.group(2));
                if (testClasses.isEmpty()) {
                    reasons.add("names no test class");
                } else if (test.group(3) != null && !declares(testClasses, test.group(3))) {
                    reasons.add("names no member " + test.group(2) + " declares");
                }
            }
            return reasons;
        }

        List<String> testClass(String folders, String name) {
            String suffix = "/" + folders + name + ".java";
            return files.stream()
                    .map(file -> "/" + file)
                    .filter(file -> file.contains(TEST_SOURCES) && file.endsWith(suffix))
                    .toList();
        }

        boolean declares(List<String> testClasses, String member) throws IOException {
            for (String testClass : testClasses) {
                if (declares(TestSourceText.code(Files.readString(root.resolve(testClass.substring(1)))), member)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean declares(String code, String member) {
            Matcher declaration = Pattern.compile("(\\b\\w++|[>\\]])\\s++" + Pattern.quote(member)
                    + "\\s*+(?:[(=;<{]|extends\\b|implements\\b)")
                    .matcher(code);
            while (declaration.find()) {
                if (!NOT_A_TYPE.contains(declaration.group(1))) {
                    return true;
                }
            }
            return false;
        }
    }

    private static Survey survey(Path root) throws IOException {
        Sources sources = Sources.of(root);
        int paths = 0;
        int tests = 0;
        List<Unresolved> unresolved = new ArrayList<>();
        for (Map.Entry<String, String> adr : recordsInForce(root).entrySet()) {
            Matcher name = RECORD_IN_FORCE.matcher(adr.getKey());
            String id = name.matches() ? name.group(1) : adr.getKey();
            List<String> lines = adr.getValue().lines().toList();
            for (Span span : spans(lines)) {
                List<MatchResult> cited = sources.testsCitedBy(span.text());
                List<String> reasons = List.of();
                if (!cited.isEmpty()) {
                    tests += cited.size();
                    reasons = sources.unresolvedTests(cited);
                } else if (sources.isPath(span.text()) && !span.text().startsWith(DATED_RECORDS)) {
                    paths++;
                    reasons = sources.holds(span.text()) ? List.of() : List.of("names no file or folder");
                }
                String where = REGISTRY + adr.getKey() + ":" + span.line();
                reasons.forEach(reason ->
                        unresolved.add(new Unresolved(new Mention(id, span.text()), where, reason)));
            }
        }
        return new Survey(paths, tests, unresolved);
    }

    private static List<String> refusals(Survey survey, Map<Mention, String> mentions) {
        List<String> refusals = new ArrayList<>();
        Set<Mention> used = new TreeSet<>();
        for (Unresolved citation : survey.unresolved()) {
            if (mentions.containsKey(citation.mention())) {
                used.add(citation.mention());
            } else {
                refusals.add(citation.where() + " `" + citation.mention().citation() + "` " + citation.reason());
            }
        }
        new TreeMap<>(mentions).forEach((mention, reason) -> {
            if (!used.contains(mention)) {
                refusals.add("the mention " + mention + " is stale: the record does not carry it, or it resolves");
            } else if (reason.isBlank()) {
                refusals.add("the mention " + mention + " has no reason");
            }
        });
        return refusals;
    }

    private record Span(int line, String text) {
    }

    /** The code spans of a record, paragraph by paragraph: an unpaired backtick does not shift the spans after it. */
    private static List<Span> spans(List<String> lines) {
        List<Span> spans = new ArrayList<>();
        StringBuilder paragraph = new StringBuilder();
        int first = 1;
        boolean fenced = false;
        for (int index = 0; index <= lines.size(); index++) {
            String line = index < lines.size() ? lines.get(index) : "";
            boolean fence = FENCE.matcher(line).find();
            if (fence || fenced || line.isBlank()) {
                addSpans(paragraph.toString(), first, spans);
                paragraph.setLength(0);
                first = index + 2;
                fenced ^= fence;
            } else {
                paragraph.append(line).append('\n');
            }
        }
        return spans;
    }

    private static void addSpans(String paragraph, int first, List<Span> spans) {
        Matcher span = CODE_SPAN.matcher(paragraph);
        while (span.find()) {
            int line = first + (int) paragraph.substring(0, span.start()).chars().filter(c -> c == '\n').count();
            spans.add(new Span(line, span.group(2).strip()));
        }
    }

    private static Map<String, String> recordsInForce(Path root) throws IOException {
        Map<String, String> records = new TreeMap<>();
        try (Stream<Path> files = Files.list(root.resolve(REGISTRY))) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (RECORD_IN_FORCE.matcher(name).matches()) {
                    records.put(name, Files.readString(file));
                }
            }
        }
        return records;
    }

    private static void plant(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
