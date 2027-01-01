package com.morpheus.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No test passes without a proof because of the operating system it runs on.
 *
 * <p>A test that returns on its first line outside Windows is reported as passed on Linux, where it proved nothing:
 * neither {@code SkippedTestReasonGateTest} nor {@code OperatingSystemConditionLeavesACiPlatformTest} sees a skip. A
 * test that holds on one system declares it with {@code @EnabledOnOs} or {@code @DisabledOnOs} and a reason, so that
 * the report shows it skipped elsewhere.</p>
 *
 * <p>Intent: no test source leaves a method without a value depending on the operating system. The mechanism is
 * textual: the target is the test sources of every module, which this module does not import. An {@code if} is refused
 * when its condition names a system and one of its branches ends with {@code return;}. A branch that returns a value is
 * accepted: it chooses, it does not cut a proof short. An {@code if} on the system that has no {@code else} and ends a
 * test method is refused too: on the other systems the test ends without what it holds.</p>
 *
 * <p>The rule reads names and two shapes. These escape it and are left to the review: a condition that asks the system
 * through a neutral name, such as a boolean computed elsewhere, a path separator or a file attribute view; a proof held
 * in a condition inside a loop, a {@code try} or a helper; an {@code else if} on something else whose block returns
 * after other statements; a {@code switch} on the system; a {@code catch} that returns. It does not ask either for the
 * reason of an operating-system condition.</p>
 */
@CoherenceCheck
class OperatingSystemEarlyReturnTest {

    private static final String TEST_SOURCES = "/src/test/java/";
    private static final Pattern IF = Pattern.compile("\\bif\\s*\\(");
    private static final Pattern TEST_DECLARATION = Pattern.compile(
            "@(Test|TestFactory|ParameterizedTest|RepeatedTest|TestTemplate)\\b");
    private static final Pattern END_OF_BLOCK = Pattern.compile("\\s*}");
    private static final Pattern ELSE = Pattern.compile("\\s*else\\b");
    private static final Pattern ENDS_WITH_AN_EMPTY_RETURN = Pattern.compile("\\b(return\\s*;)[\\s}]*$");

    /** A system named by an identifier: {@code windowSize} and a message authentication code named {@code mac} are not. */
    private static final Pattern NAMED_SYSTEM = Pattern.compile("[Ww]indows(?![a-z])|WINDOWS|[Ll]inux|LINUX"
            + "|\\bisMac\\b|[Mm]ac(?:OS|Os)|\\bMAC(?:_?OS)?\\b|\\bosName\\b|\\bOS_NAME\\b|\\bOS\\.(?:current|[A-Z])");
    private static final Pattern SYSTEM_PROPERTY = Pattern.compile("\"os\\.name\"");

    @Test
    void noTestSourceOfTheRepositoryReturnsEarlyDependingOnTheSystem() throws IOException {
        assertEquals(List.of(), earlyReturnsIn(RepositoryRoot.locate()),
                "these conditions make a test pass without a proof on a system: declare the system with @EnabledOnOs or "
                        + "@DisabledOnOs and a disabledReason, so that the report shows the test skipped, use else when "
                        + "both branches prove something, or move this part to a test declared for that system");
    }

    @Test
    void theScanReadsTheTestSourcesOfTheRealRepository() {
        List<Path> sources = testSources(RepositoryRoot.locate());

        assertTrue(sources.size() > 200, () -> "the scan must cover the whole test tree, found only " + sources.size()
                + " sources");
    }

    @Test
    void anEmptyReturnUnderAConditionOnTheSystemIsRefusedInEachOfItsForms() {
        for (String statement : List.of(
                "if (!windows()) {\n return;\n }",
                "if (!isWindows()) return;",
                "if (!WINDOWS)\n return;",
                "if (OS.LINUX.isCurrentOs()) { return; }",
                "if (OS.current() != OS.WINDOWS) { return; }",
                "if (isMac() || MACOS) { return; }",
                "if (!System.getProperty(\"os.name\").toLowerCase(Locale.ROOT).contains(\"win\")) { return; }",
                "if (LINUX) { System.out.println(\"not here\"); return; }",
                "if (WINDOWS) { prove(); } else { return; }",
                "if (WINDOWS) prove(); else return;")) {
            assertEquals(1, earlyReturnsOf(method(statement)).size(), statement);
        }
    }

