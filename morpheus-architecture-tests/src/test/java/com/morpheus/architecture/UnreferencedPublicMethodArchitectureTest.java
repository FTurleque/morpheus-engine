package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A public method of the product is called by a production source, or says why it is public alone.
 *
 * <p>Sixteen public methods were named nowhere, tests included. They sat in the coverage denominator and protected
 * nothing, and one of them, on a security path, built an environment for an MCP peer that the real launch never
 * used. Counting a test as a caller then left a second kind: a method that only tests call, so that a contract proved a
 * bound the shipped path did not use, and a factory of a record that only tests built.</p>
 *
 * <p>This is a scan of names over the sources, on purpose. A rule on the bytecode -- "this method has a caller" -- was
 * tried first and is the exact form of the question, but the architecture module only sees the compiled main classes
 * of the other modules, not their tests: measured on 12/10/2026, it reported 96 methods, most of them used only by the
 * tests of their own module. The intention is now one sentence -- "this name must appear in a production source" --
 * so the text is what the rule enforces, and it reads the sources under {@code src/main/java} of every
 * {@code morpheus-*} module: a call written in a test is never a reference.</p>
 *
 * <p>A name is looked for in code only: a mention in a comment, in documentation or in a string calls nothing. And a
 * name is referenced when it occurs more often than it is declared, so two overloads nothing calls do not vouch for
 * each other. The known limit is what remains, and it is wide: an occurrence is any identifier of that spelling in any
 * production file -- a method of another class, a field, a local variable, a record component. A dead public method is
 * seen only when its name is used for nothing else in production; {@code status()} or {@code parse()} never will be.</p>
 *
 * <p>The entry point of a process is called by the launcher, not by Java code, and is not judged: it used to pass only
 * because tests happened to hold local variables named {@code main}.</p>
 *
 * <p>The plugin-facing SPI of the published SDK and the verification tooling are outside the judgement: a method of
 * the SPI that MORPHEUS does not call is an API offered to plugins, not dead code. Their sources still count as
 * callers. The plugin host, in {@code com.morpheus.sdk.provider.host}, is MORPHEUS's own code and is judged like any
 * product module.</p>
 */
class UnreferencedPublicMethodArchitectureTest {
    private static final String MAIN = "/src/main/java/";
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern PUBLIC_METHOD = Pattern.compile(
            "^[ \\t]*public\\s+(?:static\\s+|final\\s+|synchronized\\s+|default\\s+|abstract\\s+)*(?:<[^>]+>\\s+)?"
                    + "[\\w<>\\[\\],.?\\s]+?\\s+([a-z][A-Za-z0-9_]*)\\s*\\(",
            Pattern.MULTILINE);
    /** What is not code: a text block, a string, a character, a block comment, a line comment -- in that order. */
    private static final Pattern NOT_CODE = Pattern.compile(
            "\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])+'|/\\*[\\s\\S]*?\\*/|//[^\\n]*");

    /** Modules whose public methods are an API for others, or tooling: not judged by MORPHEUS's own references. */
    private static final Set<String> NOT_JUDGED = Set.of(
            "morpheus-provider-testkit", "morpheus-provider-reference",
            "morpheus-architecture-tests", "morpheus-coverage-report");

    /** The SDK module is an API for plugin authors except for the plugin host, which only MORPHEUS calls. */
    private static final String SDK_MODULE = "morpheus-provider-sdk";
    private static final String SDK_HOST_SOURCES = "morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider/host/";

