package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.mcp.server.MorpheusMcpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The user guide of the MCP clients lists by name the tools that {@code all} serves and {@code core} does not, and no
 * other. The list is read from the bullets under {@link #HEADING}; the catalogue is read from the server as it is
 * wired, so a tool that moves between profiles, or a new one, is judged the day it moves.
 */
class CoreProfileAbsencesAreDocumentedTest {
    private static final String GUIDE = "docs/user/MCP_CLIENTS.md";
    private static final String HEADING = "#### Outils absents de `core`";
    private static final Pattern CODE_SPAN = Pattern.compile("`([^`]+)`");
    private static final Pattern TOOL_NAME = Pattern.compile("[a-z]+(?:_[a-z]+)+");
    private static final Pattern FAMILY = Pattern.compile("^- ([^:`]+?) :");
    /** What the instructions of the short profile call each family the guide lists. */
    private static final Map<String, String> FAMILIES = Map.of(
            "Portefeuilles", "Portfolios",
            "Requêtes structurées et exports", "structured queries and exports",
            "Vues enregistrées", "saved views",
            "Packs de règles et leur évaluation", "policy packs and their evaluation",
            "Raisonnement assisté", "reasoning",
            "Application d'une transition de cycle de vie", "applying a transition");

    @TempDir
    Path temporaryDirectory;

    @Test
    void theGuideListsExactlyTheToolsTheShortProfileDoesNotServe() throws IOException {
        String guide = Files.readString(RepositoryRoot.locate().resolve(GUIDE), StandardCharsets.UTF_8);
        Set<String> absent = absentFromTheShortProfile();

        assertEquals(List.of(), problems(guide, absent));
        assertTrue(absent.containsAll(List.of("execute_query", "export_query", "evaluate_policies")), absent::toString);
    }

    /**
     * A new family reaches the guide through the list above, and from there the instructions through {@link #FAMILIES}.
     * Not seen: a tool of a new family added to the bullet of an existing one, which the review reads.
     */
    @Test
    void theInstructionsNameEveryFamilyTheGuideLists() throws IOException {
        String guide = Files.readString(RepositoryRoot.locate().resolve(GUIDE), StandardCharsets.UTF_8);

        assertEquals(List.of(), familyProblems(guide, MorpheusMcpServer.instructions(McpToolProfile.CORE)));
    }

    @Test
    void aFamilyTheInstructionsDoNotNameIsRefused() {
        String everyPhrase = "Profile: " + String.join(", ", FAMILIES.values());
        String everyFamily = FAMILIES.keySet().stream()
                .map(family -> "- " + family + " : `a_tool`.")
                .collect(Collectors.joining("\n"));

        assertEquals(List.of("the family 'Nouvelle' of the guide has no name in FAMILIES"),
                familyProblems(guide(everyFamily + "\n- Nouvelle : `new_tool`."), everyPhrase));
        assertEquals(List.of("the instructions do not name reasoning"),
                familyProblems(guide(everyFamily), everyPhrase.replace("reasoning", "")));
        assertEquals(List.of("FAMILIES names 'Portefeuilles', which the guide does not list"),
                familyProblems(guide(everyFamily.replace("- Portefeuilles :", "-")), everyPhrase));
    }

    @Test
    void aToolTheListForgetsIsNamed() {
        assertEquals(List.of("new_tool is not served by core and the list does not name it"),
                problems(guide("- Famille : `old_tool`."), Set.of("old_tool", "new_tool")));
    }

    @Test
    void aListedToolThatTheShortProfileServesIsNamed() {
        assertEquals(List.of("entered_core is listed, but it is not a tool that all serves and core does not"),
                problems(guide("- Famille : `old_tool`, `entered_core`."), Set.of("old_tool")));
    }

    @Test
    void aToolListedTwiceIsNamed() {
        assertEquals(List.of("old_tool is listed more than once"),
                problems(guide("- Une : `old_tool`.\n- Autre : `old_tool`."), Set.of("old_tool")));
    }

    @Test
    void aWrappedBulletIsReadToItsEnd() {
        assertEquals(List.of(), problems(guide("- Famille : `old_tool`,\n  `next_tool`."),
                Set.of("old_tool", "next_tool")));
    }

    @Test
    void aListThatCannotBeFoundIsAFailureNotAnEmptyComparison() {
        List<String> refusal = List.of("no list of absent tools was found under '" + HEADING + "'");

        assertEquals(refusal, problems("#### Un autre titre\n\n- Famille : `old_tool`.\n", Set.of("old_tool")));
        assertEquals(refusal, problems(guide(""), Set.of()));
        assertEquals(refusal, problems(guide("") + "\n## Suite\n\n- `old_tool`\n", Set.of("old_tool")));
    }

    private static String guide(String bullets) {
        return "## Guide\n\n" + HEADING + "\n\nUne phrase qui cite `--tools all`.\n\n" + bullets + "\n";
    }

    private static List<String> problems(String guide, Set<String> absent) {
        List<String> listed = listed(guide);
        if (listed.isEmpty()) {
            return List.of("no list of absent tools was found under '" + HEADING + "'");
        }
        List<String> problems = new ArrayList<>();
        Set<String> seen = new TreeSet<>();
        listed.stream().filter(name -> !seen.add(name))
                .forEach(name -> problems.add(name + " is listed more than once"));
        new TreeSet<>(absent).stream().filter(name -> !seen.contains(name))
                .forEach(name -> problems.add(name + " is not served by core and the list does not name it"));
        seen.stream().filter(name -> !absent.contains(name)).forEach(name -> problems.add(
                name + " is listed, but it is not a tool that all serves and core does not"));
        return problems;
    }

    private static List<String> familyProblems(String guide, String instructions) {
        String absences = instructions.substring(instructions.indexOf("Profile:"));
        Set<String> listed = bulletLines(guide).stream()
                .flatMap(line -> FAMILY.matcher(line).results())
                .map(match -> match.group(1))
                .collect(Collectors.toCollection(TreeSet::new));
        List<String> problems = new ArrayList<>();
        listed.stream().filter(family -> !FAMILIES.containsKey(family))
                .forEach(family -> problems.add("the family '" + family + "' of the guide has no name in FAMILIES"));
        new TreeSet<>(FAMILIES.keySet()).forEach(family -> {
            if (!listed.contains(family)) {
                problems.add("FAMILIES names '" + family + "', which the guide does not list");
            } else if (!absences.contains(FAMILIES.get(family))) {
                problems.add("the instructions do not name " + FAMILIES.get(family));
            }
        });
        return problems;
    }

    /** The tool names of the bullets between {@link #HEADING} and the next heading. */
    private static List<String> listed(String guide) {
        return bulletLines(guide).stream()
                .flatMap(line -> CODE_SPAN.matcher(line).results())
                .map(match -> match.group(1))
                .filter(span -> TOOL_NAME.matcher(span).matches())
                .toList();
    }

    private static List<String> bulletLines(String guide) {
        List<String> bullets = new ArrayList<>();
        boolean underHeading = false;
        boolean inBullet = false;
        for (String line : guide.lines().toList()) {
            if (line.startsWith("#")) {
                underHeading = line.equals(HEADING);
                inBullet = false;
            } else if (underHeading) {
                inBullet = line.startsWith("- ") || inBullet && line.startsWith("  ");
                if (inBullet) {
                    bullets.add(line);
                }
            }
        }
        return bullets;
    }

    private Set<String> absentFromTheShortProfile() {
        Set<String> absent = new TreeSet<>(names(McpToolProfile.ALL));
        absent.removeAll(names(McpToolProfile.CORE));
        return absent;
    }

    private Set<String> names(McpToolProfile profile) {
        return MorpheusMcpServer.toolSpecifications(
                        temporaryDirectory.resolve("absences.db").toAbsolutePath().normalize(),
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(), OperationalRecorder.noop(),
                        McpServerTestDefaults.noProviders(), profile)
                .stream()
                .map(specification -> specification.tool().name())
                .collect(Collectors.toUnmodifiableSet());
    }
}
