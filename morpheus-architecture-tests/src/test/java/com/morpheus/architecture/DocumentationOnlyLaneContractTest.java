package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A pull request that changes documentation only skips the M28 gate on Windows, and nothing else.
 *
 * <p>Intent, for the list: the short lane never extends to something that is executed, configures the build, is a
 * public contract, or is read by the gate it skips. Intent, for the workflow: both lanes run the whole reactor on both
 * systems (GEN-0133, point 4), and the four checks branch protection requires always report under their names. The
 * targets are a text list and {@code .yml} files, which no bytecode rule sees. What the classifier decides for a given
 * set of changed files is executed by {@code scripts/tests/test_classify_pull_request_lane.py}.</p>
 *
 * <p>Each rule is a function of the text it reads, and each planted violation below goes through that same function.</p>
 */
@CoherenceCheck
class DocumentationOnlyLaneContractTest {

    private static final String LIST = "config/documentation-only-paths.txt";
    private static final String CI = ".github/workflows/ci.yml";

    /** The top-level directories that are neither a reactor module, which the root POM names, nor documentation. */
    private static final List<String> NOT_DOCUMENTATION = List.of(
            "scripts", "config", ".github", ".mvn", "contracts", "distribution", "integration", "experiments",
            ".claude", ".archgate", ".run");
    private static final Pattern EXECUTABLE = Pattern.compile(
            ".*\\.(?:java|ts|js|py|sh|ps1|cmd|bat|iss|sql|xml|properties|toml|yml)");
    private static final String OPENAPI = "docs/developer/reference/openapi/";

    private static final List<String> SCRIPT_DIRECTORIES =
            List.of("scripts", "scripts/lib", "distribution", "distribution/windows", "integration");
    private static final Set<String> M28_ENTRY_POINTS = Set.of("validate-m28.ps1", "validate-m28.sh");
    private static final Pattern DOCUMENT = Pattern.compile("docs[/\\\\][A-Za-z0-9_./\\\\-]*[A-Za-z0-9_]");

    private static final String SHORT = "steps.lane.outputs.lane == 'documentation-only'";
    private static final String COMPLETE = "steps.lane.outputs.lane != 'documentation-only'";

    /** Each check branch protection requires, by the workflow and the job that publish it. */
    private static final Map<String, List<String>> REQUIRED_CHECKS = Map.of(
            "ci.yml", List.of("verify", "    name: exact-head (${{ matrix.os }})",
                    "        os: [ubuntu-latest, windows-latest]"),
            "security.yml", List.of("dependency-check", "    name: dependency-check (ubuntu-latest)"),
            "codeql.yml", List.of("analyze", "    name: java (ubuntu-latest)"));

    @Test
    void theListAdmitsDocumentationOnly() throws IOException {
        Path root = RepositoryRoot.locate();
        List<String> list = lines(Files.readString(root.resolve(LIST)));

        assertFalse(list.isEmpty(), LIST + " declares nothing: the rule would pass on nothing");
        assertTrue(admits(list, "docs/user/CLI.md") && admits(list, "openspec/config.yaml") && admits(list, "README.md"),
                "the rule must read the patterns as the classifier does: these three are documentation");
        assertEquals(List.of(), listViolations(root, list),
                LIST + " must admit documentation only; a doubtful path belongs to the complete lane");
    }

    @Test
    void aPathThatIsNotDocumentationIsRefusedByName() throws IOException {
        Path root = RepositoryRoot.locate();
        List<String> list = lines(Files.readString(root.resolve(LIST)));

        List<String> planted = new ArrayList<>(List.of(
                "morpheus-cli/**", "scripts/**", "config/**", ".github/**", ".mvn/**", "contracts/public-surfaces.tsv",
                "distribution/README.md", "pom.xml", "mvnw*", "*", "**", "morpheus-*/**", "*/README.md"));
        for (String pattern : planted) {
            List<String> violations = listViolations(root, with(list, pattern));
            assertTrue(violations.stream().anyMatch(violation -> violation.startsWith(pattern + " ")),
                    () -> "the list with '" + pattern + "' must be refused by name, and gave " + violations);
        }

        for (String takenBack : list.stream().filter(line -> line.startsWith("!")).toList()) {
            List<String> without = list.stream().filter(line -> !line.equals(takenBack)).toList();
            assertFalse(listViolations(root, without).isEmpty(),
                    () -> "without '" + takenBack + "' the list admits a file the complete lane must judge");
        }
    }

