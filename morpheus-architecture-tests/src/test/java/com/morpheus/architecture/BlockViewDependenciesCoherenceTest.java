package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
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
 * The dependency diagrams of the block view are the compile dependencies of the POMs.
 *
 * <p>{@code docs/architecture/arc42/05-vue-blocs.md} says it is built from the root POM and the POMs of the modules,
 * and drew three edges from a built-in provider to the provider SDK that no POM declares and that
 * {@code AdapterSiblingArchitectureTest} forbids, while twelve real compile edges of the adapters were missing. Two
 * properties are checked, on every flowchart of the page:</p>
 * <ol>
 *   <li>an edge between two nodes that name a module of the reactor is a direct {@code compile} or {@code runtime}
 *   dependency of the POM of its source: a {@code test} dependency does not authorise one;</li>
 *   <li>for each module a diagram draws, the modules it reaches by the edges of the diagram equal the modules it
 *   reaches by the POMs, both restricted to the modules that diagram draws. A diagram may leave out an edge another
 *   path already carries (a provider reaches the domain through the application) and may not hide wiring.</li>
 * </ol>
 *
 * <p>A node names a module when its label holds exactly one {@code morpheus-...} name the root POM declares; a label
 * with two, or with an undeclared one, fails. The labels of the edges are ignored. A page with no diagram, or whose
 * diagrams name no module, fails instead of passing on nothing. The page and the POMs are read, never rewritten.</p>
 *
 * <p>The check reads Markdown and POMs only and evaluates no rule on the bytecode, hence it is a coherence check.
 * The scenarios of the shapes it must refuse are run on planted pages below.</p>
 */
@CoherenceCheck
class BlockViewDependenciesCoherenceTest {
    private static final String PAGE = "docs/architecture/arc42/05-vue-blocs.md";
    private static final String REACTOR_GROUP = "io.github.fturleque";
    private static final Pattern MODULE_ELEMENT = Pattern.compile("<module>\\s*([^<\\s]+)\\s*</module>");
    private static final Pattern DEPENDENCY_ELEMENT = Pattern.compile("<dependency>(.*?)</dependency>", Pattern.DOTALL);
    private static final Pattern DIAGRAM = Pattern.compile("```mermaid\\n(.*?)```", Pattern.DOTALL);
    private static final Pattern NODE = Pattern.compile("(?<![\\w\"])([A-Za-z][A-Za-z0-9_]*)\\[([^\\]\\n]*)\\]");
    private static final Pattern MODULE_NAME = Pattern.compile("morpheus-[a-z0-9]+(?:-[a-z0-9]+)*");
    private static final Pattern EDGE = Pattern.compile(
            "([A-Za-z][A-Za-z0-9_]*)(?:\\[[^\\]\\n]*\\])?\\s*(?:-->(?:\\|[^|\\n]*\\|)?|--\\s*\"[^\"\\n]*\"\\s*-->)"
                    + "\\s*([A-Za-z][A-Za-z0-9_]*)");

    @Test
    void theBlockViewEdgesAreTheCompileDependenciesOfThePoms() throws IOException {
        Path root = RepositoryRoot.locate();
        String rootPom = Files.readString(root.resolve("pom.xml"), StandardCharsets.UTF_8);
        Set<String> modules = modules(rootPom);
        Map<String, Set<String>> dependencies = new TreeMap<>();
        for (String module : modules) {
            dependencies.put(module, compileDependencies(
                    Files.readString(root.resolve(module).resolve("pom.xml"), StandardCharsets.UTF_8), modules));
        }
        String page = Files.readString(root.resolve(PAGE), StandardCharsets.UTF_8);

        assertEquals(List.of(), refusals(page, modules, dependencies),
                "the block view of " + PAGE + " does not match the compile dependencies of the POMs");
    }

    @Test
    void anEdgeFromABuiltInProviderToTheSdkThatThePomDoesNotDeclareIsRefusedByName() {
        String page = diagram("""
                flowchart TB
                  POS[morpheus-provider-openspec] --> PSDk[morpheus-provider-sdk]
                  PSDk --> APP[morpheus-application]
                  POS --> APP
                """);

        List<String> refusals = refusals(page, MODULES, GRAPH);

        assertTrue(refusals.stream().anyMatch(refusal -> refusal.contains("diagram 1")
                && refusal.contains("morpheus-provider-openspec -> morpheus-provider-sdk")), refusals.toString());
    }