    @Test
    void aChoiceOrAConditionOnSomethingElseIsAccepted() {
        for (String statement : List.of(
                "if (WINDOWS) { return \"powershell\"; }",
                "if (WINDOWS) return List.of();",
                "if (WINDOWS) { return '\\\\'; }",
                "if (WINDOWS) { prove(); } else { proveOtherwise(); }",
                "if (WINDOWS) { prove(); } if (done) { return; }",
                "if (WINDOWS) { command = \"cmd\"; }\n return;",
                "if (windowSize == 0) { return; }",
                "if (mac == null) { return; }",
                "if (output.contains(\"windows\")) { return; }")) {
            assertEquals(List.of(), earlyReturnsOf(method(statement)), statement);
        }
    }

    @Test
    void aTestWhoseEndIsHeldInAConditionOnTheSystemIsRefused() {
        for (String statement : List.of(
                "if (WINDOWS) { prove(); }",
                "if (WINDOWS) prove();",
                "prepare();\n if (isLinux()) { prepareMore(); prove(); }",
                "if (System.getProperty(\"os.name\").startsWith(\"Linux\")) { prove(); }")) {
            assertEquals(1, earlyReturnsOf(testMethod(statement)).size(), statement);
        }
        for (String statement : List.of(
                "if (WINDOWS) { prove(); } else { proveOtherwise(); }",
                "if (WINDOWS) { prepare(); }\n prove();",
                "if (ready) { prove(); }",
                "for (String shell : shells) { if (WINDOWS) { prepare(); } }\n prove();")) {
            assertEquals(List.of(), earlyReturnsOf(testMethod(statement)), statement);
        }
        assertEquals(List.of(), earlyReturnsOf("""
                class PlantedTest {
                 @Test
                 void planted() {
                 run(() -> { if (WINDOWS) { prepare(); } });
                 }
                }
                """), "the end of a lambda is not the end of the test");
        assertEquals(List.of(), earlyReturnsOf(method("if (WINDOWS) { prepare(); }")),
                "a helper may do more on one system: only a test method proves");
    }

    @Test
    void theFormQuotedInACommentOrALiteralIsNotARetreat() {
        assertEquals(List.of(), earlyReturnsOf("""
                /** {@code if (!windows()) { return; }} is refused by this rule. */
                class QuotedTest {
                    // if (!windows()) { return; }
                    String text = "if (!windows()) { return; }";
                    String fixture = \"""
                            if (!windows()) { return; }
                            \""";
                }
                """));
    }

    @Test
    void theScanReadsTheTestSourcesOfEveryModuleAndNamesTheFileAndTheLine(@TempDir Path root) throws IOException {
        String early = """
                class EarlyTest {
                    void proves() {
                        if (!windows()) {
                            return;
                        }
                    }
                }
                """;
        for (String file : List.of("morpheus-a/src/test/java/p/EarlyTest.java", "morpheus-b/docs/Early.java",
                "morpheus-b/src/test/java/p/early.txt")) {
            Files.createDirectories(root.resolve(file).getParent());
            Files.writeString(root.resolve(file), early);
        }

        assertEquals(List.of("morpheus-a/src/test/java/p/EarlyTest.java:3: if (!windows())"), earlyReturnsIn(root));
    }

    private static String method(String statement) {
        return "class PlantedTest {\n void planted() {\n " + statement + "\n }\n}\n";
    }

    private static String testMethod(String statement) {
        return "class PlantedTest {\n @Test\n @DisabledOnOs({OS.AIX, OS.MAC})\n void planted() throws Exception {\n "
                + statement + "\n }\n}\n";
    }

    private static List<String> earlyReturnsIn(Path root) throws IOException {
        List<String> found = new ArrayList<>();
        for (Path source : testSources(root)) {
            String relative = root.relativize(source).toString().replace('\\', '/');
            earlyReturnsOf(Files.readString(source)).forEach(finding -> found.add(relative + ":" + finding));
        }
        return found;
    }

