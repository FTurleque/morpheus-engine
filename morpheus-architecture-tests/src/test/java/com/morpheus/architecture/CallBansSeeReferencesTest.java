package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A ban of the suite on calling a method or a constructor refuses its reference too ({@code Type::method},
 * {@code Type::new}).
 *
 * <p>{@code callMethod}, {@code callConstructor} and {@code callCodeUnit} examine compiled calls only, and so does a
 * hand-written condition that reads {@code getMethodCallsFromSelf} and its like. A forbidden method handed on as a
 * reference passes both without a word. A ban therefore examines accesses ({@code accessTargetWhere},
 * {@code getAccessesFromSelf}), with the predicates of {@link AccessRules}.</p>
 *
 * <p>Intent: no ban of the suite is written with a condition limited to calls. The mechanism is textual: the target is
 * the way a rule is written in a test source, which the bytecode does not show as such. Comments and literals are
 * blanked first. A ban is a statement that starts with {@code noClasses} and its like, the argument of {@code never}
 * or of {@code not}, or an {@code onlyCall…That} restriction, which bans every other call. A requirement to call
 * ({@code classes().should().callMethod}) is accepted: not seeing a reference
 * there refuses the build, it hides nothing. A hand-written read of the calls is accepted when the same member reads
 * the matching references, or is named in {@link #CALLS_ONLY_READS} with its reason.</p>
 *
 * <p>What it does not see: a condition built into a variable or returned by a method, then handed to a ban.</p>
 */
@CoherenceCheck
class CallBansSeeReferencesTest {

    private static final String SUITE_SOURCES = "morpheus-architecture-tests/src/test/java";

    private static final String ARCHITECTURE = "com/morpheus/architecture/";

    /** The members that read calls without the references, each a requirement where a reference would not help. */
    private static final Map<String, String> CALLS_ONLY_READS = Map.of(
            ARCHITECTURE + "ProviderIngestionLimitCatchArchitectureTest#isTheHandlerOfATryWithResources",
            "recognises the handler javac writes, which calls addSuppressed; counting a reference would exempt a "
                    + "clause someone wrote",
            ARCHITECTURE + "ProviderProjectRootArchitectureTest#obtainTheRootBesideEachConstruction",
            "requires one call of the single point per construction: a reference obtains no root",
            ARCHITECTURE + "StateFileCreationArchitectureTest"
                    + "#everyPackageUnderTheRuleHasAClassThatCreatesItsFilesThroughTheHardener",
            "requires a package to create a file through the hardener",
            ARCHITECTURE + "SuppressedFailureFamilyEmitterArchitectureTest#callsTheRecorder",
            "requires the method that reads a family to hand it to the recorder",
            ARCHITECTURE + "SqliteConnectionScopeUseArchitectureTest"
                    + "#aClassThatBuildsAStoreCallsTheScopeOpeningOrIsNamedForItsSingleStore",
            "requires a class that builds a store to open the scope: a reference opens nothing by itself");

    private static final Pattern BAN_STATEMENT = Pattern.compile(
            "\\b(noClasses|noMethods|noConstructors|noCodeUnits|noMembers)\\s*\\(");
    private static final Pattern NEGATION = Pattern.compile("\\b(never|not)\\s*\\(");
    private static final Pattern CALL_RESTRICTION = Pattern.compile(
            "\\b(onlyCallMethodsThat|onlyCallConstructorsThat|onlyCallCodeUnitsThat)\\s*\\(");
    private static final Pattern CALL_CONDITION = Pattern.compile(
            "\\b(callMethod|callConstructor|callCodeUnit)(Where)?\\s*\\(");
    private static final Map<String, List<String>> REFERENCES_OF_A_CALL_READ = Map.of(
            "getMethodCallsToSelf",
            List.of("getMethodReferencesToSelf", "getCodeUnitReferencesToSelf", "getAccessesToSelf"),
            "getConstructorCallsToSelf",
            List.of("getConstructorReferencesToSelf", "getCodeUnitReferencesToSelf", "getAccessesToSelf"),
            "getCodeUnitCallsToSelf", List.of("getCodeUnitReferencesToSelf", "getAccessesToSelf"),
            "getMethodCallsFromSelf", List.of("getMethodReferencesFromSelf", "getCodeUnitReferencesFromSelf"),
            "getConstructorCallsFromSelf",
            List.of("getConstructorReferencesFromSelf", "getCodeUnitReferencesFromSelf"),
            "getCodeUnitCallsFromSelf", List.of("getCodeUnitReferencesFromSelf"),
            "getCallsFromSelf", List.of("getCodeUnitReferencesFromSelf"),
            "getCallsOfSelf", List.of("getReferencesToSelf"));
    private static final Pattern CALL_READ = Pattern.compile(
            "\\b(" + String.join("|", new TreeSet<>(REFERENCES_OF_A_CALL_READ.keySet())) + ")\\b");
    private static final Pattern TYPE_DECLARATION = Pattern.compile("(?<![.\\w])(class|interface|enum|record)\\s+\\w");
    private static final Pattern ANNOTATION = Pattern.compile("@[\\w.]+(\\s*\\([^()]*\\))?");
    private static final Pattern DECLARED_NAME = Pattern.compile("(?<!\\w)(\\w\\w*+)\\s*+\\(");

    @Test
    void noBanOfTheSuiteIsWrittenWithAConditionThatSeesCallsOnly() {
        List<String> refused = new ArrayList<>();
        suiteSources().forEach((file, source) -> refused.addAll(callOnlyBans(file, source)));

        assertEquals(List.of(), refused, "these bans let a method reference through: examine accesses, with "
                + "should().accessTargetWhere(...) and a predicate of AccessRules");
    }

    @Test
    void everyHandWrittenReadOfTheCallsReadsTheReferencesOrIsNamed() {
        Map<String, String> reads = callsOnlyReads(suiteSources());
        Set<String> unnamed = new TreeSet<>();
        reads.forEach((member, where) -> {
            if (!CALLS_ONLY_READS.containsKey(member)) {
                unnamed.add(where);
            }
        });

        assertEquals(Set.of(), unnamed, "these members read calls and not references: read getAccessesFromSelf, or "
                + "name the member in CALLS_ONLY_READS with why a reference cannot escape it");
        assertEquals(Set.of(), deadExceptions(CALLS_ONLY_READS.keySet(), reads.keySet()),
                "these exceptions no longer read calls only: remove them from CALLS_ONLY_READS");
        CALLS_ONLY_READS.forEach((member, reason) -> assertFalse(reason.isBlank(), member));
    }

    @Test
    void theSuiteHoldsBansThatTheRuleReads() {
        long bans = suiteSources().values().stream()
                .mapToLong(source -> BAN_STATEMENT.matcher(TestSourceText.code(source)).results().count())
                .sum();

        assertTrue(bans > 0, "no ban found in the sources of the suite: the scan reads nothing");
    }

    @Test
    void aBanWrittenWithACallConditionIsRefusedWithItsFileAndLine() {
        List<String> refused = callOnlyBans("PlantedTest.java", """
                class PlantedTest {
                    void method() {
                        noClasses()
                                .should().callMethodWhere(x -> { log(); return true; })
                                .check(classes);
                    }

                    void constructor() {
                        noClasses().should().dependOnClassesThat(y).orShould().callConstructor(Foo.class).check(c);
                    }

                    void negated() {
                        classes().should(never(callCodeUnitWhere(z))).check(c);
                    }
                }
                """);

        assertEquals(List.of(
                "PlantedTest.java:4 bans with callMethodWhere",
                "PlantedTest.java:9 bans with callConstructor",
                "PlantedTest.java:13 bans with callCodeUnitWhere"), refused);
    }

    @Test
    void aNegatedConditionOrARestrictionOfTheCallsIsRefused() {
        List<String> refused = callOnlyBans("PlantedTest.java", """
                class PlantedTest {
                    void negated() {
                        classes().should(not(callMethod(Foo.class, "bar"))).check(c);
                        classes().should(ArchConditions.not(callConstructorWhere(x))).check(c);
                        classes().should().onlyCallMethodsThat(x).check(c);
                        classes().should().onlyCallConstructorsThat(x).check(c);
                        classes().should().onlyCallCodeUnitsThat(x).check(c);
                    }
                }
                """);

        assertEquals(List.of(
                "PlantedTest.java:3 bans with callMethod",
                "PlantedTest.java:4 bans with callConstructorWhere",
                "PlantedTest.java:5 bans with onlyCallMethodsThat",
                "PlantedTest.java:6 bans with onlyCallConstructorsThat",
                "PlantedTest.java:7 bans with onlyCallCodeUnitsThat"), refused);
    }

    @Test
    void aReadOfTheCallsMadeToAClassNeedsTheReferencesMadeToIt() {
        Map<String, String> reads = callsOnlyReads(Map.of("PlantedTest.java", """
                class PlantedTest {
                    void methods() {
                        type.getMethodCallsToSelf();
                    }

                    void constructors() {
                        type.getConstructorCallsToSelf();
                    }

                    void codeUnits() {
                        type.getCodeUnitCallsToSelf();
                    }

                    void both() {
                        type.getMethodCallsToSelf();
                        type.getMethodReferencesToSelf();
                    }
                }
                """));

        assertEquals(Set.of("PlantedTest#codeUnits", "PlantedTest#constructors", "PlantedTest#methods"),
                reads.keySet());
    }

    @Test
    void aRequirementToCallIsAccepted() {
        assertEquals(List.of(), callOnlyBans("PlantedTest.java", """
                class PlantedTest {
                    void required() {
                        noClasses().should().accessTargetWhere(x).check(c);
                        classes().should().callMethod(Foo.class, "bar").check(c);
                    }
                }
                """));
    }

    @Test
    void aConditionThatIsOnlyQuotedIsAccepted() {
        assertEquals(List.of(), callOnlyBans("PlantedTest.java", """
                class PlantedTest {
                    // noClasses().should().callMethod(Foo.class, "bar")
                    /* noClasses().should().callMethodWhere(x) */
                    String quoted = "noClasses().should().callConstructor(Foo.class)";
                }
                """));
    }

    @Test
    void aReadOfTheCallsWithoutTheReferencesIsNamedByItsMember() {
        Map<String, String> reads = callsOnlyReads(Map.of("PlantedTest.java", """
                class PlantedTest {
                    @SuppressWarnings("unused")
                    void callsOnly() {
                        type.getMethodCallsFromSelf().forEach(x -> {});
                    }

                    void both() {
                        type.getMethodCallsFromSelf();
                        type.getMethodReferencesFromSelf();
                    }

                    void wrongKind() {
                        new Condition() {
                            public void check() {
                                type.getConstructorCallsFromSelf();
                                type.getMethodReferencesFromSelf();
                            }
                        };
                    }
                }
                """));

        assertEquals(Set.of("PlantedTest#callsOnly", "PlantedTest#wrongKind"), reads.keySet());
        assertEquals("PlantedTest.java:4 PlantedTest#callsOnly reads getMethodCallsFromSelf",
                reads.get("PlantedTest#callsOnly"));
    }

    @Test
    void anExceptionThatNoLongerReadsCallsOnlyIsReported() {
        Set<String> found = callsOnlyReads(Map.of("PlantedTest.java", """
                class PlantedTest {
                    void rewritten() {
                        type.getAccessesFromSelf();
                    }
                }
                """)).keySet();

        assertEquals(Set.of("PlantedTest#gone", "PlantedTest#rewritten"),
                deadExceptions(Set.of("PlantedTest#rewritten", "PlantedTest#gone"), found));
    }

    private static List<String> callOnlyBans(String file, String source) {
        String code = TestSourceText.code(source);
        Set<String> refused = new LinkedHashSet<>();
        Matcher statement = BAN_STATEMENT.matcher(code);
        while (statement.find()) {
            refuseCallConditions(refused, file, code, statement.end(), statementEnd(code, statement.start()));
        }
        Matcher negation = NEGATION.matcher(code);
        while (negation.find()) {
            refuseCallConditions(refused, file, code, negation.end(), closingParenthesis(code, negation.end() - 1));
        }
        Matcher restriction = CALL_RESTRICTION.matcher(code);
        while (restriction.find()) {
            refused.add(file + ":" + lineOf(code, restriction.start()) + " bans with " + restriction.group(1));
        }
        return List.copyOf(refused);
    }

    private static void refuseCallConditions(Set<String> refused, String file, String code, int from, int to) {
        Matcher condition = CALL_CONDITION.matcher(code).region(from, to);
        while (condition.find()) {
            refused.add(file + ":" + lineOf(code, condition.start()) + " bans with " + condition.group(1)
                    + (condition.group(2) == null ? "" : condition.group(2)));
        }
    }

    /** The members that read calls and not the matching references, with where each does. */
    private static Map<String, String> callsOnlyReads(Map<String, String> sources) {
        Map<String, String> reads = new TreeMap<>();
        sources.forEach((file, source) -> {
            String code = TestSourceText.code(source);
            List<Member> members = members(code);
            Matcher read = CALL_READ.matcher(code);
            while (read.find()) {
                int at = read.start();
                Member member = members.stream()
                        .filter(candidate -> candidate.start() <= at && at < candidate.end())
                        .findFirst()
                        .orElse(new Member("<declaration>", at, statementEnd(code, at)));
                String body = code.substring(member.start(), member.end());
                if (REFERENCES_OF_A_CALL_READ.get(read.group(1)).stream().noneMatch(body::contains)) {
                    String key = file.replace(".java", "") + "#" + member.name();
                    reads.putIfAbsent(key,
                            file + ":" + lineOf(code, at) + " " + key + " reads " + read.group(1));
                }
            }
        });
        return reads;
    }

    private static Set<String> deadExceptions(Set<String> named, Set<String> found) {
        Set<String> dead = new TreeSet<>(named);
        dead.removeAll(found);
        return dead;
    }

    /** A method, constructor or initializer: the outermost block that declares no type. */
    private record Member(String name, int start, int end) {
    }

    private static List<Member> members(String code) {
        List<Member> members = new ArrayList<>();
        Deque<Boolean> types = new ArrayDeque<>();
        int boundary = 0;
        int depthOfTheMember = -1;
        int start = 0;
        String name = "";
        for (int index = 0; index < code.length(); index++) {
            char character = code.charAt(index);
            if (character == '{') {
                String header = code.substring(boundary, index);
                boolean type = TYPE_DECLARATION.matcher(header).find();
                if (depthOfTheMember < 0 && !type) {
                    depthOfTheMember = types.size();
                    start = boundary;
                    Matcher declared = DECLARED_NAME.matcher(ANNOTATION.matcher(header).replaceAll(" "));
                    name = declared.find() ? declared.group(1) : "<initializer>";
                }
                types.push(type);
            } else if (character == '}') {
                types.pop();
                if (types.size() == depthOfTheMember) {
                    members.add(new Member(name, start, index + 1));
                    depthOfTheMember = -1;
                }
            }
            if (character == '{' || character == '}' || character == ';') {
                boundary = index + 1;
            }
        }
        return members;
    }

    private static int statementEnd(String code, int from) {
        int depth = 0;
        for (int index = from; index < code.length(); index++) {
            char character = code.charAt(index);
            if (character == '(' || character == '{') {
                depth++;
            } else if (character == ')' || character == '}') {
                depth--;
            } else if (character == ';' && depth <= 0) {
                return index;
            }
        }
        return code.length();
    }

    private static int closingParenthesis(String code, int opening) {
        int depth = 0;
        for (int index = opening; index < code.length(); index++) {
            if (code.charAt(index) == '(') {
                depth++;
            } else if (code.charAt(index) == ')' && --depth == 0) {
                return index;
            }
        }
        return code.length();
    }

    private static int lineOf(String code, int offset) {
        return (int) code.substring(0, offset).chars().filter(character -> character == '\n').count() + 1;
    }

    private static Map<String, String> suiteSources() {
        Path root = RepositoryRoot.locate();
        Path suite = root.resolve(SUITE_SOURCES);
        Map<String, String> sources = new TreeMap<>();
        for (Path file : RepositoryTree.files(root)) {
            if (file.startsWith(suite) && file.toString().endsWith(".java")) {
                try {
                    sources.put(suite.relativize(file).toString().replace('\\', '/'), Files.readString(file));
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }
        }
        assertFalse(sources.isEmpty(), "no source of the suite found under " + SUITE_SOURCES);
        return sources;
    }
}