    @Test
    void aTestDependencyDoesNotAuthoriseAnEdge() {
        String pom = "<project><dependencies>"
                + dependency("morpheus-provider-synthetic", "test")
                + dependency("morpheus-application", "compile")
                + dependency("morpheus-domain", null)
                + dependency("morpheus-store-memory", "runtime")
                + "</dependencies></project>";

        assertEquals(new TreeSet<>(Set.of("morpheus-application", "morpheus-domain", "morpheus-store-memory")),
                compileDependencies(pom, Set.of("morpheus-provider-synthetic", "morpheus-application",
                        "morpheus-domain", "morpheus-store-memory")));
        String page = diagram("""
                flowchart TB
                  API[morpheus-api] --> SYN[morpheus-provider-synthetic]
                """);

        assertTrue(refusals(page, MODULES, GRAPH).stream()
                .anyMatch(refusal -> refusal.contains("morpheus-api -> morpheus-provider-synthetic")));
    }

    @Test
    void aDependencyDeclaredInABuildOrAManagementSectionIsNotACompileDependency() {
        String pom = "<project><dependencyManagement><dependencies>" + dependency("morpheus-domain", null)
                + "</dependencies></dependencyManagement><build><plugins><plugin><dependencies>"
                + dependency("morpheus-application", null) + "</dependencies></plugin></plugins></build>"
                + "<profiles><profile><dependencies>" + dependency("morpheus-store-memory", null)
                + "</dependencies></profile></profiles><dependencies>" + dependency("morpheus-mcp-transport", null)
                + "</dependencies></project>";

        assertEquals(Set.of("morpheus-mcp-transport"), compileDependencies(pom, MODULES));
    }

    @Test
    void theWiringOfTheCliThatTheDiagramHidesIsRefusedByName() {
        String page = diagram("""
                flowchart TB
                  CLI[morpheus-cli] --> APP[morpheus-application]
                  API[morpheus-api] --> APP
                  APP --> DOMAIN[morpheus-domain]
                """);

        List<String> refusals = refusals(page, MODULES, GRAPH);

        assertTrue(refusals.contains("diagram 1: morpheus-cli does not reach morpheus-api"), refusals.toString());
    }

    @Test
    void anExceptionOfTheAdaptersThatTheDiagramHidesIsRefusedByName() {
        String page = diagram("""
                flowchart TB
                  MCP[morpheus-mcp] --> APP[morpheus-application]
                  SQL[morpheus-store-sqlite] --> APP
                """);

        List<String> refusals = refusals(page, MODULES, GRAPH);

        assertTrue(refusals.contains("diagram 1: morpheus-mcp does not reach morpheus-store-sqlite"),
                refusals.toString());
    }

    @Test
    void anOmittedEdgeThatAnotherPathCarriesIsAccepted() {
        String page = diagram("""
                flowchart TB
                  MCP[morpheus-mcp] -- "ARCH-0162" --> SQL[morpheus-store-sqlite]
                  MCP --> APP[morpheus-application]
                  SQL --> APP
                  APP --> DOMAIN[morpheus-domain]
                """);

        assertEquals(List.of(), refusals(page, MODULES, GRAPH));
    }

    @Test
    void aPageWithoutADiagramOrWithoutAModuleNodeFailsInsteadOfPassing() {
        assertTrue(refusals("# no diagram\n", MODULES, GRAPH).contains("the page holds no flowchart"));
        String noModule = diagram("""
                flowchart TB
                  USER[Utilisateur] --> DB[(SQLite)]
                """);
        assertTrue(refusals(noModule, MODULES, GRAPH).contains("no node of the page names a module of the reactor"));
    }

    @Test
    void aLabelThatNamesTwoModulesOrAnUndeclaredOneIsRefused() {
        String two = diagram("""
                flowchart TB
                  A[morpheus-cli et morpheus-api] --> B[morpheus-application]
                """);
        String undeclared = diagram("""
                flowchart TB
                  A[morpheus-unknown] --> B[morpheus-application]
                """);

        assertTrue(refusals(two, MODULES, GRAPH).stream()
                .anyMatch(refusal -> refusal.contains("names two modules")));
        assertTrue(refusals(undeclared, MODULES, GRAPH).stream()
                .anyMatch(refusal -> refusal.contains("morpheus-unknown") && refusal.contains("not a module")));
    }

