package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A public type of a product module is named by another production source, loaded through a service registration, or
 * says why it is public alone.
 *
 * <p>Ten classes of {@code morpheus-application}, 1 212 lines, were named by no other production source. Their own
 * tests built them, so they sat in the coverage denominator and passed every gate, and a page of the developer
 * documentation presented one of them as applied. {@code UnreferencedPublicMethodArchitectureTest} judges the name
 * of a method, never a type: a record or a constant holder nothing constructs declares no method it would report.</p>
 *
 * <p>This is a scan of names over the sources, like that gate and for the same reason: the architecture module imports
 * the compiled main classes of the other modules but not their tests, and a rule on the bytecode would not see a
 * constant that {@code javac} inlined. The intention is one sentence -- "this name must appear in another production
 * source" -- so the text is what the rule enforces. A name counts when it is an identifier of another file under
 * {@code src/main/java} of a {@code morpheus-*} module, strings and comments blanked: a test is never a caller. A
 * {@code META-INF/services} file of a judged module also names the type it registers.</p>
 *
 * <p>The known limit is the simple name: two types of the same name in two packages vouch for each other, and a method
 * or a local variable spelled like the type does too. A dead type is seen only when its name is used for nothing else
 * in production.</p>
 *
 * <p>Not judged: the plugin-facing SPI of the published SDK and the verification tooling that tests build and no
 * process of the product runs ({@code .claude/rules/testing.md}, "Même population, attribution différente"). Their
 * sources still count as callers of a judged type. The plugin host, in {@code com.morpheus.sdk.provider.host}, is
 * MORPHEUS's own code and is judged like any product module.</p>
 */
class UnreferencedPublicTypeArchitectureTest {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    /** A public top-level type starts its line; a nested one is indented. */
    private static final Pattern PUBLIC_TYPE = Pattern.compile(
            "^public\\s+(?:(?:abstract|final|sealed|non-sealed|strictfp)\\s+)*(?:class|interface|enum|record|@interface)"
                    + "\\s+([A-Z][A-Za-z0-9_]*)",
            Pattern.MULTILINE);
    /** What is not code: a text block, a string, a character, a block comment, a line comment -- in that order. */
    private static final Pattern NOT_CODE = Pattern.compile(
            "\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])+'|/\\*[\\s\\S]*?\\*/|//[^\\n]*");
    private static final String MAIN = "/src/main/java/";
    private static final String SERVICES = "/src/main/resources/META-INF/services/";
    private static final int MINIMUM_TYPES_EXAMINED = 400;

    /** Modules of tooling and of plugins: not judged. */
    private static final Map<String, String> NOT_JUDGED = Map.of(
            "morpheus-provider-testkit", "verification tooling that plugin authors and tests build",
            "morpheus-provider-reference", "the reference plugin, loaded from its JAR and never named by the product",
            "morpheus-store-memory", "verification tooling: only tests construct the in-memory stores",
            "morpheus-provider-synthetic", "verification tooling: only tests construct the synthetic provider",
            "morpheus-architecture-tests", "tests of the repository, no production source",
            "morpheus-coverage-report", "the coverage aggregation, no production source");

    /** The SDK module is an API for plugin authors except for the plugin host, which only MORPHEUS calls. */
    private static final String SDK_MODULE = "morpheus-provider-sdk";
    private static final String SDK_HOST_SOURCES = "morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider/host/";

    /** Types that are public and named by no other production source, qualified name, each with the reason. */
    private static final Map<String, String> PUBLIC_AND_NAMED_NOWHERE_ELSE = Map.of(
            "com.morpheus.application.traceability.ExternalTraceabilityLinkFactory",
            "DATA-0142 point 4 fixes the rule of a link toward an external reference, held by this class alone, and no "
                    + "shipped path creates such a link yet: the factory is the guard the first producer must use");

    @Test
    void everyPublicTypeOfAProductModuleHasAProductionCallerOrSaysWhy() throws IOException {
        Map<String, String> sources = javaSources(RepositoryRoot.locate());
        Scan scan = scan(sources, serviceRegistrations(RepositoryRoot.locate()));
        requireEnoughTypes(scan.examined());

        List<String> problems = problems(scan.namedNowhereElse(), PUBLIC_AND_NAMED_NOWHERE_ELSE);

        assertEquals(List.of(), problems);
    }