    private static List<Path> testSources(Path root) {
        return RepositoryTree.files(root).stream()
                .filter(file -> file.toString().replace('\\', '/').contains(TEST_SOURCES))
                .filter(file -> file.toString().endsWith(".java"))
                .toList();
    }

    /** The line and the condition of each refused {@code if}, in the order of the source. */
    private static List<String> earlyReturnsOf(String source) {
        String code = TestSourceText.code(source);
        List<String> found = new ArrayList<>();
        for (Condition condition : conditionsOnTheSystem(source)) {
            int end = endOfStatement(code, condition.end());
            boolean leaves = leaves(source, code, condition.end(), end);
            Matcher otherwise = ELSE.matcher(code).region(end, code.length());
            if (!leaves && otherwise.lookingAt()) {
                leaves = leaves(source, code, otherwise.end(), endOfStatement(code, otherwise.end()));
            }
            if (leaves || endsATestMethod(code, condition.start(), end)) {
                long line = 1 + code.substring(0, condition.start()).chars().filter(character -> character == '\n').count();
                found.add(line + ": " + source.substring(condition.start(), condition.end()).replaceAll("\\s+", " "));
            }
        }
        return found;
    }

    /** The source is read again at the return: once literals are blanked, one that returns a string looks empty. */
    private static boolean leaves(String source, String code, int from, int to) {
        Matcher last = ENDS_WITH_AN_EMPTY_RETURN.matcher(code).region(from, to);
        return last.find() && source.substring(last.start(1), last.end(1)).matches("return\\s*;");
    }

    /** The statement is the last one of the body of a test method, so it has no {@code else} either. */
    private static boolean endsATestMethod(String code, int from, int to) {
        if (!END_OF_BLOCK.matcher(code).region(to, code.length()).lookingAt()) {
            return false;
        }
        int open = from;
        for (int depth = 1; depth > 0 && open > 0; ) {
            open--;
            depth += code.charAt(open) == '}' ? 1 : code.charAt(open) == '{' ? -1 : 0;
        }
        return TEST_DECLARATION.matcher(code.substring(startOfDeclaration(code, open), open)).find();
    }

    /** Just after the previous {@code ;} or brace outside parentheses: an annotation argument may hold braces. */
    private static int startOfDeclaration(String code, int end) {
        int depth = 0;
        for (int index = end; index > 0; index--) {
            char previous = code.charAt(index - 1);
            depth += previous == ')' ? 1 : previous == '(' ? -1 : 0;
            if (depth <= 0 && (previous == ';' || previous == '{' || previous == '}')) {
                return index;
            }
        }
        return 0;
    }

    /** Names are read in the code alone; the system property is a literal, so it is read with the strings kept. */
    private static List<Condition> conditionsOnTheSystem(String source) {
        String code = TestSourceText.code(source);
        String withStrings = TestSourceText.codeAndStrings(source);
        List<Condition> conditions = new ArrayList<>();
        Matcher start = IF.matcher(code);
        while (start.find()) {
            int end = closing(code, start.end() - 1, '(', ')');
            if (NAMED_SYSTEM.matcher(code.substring(start.end(), end)).find()
                    || SYSTEM_PROPERTY.matcher(withStrings.substring(start.end(), end)).find()) {
                conditions.add(new Condition(start.start(), end));
            }
        }
        return conditions;
    }

    /** The end of the block or of the single statement that starts at or after {@code from}. */
    private static int endOfStatement(String code, int from) {
        int start = from;
        while (start < code.length() && Character.isWhitespace(code.charAt(start))) {
            start++;
        }
        if (code.startsWith("{", start)) {
            return closing(code, start, '{', '}');
        }
        int end = code.indexOf(';', start);
        return end < 0 ? code.length() : end + 1;
    }

    /** The offset just after the character that closes the one at {@code open}. */
    private static int closing(String code, int open, char opening, char closing) {
        int depth = 0;
        for (int index = open; index < code.length(); index++) {
            depth += code.charAt(index) == opening ? 1 : code.charAt(index) == closing ? -1 : 0;
            if (depth == 0) {
                return index + 1;
            }
        }
        return code.length();
    }

    private record Condition(int start, int end) {
    }
}