    @Test
    void aDiagramThatNamesNoModuleIsLeftAloneWhenAnotherOneDoes() {
        String page = diagram("""
                flowchart TB
                  USER[Utilisateur] --> DB[(SQLite)]
                """) + diagram("""
                flowchart TB
                  APP[morpheus-application] --> DOMAIN[morpheus-domain]
                """);

        assertEquals(List.of(), refusals(page, MODULES, GRAPH));
    }

    @Test
    void theNodesThatAreNotModulesKeepTheirEdgesWithoutBeingCompared() {
        String page = diagram("""
                flowchart TB
                  USER[Utilisateur] --> CLI[morpheus-cli]
                  CLI --> APP[morpheus-application]
                  APP --> DOMAIN[morpheus-domain]
                  SQL[morpheus-store-sqlite] --> DB[(SQLite)]
                  SQL --> APP
                  CLI --> SQL
                """);

        assertEquals(List.of(), refusals(page, MODULES, GRAPH));
    }

    private static final Set<String> MODULES = new TreeSet<>(Set.of(
            "morpheus-domain", "morpheus-application", "morpheus-provider-sdk", "morpheus-provider-openspec",
            "morpheus-provider-synthetic", "morpheus-store-memory", "morpheus-store-sqlite", "morpheus-mcp-transport",
            "morpheus-mcp", "morpheus-api", "morpheus-cli"));

    private static final Map<String, Set<String>> GRAPH = Map.ofEntries(
            Map.entry("morpheus-domain", Set.of()),
            Map.entry("morpheus-application", Set.of("morpheus-domain")),
            Map.entry("morpheus-provider-sdk", Set.of("morpheus-application")),
            Map.entry("morpheus-provider-openspec", Set.of("morpheus-application")),
            Map.entry("morpheus-provider-synthetic", Set.of("morpheus-application")),
            Map.entry("morpheus-store-memory", Set.of("morpheus-application")),
            Map.entry("morpheus-store-sqlite", Set.of("morpheus-application")),
            Map.entry("morpheus-mcp-transport", Set.of()),
            Map.entry("morpheus-mcp", Set.of("morpheus-application", "morpheus-store-sqlite",
                    "morpheus-mcp-transport")),
            Map.entry("morpheus-api", Set.of("morpheus-application", "morpheus-provider-sdk",
                    "morpheus-provider-openspec", "morpheus-store-sqlite")),
            Map.entry("morpheus-cli", Set.of("morpheus-application", "morpheus-api", "morpheus-mcp",
                    "morpheus-provider-sdk", "morpheus-provider-openspec", "morpheus-store-sqlite")));

    private static String diagram(String body) {
        return "# Page\n\n```mermaid\n" + body + "```\n";
    }

    private static String dependency(String artifact, String scope) {
        return "<dependency><groupId>" + REACTOR_GROUP + "</groupId><artifactId>" + artifact + "</artifactId>"
                + (scope == null ? "" : "<scope>" + scope + "</scope>") + "</dependency>";
    }

    static Set<String> modules(String rootPom) {
        Set<String> modules = new TreeSet<>();
        Matcher module = MODULE_ELEMENT.matcher(withoutComments(rootPom));
        while (module.find()) {
            modules.add(module.group(1));
        }
        assertFalse(modules.isEmpty(), "the root POM declares no module");
        return modules;
    }

    /** The reactor modules a POM declares as direct dependencies in the scope {@code compile} or {@code runtime}. */
    static Set<String> compileDependencies(String pom, Set<String> modules) {
        String project = withoutComments(pom)
                .replaceAll("(?s)<dependencyManagement>.*?</dependencyManagement>", "")
                .replaceAll("(?s)<profiles>.*?</profiles>", "")
                .replaceAll("(?s)<build>.*?</build>", "");
        Set<String> dependencies = new TreeSet<>();
        Matcher dependency = DEPENDENCY_ELEMENT.matcher(project);
        while (dependency.find()) {
            String body = dependency.group(1);
            String group = element(body, "groupId");
            String artifact = element(body, "artifactId");
            String scope = element(body, "scope");
            boolean compiled = scope == null || scope.equals("compile") || scope.equals("runtime");
            if (REACTOR_GROUP.equals(group) && modules.contains(artifact) && compiled) {
                dependencies.add(artifact);
            }
        }
        return dependencies;
    }

