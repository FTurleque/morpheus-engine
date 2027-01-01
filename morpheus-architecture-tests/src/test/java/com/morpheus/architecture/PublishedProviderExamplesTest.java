package com.morpheus.architecture;

import com.morpheus.cli.launch.PackagedProviders;
import java.util.Objects;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps the provider identifiers that the user guides, the OpenAPI contracts and the help of the command line give in
 * an example at those the launcher packages: the query parser accepts any identifier, and a wrong one selects nothing.
 *
 * <p>An example is a {@code providerId} predicate or the value of {@code --provider} or {@code --providers}. A name in
 * angle brackets or in capitals is a placeholder, and an option in square brackets a synopsis: neither is read. The
 * descriptions of the MCP tools are not read, their text being cut between several Java strings.</p>
 */
class PublishedProviderExamplesTest {
    private static final String CONTRACTS = "docs/developer/reference/openapi";
    private static final String HELP = "morpheus-cli/src/main/java/com/morpheus/cli/MorpheusCli.java";
    private static final String IDENTIFIER = "\\\\?[\"']?[^\\s,()\\[\\]<>\"'`\\\\]+\\\\?[\"']?";
    private static final String IDENTIFIERS = IDENTIFIER + "(?:\\s*,\\s*" + IDENTIFIER + ")*";
    private static final Pattern EXAMPLE = Pattern.compile(
            "\\bproviderId\\s+(?i:eq|neq)\\s+(" + IDENTIFIER + ")"
                    + "|\\bproviderId\\s+(?i:in)\\s+\\[\\s*(" + IDENTIFIERS + ")"
                    + "|(?<!\\[)--providers? +(" + IDENTIFIERS + ")");
    private static final Pattern PLACEHOLDER = Pattern.compile("[A-Z_]+");

    @Test
    void everyProviderAPublishedExampleNamesIsPackaged() throws IOException {
        requirePackagedProviders(RepositoryRoot.locate());
    }

    @Test
    void aProviderTheLauncherDoesNotPackageIsRefusedWithItsPlaceAndWhatToWrite(@TempDir Path root) throws IOException {
        publish(root, "providerId in [openspec,markdown]");
        write(root, "docs/user/PLUGINS.md", """
                --provider reference-plugin
                --providers openspec,structured-markdown.v2
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("docs/user/GUIDE.md:1 names markdown"), refusal);
        assertTrue(refusal.contains("docs/user/PLUGINS.md:1 names reference-plugin"), refusal);
        assertTrue(refusal.contains("docs/user/PLUGINS.md:2 names structured-markdown.v2"), refusal);
        assertFalse(refusal.contains("names openspec"), refusal);
        assertTrue(refusal.contains("write one of [openspec, structured-markdown], or <providerId> for a third-party plugin"),
                refusal);
    }

    @Test
    void theCaseOfAnOperatorAndTheQuotesOfAValueHideNoProvider(@TempDir Path root) throws IOException {
        publish(root, """
                providerId EQ "markdown"
                providerId IN ["openspec", "synthetic"]
                "filter": "providerId neq \\"plain\\""
                --providers 'openspec,wiki'
                and(providerId eq openspec,title contains x)
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("docs/user/GUIDE.md:1 names markdown"), refusal);
        assertTrue(refusal.contains("docs/user/GUIDE.md:2 names synthetic"), refusal);
        assertTrue(refusal.contains("docs/user/GUIDE.md:3 names plain"), refusal);
        assertTrue(refusal.contains("docs/user/GUIDE.md:4 names wiki"), refusal);
        assertFalse(refusal.contains("GUIDE.md:5"), refusal);
    }

    @Test
    void aSynopsisAPlaceholderAndADatedPageAreNotRead(@TempDir Path root) throws IOException {
        publish(root, """
                [--providers a,b] --provider NAME --provider <providerId>
                providerId eq structured-markdown
                """);
        write(root, "docs/user/UPGRADE_1_1.md", "--providers openspec,markdown\n");
        write(root, "docs/user/release-notes/RELEASE_NOTES_1.9.0.md", "--providers openspec,markdown\n");

        assertDoesNotThrow(() -> requirePackagedProviders(root));
    }

    @Test
    void aSurfaceThatGivesNoExampleIsRefusedAsAnEmptyScan(@TempDir Path root) throws IOException {
        publish(root, "providerId eq openspec");
        write(root, HELP, "[--providers a,b]\n");

        assertTrue(refusal(root).contains("no example names a provider in: the help"), () -> refusal(root));
    }

    private static String refusal(Path root) {
        return assertThrows(AssertionError.class, () -> requirePackagedProviders(root)).getMessage();
    }

    private static void requirePackagedProviders(Path root) throws IOException {
        Set<String> packaged = PackagedProviders.catalog().providers().stream()
                .map(provider -> provider.id().value()).collect(Collectors.toUnmodifiableSet());
        Map<String, List<Path>> surfaces = new LinkedHashMap<>();
        surfaces.put("the user guides", UserGuideInstallerNamesTest.undatedPages(root));
        surfaces.put("the OpenAPI contracts", contracts(root));
        surfaces.put("the help", List.of(root.resolve(HELP)));
        List<String> silent = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (Map.Entry<String, List<Path>> surface : surfaces.entrySet()) {
            int read = 0;
            for (Path file : surface.getValue()) {
                String text = Files.readString(file);
                Matcher example = EXAMPLE.matcher(text);
                while (example.find()) {
                    long line = 1 + text.substring(0, example.start()).chars().filter(c -> c == '\n').count();
                    for (String provider : identifiers(example)) {
                        read++;
                        if (!packaged.contains(provider)) {
                            unknown.add(UserDocumentationSpeaksOfTheInstalledProductTest.relative(root, file) + ":" + line
                                    + " names " + provider);
                        }
                    }
                }
            }
            if (read == 0) {
                silent.add(surface.getKey());
            }
        }
        assertTrue(silent.isEmpty(), () -> "no example names a provider in: " + String.join(", ", silent)
                + "; the check must not pass on an empty set");
        assertTrue(unknown.isEmpty(), () -> "the launcher packages no such provider; write one of "
                + packaged.stream().sorted().toList() + ", or <providerId> for a third-party plugin:\n"
                + String.join("\n", unknown));
    }

    private static List<String> identifiers(Matcher example) {
        String written = Stream.of(example.group(1), example.group(2), example.group(3))
                .filter(Objects::nonNull).findFirst().orElseThrow();
        return Stream.of(written.replaceAll("[\\\\\"']", "").split("(?:(?<!\\s)\\s\\s*+)?,\\s*+"))
                .filter(identifier -> !PLACEHOLDER.matcher(identifier).matches())
                .toList();
    }

    private static List<Path> contracts(Path root) throws IOException {
        try (Stream<Path> files = Files.list(root.resolve(CONTRACTS))) {
            return files.filter(file -> file.getFileName().toString().endsWith(".yaml")).sorted().toList();
        }
    }

    private static void publish(Path root, String guide) throws IOException {
        write(root, "docs/user/GUIDE.md", guide);
        write(root, CONTRACTS + "/contract.yaml", "providerId in [openspec,structured-markdown]\n");
        write(root, HELP, "providerId eq openspec\n");
    }

    private static void write(Path root, String path, String content) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