    /** Methods that are public and called by no production source, {@code File.java#method}, each with the reason. */
    private static final Map<String, String> PUBLIC_AND_NAMED_NOWHERE_ELSE = Map.ofEntries(
            Map.entry("BusinessContentQueryService.java#snapshotSpecification",
                    "ARCH-0192 fixes a form by explicit snapshot, ACTIVE or RETIRED, beside the form by project; no "
                            + "surface serves a pinned snapshot yet"),
            Map.entry("ChangeAnalysisService.java#analyzeSnapshot",
                    "docs/developer/CHANGE_ANALYSIS.md point 2 analyses against an ACTIVE or RETIRED snapshot, and ARCH-0192 fixes the form "
                            + "by explicit snapshot; no surface serves a pinned baseline yet"),
            Map.entry("ChangeLifecycleQualityService.java#assessDerivedActive",
                    "ARCH-0124 decision 2 gives every quality service a form by project, on its ACTIVE snapshot; the "
                            + "transition evaluation reads the snapshot once and calls the form that takes the "
                            + "completeness it already holds"),
            Map.entry("ChangeLifecycleQualityService.java#assessDerivedSnapshot",
                    "ARCH-0124 decision 2 gives every quality service a form by explicit snapshot; no surface serves a "
                            + "pinned snapshot yet"),
            Map.entry("ChangeLifecycleQualityService.java#assessExplicitActive",
                    "ARCH-0124 decision 6 fixes the explicit mode, where the machine receives the facts the caller "
                            + "supplies; no surface offers them yet"),
            Map.entry("CompactQueryViewService.java#requirementSearch",
                    "ARCH-0123 decision 2 fixes the compact view of find_requirements built from a "
                            + "RequirementSearchPage; the surfaces serve their own paged projection of that page"),
            Map.entry("McpPeerAdmission.java#openSessions",
                    "the observation point the tests of both integrations read to prove that a refused call took no "
                            + "place and that every place came back"),
            Map.entry("MorpheusHttpRouteTable.java#declaredRoutes",
                    "the one enumeration of the served routes, read by the route convergence gate and by the tests "
                            + "of the Allow header"),
            Map.entry("ProductMetadata.java#developmentRuntime",
                    "read by the governance gate that requires the reported version to equal the POM's unless the "
                            + "runtime is the development one, and by the integrity test of the same property"));

    @Test
    void everyPublicMethodOfAProductModuleHasAProductionCallerOrSaysWhy() throws IOException {
        Map<String, String> sources = productionSources(RepositoryRoot.locate());
        assertTrue(sources.size() > 500, "too few Java sources read (" + sources.size() + ")");

        Scan scan = scan(sources);
        assertTrue(scan.examined() > 300,
                "too few public methods examined (" + scan.examined() + "): the rule would pass on nothing");

        assertEquals(List.of(), problems(scan.namedNowhereElse(), PUBLIC_AND_NAMED_NOWHERE_ELSE));
    }

    @Test
    void aMethodCalledOnlyByATestIsReported() {
        String declaring = "package p;\npublic class Service {\n    public String orphan() {\n        return \"\";\n    }\n}\n";
        String test = "package p;\nclass ServiceTest { void t() { new Service().orphan(); } }\n";
        String caller = "package p;\nclass Caller { String s = new Service().orphan(); }\n";

        assertEquals(Set.of("Service.java#orphan"), scan(Map.of(
                "m/src/main/java/p/Service.java", declaring,
                "m/src/test/java/p/ServiceTest.java", test)).namedNowhereElse());
        assertEquals(Set.of(), scan(Map.of(
                "m/src/main/java/p/Service.java", declaring,
                "m/src/main/java/p/Caller.java", caller)).namedNowhereElse());
    }

    @Test
    void aRecordFactoryCalledOnlyByATestIsReported() {
        String declaring = "package p;\npublic record Policy(boolean strict) {\n"
                + "    public static Policy lenient() {\n        return new Policy(false);\n    }\n}\n";
        String test = "package p;\nclass PolicyTest { Policy policy = Policy.lenient(); }\n";

        assertEquals(Set.of("Policy.java#lenient"), scan(Map.of(
                "m/src/main/java/p/Policy.java", declaring,
                "m/src/test/java/p/PolicyTest.java", test)).namedNowhereElse());
    }

    @Test
    void aCallFromANonJudgedProductionModuleStillCounts() {
        String declaring = "package p;\npublic class Service {\n    public String used() {\n        return \"\";\n    }\n}\n";
        String sdk = "package q;\nclass Plugin { String s = new p.Service().used(); }\n";

        assertEquals(Set.of(), scan(Map.of(
                "morpheus-application/src/main/java/p/Service.java", declaring,
                "morpheus-provider-sdk/src/main/java/q/Plugin.java", sdk)).namedNowhereElse());
        assertEquals(Set.of(), scan(Map.of(
                "morpheus-provider-sdk/src/main/java/p/Service.java", declaring)).namedNowhereElse());
    }

    @Test
    void anExcuseWithoutAReasonOrForACalledMethodFails() {
        Set<String> unnamed = Set.of("Service.java#orphan");

        assertEquals(List.of(), problems(unnamed, Map.of("Service.java#orphan", "read by an architecture gate")));
        assertEquals(List.of("Service.java#orphan: an excuse needs its reason"),
                problems(unnamed, Map.of("Service.java#orphan", " ")));
        assertEquals(List.of("Service.java#used: the excuse names a method that now has a production caller or no longer "
                        + "exists", "public method(s) with no production caller; remove each, call it from production, or list it "
                        + "with the reason it is public: [Service.java#orphan]"),
                problems(unnamed, Map.of("Service.java#used", "was dead once")));
    }