    @Test
    void eachLaneRunsItsSteps() throws IOException {
        assertEquals(List.of(), laneViolations(Files.readString(RepositoryRoot.locate().resolve(CI))));
    }

    @Test
    void aLaneThatLosesOrGainsAStepIsRefused() throws IOException {
        String ci = Files.readString(RepositoryRoot.locate().resolve(CI)).replace("\r\n", "\n");
        Map<String, String> planted = new TreeMap<>(Map.of(
                "the M28 gate on any condition", ci.replace(COMPLETE, "false"),
                "the M28 gate only when the classifier said full",
                ci.replace(COMPLETE, "steps.lane.outputs.lane == 'full'"),
                "no reactor in the short lane", ci.replace("run: .\\mvnw.cmd -B -ntp clean verify", "run: exit 0"),
                "a reactor without its tests", ci.replace("-ntp clean verify\n\n      # scripts\\validate",
                        "-ntp -DskipTests clean verify\n\n      # scripts\\validate"),
                "M21 skipped for documentation", ci.replace("if: runner.os == 'Linux'\n        shell: bash\n"
                        + "        run: bash ./scripts/validate-m21.sh",
                        "if: runner.os == 'Linux' && github.event_name == 'push'\n        shell: bash\n"
                        + "        run: bash ./scripts/validate-m21.sh"),
                "a classifier that is not run", ci.replace("scripts/classify-pull-request-lane.py \"", "scripts/other.py \""),
                "a list read at the head", ci.replace("BASE_SHA: ${{ github.event.pull_request.base.sha }}",
                        "BASE_SHA: ${{ github.event.pull_request.head.sha }}")));
        planted.forEach((violation, text) -> {
            assertFalse(text.equals(ci), () -> "the violation was not planted: " + violation);
            assertFalse(laneViolations(text).isEmpty(), () -> "ci.yml must be refused: " + violation);
        });
    }

    @Test
    void everyRequiredCheckAlwaysReportsUnderItsName() throws IOException {
        for (Map.Entry<String, List<String>> check : REQUIRED_CHECKS.entrySet()) {
            String workflow = Files.readString(RepositoryRoot.locate().resolve(".github/workflows").resolve(check.getKey()));
            assertEquals(List.of(), requiredCheckViolations(workflow, check.getValue()), check.getKey());
        }
    }

    @Test
    void aFilteredTriggerARenamedOrAConditionalRequiredJobIsRefused() throws IOException {
        String ci = Files.readString(RepositoryRoot.locate().resolve(CI)).replace("\r\n", "\n");
        List<String> required = REQUIRED_CHECKS.get("ci.yml");
        for (String planted : List.of(
                ci.replace("  pull_request:\n", "  pull_request:\n    paths-ignore: ['docs/**']\n"),
                ci.replace("name: exact-head (", "name: verify ("),
                ci.replace("    runs-on: ${{ matrix.os }}\n", "    if: github.event_name == 'push'\n"
                        + "    runs-on: ${{ matrix.os }}\n"),
                ci.replace("os: [ubuntu-latest, windows-latest]", "os: [ubuntu-latest]"))) {
            assertFalse(planted.equals(ci), "the violation was not planted");
            assertFalse(requiredCheckViolations(planted, required).isEmpty(),
                    "a required check that may not report under its name leaves the pull request blocked");
        }
    }

