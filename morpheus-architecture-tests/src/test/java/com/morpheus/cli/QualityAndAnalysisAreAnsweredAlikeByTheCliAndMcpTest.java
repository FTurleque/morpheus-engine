package com.morpheus.cli;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.cli.launch.PackagedProviders;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityLinkOrigin;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import com.morpheus.domain.traceability.TraceabilityResolutionState;
import com.morpheus.mcp.server.MorpheusMcpServer;
import com.morpheus.store.sqlite.adapter.SqliteTraceabilityStore;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Over one database, {@code get_quality_report} says what {@code quality --json} says, its findings read page after
 * page, and {@code analyze_change} answers the document {@code analyze-change --json} prints. The analysis has a third
 * reader, the HTTP route, which answers the same document.
 */
class QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest {

    @TempDir
    Path temp;

    private String project;
    private String change;

    @BeforeEach
    void aSynchronizedProject() {
        String added = cli("projects", "add", "--workspace", RepositoryRoot.fixture("openspec-basic").toString());
        project = added.lines().filter(line -> line.startsWith("projectId=")).findFirst().orElseThrow()
                .substring("projectId=".length());
        cli("sync", "--project", project);
        change = cli("changes", "list", "--project", project).lines()
                .filter(line -> line.contains("\tadd-remember-me\t")).findFirst().orElseThrow().split("\t")[0];
    }

    @Test
    void thePagesOfTheReportHoldTheReportTheCommandPrints() throws IOException {
        Map<String, Object> printed = document(cli("--json", "quality", "--project", project));
        Map<String, Object> first = report(0);
        Map<String, Object> second = report(2);

        assertEquals(true, ((Map<?, ?>) first.get("findings")).get("hasMore"));
        assertEquals(false, ((Map<?, ?>) second.get("findings")).get("hasMore"));
        List<Object> findings = new ArrayList<>((List<?>) ((Map<?, ?>) first.get("findings")).get("items"));
        findings.addAll((List<?>) ((Map<?, ?>) second.get("findings")).get("items"));
        for (Map<String, Object> page : List.of(first, second)) {
            Map<String, Object> read = new LinkedHashMap<>(page);
            read.put("findings", findings);
            assertEquals(printed, read);
        }
    }