    @Test
    void aTypeNamedOnlyByItsTestsIsReportedAndAProductionCallerClearsIt() {
        String declaring = "package p;\npublic class Orphan {\n}\n";
        String test = "package p;\nclass OrphanTest { Object o = new Orphan(); }\n";
        String caller = "package p;\nclass Caller { Object o = new Orphan(); }\n";

        assertEquals(Set.of("p.Orphan"), scan(Map.of(
                "m/src/main/java/p/Orphan.java", declaring,
                "m/src/test/java/p/OrphanTest.java", test), Map.of()).namedNowhereElse());
        assertEquals(Set.of(), scan(Map.of(
                "m/src/main/java/p/Orphan.java", declaring,
                "m/src/main/java/p/Caller.java", caller), Map.of()).namedNowhereElse());
    }

    @Test
    void aTypeNamedOnlyByItsOwnFileIsReported() {
        String declaring = "package p;\npublic class Orphan {\n    Orphan next() { return new Orphan(); }\n}\n";

        assertEquals(Set.of("p.Orphan"),
                scan(Map.of("m/src/main/java/p/Orphan.java", declaring), Map.of()).namedNowhereElse());
    }

    @Test
    void aMentionInACommentInDocumentationOrInAStringIsNotAReference() {
        String declaring = "package p;\npublic class Orphan {\n}\n";
        String elsewhere = "package p;\nclass B {\n    /** See {@link Orphan}. */\n    // Orphan is kept for later\n"
                + "    String name = \"Orphan\";\n    String block = \"\"\"\n        new Orphan()\n        \"\"\";\n}\n";

        assertEquals(Set.of("p.Orphan"), scan(Map.of(
                "m/src/main/java/p/Orphan.java", declaring,
                "m/src/main/java/p/B.java", elsewhere), Map.of()).namedNowhereElse());
    }

    @Test
    void aTypeDeclaredByAServiceRegistrationIsNotReported() {
        String declaring = "package p;\npublic final class Provider {\n}\n";

        assertEquals(Set.of("p.Provider"), scan(Map.of("m/src/main/java/p/Provider.java", declaring), Map.of())
                .namedNowhereElse());
        assertEquals(Set.of(), scan(Map.of("m/src/main/java/p/Provider.java", declaring),
                Map.of("m/src/main/resources/META-INF/services/q.Spi", "# loaded by ServiceLoader\np.Provider\n"))
                .namedNowhereElse());
    }

    @Test
    void aServiceRegistrationOfANonJudgedModuleDoesNotVouchForAJudgedType() {
        String declaring = "package p;\npublic final class Provider {\n}\n";

        assertEquals(Set.of("p.Provider"), scan(Map.of("m/src/main/java/p/Provider.java", declaring),
                Map.of("morpheus-provider-reference/src/main/resources/META-INF/services/q.Spi", "p.Provider\n"))
                .namedNowhereElse());
    }

    @Test
    void verificationToolingAndThePluginSdkAreNotJudgedButTheirSourcesStillCallJudgedTypes() {
        String declaring = "package p;\npublic class Orphan {\n}\n";
        String caller = "package q;\nclass Caller { Object o = new p.Orphan(); }\n";

        List<String> notJudged = new ArrayList<>();
        NOT_JUDGED.keySet().forEach(module -> notJudged.add(module + "/src/main/java/p/Orphan.java"));
        notJudged.add("morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider/Orphan.java");
        for (String path : notJudged) {
            Scan scan = scan(Map.of(path, declaring), Map.of());
            assertEquals(Set.of(), scan.namedNowhereElse(), path);
            assertEquals(0, scan.examined(), path);
        }
        assertEquals(Set.of(), scan(Map.of(
                "m/src/main/java/p/Orphan.java", declaring,
                "morpheus-store-memory/src/main/java/q/Caller.java", caller), Map.of()).namedNowhereElse());
    }