    /** What the list admits and must not, each entry opened by the pattern that admits it. */
    private static List<String> listViolations(Path root, List<String> list) throws IOException {
        List<String> violations = new ArrayList<>();
        Set<String> closed = new TreeSet<>(NOT_DOCUMENTATION);
        closed.addAll(reactorModules(root));
        List<String> admitting = list.stream().filter(line -> !line.startsWith("!")).toList();
        for (String pattern : admitting) {
            int slash = pattern.indexOf('/');
            if (slash >= 0) {
                Pattern first = glob(pattern.substring(0, slash));
                closed.stream().filter(directory -> first.matcher(directory).matches())
                        .forEach(directory -> violations.add(pattern + " admits files of " + directory + "/"));
            }
        }

        Set<String> gatePages = pagesTheM28GateReads(root);
        List<String> files = RepositoryTree.files(root).stream()
                .map(file -> root.relativize(file).toString().replace('\\', '/')).toList();
        for (String file : Stream.concat(files.stream(), gatePages.stream()).distinct().toList()) {
            if (!admits(list, file)) {
                continue;
            }
            String pattern = admitting.stream().filter(line -> glob(line).matcher(file).matches()).findFirst().orElseThrow();
            if (gatePages.contains(file)) {
                violations.add(pattern + " admits " + file + ", which the M28 gate reads");
            } else if (EXECUTABLE.matcher(file).matches() || file.startsWith(OPENAPI)
                    || !file.contains("/") && !file.endsWith(".md")) {
                violations.add(pattern + " admits " + file + ", which is not documentation");
            }
        }
        return violations;
    }

    /** The pages of docs/ named by the scripts the M28 gate runs, followed from script to script by file name. */
    private static Set<String> pagesTheM28GateReads(Path root) throws IOException {
        Map<String, String> scripts = new TreeMap<>();
        for (String directory : SCRIPT_DIRECTORIES) {
            try (Stream<Path> entries = Files.list(root.resolve(directory))) {
                for (Path script : entries.filter(Files::isRegularFile).sorted().toList()) {
                    String name = script.getFileName().toString();
                    if (!name.endsWith(".md")) {
                        scripts.put(name, Files.readString(script).lines()
                                .filter(line -> !line.stripLeading().startsWith("#"))
                                .collect(Collectors.joining("\n")));
                    }
                }
            }
        }
        assertTrue(scripts.keySet().containsAll(M28_ENTRY_POINTS), "the M28 validators were not read");
        Set<String> reached = new TreeSet<>(M28_ENTRY_POINTS);
        Deque<String> pending = new ArrayDeque<>(M28_ENTRY_POINTS);
        Set<String> pages = new TreeSet<>();
        while (!pending.isEmpty()) {
            String text = scripts.get(pending.pop());
            scripts.keySet().stream().filter(name -> !reached.contains(name) && text.contains(name)).toList()
                    .forEach(name -> {
                        reached.add(name);
                        pending.push(name);
                    });
            DOCUMENT.matcher(text).results().map(page -> page.group().replace('\\', '/')).forEach(pages::add);
        }
        assertTrue(reached.contains("validate-m27.ps1") && pages.contains("docs/user/MCP_CLIENTS.md"),
                () -> "the chain of the M28 gate was not followed: " + reached + " reads " + pages);
        return pages;
    }

    private static List<String> laneViolations(String workflow) {
        String verify = WorkflowText.jobs(withoutComments(workflow)).getOrDefault("verify", "");
        List<String> steps = List.of(verify.split("\n      - "));
        List<String> violations = new ArrayList<>();
        int lane = onlyStep(steps, "python -B scripts/classify-pull-request-lane.py ", "runner.os == 'Windows'", violations);
        int reactor = onlyStep(steps, "run: .\\mvnw.cmd -B -ntp clean verify\n", "runner.os == 'Windows' && " + SHORT,
                violations);
        int gate = onlyStep(steps, "run: .\\scripts\\validate-m28.ps1 ", "runner.os == 'Windows' && " + COMPLETE,
                violations);
        onlyStep(steps, "run: bash ./scripts/validate-m21.sh ", "runner.os == 'Linux'", violations);
        if (lane >= 0) {
            if (lane > reactor || lane > gate) {
                violations.add("the lane is chosen after a step that depends on it");
            }
            for (String declared : List.of("\n        id: lane\n",
                    "\n          EVENT_NAME: ${{ github.event_name }}\n",
                    "\n          BASE_SHA: ${{ github.event.pull_request.base.sha }}\n",
                    " \"--event=$EVENT_NAME\" \"--base=$BASE_SHA\" ||")) {
                if (!steps.get(lane).contains(declared)) {
                    violations.add("the step that chooses the lane must declare " + declared.strip());
                }
            }
        }
        return violations;
    }