    @Test
    void theRequirementWithoutAScenarioIsTheSameFindingInBoth() throws IOException {
        Path workspace = Files.createDirectories(temp.resolve("workspace"));
        Files.createDirectories(workspace.resolve("openspec/specs/session"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(workspace.resolve("openspec/specs/session/spec.md"), """
                # Session Specification

                ## Requirements

                ### Requirement: Expiration
                The system SHALL expire a session.

                #### Scenario: Expire
                - **WHEN** the user is inactive
                - **THEN** the session expires

                ### Requirement: Revocation
                The system SHALL revoke a session.
                """);
        project = cli("projects", "add", "--workspace", workspace.toString()).lines()
                .filter(line -> line.startsWith("projectId=")).findFirst().orElseThrow()
                .substring("projectId=".length());
        cli("sync", "--project", project);

        Map<String, Object> printed = document(cli("--json", "quality", "--project", project));
        Map<String, Object> answered = document(mcp("get_quality_report", Map.of("projectId", project)));

        assertEquals(printed.get("metrics"), answered.get("metrics"));
        List<?> findings = withoutScenario((List<?>) printed.get("findings"));
        assertEquals(1, findings.size(), printed.toString());
        assertEquals("Revocation",
                ((Map<?, ?>) ((Map<?, ?>) findings.getFirst()).get("details")).get("requirementTitle"));
        assertEquals(findings, withoutScenario((List<?>) ((Map<?, ?>) answered.get("findings")).get("items")));
    }

    private static List<?> withoutScenario(List<?> findings) {
        return findings.stream()
                .filter(finding -> "REQUIREMENT_WITHOUT_SCENARIO".equals(((Map<?, ?>) finding).get("code")))
                .toList();
    }

    private Map<String, Object> report(int offset)throws IOException {
        return document(mcp("get_quality_report", Map.of("projectId", project, "offset", offset, "limit", 2)));
    }

    /** Everything the change holds was synchronized, so the database knows each identity and nothing is left aside. */
    @Test
    void theAnalysisIsTheDocumentTheCommandPrints() {
        String printed = cli("--json", "analyze-change", "--project", project, "--change", change, "--depth", "3");
        String answered = mcp("analyze_change", Map.of("projectId", project, "changeId", change, "depth", 3));

        assertEquals(printed.trim(), answered.trim());
    }

    /** HTTP writes the members in another order, inside its envelope: the documents are compared as trees. */
    @Test
    void theAnalysisServedOverHttpIsTheDocumentTheCommandPrints() throws Exception {
        assertEquals(printedAnalysis(3), servedAnalysis(3));
    }

    /**
     * No provider derives a dependency, so the test links four requirements in a chain, from the one the change
     * modifies. Each depth then reaches another end of the chain, and only the third sees all of it.
     */
    @Test
    void theDepthAskedOverHttpBoundsTheDependenciesAsItDoesForTheCommand() throws Exception {
        chainFourRequirementsFromTheOneTheChangeModifies();

        for (int depth = 1; depth <= 3; depth++) {
            Map<?, ?> served = servedAnalysis(depth);

            assertEquals(depth, ((Map<?, ?>) served.get("summary")).get("dependencies"), "depth " + depth);
            assertEquals(depth < 3, served.toString().contains("DEPTH_BUDGET_REACHED:" + depth), served.toString());
            assertEquals(printedAnalysis(depth), served);
        }
    }

    private void chainFourRequirementsFromTheOneTheChangeModifies() throws IOException {
        List<String> titles = List.of("Expiration", "Refresh", "Storage", "Clock");
        Path workspace = temp.resolve("chained");
        Path delta = Files.createDirectories(workspace.resolve("openspec/changes/shorten/specs/session"));
        Files.createDirectories(workspace.resolve("openspec/specs/session"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(workspace.resolve("openspec/specs/session/spec.md"), titles.stream()
                .map(title -> "### Requirement: " + title + "\nThe system SHALL keep the " + title + ".\n")
                .collect(Collectors.joining("\n", "# Session Specification\n\n## Requirements\n\n", "")));
        Files.writeString(workspace.resolve("openspec/changes/shorten/proposal.md"),
                "# Proposal: Shorten\n\n## Intent\n\nExpire sooner.\n");
        Files.writeString(delta.resolve("spec.md"),
                "## MODIFIED Requirements\n\n### Requirement: Expiration\nThe system SHALL expire a session sooner.\n");
        project = cli("projects", "add", "--workspace", workspace.toString()).lines()
                .filter(line -> line.startsWith("projectId=")).findFirst().orElseThrow()
                .substring("projectId=".length());
        cli("sync", "--project", project);
        change = cli("changes", "list", "--project", project).lines()
                .filter(line -> line.contains("\tshorten\t")).findFirst().orElseThrow().split("\t")[0];
        String found = cli("requirements", "find", "--project", project);
        KnowledgeSnapshotId snapshot = KnowledgeSnapshotId.parse(found.lines()
                .filter(line -> line.startsWith("snapshotId=")).findFirst().orElseThrow()
                .substring("snapshotId=".length()).split(" ")[0]);
        List<TraceabilityEntityRef> chain = titles.stream()
                .map(title -> found.lines().filter(line -> line.contains(title)).findFirst().orElseThrow().split("\t")[0])
                .map(id -> new TraceabilityEntityRef(TraceabilityEntityKind.REQUIREMENT, DomainIdentity.parse(id)))
                .toList();
        try (SqliteTraceabilityStore store = new SqliteTraceabilityStore(temp.resolve("data").resolve("morpheus.db"))) {
            store.putLinks(snapshot, IntStream.range(1, chain.size())
                    .mapToObj(next -> new TraceabilityLink(TraceabilityLinkId.generate(), chain.get(next - 1),
                            TraceabilityRelationType.DEPENDS_ON, chain.get(next), TraceabilityLinkOrigin.EXPLICIT,
                            TraceabilityResolutionState.RESOLVED, Optional.empty(), Set.of(EvidenceId.generate()),
                            Instant.parse("2026-12-30T00:00:00Z")))
                    .toList());
        }
    }

    private Object printedAnalysis(int depth) throws IOException {
        return document(cli("--json", "analyze-change",
                "--project", project, "--change", change, "--depth", Integer.toString(depth)));
    }

    private Map<?, ?> servedAnalysis(int depth) throws Exception {
        try (MorpheusHttpServer server = MorpheusHttpServer.start(
                temp.resolve("data").resolve("morpheus.db"), "127.0.0.1", 0, PackagedProviders.catalog());
             HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            URI analysis = URI.create("http://" + server.host() + ":" + server.port() + "/api/v1/projects/" + project
                    + "/changes/" + change + "/analysis?depth=" + depth);
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(analysis).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), response.body());
            return (Map<?, ?>) document(response.body()).get("data");
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> document(String json) throws IOException {
        return McpJsonDefaults.getMapper().readValue(json, Map.class);
    }

    private String mcp(String tool, Map<String, Object> arguments) {
        McpSchema.CallToolResult result = MorpheusMcpServer.toolSpecifications(
                        temp.resolve("data").resolve("morpheus.db"),
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(),
                        OperationalRecorder.noop(),
                        PackagedProviders.catalog())
                .stream()
                .filter(specification -> specification.tool().name().equals(tool))
                .findFirst().orElseThrow()
                .callHandler().apply(null, McpSchema.CallToolRequest.builder(tool).arguments(arguments).build());
        String text = ((McpSchema.TextContent) result.content().getFirst()).text();
        assertEquals(false, result.isError(), text);
        return text;
    }

    private String cli(String... command) {
        String[] arguments = new String[command.length + 2];
        arguments[0] = "--data-dir";
        arguments[1] = temp.resolve("data").toString();
        System.arraycopy(command, 0, arguments, 2, command.length);
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name"));
        properties.setProperty("user.home", temp.resolve("home").toString());
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        int exitCode;
        try (PrintStream out = new PrintStream(stdout, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(stderr, true, StandardCharsets.UTF_8)) {
            exitCode = MorpheusMain.run(
                    OperationalRuntime.of(OperationalLogMode.OFF), arguments, out, err, Map.of(), properties);
        }
        assertEquals(0, exitCode, stderr.toString(StandardCharsets.UTF_8));
        return stdout.toString(StandardCharsets.UTF_8);
    }
}
