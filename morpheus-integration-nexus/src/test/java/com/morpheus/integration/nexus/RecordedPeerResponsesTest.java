package com.morpheus.integration.nexus;

import com.morpheus.application.context.TechnicalContextBundle;
import com.morpheus.application.context.TechnicalContextItem;
import com.morpheus.application.context.TechnicalContextOptions;
import com.morpheus.application.context.TechnicalContextRequest;
import com.morpheus.integration.nexus.NexusContextGateway.ProjectInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The production gateway against what a real NEXUS answered: {@code recorded/nexus/peer.properties} names it. */
class RecordedPeerResponsesTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PROJECT_ID = "d06749cf-4201-4bac-bb92-f93ec75f0c12";
    private static final String CONTEXT = PeerRecording.responseOf(NexusMcpContextGateway.TOOL_BUILD_CONTEXT);

    @TempDir
    private Path copy;

    @Test
    void theGatewayReadsTheRecordedProjectAndBothContexts() {
        try (NexusMcpContextGateway gateway = RecordedNexus.replay(RecordedNexus.directory())) {
            assertEquals(List.of(new ProjectInfo(PROJECT_ID, "neutral-greeting", "READY")), gateway.listProjects());

            TechnicalContextBundle built = gateway.buildContext(request(false));
            assertBundle(built, false, 1738, 49);
            assertEquals(List.of(item(List.of())), built.items());
            assertEquals(List.of(), built.excluded());

            TechnicalContextBundle explained = gateway.buildContext(request(true));
            assertBundle(explained, true, 102, 50);
            assertEquals(List.of(item(List.of(
                    "correspondance exacte de symbole: 1.000 -> +0.300",
                    "similarité de symbole: 1.000 -> +0.100",
                    "correspondance du chemin: 0.250 -> +0.025",
                    "similarité de symbole: 0.900 -> +0.090",
                    "fragment tronqué pour respecter le budget et préserver la diversité du contexte"))),
                    explained.items());
            assertEquals(List.of("src/test/java/org/example/greeting/GreeterTest.java:1-10 exclu : 81 tokens estimés"
                    + " requis, 12 disponibles"), explained.excluded());
        }
    }

    @Test
    void aFieldThePeerAddsChangesNothingForTheGateway() throws IOException {
        PeerRecording recording = RecordedNexus.recording();
        ObjectNode answer = (ObjectNode) JSON.readTree(recording.files().get(CONTEXT));
        answer.put("addedByThePeer", "value");
        recording.with(CONTEXT, answer.toString()).write(copy);

        try (NexusMcpContextGateway gateway = RecordedNexus.replay(copy)) {
            assertEquals(List.of(item(List.of())), gateway.buildContext(request(false)).items());
        }
    }

    @Test
    void anAnswerWhoseListBecomesAnObjectIsRefusedByTheGatewayAndNamedByTheShapeCheck() throws IOException {
        PeerRecording recording = RecordedNexus.recording();
        ObjectNode answer = (ObjectNode) JSON.readTree(recording.files().get(CONTEXT));
        answer.set("items", answer.path("items").path(0));
        PeerRecording altered = recording.with(CONTEXT, answer.toString());
        altered.write(copy);

        try (NexusMcpContextGateway gateway = RecordedNexus.replay(copy)) {
            TechnicalContextRequest request = request(false);
            NexusIntegrationException refused =
                    assertThrows(NexusIntegrationException.class, () -> gateway.buildContext(request));
            assertEquals("invalid NEXUS context JSON", refused.getMessage());
        }
        assertEquals("NEXUS build_context: field items is not FILLED_LIST",
                altered.problems(RecordedNexus.PEER, RecordedNexus.READ_FIELDS).getFirst());
    }

    @Test
    void aCallWithOtherArgumentsThanTheRecordedOnesIsRefused() {
        try (NexusMcpContextGateway gateway = RecordedNexus.replay(RecordedNexus.directory())) {
            TechnicalContextRequest otherQuery =
                    new TechnicalContextRequest("another query", request(false).options());
            NexusIntegrationException refused = assertThrows(NexusIntegrationException.class,
                    () -> gateway.buildContext(otherQuery));
            assertEquals("NEXUS tool failed: build_context: the arguments of build_context differ from the recorded"
                    + " ones", refused.getMessage());
        }
    }

    @Test
    void aRequiredToolWithoutARecordedAnswerIsNamedWithItsPeer() throws IOException {
        RecordedNexus.recording().without(CONTEXT).write(copy);

        try (NexusMcpContextGateway gateway = RecordedNexus.replay(copy)) {
            TechnicalContextRequest request = request(false);
            NexusIntegrationException refused =
                    assertThrows(NexusIntegrationException.class, () -> gateway.buildContext(request));
            assertEquals("NEXUS tool failed: build_context: no recorded answer for build_context",
                    refused.getMessage());
        }
    }

    @Test
    void aPeerThatLostARequiredToolIsIncompatible() throws IOException {
        RecordedPeerShapeTest.withoutListedTool(
                RecordedNexus.recording(), NexusMcpContextGateway.TOOL_EXPLAIN_CONTEXT).write(copy);

        NexusIntegrationException refused =
                assertThrows(NexusIntegrationException.class, () -> RecordedNexus.replay(copy));
        assertEquals("NEXUS MCP server is incompatible; required tools missing: [explain_context]",
                refused.getMessage());
    }

    private static TechnicalContextRequest request(boolean explain) {
        return new TechnicalContextRequest("Greeter greets the reader", new TechnicalContextOptions(
                "neutral-greeting", 30, Set.of("FILE", "SYMBOL", "TEST"), Map.of(), explain));
    }

    private static void assertBundle(TechnicalContextBundle bundle, boolean explain, long durationMs, int metadata) {
        assertEquals(PROJECT_ID, bundle.projectId());
        assertEquals("neutral-greeting", bundle.projectName());
        assertEquals("Greeter greets the reader", bundle.query());
        assertEquals(explain, bundle.explain());
        assertEquals(durationMs, bundle.durationMs());
        assertEquals(30, bundle.tokenBudget());
        assertEquals(18, bundle.estimatedTokens());
        assertEquals(metadata, bundle.metadata().size());
        assertEquals("heuristic-unicode-3.5-chars-per-token", bundle.metadata().get("tokenEstimator"));
        assertEquals(1, bundle.metadata().get("excludedItems"));
    }

    private static TechnicalContextItem item(List<String> reasons) {
        return new TechnicalContextItem(
                "SYMBOL", "src/main/java/org/example/greeting/Greeter.java", "Greeter, Greeter(String), greet(String)",
                1, 2, "package org.example.greeting;\n\n... [fragment tronqué par NEXUS]", 0.42500000000000004,
                Map.of("pathScore", 0.025, "symbolExactScore", 0.3, "symbolFuzzyScore", 0.1), reasons, 18, true);
    }
}