    /** The index of the one step that contains the command, which must carry exactly the condition; -1 otherwise. */
    private static int onlyStep(List<String> steps, String command, String condition, List<String> violations) {
        List<String> running = steps.stream().filter(step -> (step + "\n").contains(command)).toList();
        if (running.size() != 1) {
            violations.add(running.size() + " steps of the verify job contain '" + command.strip() + "' instead of one");
            return -1;
        }
        if (!running.get(0).contains("\n        if: " + condition + "\n")) {
            violations.add("the step that runs '" + command.strip() + "' must be conditioned on " + condition);
        }
        return steps.indexOf(running.get(0));
    }

    private static List<String> requiredCheckViolations(String workflow, List<String> jobAndLines) {
        String text = withoutComments(workflow);
        List<String> violations = new ArrayList<>();
        if (Pattern.compile("(?m)^\\s+paths(?:-ignore)?:").matcher(text).find()) {
            violations.add("a path filter skips the workflow, and the required check stays pending");
        }
        String job = WorkflowText.jobs(text).getOrDefault(jobAndLines.get(0), "");
        if (job.isEmpty()) {
            violations.add("no job " + jobAndLines.get(0));
        }
        if (Pattern.compile("(?m)^ {4}if:").matcher(job).find()) {
            violations.add("a required job must not be conditional: skipped, it reports success without a verdict");
        }
        for (String line : jobAndLines.subList(1, jobAndLines.size())) {
            if (!job.contains("\n" + line + "\n")) {
                violations.add("the job " + jobAndLines.get(0) + " must declare '" + line.strip() + "'");
            }
        }
        return violations;
    }

    private static String withoutComments(String workflow) {
        return workflow.lines().filter(line -> !line.stripLeading().startsWith("#"))
                .map(line -> line.replaceFirst("\\s+#.*$", "")).collect(Collectors.joining("\n", "", "\n"));
    }

    private static List<String> lines(String text) {
        return text.lines().map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
    }

    private static List<String> with(List<String> list, String pattern) {
        List<String> widened = new ArrayList<>(list);
        widened.add(0, pattern);
        return widened;
    }

    private static boolean admits(List<String> list, String path) {
        return list.stream().filter(line -> !line.startsWith("!")).anyMatch(line -> glob(line).matcher(path).matches())
                && list.stream().filter(line -> line.startsWith("!"))
                .noneMatch(line -> glob(line.substring(1)).matcher(path).matches());
    }

    /** As the classifier reads it: a final {@code **} is everything below, {@code *} stays inside one path segment. */
    private static Pattern glob(String pattern) {
        boolean below = pattern.endsWith("**");
        String literal = below ? pattern.substring(0, pattern.length() - 2) : pattern;
        return Pattern.compile(Stream.of(literal.split("\\*", -1)).map(Pattern::quote)
                .collect(Collectors.joining("[^/]*")) + (below ? ".+" : ""));
    }

    private static Set<String> reactorModules(Path root) throws IOException {
        Matcher module = Pattern.compile("<module>([^<]+)</module>").matcher(Files.readString(root.resolve("pom.xml")));
        Set<String> modules = module.results().map(match -> match.group(1).trim())
                .collect(Collectors.toCollection(TreeSet::new));
        assertFalse(modules.isEmpty(), "the root POM declares no module: the rule would pass on nothing");
        return modules;
    }
}
