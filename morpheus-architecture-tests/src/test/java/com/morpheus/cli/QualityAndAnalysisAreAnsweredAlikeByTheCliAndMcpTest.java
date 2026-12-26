package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.cli.launch.PackagedProviders;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Over one database, {@code get_quality_report} says what {@code quality --json} says, its findings read page after
 * page, and {@code analyze_change} answers the document {@code analyze-change --json} prints.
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

    /** An evidence is identified at each read, so its identifier is the one thing two analyses do not share. */
    @Test
    void theAnalysisIsTheDocumentTheCommandPrints() {
        String printed = cli("--json", "analyze-change", "--project", project, "--change", change, "--depth", "3");
        String answered = mcp("analyze_change", Map.of("projectId", project, "changeId", change, "depth", 3));

        assertEquals(withoutEvidenceIdentifiers(printed), withoutEvidenceIdentifiers(answered));
    }

    private static String withoutEvidenceIdentifiers(String analysis) {
        return analysis.trim().replaceAll("\"evidenceId\":\"[^\"]+\"", "\"evidenceId\":\"any\"");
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