    @Test
    void ofTheSdkModuleOnlyThePluginHostIsJudged() {
        String sdk = "morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider/";
        String inTheSpi = "package com.morpheus.sdk.provider;\npublic class Orphan {\n}\n";
        String inTheHost = "package com.morpheus.sdk.provider.host;\npublic class Orphan {\n}\n";
        Map<String, String> registration = Map.of(
                "morpheus-provider-sdk/src/main/resources/META-INF/services/q.Spi",
                "com.morpheus.sdk.provider.host.Orphan\n");

        Scan spi = scan(Map.of(sdk + "Orphan.java", inTheSpi), Map.of());
        assertEquals(Set.of(), spi.namedNowhereElse());
        assertEquals(0, spi.examined());

        Scan host = scan(Map.of(sdk + "host/Orphan.java", inTheHost), registration);
        assertEquals(Set.of("com.morpheus.sdk.provider.host.Orphan"), host.namedNowhereElse());
        assertEquals(1, host.examined());
    }

    @Test
    void theDeclarationPatternSeesTheTopLevelShapesTheProductUses() {
        assertEquals("A", declared("public class A {"));
        assertEquals("B", declared("public final class B<T> {"));
        assertEquals("C", declared("public sealed interface C permits D {"));
        assertEquals("E", declared("public record E(int x) {"));
        assertEquals("F", declared("public enum F {"));
        assertEquals("G", declared("public abstract sealed class G {"));
        assertEquals("H", declared("public @interface H {"));
        assertEquals(null, declared("    public record Nested(int x) {"));
        assertEquals(null, declared("final class PackagePrivate {"));
        assertEquals(null, declared("public static void main(String[] arguments) {"));
    }

    @Test
    void aNestedOrPackagePrivateTypeIsNotExamined() {
        String declaring = "package p;\nfinal class Hidden {\n}\npublic class Outer {\n    public static class Inner {\n"
                + "    }\n}\n";

        Scan scan = scan(Map.of("m/src/main/java/p/Outer.java", declaring), Map.of());

        assertEquals(Set.of("p.Outer"), scan.namedNowhereElse());
        assertEquals(1, scan.examined());
    }

    @Test
    void anExcuseWithoutAReasonOrForATypeThatHasACallerOrNoLongerExistsFails() {
        Set<String> unnamed = Set.of("p.Orphan", "p.Excused");

        assertEquals(List.of(), problems(Set.of("p.Excused"), Map.of("p.Excused", "kept for the first producer of a link")));
        assertEquals(List.of("p.Excused: an excuse needs its reason", "public type(s) named by no other production "
                        + "source; give each a caller, remove it, or list it with the reason it is public: [p.Orphan]"),
                problems(unnamed, Map.of("p.Excused", " ")));
        assertEquals(List.of("p.Used: the excuse names a type that now has a caller or no longer exists", "public "
                        + "type(s) named by no other production source; give each a caller, remove it, or list it "
                        + "with the reason it is public: [p.Orphan]"),
                problems(Set.of("p.Orphan"), Map.of("p.Used", "was dead once")));
    }

    @Test
    void aScanThatExaminesTooFewTypesFailsInsteadOfPassingOnNothing() {
        AssertionError refusal = assertThrows(AssertionError.class, () -> requireEnoughTypes(0));

        assertTrue(refusal.getMessage().contains("too few public types examined (0)"), refusal.getMessage());
        requireEnoughTypes(MINIMUM_TYPES_EXAMINED);
    }

    /** What the scan found: the types named by no other production source, and how many it judged. */
    private record Scan(Set<String> namedNowhereElse, int examined) {
    }