    @Test
    void ofTheSdkModuleOnlyThePluginHostIsJudged() {
        String sdk = "morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider/";

        assertTrue(isJudged(sdk + "host/ProviderPluginService.java"));
        assertFalse(isJudged(sdk + "MorpheusProviderPlugin.java"));
        assertFalse(isJudged("morpheus-provider-testkit/src/main/java/x/Assertions.java"));
        assertTrue(isJudged("morpheus-application/src/main/java/x/Service.java"));
    }

    @Test
    void theDeclarationPatternSeesTheShapesTheProductUses() {
        assertEquals("resolve", declared("    public static Settings resolve(Map<String, String> environment) {"));
        assertEquals("page", declared("    public <T> SnapshotPage<T> page("));
        assertEquals("asBoolean", declared("    public Optional<Boolean> asBoolean() {"));
        assertEquals("render", declared("    public Map<String,\n            List<String>>\n        render(String value) {"));
        assertEquals(null, declared("    public record Page(int offset, int limit) {"));
        assertEquals(null, declared("    public SourceScanPolicy {"));
        assertEquals(null, declared("    public static final String NAME = compute(\"x\");"));
        assertEquals(null, declared("    private static String helper(String value) {"));
    }

    @Test
    void aMethodNamedOnlyByItsOwnDeclarationIsReportedAndACallerClearsIt() {
        String declaring = "class A {\n    public String orphan() {\n        return \"\";\n    }\n}\n";

        assertEquals(Set.of("A.java#orphan"), scan(Map.of("m/src/main/java/A.java", declaring)).namedNowhereElse());
        assertEquals(Set.of(), scan(Map.of("m/src/main/java/A.java", declaring,
                "m/src/main/java/B.java", "class B { void t() { new A().orphan(); } }")).namedNowhereElse());
    }

    @Test
    void aMentionInACommentInDocumentationOrInAStringIsNotAReference() {
        String declaring = "class A {\n    /** See {@link #orphan}. */\n    public String orphan() {\n"
                + "        // orphan is kept for later\n        return \"orphan\" + 'o';\n    }\n}\n";
        String elsewhere = "class B {\n    /* A.orphan() */\n    String text = \"\"\"\n        orphan()\n        \"\"\";\n}\n";

        assertEquals(Set.of("A.java#orphan"),
                scan(Map.of("m/src/main/java/A.java", declaring, "m/src/main/java/B.java", elsewhere))
                        .namedNowhereElse());
    }

    @Test
    void theEntryPointOfAProcessIsNotJudgedAndAnOrdinaryMethodOfThatNameIs() {
        String launcher = "class Launcher {\n    public static void main(String[] arguments) {\n    }\n}\n";
        String ordinary = "class Menu {\n    public String main() {\n        return \"\";\n    }\n}\n";

        Scan entryPoint = scan(Map.of("m/src/main/java/Launcher.java", launcher));
        assertEquals(Set.of(), entryPoint.namedNowhereElse());
        assertEquals(0, entryPoint.examined());
        assertEquals(Set.of("Menu.java#main"),
                scan(Map.of("m/src/main/java/Menu.java", ordinary)).namedNowhereElse());
    }

    @Test
    void overloadsNothingCallsDoNotVouchForEachOther() {
        String declaring = "class A {\n    public int page(int offset) {\n        return 0;\n    }\n\n"
                + "    public int page(int offset, int limit) {\n        return 0;\n    }\n}\n";

        assertEquals(Set.of("A.java#page"), scan(Map.of("m/src/main/java/A.java", declaring)).namedNowhereElse());
        assertEquals(Set.of(), scan(Map.of("m/src/main/java/A.java", declaring,
                "m/src/main/java/C.java", "class C { int n = new A().page(1); }")).namedNowhereElse());
    }

    @Test
    void anOverridingMethodIsNotJudgedWhateverSeparatesItFromItsAnnotation() {
        String declaring = "class A implements Runnable {\n    @Override\n    @SuppressWarnings(\"x\")\n"
                + "    public void run() {\n    }\n\n    @Override public String toString() {\n        return \"\";\n    }\n}\n";

        Scan scan = scan(Map.of("m/src/main/java/A.java", declaring));

        assertEquals(Set.of(), scan.namedNowhereElse());
        assertEquals(0, scan.examined());
    }

    /** What the scan found: the methods named nowhere else, and how many declarations it judged. */
    private record Scan(Set<String> namedNowhereElse, int examined) {
    }

