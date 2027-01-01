package com.morpheus.cli;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.launch.PackagedProviders;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The analysis of a current change does not depend on what the archive of its workspace holds, on the CLI and on the MCP
 * server alike, while a synchronization still reads that archive and refuses one it cannot read.
 */
class AnalysisLeavesTheArchiveUnreadTest {
    private static final String BROKEN = "openspec/changes/archive/2026-02-02-broken/proposal.md";

    @TempDir
    Path temp;

    private TruncatedArchiveFixture fixture;
    private String current;

    @BeforeEach
    void aSynchronizedProjectWithOneCurrentAndOneArchivedChange() throws IOException {
        fixture = new TruncatedArchiveFixture(temp);
        proposeARequirement();
        fixture.answered("sync", "--project", fixture.projectId());
        current = fixture.answered("changes", "list", "--project", fixture.projectId()).lines()
                .filter(line -> line.contains("\tadd-audit\t")).findFirst().orElseThrow().split("\t")[0];
    }

    @Test
    void anUnreadableArchivedChangeRefusesASynchronizationAndNotTheAnalysisOfACurrentChange() throws IOException {
        String analyzedByTheCli = analyzedByTheCli();
        String analyzedByMcp = mcp(current, false);
        assertTrue(analyzedByTheCli.contains("Audited") && analyzedByTheCli.contains("evidenceId"), analyzedByTheCli);
        breakTheArchive();

        assertEquals(analyzedByTheCli, analyzedByTheCli());
        assertEquals(analyzedByMcp, mcp(current, false));
        TruncatedArchiveFixture.Answer refused = fixture.cli("sync", "--project", fixture.projectId());
        assertNotEquals(0, refused.exitCode(), refused.out());
        assertTrue(refused.err().contains(BROKEN), refused.err());
    }

    @Test
    void theAnalysisOfAnArchivedChangeIsRefusedAsUnknownAndPublishesNothing() {
        String archived = fixture.oldestChangeId();
        String active = snapshot();

        TruncatedArchiveFixture.Answer refused = fixture.cli(
                "analyze-change", "--project", fixture.projectId(), "--change", archived);

        assertEquals(CliExitCode.NOT_FOUND.code(), refused.exitCode(), refused.out() + refused.err());
        assertTrue(refused.err().contains("change not found in the workspace: " + archived), refused.err());
        assertTrue(mcp(archived, true).contains("change not found in the workspace: " + archived));
        assertEquals(active, snapshot());
    }

    private String snapshot() {
        String page = fixture.answered("changes", "list", "--project", fixture.projectId());
        assertFalse(page.isBlank());
        return page.lines().findFirst().orElseThrow();
    }

    /** One requirement the specification holds and one it does not, so that the answer has impacts to compare. */
    private void proposeARequirement() throws IOException {
        Path file = temp.resolve("workspace/openspec/changes/add-audit/specs/demo/spec.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                ## MODIFIED Requirements

                ### Requirement: Readable
                The system SHALL read it twice.

                #### Scenario: Read
                - **WHEN** it is read
                - **THEN** it is read again

                ## ADDED Requirements

                ### Requirement: Audited
                The system SHALL audit it.

                #### Scenario: Audit
                - **WHEN** it is audited
                - **THEN** it is recorded
                """);
    }

    private void breakTheArchive() throws IOException {
        Path file = temp.resolve("workspace").resolve(BROKEN);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "# Proposal: Broken\n");
    }

    private String analyzedByTheCli() {
        return fixture.answered("--json", "analyze-change", "--project", fixture.projectId(), "--change", current);
    }

    private String mcp(String changeId, boolean refused) {
        McpSchema.CallToolResult result = MorpheusMcpServer.toolSpecifications(
                        fixture.database(),
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(),
                        OperationalRecorder.noop(),
                        PackagedProviders.catalog())
                .stream()
                .filter(specification -> specification.tool().name().equals("analyze_change"))
                .findFirst().orElseThrow()
                .callHandler().apply(null, McpSchema.CallToolRequest.builder("analyze_change")
                        .arguments(Map.of("projectId", fixture.projectId(), "changeId", changeId)).build());
        String text = ((McpSchema.TextContent) result.content().getFirst()).text();
        assertEquals(refused, result.isError(), text);
        return text;
    }
}