    private static Scan scan(Map<String, String> sources, Map<String, String> serviceRegistrations) {
        Map<String, String> productionCode = new LinkedHashMap<>();
        sources.forEach((path, content) -> {
            if (path.contains(MAIN)) {
                productionCode.put(path, code(content));
            }
        });
        Map<String, Set<String>> filesNaming = new LinkedHashMap<>();
        productionCode.forEach((path, code) -> {
            Matcher identifier = IDENTIFIER.matcher(code);
            while (identifier.find()) {
                filesNaming.computeIfAbsent(identifier.group(), name -> new HashSet<>()).add(path);
            }
        });
        Set<String> registered = new HashSet<>();
        serviceRegistrations.forEach((path, content) -> {
            if (isJudged(path)) {
                content.lines().map(line -> line.replaceAll("#.*", "").strip()).filter(line -> !line.isEmpty())
                        .forEach(registered::add);
            }
        });

        Set<String> namedNowhereElse = new TreeSet<>();
        int examined = 0;
        for (Map.Entry<String, String> source : productionCode.entrySet()) {
            if (!isJudged(source.getKey())) {
                continue;
            }
            Matcher declaration = PUBLIC_TYPE.matcher(source.getValue());
            while (declaration.find()) {
                examined++;
                String name = declaration.group(1);
                String qualified = qualified(source.getValue(), name);
                boolean namedElsewhere = filesNaming.get(name).stream().anyMatch(path -> !path.equals(source.getKey()));
                if (!namedElsewhere && !registered.contains(qualified)) {
                    namedNowhereElse.add(qualified);
                }
            }
        }
        return new Scan(namedNowhereElse, examined);
    }

    /** The excuses and the refusals, as sentences: empty when every type has a caller or a reason that still holds. */
    private static List<String> problems(Set<String> namedNowhereElse, Map<String, String> excuses) {
        List<String> problems = new ArrayList<>();
        Set<String> remaining = new TreeSet<>(namedNowhereElse);
        excuses.forEach((type, reason) -> {
            if (reason.isBlank()) {
                problems.add(type + ": an excuse needs its reason");
            }
            if (!remaining.remove(type)) {
                problems.add(type + ": the excuse names a type that now has a caller or no longer exists");
            }
        });
        if (!remaining.isEmpty()) {
            problems.add("public type(s) named by no other production source; give each a caller, remove it, or list "
                    + "it with the reason it is public: " + remaining);
        }
        return problems;
    }

    private static void requireEnoughTypes(int examined) {
        if (examined < MINIMUM_TYPES_EXAMINED) {
            throw new AssertionError("too few public types examined (" + examined + "): the rule would pass on nothing");
        }
    }

    /** The source with everything that is not code blanked, line breaks kept. */
    private static String code(String source) {
        return NOT_CODE.matcher(source).replaceAll(match -> match.group().replaceAll("[^\\n]", " "));
    }

    private static String qualified(String code, String name) {
        Matcher packageName = Pattern.compile("^package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE).matcher(code);
        return packageName.find() ? packageName.group(1) + "." + name : name;
    }

    private static String declared(String line) {
        Matcher declaration = PUBLIC_TYPE.matcher(line);
        return declaration.find() ? declaration.group(1) : null;
    }

    private static boolean isJudged(String path) {
        String module = path.substring(0, path.indexOf('/'));
        if (module.equals(SDK_MODULE)) {
            return path.startsWith(SDK_HOST_SOURCES);
        }
        return !NOT_JUDGED.containsKey(module);
    }

    private static Map<String, String> javaSources(Path root) throws IOException {
        return files(root, path -> path.toString().endsWith(".java"));
    }

    private static Map<String, String> serviceRegistrations(Path root) throws IOException {
        return files(root, path -> path.toString().replace('\\', '/').contains(SERVICES));
    }

    private static Map<String, String> files(Path root, java.util.function.Predicate<Path> selected)
            throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        try (Stream<Path> modules = Files.list(root)) {
            for (Path module : modules.filter(Files::isDirectory).sorted().toList()) {
                Path src = module.resolve("src");
                if (!module.getFileName().toString().startsWith("morpheus-") || !Files.isDirectory(src)) {
                    continue;
                }
                try (Stream<Path> found = Files.walk(src)) {
                    for (Path path : found.filter(Files::isRegularFile).filter(selected).sorted().toList()) {
                        files.put(root.relativize(path).toString().replace('\\', '/'), Files.readString(path));
                    }
                }
            }
        }
        return files;
    }
}
