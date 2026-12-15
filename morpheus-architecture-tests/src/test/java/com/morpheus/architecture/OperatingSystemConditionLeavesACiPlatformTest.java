package com.morpheus.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No operating-system condition on a test switches it off on both platforms of continuous integration.
 *
 * <p>{@code SkippedTestReasonGateTest} accepts any skip whose reason is an operating-system condition, whatever the
 * system. A test annotated {@code @EnabledOnOs(OS.MAC)}, or whose class says Windows and whose method says Linux, is
 * skipped on the Linux and the Windows runner alike, accepted by that gate, and switched off for good without
 * {@code @Disabled} and without a ticket. A run sees only the reports of its own platform, so the judgement is made on
 * the sources: the systems a test is enabled on are the intersection of its class's, its enclosing classes' and its
 * own, and that set must hold Linux or Windows.</p>
 *
 * <p>Intent: a test that an operating-system condition leaves enabled on neither CI platform is refused. The mechanism
 * is textual: the target is the test sources of every module, which this module does not import, and a condition is an
 * annotation argument that bytecode analysis of this module could not see. A condition whose argument is not a literal
 * {@code OS} constant is refused by name, since the rule could not judge it, and so is a composed annotation that
 * carries a condition, which would hide one.</p>
 */
@CoherenceCheck
class OperatingSystemConditionLeavesACiPlatformTest {

    private static final Set<OperatingSystem> CI_PLATFORMS = EnumSet.of(OperatingSystem.LINUX, OperatingSystem.WINDOWS);
    private static final Pattern TEST_DECLARATION = Pattern.compile(
            "@(Test|TestFactory|ParameterizedTest|RepeatedTest|TestTemplate)\\b");
    private static final Pattern CONDITION = Pattern.compile("@(EnabledOnOs|DisabledOnOs)\\s*\\(");
    private static final Pattern CLASS_KEYWORD = Pattern.compile("(?<![.\\w])(class|interface|enum|record)\\s+[A-Z]\\w*");
    private static final Pattern ANNOTATION_TYPE = Pattern.compile("@interface\\s+[A-Z]\\w*");
    private static final Pattern ARGUMENT_NAME = Pattern.compile("\\b(?:value|disabledReason)\\s*=");
    private static final Pattern OPERATING_SYSTEM_TOKEN = Pattern.compile("(?:OS\\.)?([A-Z][A-Z_]*)");
    private static final Pattern CONDITION_PARTS = Pattern.compile(
            "@(EnabledOnOs|DisabledOnOs)\\s*\\((.*)\\)", Pattern.DOTALL);
    private static final String TEST_SOURCES = "/src/test/java/";

    /** The constants of {@code org.junit.jupiter.api.condition.OS}, spelled here so the rule needs no JUnit type. */
    private enum OperatingSystem {
        AIX, FREEBSD, LINUX, MAC, OPENBSD, SOLARIS, WINDOWS, OTHER
    }

    @Test
    void noOperatingSystemConditionOfTheRepositoryDisablesATestOnBothCiPlatforms() {
        List<String> refused = refusedConditionsIn(RepositoryRoot.locate());

        assertEquals(List.of(), refused,
                "these tests are enabled on neither Linux nor Windows, so no CI platform runs them: a test is skipped "
                        + "by an operating-system condition only on a platform that cannot run it");
    }

    @Test
    void theRealRepositoryHoldsOperatingSystemConditionsThatTheRuleReads() {
        Path root = RepositoryRoot.locate();
        long conditions = RepositoryTree.files(root).stream()
                .filter(OperatingSystemConditionLeavesACiPlatformTest::isATestSource)
                .map(OperatingSystemConditionLeavesACiPlatformTest::read)
                .mapToLong(source -> CONDITION.matcher(TestSourceText.code(source)).results().count())
                .sum();

        assertTrue(conditions > 0, "no operating-system condition found in the test sources: the scan reads nothing");
    }