    private static Scan scan(Map<String, String> sources) {
        Map<String, String> production = new LinkedHashMap<>();
        sources.forEach((path, content) -> {
            if (isProduction(path)) {
                production.put(path, code(content));
            }
        });
        Map<String, Integer> occurrences = new HashMap<>();
        for (String code : production.values()) {
            Matcher identifier = IDENTIFIER.matcher(code);
            while (identifier.find()) {
                occurrences.merge(identifier.group(), 1, Integer::sum);
            }
        }

        Map<String, Integer> declarations = new HashMap<>();
        Map<String, Set<String>> declaredIn = new LinkedHashMap<>();
        int examined = 0;
        for (Map.Entry<String, String> source : production.entrySet()) {
            if (!isJudged(source.getKey())) {
                continue;
            }
            String fileName = source.getKey().substring(source.getKey().lastIndexOf('/') + 1);
            Matcher declaration = PUBLIC_METHOD.matcher(source.getValue());
            while (declaration.find()) {
                if (overrides(source.getValue(), declaration) || isAProcessEntryPoint(declaration)) {
                    continue;
                }
                examined++;
                declarations.merge(declaration.group(1), 1, Integer::sum);
                declaredIn.computeIfAbsent(declaration.group(1), name -> new TreeSet<>())
                        .add(fileName + "#" + declaration.group(1));
            }
        }

        Set<String> namedNowhereElse = new TreeSet<>();
        declarations.forEach((name, declared) -> {
            if (occurrences.get(name).equals(declared)) {
                namedNowhereElse.addAll(declaredIn.get(name));
            }
        });
        return new Scan(namedNowhereElse, examined);
    }

    /** The source with everything that is not code blanked, line breaks kept. */
    private static String code(String source) {
        return NOT_CODE.matcher(source).replaceAll(match -> match.group().replaceAll("[^\\n]", " "));
    }

    /**
     * True when {@code @Override} is among the annotation lines just above the declaration. One written on the
     * declaration's own line needs no test: the pattern only matches a line that starts with {@code public}.
     */
    private static boolean overrides(String code, Matcher declaration) {
        int end = code.lastIndexOf('\n', declaration.start()) + 1;
        while (end > 0) {
            int start = code.lastIndexOf('\n', end - 2) + 1;
            String line = code.substring(start, end).strip();
            if (!line.startsWith("@")) {
                return false;
            }
            if (line.startsWith("@Override")) {
                return true;
            }
            end = start;
        }
        return false;
    }

    private static boolean isAProcessEntryPoint(Matcher declaration) {
        return declaration.group(1).equals("main") && declaration.group().contains("static");
    }

    private static String declared(String line) {
        Matcher declaration = PUBLIC_METHOD.matcher(line);
        return declaration.find() ? declaration.group(1) : null;
    }

    private static boolean isProduction(String path) {
        return path.contains(MAIN);
    }

    private static boolean isJudged(String path) {
        String module = path.substring(0, path.indexOf('/'));
        if (module.equals(SDK_MODULE)) {
            return path.startsWith(SDK_HOST_SOURCES);
        }
        return !NOT_JUDGED.contains(module);
    }

    private static List<String> problems(Set<String> namedNowhereElse, Map<String, String> excuses) {
        Set<String> remaining = new TreeSet<>(namedNowhereElse);
        List<String> problems = new ArrayList<>();
        new TreeMap<>(excuses).forEach((method, reason) -> {
            if (reason.isBlank()) {
                problems.add(method + ": an excuse needs its reason");
            }
            if (!remaining.remove(method)) {
                problems.add(method + ": the excuse names a method that now has a production caller or no longer "
                        + "exists");
            }
        });
        if (!remaining.isEmpty()) {
            problems.add("public method(s) with no production caller; remove each, call it from production, or list it "
                    + "with the reason it is public: " + remaining);
        }
        return problems;
    }

    private static Map<String, String> productionSources(Path root) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        try (Stream<Path> modules = Files.list(root)) {
            for (Path module : modules.filter(Files::isDirectory).sorted().toList()) {
                Path main = module.resolve("src").resolve("main").resolve("java");
                if (!module.getFileName().toString().startsWith("morpheus-") || !Files.isDirectory(main)) {
                    continue;
                }
                try (Stream<Path> files = Files.walk(main)) {
                    for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                        sources.put(root.relativize(file).toString().replace('\\', '/'), Files.readString(file));
                    }
                }
            }
        }
        return sources;
    }
}
