package com.morpheus.api;

import com.morpheus.api.local.MorpheusHttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What every route that reads a project, or acts on one, answers when the project does not exist, when the project
 * never published a snapshot, and when the entity it names is not in the snapshot.
 *
 * <p>The table covers the published contracts. An operation that takes a project in its path, a scope in its parameters or
 * body, or a saved view, which holds a scope, is a row or a named exclusion. A status a row answers is declared by its
 * operation, since a generated client only knows the declared ones. A refusal writes nothing: the rows of every table
 * of the database are counted before and after it.</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NamedEntityStatusTableTest {
    private static final String ABSENT = "01900000-0000-7000-8000-000000000001";
    private static final String PROJECT = "/projects/{projectId}";
    private static final String CHANGE = PROJECT + "/changes/{changeId}";
    private static final String REQUIREMENT = PROJECT + "/requirements/{requirementId}";
    private static final String PROJECT_SCOPE = "{\"scopeKind\":\"PROJECT\",\"scopeId\":\"<project>\"";
    private static final String PROJECT_QUERY = PROJECT_SCOPE + ",";

    private static final Expected ANSWERED = new Expected(200, "");
    private static final Expected NO_ACTIVE_SNAPSHOT = new Expected(409, "project has no ACTIVE snapshot");
    private static final Expected UNKNOWN_PROJECT = new Expected(404, "project not found: " + ABSENT);
    private static final Expected UNKNOWN_CHANGE = new Expected(404, "change not found: " + ABSENT);
    private static final Expected UNKNOWN_REQUIREMENT = new Expected(404, "requirement not found: " + ABSENT);
    private static final Expected UNKNOWN_SPECIFICATION = new Expected(404, "specification not found: " + ABSENT);
    private static final Expected UNKNOWN_SNAPSHOT = new Expected(404, "snapshot not found: " + ABSENT);

    private static final List<Row> TABLE = List.of(
            get(PROJECT, ANSWERED),
            post(PROJECT + "/sync", ANSWERED, "{}"),
            get(PROJECT + "/sync-status", new Expected(200, "\"state\":\"UNKNOWN\"")),
            get(PROJECT + "/composition", NO_ACTIVE_SNAPSHOT),
            get(PROJECT + "/composition/conflicts", NO_ACTIVE_SNAPSHOT),
            get(PROJECT + "/specifications", NO_ACTIVE_SNAPSHOT),
            get(PROJECT + "/specifications/{specificationId}", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_SPECIFICATION),
            get(PROJECT + "/specifications/{specificationId}/context", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_SPECIFICATION),
            get(PROJECT + "/requirements", NO_ACTIVE_SNAPSHOT),
            get(REQUIREMENT, NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_REQUIREMENT),
            get(REQUIREMENT + "/trace", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_REQUIREMENT),
            get(REQUIREMENT + "/history", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_REQUIREMENT),
            post(REQUIREMENT + "/augmented-context", NO_ACTIVE_SNAPSHOT, "{\"nexusProject\":\"nexus\"}")
                    .naming(UNKNOWN_REQUIREMENT),
            get(PROJECT + "/changes", NO_ACTIVE_SNAPSHOT),
            get(CHANGE, NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            get(CHANGE + "/constraints", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            get(CHANGE + "/acceptance-criteria", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            get(CHANGE + "/design-decisions", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            get(CHANGE + "/implementation-tasks", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            get(CHANGE + "/context", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            get(CHANGE + "/analysis", NO_ACTIVE_SNAPSHOT)
                    .naming(new Expected(404, "change not found in the workspace: " + ABSENT)),
            get(CHANGE + "/status", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            get(CHANGE + "/blocking-conditions", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            get(CHANGE + "/orchestration", NO_ACTIVE_SNAPSHOT).naming(UNKNOWN_CHANGE),
            post(CHANGE + "/transition-check", NO_ACTIVE_SNAPSHOT,
                    "{\"fromState\":\"DRAFT\",\"targetState\":\"PROPOSED\"}").naming(UNKNOWN_CHANGE),
            post(CHANGE + "/lifecycle-transitions", new Expected(200, "\"state\":\"NOT_AUTHORIZED\""),
                    "{\"idempotencyKey\":\"key\",\"expectedRevision\":0,\"targetState\":\"PROPOSED\","
                            + "\"actor\":\"alice\",\"confirmed\":true}").naming(UNKNOWN_CHANGE),
            post(CHANGE + "/augmented-context", NO_ACTIVE_SNAPSHOT, "{\"nexusProject\":\"nexus\"}")
                    .naming(UNKNOWN_CHANGE),
            get(PROJECT + "/versions", ANSWERED),
            get(PROJECT + "/versions/{snapshotId}/requirements", UNKNOWN_SNAPSHOT).naming(UNKNOWN_SNAPSHOT),
            get(PROJECT + "/versions/compare", UNKNOWN_SNAPSHOT,
                    "?fromSnapshotId=" + ABSENT + "&toSnapshotId=" + ABSENT).naming(UNKNOWN_SNAPSHOT),
            get(PROJECT + "/diagnostics", NO_ACTIVE_SNAPSHOT),
            get(PROJECT + "/external-references", NO_ACTIVE_SNAPSHOT, "?ownerId=" + ABSENT),
            get(PROJECT + "/external-references/{referenceId}/resolution", NO_ACTIVE_SNAPSHOT)
                    .naming(new Expected(404, "external reference not found: " + ABSENT)),
            post("/queries/execute", NO_ACTIVE_SNAPSHOT, PROJECT_QUERY + "\"query\":{\"entity\":\"change\"}}"),
            post("/saved-views/{savedViewId}/execute", NO_ACTIVE_SNAPSHOT, ""),
            post("/exports", NO_ACTIVE_SNAPSHOT,
                    PROJECT_QUERY + "\"format\":\"JSON\",\"query\":{\"entity\":\"change\"}}"),
            post("/saved-views/{savedViewId}/export", NO_ACTIVE_SNAPSHOT, "{\"format\":\"JSON\"}"),
            post("/policies/evaluate", new Expected(200, "\"decision\":\"PASS\""), PROJECT_SCOPE + "}"),
            post("/policies/dry-run", new Expected(200, "\"decision\":\"UNKNOWN\""),
                    PROJECT_SCOPE + ",\"id\":\"<pack>\",\"versionId\":\"<version>\"}"));

    /** The operations that take a project, a scope or a saved view and are no row, by the reason why. */
    private static final Map<String, Set<String>> EXCLUDED = Map.of(
            "its scope is that of a definition or of an activation, which it does not read", Set.of(
                    "GET /saved-views", "POST /saved-views", "GET /saved-views/{savedViewId}",
                    "PUT /saved-views/{savedViewId}", "GET /saved-views/{savedViewId}/versions",
                    "POST /saved-views/{savedViewId}/archive",
                    "POST /policy-packs/{policyPackId}/activate", "POST /policy-packs/{policyPackId}/deactivate",
                    "PUT /policy-packs/{policyPackId}/overrides/{ruleId}", "GET /policy-overrides",
                    "POST /policy-overrides/remove", "GET /policy-activations"),
            "its project is a member of a portfolio, which may not be registered here", Set.of(
                    "POST /portfolios/{portfolioId}/projects/{projectId}/missing",
                    "POST /portfolios/{portfolioId}/projects/{projectId}/freshness"));

    private final ApiTestSupport http = new ApiTestSupport();
    private Path database;
    private MorpheusHttpServer server;
    private String unpublished;
    private String published;

    @BeforeAll
    void startAServerWithAnUnpublishedAndAPublishedProject(@TempDir Path directory) {
        database = directory.resolve("named-entities.db");
        server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog());
        unpublished = register(http.copyFixture("openspec-basic", directory.resolve("unpublished")));
        published = register(http.copyFixture("openspec-basic", directory.resolve("published")));
        ApiTestSupport.Response sync = http.postJson(server, "/projects/" + published + "/sync", "{}");
        assertEquals(200, sync.status(), sync.body());
    }

    @AfterAll
    void stopTheServer() {
        server.close();
    }

    @Test
    void everyPublishedOperationOnAProjectIsARowOrANamedExclusion() throws IOException {
        Set<String> covered = TABLE.stream().map(Row::operation).collect(Collectors.toCollection(TreeSet::new));
        EXCLUDED.values().forEach(covered::addAll);

        Set<String> publishedOnEntities = new TreeSet<>();
        for (Path contract : contracts()) {
            for (Operation operation : operations(contract)) {
                if (operation.path().contains("{projectId}") || operation.path().contains("{savedViewId}")
                        || operation.scoped()) {
                    publishedOnEntities.add(operation.name());
                }
            }
        }

        assertEquals(publishedOnEntities, covered, "an operation on a project must be a row of the table, or an exclusion with its reason");
        assertEquals(covered.size(), TABLE.size() + EXCLUDED.values().stream().mapToInt(Set::size).sum(),
                "a row is not an exclusion");
    }

    /** Most readers keep one of two equal keys without a word: the statuses a client generates depend on which. */
    @TestFactory
    Stream<DynamicTest> noOperationDeclaresAStatusTwice() throws IOException {
        return GeneratedCases.nonEmpty("noOperationDeclaresAStatusTwice", contracts().stream().map(contract ->
                DynamicTest.dynamicTest(contract.getFileName().toString(), () -> {
                    List<String> repeated = operations(contract).stream()
                            .filter(operation -> Set.copyOf(operation.statuses()).size() < operation.statuses().size())
                            .map(operation -> operation.name() + " " + operation.statuses()).toList();
                    assertEquals(List.of(), repeated);
                })));
    }

    @TestFactory
    Stream<DynamicTest> theContractDeclaresEveryStatusOfTheTable() throws IOException {
        Map<String, Set<Integer>> declared = new TreeMap<>();
        for (Path contract : contracts()) {
            for (Operation operation : operations(contract)) {
                declared.computeIfAbsent(operation.name(), ignored -> new TreeSet<>()).addAll(operation.statuses());
            }
        }
        return GeneratedCases.nonEmpty("theContractDeclaresEveryStatusOfTheTable", TABLE.stream().map(row ->
                DynamicTest.dynamicTest(row.path(), () -> {
                    Set<Integer> missing = new TreeSet<>(List.of(UNKNOWN_PROJECT.status(), row.unpublished().status()));
                    missing.removeAll(declared.get(row.operation()));
                    assertEquals(Set.of(), missing, "statuses the operation answers and does not declare");
                })));
    }

    @TestFactory
    Stream<DynamicTest> anAbsentProjectIsNotFoundAndNothingIsWritten() {
        return GeneratedCases.nonEmpty("anAbsentProjectIsNotFoundAndNothingIsWritten", cases(TABLE, row ->
                verify(row, UNKNOWN_PROJECT, ABSENT)));
    }

    @TestFactory
    Stream<DynamicTest> anAbsentEntityOfAPublishedProjectIsNotFound() {
        List<Row> naming = TABLE.stream().filter(row -> row.absentEntity().isPresent()).toList();
        return GeneratedCases.nonEmpty("anAbsentEntityOfAPublishedProjectIsNotFound", cases(naming, row ->
                verify(row, row.absentEntity().orElseThrow(), published)));
    }

    /** The synchronization publishes, so the unpublished project of the class is not given to it. */
    @TestFactory
    Stream<DynamicTest> aProjectThatPublishedNothingIsAStateConflict() {
        return GeneratedCases.nonEmpty("aProjectThatPublishedNothingIsAStateConflict", cases(
                TABLE.stream().filter(row -> !row.path().endsWith("/sync")).toList(), row ->
                        verify(row, row.unpublished(), unpublished)));
    }

    @FunctionalInterface
    private interface Check {
        void on(Row row) throws SQLException;
    }

    private static Stream<DynamicTest> cases(List<Row> rows, Check check) {
        return rows.stream()
                .map(row -> DynamicTest.dynamicTest(row.method() + " " + row.path(), () -> check.on(row)));
    }

    private void verify(Row row, Expected expected, String project) throws SQLException {
        String path = row.path().replace("{projectId}", project);
        if (path.contains("{savedViewId}")) {
            path = path.replace("{savedViewId}", savedView(project));
        }
        path = path.replaceAll("\\{\\w+}", ABSENT) + row.query();
        String body = row.body().replace("<project>", project);
        if (body.contains("<pack>")) {
            body = withAPolicyPack(body);
        }
        Map<String, Long> before = rowCounts();

        ApiTestSupport.Response answer = answer(row, path, body);

        assertEquals(expected.status(), answer.status(), answer.body());
        assertTrue(answer.body().contains(expected.text()), answer.body());
        if (expected.status() == 404) {
            assertEquals("NOT_FOUND", http.field(answer.body(), "code"));
        }
        if (expected.status() == 409) {
            assertEquals("STATE_CONFLICT", http.field(answer.body(), "code"));
        }
        assertEquals(before, rowCounts(), "a refusal writes no row");
    }

    private ApiTestSupport.Response answer(Row row, String path, String body) {
        if (row.method().equals("GET")) {
            return http.get(server, path);
        }
        return body.isEmpty() ? http.post(server, path) : http.postJson(server, path, body);
    }

    private String register(Path workspace) {
        ApiTestSupport.Response created = http.postJson(
                server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
        assertEquals(201, created.status(), created.body());
        return http.field(created.body(), "projectId");
    }

    private String savedView(String project) {
        ApiTestSupport.Response created = http.postJson(server, "/saved-views",
                "{\"name\":\"view-" + System.nanoTime() + "\",\"scopeKind\":\"PROJECT\",\"scopeId\":\"" + project
                        + "\",\"query\":{\"entity\":\"change\"}}");
        assertEquals(201, created.status(), created.body());
        return http.field(created.body(), "id");
    }

    /** The body names a pack whose rule needs the snapshot of the project. */
    private String withAPolicyPack(String body) {
        ApiTestSupport.Response created = http.postJson(server, "/policy-packs",
                "{\"name\":\"pack\",\"rules\":[{\"description\":\"no change\",\"kind\":\"QUALITY_THRESHOLD\","
                        + "\"severity\":\"WARNING\",\"qualityMetric\":\"CHANGES\",\"comparison\":\"EQ\",\"threshold\":0}],"
                        + "\"actor\":\"alice\",\"reason\":\"table\"}");
        assertEquals(201, created.status(), created.body());
        String pack = http.field(created.body(), "id");
        ApiTestSupport.Response versions = http.get(server, "/policy-packs/" + pack + "/versions");
        assertEquals(200, versions.status(), versions.body());
        return body.replace("<pack>", pack).replace("<version>", http.field(versions.body(), "versionId"));
    }

    private Map<String, Long> rowCounts() throws SQLException {
        Map<String, Long> counts = new TreeMap<>();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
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
        assertTrue(counts.size() > 1, "the database holds no table");
        return counts;
    }

    private static List<Path> contracts() throws IOException {
        try (Stream<Path> files = Files.list(RepositoryRoot.locate().resolve("docs/developer/reference/openapi"))) {
            return files.filter(file -> file.toString().endsWith(".yaml")).sorted().toList();
        }
    }

    /** The operations of a contract, read line by line: a component that carries a scope makes scoped what refers to it. */
    private static List<Operation> operations(Path contract) throws IOException {
        String text = Files.readString(contract).replace("\r\n", "\n");
        int components = text.indexOf("\ncomponents:");
        Set<String> scopes = new TreeSet<>();
        Matcher component = Pattern.compile("(?m)^    (\\w+):\n(?:(?:      .*)?\n)+").matcher(text.substring(components));
        while (component.find()) {
            if (component.group().contains("scopeKind")) {
                scopes.add("/" + component.group(1) + "'");
            }
        }
        List<Operation> operations = new ArrayList<>();
        Matcher path = Pattern.compile("(?m)^  (/\\S*):\n((?:(?:    .*)?\n)+)").matcher(text.substring(0, components + 1));
        while (path.find()) {
            Matcher method = Pattern.compile("(?m)^    (get|post|put|patch|delete):\n((?:(?:      .*)?\n)+)").matcher(path.group(2));
            while (method.find()) {
                List<Integer> statuses = new ArrayList<>();
                Matcher status = Pattern.compile("'(\\d{3})':").matcher(method.group(2));
                while (status.find()) {
                    statuses.add(Integer.valueOf(status.group(1)));
                }
                operations.add(new Operation(method.group(1).toUpperCase(Locale.ROOT) + " " + path.group(1), path.group(1),
                        scopes.stream().anyMatch(method.group(2)::contains), statuses));
            }
        }
        assertTrue(operations.size() > 1, () -> "too few operations were read in " + contract);
        return operations;
    }

    private static Row get(String path, Expected unpublished) {
        return get(path, unpublished, "");
    }

    private static Row get(String path, Expected unpublished, String query) {
        return new Row("GET", path, query, "", unpublished, Optional.empty());
    }

    private static Row post(String path, Expected unpublished, String body) {
        return new Row("POST", path, "", body, unpublished, Optional.empty());
    }

    private record Operation(String name, String path, boolean scoped, List<Integer> statuses) {
    }

    private record Expected(int status, String text) {
    }

    private record Row(
            String method, String path, String query, String body, Expected unpublished, Optional<Expected> absentEntity) {
        String operation() {
            return method + " " + path;
        }

        Row naming(Expected absent) {
            return new Row(method, path, query, body, unpublished, Optional.of(absent));
        }
    }
}