    @Test
    void aTestEnabledOnMacOnlyIsRefusedWithItsClassMethodAndCondition() {
        List<String> refused = refusedConditionsOf("MacOnlyTest", """
                class MacOnlyTest {
                    @Test
                    @EnabledOnOs(OS.MAC)
                    void runsOnMacOnly() {
                    }
                }
                """);

        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.get(0).contains("MacOnlyTest#runsOnMacOnly"), refused.get(0));
        assertTrue(refused.get(0).contains("@EnabledOnOs(OS.MAC)"), refused.get(0));
    }

    @Test
    void aTestDisabledOnBothCiPlatformsIsRefused() {
        List<String> refused = refusedConditionsOf("BothTest", """
                class BothTest {
                    @DisabledOnOs({OS.LINUX, OS.WINDOWS})
                    @Test
                    void neverRuns() {
                    }
                }
                """);

        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.get(0).contains("BothTest#neverRuns"), refused.get(0));
    }

    @Test
    void aClassConditionAndAMethodConditionThatExcludeEachOtherAreRefusedTogether() {
        List<String> refused = refusedConditionsOf("ExcludingTest", """
                @EnabledOnOs(OS.WINDOWS)
                class ExcludingTest {
                    @Test
                    @EnabledOnOs(OS.LINUX)
                    void windowsAndLinux() {
                    }

                    @Test
                    void windowsOnly() {
                    }
                }
                """);

        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.get(0).contains("ExcludingTest#windowsAndLinux"), refused.get(0));
        assertTrue(refused.get(0).contains("@EnabledOnOs(OS.WINDOWS)")
                && refused.get(0).contains("@EnabledOnOs(OS.LINUX)"), refused.get(0));
    }

    @Test
    void aConditionOfANestedClassIsCombinedWithItsEnclosingClass() {
        List<String> refused = refusedConditionsOf("OuterTest", """
                @DisabledOnOs(OS.WINDOWS)
                class OuterTest {
                    @Nested
                    @EnabledOnOs(OS.WINDOWS)
                    class InnerTest {
                        @Test
                        void never() {
                        }
                    }
                }
                """);

        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.get(0).contains("never"), refused.get(0));
    }

    @Test
    void aTestForOneCiPlatformOrBothIsAccepted() {
        assertEquals(List.of(), refusedConditionsOf("PlatformTest", """
                class PlatformTest {
                    @Test
                    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
                    void windows() {
                    }

                    @Test
                    @EnabledOnOs({OS.LINUX, OS.MAC})
                    void linux() {
                    }

                    @Test
                    @DisabledOnOs(OS.WINDOWS)
                    void everythingButWindows() {
                    }

                    @ParameterizedTest
                    @DisabledOnOs({OS.MAC, OS.AIX})
                    void everythingButMac(String value) {
                    }
                }
                """));
    }

    @Test
    void aConditionThatIsNotALiteralConstantIsRefusedByItsName() {
        List<String> refused = refusedConditionsOf("DynamicTest", """
                class DynamicTest {
                    @Test
                    @EnabledOnOs(SELECTED)
                    void selected() {
                    }

                    @Test
                    @EnabledOnOs(value = OS.LINUX, architectures = "aarch64")
                    void architecture() {
                    }
                }
                """);

        assertEquals(2, refused.size(), refused.toString());
        assertTrue(refused.get(0).contains("DynamicTest#selected") && refused.get(0).contains("cannot be judged"),
                refused.get(0));
        assertTrue(refused.get(1).contains("DynamicTest#architecture") && refused.get(1).contains("cannot be judged"),
                refused.get(1));
    }

    @Test
    void aComposedAnnotationThatCarriesAConditionIsRefused() {
        List<String> refused = refusedConditionsOf("OnMac", """
                @EnabledOnOs(OS.MAC)
                @interface OnMac {
                }
                """);

        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.get(0).contains("OnMac") && refused.get(0).contains("composed"), refused.get(0));
    }

    @Test
    void aConditionNamedInACommentOrATextBlockIsNotACondition() {
        assertEquals(List.of(), refusedConditionsOf("QuotedTest", """
                /** {@code @EnabledOnOs(OS.MAC)} is refused by this rule. */
                class QuotedTest {
                    // @EnabledOnOs(OS.MAC)
                    String fixture = \"\"\"
                            @EnabledOnOs(OS.MAC)
                            \"\"\";

                    @Test
                    void plain() {
                    }
                }
                """));
    }

    @Test
    void theScanReadsTheTestSourcesOfEveryModuleAndNamesTheFile(@TempDir Path root) throws IOException {
        Path accepted = root.resolve("morpheus-a/src/test/java/p/PlatformTest.java");
        Path refused = root.resolve("morpheus-b/src/test/java/p/MacOnlyTest.java");
        Path elsewhere = root.resolve("morpheus-b/docs/MacOnly.java");
        Files.createDirectories(accepted.getParent());
        Files.createDirectories(refused.getParent());
        Files.createDirectories(elsewhere.getParent());
        Files.writeString(accepted, "class PlatformTest {\n@Test @EnabledOnOs(OS.WINDOWS) void windows() {}\n}\n");
        Files.writeString(refused, "class MacOnlyTest {\n@Test @EnabledOnOs(OS.MAC) void mac() {}\n}\n");
        Files.writeString(elsewhere, "class MacOnly {\n@Test @EnabledOnOs(OS.MAC) void mac() {}\n}\n");

        List<String> found = refusedConditionsIn(root);

        assertEquals(1, found.size(), found.toString());
        assertTrue(found.get(0).startsWith("morpheus-b/src/test/java/p/MacOnlyTest.java: "), found.get(0));
    }

    private static List<String> refusedConditionsIn(Path root) {
        List<String> refused = new ArrayList<>();
        for (Path file : RepositoryTree.files(root)) {
            if (isATestSource(file)) {
                String relative = root.relativize(file).toString().replace('\\', '/');
                String simpleName = file.getFileName().toString().replace(".java", "");
                refusedConditionsOf(simpleName, read(file)).forEach(finding -> refused.add(relative + ": " + finding));
            }
        }
        return refused;
    }

    private static boolean isATestSource(Path file) {
        return file.toString().replace('\\', '/').contains(TEST_SOURCES) && file.toString().endsWith(".java");
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** What is wrong, one finding per test method or annotation type, in the order of the source. */
    private static List<String> refusedConditionsOf(String simpleName, String source) {
        String code = TestSourceText.code(source);
        List<String> findings = new ArrayList<>();

        Matcher annotationType = ANNOTATION_TYPE.matcher(code);
        while (annotationType.find()) {
            String header = code.substring(boundaryBefore(code, annotationType.start()), annotationType.end());
            if (CONDITION.matcher(header).find()) {
                findings.add(simpleName + ": a composed annotation carries an operating-system condition, which "
                        + "would hide it from this rule: " + name(annotationType.group()));
            }
        }

        Matcher test = TEST_DECLARATION.matcher(code);
        while (test.find()) {
            int headerStart = boundaryBefore(code, test.start());
            int headerEnd = headerEnd(code, test.end());
            String header = code.substring(headerStart, headerEnd);
            List<String> conditions = new ArrayList<>(conditionsIn(header));
            for (int[] enclosing : enclosingClassSpans(code, test.start())) {
                conditions.addAll(conditionsIn(code.substring(boundaryBefore(code, enclosing[0]), enclosing[0])));
            }
            String problem = judge(conditions);
            if (problem != null) {
                findings.add(simpleName + "#" + methodName(header) + ": " + problem);
            }
        }
        return findings;
    }

    private static String judge(List<String> conditions) {
        Set<OperatingSystem> enabled = EnumSet.allOf(OperatingSystem.class);
        for (String condition : conditions) {
            Matcher parts = CONDITION_PARTS.matcher(condition);
            if (!parts.matches()) {
                return "a condition cannot be judged: " + condition;
            }
            Set<OperatingSystem> named = EnumSet.noneOf(OperatingSystem.class);
            for (String token : ARGUMENT_NAME.matcher(parts.group(2)).replaceAll(" ").split("[\\s,{}]+")) {
                if (token.isEmpty()) {
                    continue;
                }
                Matcher constant = OPERATING_SYSTEM_TOKEN.matcher(token);
                if (!constant.matches() || !isAnOperatingSystem(constant.group(1))) {
                    return "a condition cannot be judged, its argument is not a literal OS constant: " + condition;
                }
                named.add(OperatingSystem.valueOf(constant.group(1)));
            }
            if (named.isEmpty()) {
                return "a condition cannot be judged, it names no OS constant: " + condition;
            }
            if (parts.group(1).equals("EnabledOnOs")) {
                enabled.retainAll(named);
            } else {
                enabled.removeAll(named);
            }
        }
        boolean runsOnACiPlatform = enabled.stream().anyMatch(CI_PLATFORMS::contains);
        return runsOnACiPlatform ? null
                : "enabled on " + enabled + " only by " + String.join(" and ", conditions);
    }

    private static boolean isAnOperatingSystem(String name) {
        for (OperatingSystem candidate : OperatingSystem.values()) {
            if (candidate.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** The {@code @EnabledOnOs(...)} and {@code @DisabledOnOs(...)} annotations of a declaration header, as written. */
    private static List<String> conditionsIn(String header) {
        List<String> conditions = new ArrayList<>();
        Matcher condition = CONDITION.matcher(header);
        while (condition.find()) {
            int close = closingParenthesis(header, condition.end());
            conditions.add(header.substring(condition.start(), Math.min(header.length(), close + 1))
                    .replaceAll("\\s+", " "));
        }
        return conditions;
    }

    /** The braces of every class, interface, enum or record whose body holds {@code position}, outermost first. */
    private static List<int[]> enclosingClassSpans(String code, int position) {
        List<int[]> spans = new ArrayList<>();
        Matcher declaration = CLASS_KEYWORD.matcher(code);
        while (declaration.find() && declaration.start() < position) {
            int open = code.indexOf('{', declaration.end());
            if (open < 0) {
                continue;
            }
            int close = closingBrace(code, open + 1);
            if (open < position && position < close) {
                spans.add(new int[] {declaration.start(), close});
            }
        }
        return spans;
    }

    /**
     * The start of the declaration that holds {@code position}: just after the previous {@code ;}, {@code {} or
     * {@code }} outside parentheses, so the braces of an annotation argument do not end a header.
     */
    private static int boundaryBefore(String code, int position) {
        int depth = 0;
        int index = position;
        while (index > 0) {
            char previous = code.charAt(index - 1);
            depth += previous == ')' ? 1 : previous == '(' ? -1 : 0;
            if (depth <= 0 && (previous == ';' || previous == '{' || previous == '}')) {
                break;
            }
            index--;
        }
        return index;
    }

    /** The end of a method header that starts at {@code from}: its first {@code {} or {@code ;} outside parentheses. */
    private static int headerEnd(String code, int from) {
        int depth = 0;
        for (int index = from; index < code.length(); index++) {
            char character = code.charAt(index);
            depth += character == '(' ? 1 : character == ')' ? -1 : 0;
            if (depth == 0 && (character == '{' || character == ';')) {
                return index;
            }
        }
        return code.length();
    }

    private static int closingParenthesis(String code, int from) {
        int depth = 1;
        for (int index = from; index < code.length(); index++) {
            depth += code.charAt(index) == '(' ? 1 : code.charAt(index) == ')' ? -1 : 0;
            if (depth == 0) {
                return index;
            }
        }
        return code.length() - 1;
    }

    private static int closingBrace(String code, int from) {
        int depth = 1;
        for (int index = from; index < code.length(); index++) {
            depth += code.charAt(index) == '{' ? 1 : code.charAt(index) == '}' ? -1 : 0;
            if (depth == 0) {
                return index;
            }
        }
        return code.length();
    }

    private static String methodName(String header) {
        String declaration = header;
        Matcher annotation = Pattern.compile("@\\w+(?:\\.\\w+)*\\s*").matcher(declaration);
        StringBuilder stripped = new StringBuilder();
        int at = 0;
        while (annotation.find(at)) {
            stripped.append(declaration, at, annotation.start());
            at = annotation.end();
            if (at < declaration.length() && declaration.charAt(at) == '(') {
                at = closingParenthesis(declaration, at + 1) + 1;
            }
        }
        stripped.append(declaration.substring(Math.min(at, declaration.length())));
        Matcher method = Pattern.compile("(\\w+)\\s*\\(").matcher(stripped);
        return method.find() ? method.group(1) : "?";
    }

    private static String name(String annotationTypeDeclaration) {
        return annotationTypeDeclaration.replace("@interface", "").trim();
    }
}
