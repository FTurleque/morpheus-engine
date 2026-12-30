package com.morpheus.cli;

import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.ingestion.SnapshotPublicationSteps;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.cli.command.CliLayout;
import com.morpheus.cli.command.CliRuntime;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.provider.synthetic.SyntheticSpecificationContentReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusM16McpStdioIntegrationTest {
    @TempDir
    Path tempDirectory;

    @Test
    void exposesBlockingConstraintReasonAndEvidenceOverRealStdio() throws Exception {
        Path database = tempDirectory.resolve("m16-mcp.db");
        Seed seed = seed(database);

        try (McpStdioSession session = McpStdioSession.start(database)) {
            session.send("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-11-25\",\"capabilities\":{},\"clientInfo\":{\"name\":\"m16-test\",\"version\":\"1\"}}}");
            session.readLine(Duration.ofSeconds(10));
            session.send("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\",\"params\":{}}");

            session.send("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"get_change_orchestration_state\",\"arguments\":{\"projectId\":\""
                    + seed.projectId() + "\",\"changeId\":\"" + seed.changeId()
                    + "\",\"lifecycleState\":\"IMPLEMENTING\"}}}");
            String state = session.readLine(Duration.ofSeconds(10));
            assertTrue(state.contains("blockingConstraints"), state);
            assertTrue(state.contains("AVAILABLE"), state);
            assertTrue(state.contains("BLOCK_WHEN_VIOLATED"), state);
            assertTrue(state.contains("supportingEvidenceIds"), state);

            session.send("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"evaluate_change_transition\",\"arguments\":{\"projectId\":\""
                    + seed.projectId() + "\",\"changeId\":\"" + seed.changeId()
                    + "\",\"fromState\":\"IMPLEMENTING\",\"targetState\":\"VERIFYING\"}}}");
            String transition = session.readLine(Duration.ofSeconds(10));
            assertTrue(transition.contains("BLOCKED"), transition);
            assertTrue(transition.contains("BLOCKING_CONSTRAINT"), transition);
            assertTrue(transition.contains("constraintEvaluations"), transition);
            assertTrue(transition.contains("BLOCKING"), transition);
            assertTrue(transition.contains("supportingEvidenceIds"), transition);
            assertTrue(transition.contains("sourceEvidenceId"), transition);
            assertTrue(transition.contains("VERIFYING"), transition);
        }
    }

    private Seed seed(Path database) {
        Properties properties = properties();
        CliLayout layout = CliLayout.resolve(
                Optional.empty(), Optional.empty(), Optional.of(database), Map.of(), properties);
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        Path fixture = RepositoryRoot.fixture("synthetic-basic");
        try (CliRuntime runtime = CliRuntime.recovering(layout.databasePath(), OperationalRecorder.noop())) {
            var normalized = PersistentEntityIdentityResolver.readAndRecord(
                runtime.identities(), resolver -> new SyntheticSpecificationContentReader()
                        .read(
                                ProviderReadRequest.all(fixture, projectId),
                                resolver)
                        .content()
                        .orElseThrow());
            new ProjectSnapshotImportService(
                    runtime.snapshots(),
                    runtime.requirements(),
                    runtime.content(),
                    runtime.traceability())
                    .publishFull(
                            normalized,
                            Optional.of("m16-mcp-test"),
                            Instant.parse("2026-07-26T13:00:00Z"), SnapshotPublicationSteps.none());
            return new Seed(projectId.toString(), normalized.changes().getFirst().id().toString());
        }
    }

    private Properties properties() {
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name", "Windows"));
        properties.setProperty("user.home", tempDirectory.resolve("home").toString());
        return properties;
    }

    private record Seed(String projectId, String changeId) {
    }
}
