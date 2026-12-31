package com.morpheus.integration.minos;

import com.morpheus.integration.minos.MinosCodeGateway.IndexStatus;
import com.morpheus.integration.minos.MinosCodeGateway.Origin;
import com.morpheus.integration.minos.MinosCodeGateway.Symbol;
import com.morpheus.integration.minos.MinosCodeGateway.SymbolSearch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The production gateway against what a real MINOS answered: {@code recorded/minos/peer.properties} names it. */
class RecordedPeerResponsesTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PROJECT_ID = "be7e8a3c-e56a-4270-bf33-6d45b053d5ff";
    private static final String RUN = "2564faae-c83d-4faa-9229-7063460ef37a";
    private static final String SYMBOLS = PeerRecording.responseOf(MinosMcpCodeGateway.TOOL_FIND_SYMBOLS);

    @TempDir
    private Path copy;

    @Test
    void theGatewayReadsTheRecordedIndexStatusAndSymbols() {
        try (MinosMcpCodeGateway gateway = RecordedMinos.replay(RecordedMinos.directory())) {
            assertEquals(new IndexStatus(PROJECT_ID, "neutral-greeting", "READY", "run-" + RUN,
                    "scip-java", "scip-java@0.13.2"), gateway.indexStatus("neutral-greeting"));

            SymbolSearch search = gateway.findSymbols("neutral-greeting", "Greeter", 20);

            assertFalse(search.possiblyTruncated());
            assertEquals(new Symbol(
                    "sym:6c84c6a60cbf186dae9460a57dbbb167e6bbe291cf7f17e75afbab48f94909ea",
                    "minos:structural:64357dddb29d23551967b30ecbbc78b6cfc6d284c637d11166ddbb687d120715",
                    PROJECT_ID,
                    "module:0aeb1f99ce5abf576b8ddca1b1ce5e960eafe02157751bee63545c0740014fe9",
                    "src/main/java/org/example/greeting/Greeter.java",
                    "CLASS", "Greeter", "org.example.greeting.Greeter", "public final class Greeter", "java", "RESOLVED",
                    new Origin("scip-java", "0.13.2", RUN + ":scip-java")), search.symbols().getFirst());
            assertEquals(List.of(
                    "CLASS org.example.greeting.Greeter",
                    "CLASS org.example.greeting.GreeterTest",
                    "CONSTRUCTOR org.example.greeting.Greeter.<init>",
                    "METHOD org.example.greeting.Greeter.greet",
                    "FIELD org.example.greeting.Greeter.salutation",
                    "CONSTRUCTOR org.example.greeting.GreeterTest.<init>",
                    "METHOD org.example.greeting.GreeterTest.testGreetsTheReaderByName"),
                    search.symbols().stream().map(symbol -> symbol.kind() + " " + symbol.qualifiedName()).toList());
            assertEquals(Set.of(new Origin("scip-java", "0.13.2", RUN + ":scip-java")),
                    search.symbols().stream().map(Symbol::origin).collect(Collectors.toSet()));
        }
    }

    @Test
    void aFieldThePeerAddsChangesNothingForTheGateway() throws IOException {
        PeerRecording recording = RecordedMinos.recording();
        ObjectNode answer = (ObjectNode) JSON.readTree(recording.files().get(SYMBOLS));
        answer.put("addedByThePeer", "value");
        recording.with(SYMBOLS, answer.toString()).write(copy);

        try (MinosMcpCodeGateway gateway = RecordedMinos.replay(copy)) {
            assertEquals(7, gateway.findSymbols("neutral-greeting", "Greeter", 20).symbols().size());
        }
    }

    @Test
    void anAnswerWhoseListBecomesAnObjectIsRefusedByTheGateway() throws IOException {
        RecordedMinos.recording().with(SYMBOLS, "{\"count\":1,\"symbols\":{\"id\":\"one\"}}").write(copy);

        try (MinosMcpCodeGateway gateway = RecordedMinos.replay(copy)) {
            MinosIntegrationException refused = assertThrows(MinosIntegrationException.class,
                    () -> gateway.findSymbols("neutral-greeting", "Greeter", 20));
            assertEquals("invalid MINOS symbol JSON", refused.getMessage());
        }
    }

    @Test
    void aCallWithOtherArgumentsThanTheRecordedOnesIsRefused() {
        try (MinosMcpCodeGateway gateway = RecordedMinos.replay(RecordedMinos.directory())) {
            MinosIntegrationException refused = assertThrows(MinosIntegrationException.class,
                    () -> gateway.findSymbols("neutral-greeting", "Greeter", 21));
            assertEquals("MINOS tool failed: minos_find_symbols: the arguments of minos_find_symbols differ from the"
                    + " recorded ones", refused.getMessage());
        }
    }

    @Test
    void aRequiredToolWithoutARecordedAnswerIsNamedWithItsPeer() throws IOException {
        RecordedMinos.recording().without(SYMBOLS).write(copy);

        try (MinosMcpCodeGateway gateway = RecordedMinos.replay(copy)) {
            MinosIntegrationException refused = assertThrows(MinosIntegrationException.class,
                    () -> gateway.findSymbols("neutral-greeting", "Greeter", 20));
            assertEquals("MINOS tool failed: minos_find_symbols: no recorded answer for minos_find_symbols",
                    refused.getMessage());
        }
    }

    @Test
    void aPeerThatLostARequiredToolIsIncompatible() throws IOException {
        RecordedPeerShapeTest.withoutListedTool(RecordedMinos.recording(), MinosMcpCodeGateway.TOOL_FIND_SYMBOLS)
                .write(copy);

        MinosIntegrationException refused =
                assertThrows(MinosIntegrationException.class, () -> RecordedMinos.replay(copy));
        assertEquals("MINOS MCP server is incompatible; required tools missing: [minos_find_symbols]",
                refused.getMessage());
    }
}