    private static String element(String body, String name) {
        Matcher matcher = Pattern.compile("<" + name + ">\\s*([^<]*?)\\s*</" + name + ">").matcher(body);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String withoutComments(String xml) {
        return xml.replaceAll("(?s)<!--.*?-->", "");
    }

    /** What the page says that the POMs do not, one sentence each; empty when the block view is the POMs'. */
    static List<String> refusals(String page, Set<String> modules, Map<String, Set<String>> dependencies) {
        List<String> refusals = new ArrayList<>();
        Matcher blocks = DIAGRAM.matcher(page.replace("\r\n", "\n"));
        int number = 0;
        int flowcharts = 0;
        int naming = 0;
        while (blocks.find()) {
            number++;
            String block = blocks.group(1);
            if (!block.stripLeading().startsWith("flowchart") && !block.stripLeading().startsWith("graph")) {
                continue;
            }
            flowcharts++;
            List<String> diagramRefusals = new ArrayList<>();
            if (refusalsOf(number, block, modules, dependencies, diagramRefusals)) {
                naming++;
            }
            refusals.addAll(diagramRefusals);
        }
        if (flowcharts == 0) {
            refusals.add("the page holds no flowchart");
        } else if (naming == 0) {
            refusals.add("no node of the page names a module of the reactor");
        }
        return refusals;
    }

    /** Adds what one diagram says wrong to {@code refusals}; false when none of its nodes names a module. */
    private static boolean refusalsOf(
            int number, String block, Set<String> modules, Map<String, Set<String>> dependencies,
            List<String> refusals) {
        String where = "diagram " + number;
        Map<String, String> nodeModule = new LinkedHashMap<>();
        List<String[]> edges = new ArrayList<>();
        for (String line : block.split("\n")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("subgraph") || trimmed.equals("end")
                    || trimmed.startsWith("%%") || trimmed.startsWith("flowchart") || trimmed.startsWith("graph")) {
                continue;
            }
            Matcher node = NODE.matcher(trimmed);
            while (node.find()) {
                String module = moduleOf(where, node.group(1), node.group(2), modules, refusals);
                if (module != null) {
                    nodeModule.put(node.group(1), module);
                }
            }
            Matcher edge = EDGE.matcher(trimmed);
            while (edge.find()) {
                edges.add(new String[] {edge.group(1), edge.group(2)});
            }
        }
        if (nodeModule.isEmpty()) {
            return false;
        }

        Map<String, Set<String>> drawn = new TreeMap<>();
        nodeModule.values().forEach(module -> drawn.put(module, new TreeSet<>()));
        for (String[] edge : edges) {
            String source = nodeModule.get(edge[0]);
            String target = nodeModule.get(edge[1]);
            if (source == null || target == null) {
                continue;
            }
            if (!dependencies.getOrDefault(source, Set.of()).contains(target)) {
                refusals.add(where + ": the edge " + source + " -> " + target
                        + " is not a compile dependency of the POM of " + source);
            }
            drawn.get(source).add(target);
        }
        for (String module : drawn.keySet()) {
            Set<String> byThePoms = reach(module, dependencies);
            byThePoms.retainAll(drawn.keySet());
            Set<String> byTheDiagram = reach(module, drawn);
            for (String missing : byThePoms) {
                if (!byTheDiagram.contains(missing)) {
                    refusals.add(where + ": " + module + " does not reach " + missing);
                }
            }
        }
        return true;
    }

    /** The module a node names, or null for a node that names none; a refusal is added for an ambiguous label. */
    private static String moduleOf(
            String where, String id, String label, Set<String> modules, List<String> refusals) {
        Set<String> names = new LinkedHashSet<>();
        Matcher name = MODULE_NAME.matcher(label);
        while (name.find()) {
            names.add(name.group());
        }
        if (names.isEmpty()) {
            return null;
        }
        if (names.size() > 1) {
            refusals.add(where + ": the node " + id + " names two modules: " + names);
            return null;
        }
        String only = names.iterator().next();
        if (!modules.contains(only)) {
            refusals.add(where + ": the node " + id + " names " + only + ", which is not a module of the reactor");
            return null;
        }
        return only;
    }

    private static Set<String> reach(String start, Map<String, Set<String>> graph) {
        Set<String> seen = new TreeSet<>();
        Deque<String> pending = new ArrayDeque<>(graph.getOrDefault(start, Set.of()));
        while (!pending.isEmpty()) {
            String next = pending.pop();
            if (seen.add(next)) {
                pending.addAll(graph.getOrDefault(next, Set.of()));
            }
        }
        return seen;
    }
}
