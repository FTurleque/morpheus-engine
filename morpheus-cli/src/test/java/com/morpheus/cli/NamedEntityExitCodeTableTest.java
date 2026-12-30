package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.cli.command.CliExitCode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What every command that reads a project, or acts on one, answers when the project it is given does not exist, when
 * the project never published a snapshot, and when the change, requirement or reference it names is not in the snapshot.
 * A value that is malformed, or missing, is refused as such whatever the project is.
 *
 * <p>The table covers {@link CliCommandPaths}: a path is one of its rows or a named exclusion, so a command added to
 * the CLI cannot answer in its own way unnoticed. A refusal writes nothing: the rows of every table of the database
 * are counted before and after it.</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NamedEntityExitCodeTableTest {
    private static final String ABSENT = "01900000-0000-7000-8000-000000000001";
    private static final String MALFORMED = "not-a-value";

    /** The option is left out of the command. */
    private static final String OMITTED = "";
    private static final String PROJECT_NOT_FOUND = "project not found: " + ABSENT;
    private static final String CHANGE_NOT_FOUND = "change not found: " + ABSENT;
    private static final String REQUIREMENT_NOT_FOUND = "requirement not found: " + ABSENT;

    private static final Expected NO_ACTIVE_SNAPSHOT = refused(CliExitCode.STATE_ERROR, "project has no ACTIVE snapshot");
    private static final Expected UNKNOWN_CHANGE = refused(CliExitCode.NOT_FOUND, CHANGE_NOT_FOUND);
    private static final Expected UNKNOWN_REQUIREMENT = refused(CliExitCode.NOT_FOUND, REQUIREMENT_NOT_FOUND);

    private static final List<Row> TABLE = List.of(
            row("sync", answers("published=true"), "--project", "<project>"),
            row("sync-status", answers("state=UNKNOWN"), "--project", "<project>").malformed("--max-age-minutes", "-1"),
            row("requirements find", NO_ACTIVE_SNAPSHOT, "--project", "<project>")
                    .malformed("--limit", "0", "--offset", "-1"),
            row("requirements history", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--requirement", ABSENT)
                    .naming(UNKNOWN_REQUIREMENT)
                    .malformed("--requirement", MALFORMED, "--requirement", OMITTED, "--limit", "0"),
            row("trace-requirement", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--requirement", ABSENT)
                    .naming(UNKNOWN_REQUIREMENT)
                    .malformed("--requirement", MALFORMED, "--requirement", OMITTED, "--depth", "0"),
            row("changes list", NO_ACTIVE_SNAPSHOT, "--project", "<project>").malformed("--limit", "0", "--offset", "x"),
            row("changes get", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--change", ABSENT).naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED),
            row("constraints list", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--change", ABSENT)
                    .naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--limit", "0", "--offset", "x"),
            row("constraints evaluate", NO_ACTIVE_SNAPSHOT,
                    "--project", "<project>", "--change", ABSENT, "--target", "PROPOSED").naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--target", MALFORMED, "--target", OMITTED,
                            "--limit", "0"),
            row("decisions list", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--change", ABSENT)
                    .naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--limit", "0", "--offset", "x"),
            row("tasks list", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--change", ABSENT).naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--limit", "0", "--offset", "x"),
            row("change-context", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--change", ABSENT)
                    .naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--depth", "0"),
            row("analyze-change", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--change", ABSENT)
                    .naming(refused(CliExitCode.NOT_FOUND, "change not found in the workspace: " + ABSENT))
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--depth", "0"),
            row("quality", NO_ACTIVE_SNAPSHOT, "--project", "<project>"),
            row("query execute", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--entity", "change")
                    .malformed("--entity", MALFORMED, "--entity", OMITTED, "--limit", "0", "--sort", "nothing"),
            row("views execute", NO_ACTIVE_SNAPSHOT, "--id", "<view>").malformed("--id", MALFORMED, "--id", OMITTED),
            row("export query", NO_ACTIVE_SNAPSHOT, "--format", "json", "--project", "<project>", "--entity", "change")
                    .malformed("--format", MALFORMED, "--entity", MALFORMED, "--entity", OMITTED),
            row("export view", NO_ACTIVE_SNAPSHOT, "--format", "json", "--id", "<view>")
                    .malformed("--format", MALFORMED, "--id", MALFORMED, "--id", OMITTED),
            row("policy evaluate", answers("decision=PASS"), "--project", "<project>").malformed("--id", MALFORMED),
            row("policy dry-run", new Expected(CliExitCode.STATE_ERROR, "decision=UNKNOWN", true),
                    "--project", "<project>", "--id", "<pack>", "--version", "<version>")
                    .malformed("--id", MALFORMED, "--id", OMITTED, "--version", MALFORMED, "--version", OMITTED),
            row("composition sync", answers("conflicts="), "--project", "<project>"),
            row("composition status", NO_ACTIVE_SNAPSHOT, "--project", "<project>"),
            row("composition conflicts", NO_ACTIVE_SNAPSHOT, "--project", "<project>"),
            row("lifecycle apply", new Expected(CliExitCode.STATE_ERROR, "mutationState=", true),
                    "--project", "<project>", "--change", ABSENT, "--expected-revision", "0", "--to", "PROPOSED",
                    "--idempotency-key", "key", "--actor", "alice", "--confirm").naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--expected-revision", "-1", "--to", MALFORMED,
                            "--idempotency-key", OMITTED, "--actor", OMITTED),
            row("acceptance-criteria list", NO_ACTIVE_SNAPSHOT, "--project", "<project>").malformed("--limit", "0"),
            row("acceptance-criteria list", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--change", ABSENT)
                    .naming(UNKNOWN_CHANGE).malformed("--change", MALFORMED),
            row("acceptance-criteria list", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--requirement", ABSENT)
                    .naming(UNKNOWN_REQUIREMENT).malformed("--requirement", MALFORMED),
            row("change-orchestration state", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--change", ABSENT)
                    .naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--lifecycle", MALFORMED,
                            "--abandonment-reason", "OBSOLETE"),
            row("change-orchestration transition-check", NO_ACTIVE_SNAPSHOT, "--project", "<project>",
                    "--change", ABSENT, "--from", "DRAFT", "--to", "PROPOSED").naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--from", MALFORMED, "--from", OMITTED,
                            "--from", "ABANDONED", "--to", MALFORMED, "--to", OMITTED,
                            "--from-abandonment-reason", "OBSOLETE", "--abandonment-reason", MALFORMED),
            row("external-references list", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--owner", ABSENT)
                    .malformed("--owner", MALFORMED, "--owner", OMITTED),
            row("external-references resolve", NO_ACTIVE_SNAPSHOT, "--project", "<project>", "--reference", ABSENT)
                    .naming(refused(CliExitCode.NOT_FOUND, "external reference not found: " + ABSENT))
                    .malformed("--reference", MALFORMED, "--reference", OMITTED),
            row("augmented-context requirement", NO_ACTIVE_SNAPSHOT, "--project", "<project>",
                    "--requirement", ABSENT, "--nexus-project", "nexus").naming(UNKNOWN_REQUIREMENT)
                    .malformed("--requirement", MALFORMED, "--requirement", OMITTED, "--nexus-project", OMITTED,
                            "--budget", "0"),
            row("augmented-context change", NO_ACTIVE_SNAPSHOT, "--project", "<project>",
                    "--change", ABSENT, "--nexus-project", "nexus").naming(UNKNOWN_CHANGE)
                    .malformed("--change", MALFORMED, "--change", OMITTED, "--nexus-project", OMITTED, "--budget", "0"));

    /** The paths that are no row, by the reason why. */
    private static final Map<String, Set<String>> EXCLUDED = Map.of(
            "it takes no project", Set.of(
                    "help", "version", "paths", "projects list", "projects add", "product-info", "update-check",
                    "reason adapters", "reason analyze", "reason help",
                    "provider-plugins discover", "provider-plugins probe",
                    "server identity create", "server identity list", "server identity rotate", "server identity role",
                    "server identity revoke", "server identity migrate-legacy",
                    "server backup create", "server backup verify", "server restore",
                    "policy pack create", "policy pack list", "policy pack get", "policy pack versions",
                    "policy pack update", "policy audit", "minos-status", "nexus-status", "api", "mcp"),
            "its project is the scope of a definition or of an activation, which it does not read", Set.of(
                    "views create", "views list", "views get", "views versions", "views update", "views archive",
                    "policy activate", "policy activations", "policy deactivate",
                    "policy override put", "policy override list", "policy override remove"),
            "its project is a member of a portfolio, which may not be registered here", Set.of(
                    "portfolio create", "portfolio add-project", "portfolio missing", "portfolio freshness",
                    "portfolio add-reference", "portfolio list", "portfolio overview", "portfolio members",
                    "portfolio references", "portfolio conflicts", "portfolio traverse"));

    private final AtomicInteger malformedCases = new AtomicInteger();
    private Path tempDir;
    private Path workspace;

    @BeforeAll
    void copyTheFixture(@TempDir Path directory) throws IOException {
        tempDir = directory;
        workspace = tempDir.resolve("workspace");
        Path source = RepositoryRoot.fixture("openspec-basic");
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Path target = workspace.resolve(source.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target);
                }
            }
        }
        Path bare = Files.createDirectories(workspace.resolve("openspec/changes/no-constraint"));
        Files.writeString(bare.resolve("proposal.md"), "# Proposal: No constraint\n\n## Intent\n\nOwn nothing.\n");
    }

    @Test
    void everyCommandPathIsARowOrANamedExclusion() {
        Set<String> rows = TABLE.stream().map(Row::path).collect(Collectors.toCollection(TreeSet::new));
        Set<String> excluded = EXCLUDED.values().stream().flatMap(Set::stream).collect(Collectors.toCollection(TreeSet::new));

        assertEquals(new TreeSet<>(CliCommandPaths.paths()), union(rows, excluded),
                "a command path must be a row of the table or an exclusion with its reason");
        assertEquals(CliCommandPaths.paths().size(), rows.size() + excluded.size(), "a row is not an exclusion");
    }

    @TestFactory
    Stream<DynamicTest> anAbsentProjectIsNotFoundAndNothingIsWritten() {
        Expected expected = refused(CliExitCode.NOT_FOUND, PROJECT_NOT_FOUND);
        String factory = "anAbsentProjectIsNotFoundAndNothingIsWritten";
        return GeneratedCases.nonEmpty(factory, cases(factory, TABLE, (row, database) -> {
            invoke(database, "projects", "list");
            verify(row, expected, database, ABSENT);
        }));
    }

    @TestFactory
    Stream<DynamicTest> aProjectThatPublishedNothingIsAStateRefusal() {
        String factory = "aProjectThatPublishedNothingIsAStateRefusal";
        return GeneratedCases.nonEmpty(factory, cases(factory, TABLE, (row, database) ->
                verify(row, row.unpublished(), database, register(database))));
    }

    @TestFactory
    Stream<DynamicTest> anAbsentEntityOfAPublishedProjectIsNotFound() {
        List<Row> naming = TABLE.stream().filter(row -> row.absentEntity().isPresent()).toList();
        String factory = "anAbsentEntityOfAPublishedProjectIsNotFound";
        return GeneratedCases.nonEmpty(factory, cases(factory, naming, (row, database) ->
                verify(row, row.absentEntity().orElseThrow(), database, synchronizedProject(database))));
    }

    /** The values are read before the project is looked for: the caller corrects its command, whatever the project is. */
    @TestFactory
    Stream<DynamicTest> aMalformedOrMissingValueIsAUsageErrorWhateverTheProject() {
        String factory = "aMalformedOrMissingValueIsAUsageErrorWhateverTheProject";
        return GeneratedCases.nonEmpty(factory, TABLE.stream().flatMap(row -> row.malformations().stream().flatMap(malformation ->
                Stream.of(false, true).map(registered -> DynamicTest.dynamicTest(
                        row.path() + " " + malformation + (registered ? " on an unpublished project" : " on an absent project"),
                        () -> {
                            Path database = tempDir.resolve(factory).resolve("case-" + malformedCases.incrementAndGet());
                            invoke(database, "projects", "list");
                            String project = registered ? register(database) : ABSENT;
                            verify(row.with(malformation), refused(CliExitCode.USAGE, "[2]"), database, project);
                        })))));
    }

    @Test
    void everyIdentifierOfTheTableIsAlsoGivenMalformed() {
        List<String> untested = new ArrayList<>();
        for (Row row : TABLE) {
            Set<String> malformed = row.malformations().stream()
                    .filter(malformation -> !malformation.value().equals(OMITTED)).map(Malformation::option)
                    .collect(Collectors.toSet());
            for (int option = 0; option + 1 < row.arguments().size(); option++) {
                String value = row.arguments().get(option + 1);
                if ((value.equals(ABSENT) || value.startsWith("<")) && !malformed.contains(row.arguments().get(option))) {
                    untested.add(row.path() + " " + row.arguments().get(option));
                }
            }
        }
        assertEquals(List.of(), untested, "an identifier the table never gives malformed");
    }

    @Test
    void aChangeWithoutConstraintAnswersAnEmptyPage() {
        Path database = tempDir.resolve("empty-page");
        String project = synchronizedProject(database);
        String change = invoke(database, "changes", "list", "--project", project).stdout().lines()
                .filter(line -> line.contains("No constraint"))
                .map(line -> line.split("\t", 2)[0])
                .findFirst().orElseThrow();

        for (Invocation page : List.of(
                invoke(database, "constraints", "list", "--project", project, "--change", change),
                invoke(database, "constraints", "evaluate", "--project", project, "--change", change,
                        "--target", "PROPOSED"))) {
            assertEquals(CliExitCode.SUCCESS.code(), page.exitCode(), page.stderr());
            assertTrue(page.stdout().contains(" total=0 "), page.stdout());
        }
    }

    @Test
    void theFirstSynchronisationOfAProjectWhoseFreshnessIsUnknownPublishes() {
        Path database = tempDir.resolve("first-sync");
        String project = register(database);

        Invocation before = invoke(database, "sync-status", "--project", project);
        assertEquals(CliExitCode.SUCCESS.code(), before.exitCode(), before.stderr());
        assertTrue(before.stdout().contains("state=UNKNOWN"), before.stdout());

        Invocation sync = invoke(database, "sync", "--project", project);
        assertEquals(CliExitCode.SUCCESS.code(), sync.exitCode(), sync.stderr());
        assertTrue(sync.stdout().contains("published=true"), sync.stdout());
        assertEquals(CliExitCode.SUCCESS.code(),
                invoke(database, "requirements", "find", "--project", project).exitCode());
    }

    @FunctionalInterface
    private interface Check {
        void on(Row row, Path database) throws SQLException;
    }

    private Stream<DynamicTest> cases(String factory, List<Row> rows, Check check) {
        return rows.stream().map(row -> {
            int number = TABLE.indexOf(row);
            return DynamicTest.dynamicTest(row.path() + " " + String.join(" ", row.arguments()),
                    () -> check.on(row, tempDir.resolve(factory).resolve("row-" + number)));
        });
    }

    private void verify(Row row, Expected expected, Path database, String project) throws SQLException {
        Map<String, String> created = new HashMap<>(Map.of("<project>", project));
        if (row.arguments().contains("<view>")) {
            created.put("<view>", savedView(database, project));
        }
        if (row.arguments().contains("<pack>")) {
            created.putAll(policyPack(database));
        }
        List<String> command = new ArrayList<>(List.of(row.path().split(" ")));
        row.arguments().forEach(argument -> command.add(created.getOrDefault(argument, argument)));
        Map<String, Long> before = rowCounts(database);

        Invocation answer = invoke(database, command.toArray(String[]::new));

        String said = expected.onStandardOutput() ? answer.stdout() : answer.stderr();
        assertEquals(expected.code().code(), answer.exitCode(), answer.stdout() + answer.stderr());
        assertTrue(said.contains(expected.text()), () -> "expected \"" + expected.text() + "\" in: " + said);
        if (expected.code() != CliExitCode.SUCCESS) {
            assertEquals(before, rowCounts(database), "a refusal writes no row");
        }
    }

    private String register(Path database) {
        Invocation add = invoke(database, "projects", "add", "--workspace", workspace.toString());
        assertEquals(CliExitCode.SUCCESS.code(), add.exitCode(), add.stderr());
        return add.stdout().lines().filter(line -> line.startsWith("projectId=")).findFirst().orElseThrow()
                .substring("projectId=".length()).trim();
    }

    private String synchronizedProject(Path database) {
        String project = register(database);
        Invocation sync = invoke(database, "sync", "--project", project);
        assertEquals(CliExitCode.SUCCESS.code(), sync.exitCode(), sync.stderr());
        return project;
    }

    private String savedView(Path database, String project) {
        Invocation create = invoke(database, "--json", "views", "create", "--name", "changes", "--project", project,
                "--entity", "change");
        assertEquals(CliExitCode.SUCCESS.code(), create.exitCode(), create.stderr());
        Invocation list = invoke(database, "--json", "views", "list", "--project", project);
        return valueOf(list, "id");
    }

    /** A pack whose rule needs the snapshot of the project, under the two placeholders its rows use. */
    private Map<String, String> policyPack(Path database) {
        Invocation create = invoke(database, "--json", "policy", "pack", "create", "--name", "pack",
                "--rules", "new|no change|QUALITY_THRESHOLD|WARNING|CHANGES|EQ|0", "--actor", "alice", "--reason", "table");
        assertEquals(CliExitCode.SUCCESS.code(), create.exitCode(), create.stderr());
        String pack = valueOf(create, "id");
        Invocation versions = invoke(database, "--json", "policy", "pack", "versions", "--id", pack);
        return Map.of("<pack>", pack, "<version>", valueOf(versions, "versionId"));
    }

    private static String valueOf(Invocation json, String field) {
        String marker = "\"" + field + "\":\"";
        int start = json.stdout().indexOf(marker);
        assertTrue(start >= 0, () -> field + " is not in: " + json.stdout());
        return json.stdout().substring(start + marker.length(), start + marker.length() + ABSENT.length());
    }

    private static Map<String, Long> rowCounts(Path directory) throws SQLException {
        Map<String, Long> counts = new TreeMap<>();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("morpheus.db"));
             Statement statement = connection.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (ResultSet names = statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'")) {
                while (names.next()) {
                    tables.add(names.getString(1));
                }
            }
            for (String table : tables) {
                try (ResultSet count = statement.executeQuery("SELECT COUNT(*) FROM \"" + table + "\"")) {
                    counts.put(table, count.getLong(1));
                }
            }
        }
        assertTrue(counts.size() > 1, "the database holds no table: " + directory);
        return counts;
    }

    private Invocation invoke(Path dataDirectory, String... command) {
        List<String> args = new ArrayList<>(List.of("--data-dir", dataDirectory.toString()));
        args.addAll(List.of(command));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            Properties properties = new Properties();
            properties.setProperty("os.name", System.getProperty("os.name"));
            properties.setProperty("user.home", tempDir.resolve("home").toString());
            int exitCode = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF),
                    args.toArray(String[]::new), out, err, Map.of(), properties);
            return new Invocation(exitCode, output.toString(StandardCharsets.UTF_8),
                    errors.toString(StandardCharsets.UTF_8));
        }
    }

    private static Set<String> union(Set<String> first, Set<String> second) {
        Set<String> both = new TreeSet<>(first);
        both.addAll(second);
        return both;
    }

    private static Row row(String path, Expected unpublished, String... arguments) {
        return new Row(path, unpublished, Optional.empty(), List.of(), List.of(arguments));
    }

    private static Expected refused(CliExitCode code, String text) {
        return new Expected(code, text, false);
    }

    private static Expected answers(String text) {
        return new Expected(CliExitCode.SUCCESS, text, true);
    }

    private record Expected(CliExitCode code, String text, boolean onStandardOutput) {
    }

    /** One option given a value the command cannot read, or left out when the value is {@link #OMITTED}. */
    private record Malformation(String option, String value) {
        @Override
        public String toString() {
            return value.equals(OMITTED) ? "without " + option : option + " " + value;
        }
    }

    private record Row(
            String path,
            Expected unpublished,
            Optional<Expected> absentEntity,
            List<Malformation> malformations,
            List<String> arguments) {
        Row {
            int project = arguments.indexOf("--project");
            if (project >= 0 && malformations.stream().noneMatch(given -> given.option().equals("--project"))) {
                malformations = Stream.concat(
                        Stream.of(new Malformation("--project", MALFORMED)), malformations.stream()).toList();
            }
        }

        Row naming(Expected absent) {
            return new Row(path, unpublished, Optional.of(absent), malformations, arguments);
        }

        Row malformed(String... optionsAndValues) {
            List<Malformation> all = new ArrayList<>(malformations);
            for (int option = 0; option < optionsAndValues.length; option += 2) {
                all.add(new Malformation(optionsAndValues[option], optionsAndValues[option + 1]));
            }
            return new Row(path, unpublished, absentEntity, all, arguments);
        }

        /** The same command, whose option is given the malformed value, or not given at all. */
        Row with(Malformation malformation) {
            List<String> changed = new ArrayList<>(arguments);
            int given = changed.indexOf(malformation.option());
            if (given >= 0) {
                changed.subList(given, given + 2).clear();
            }
            if (!malformation.value().equals(OMITTED)) {
                changed.add(malformation.option());
                changed.add(malformation.value());
            }
            return new Row(path, unpublished, absentEntity, malformations, changed);
        }
    }

    private record Invocation(int exitCode, String stdout, String stderr) {
    }
}
