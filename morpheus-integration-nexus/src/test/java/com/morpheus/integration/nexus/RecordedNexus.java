package com.morpheus.integration.nexus;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.integration.nexus.PeerRecording.ReadField;
import com.morpheus.integration.nexus.PeerRecording.ReadField.Kind;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** The versioned recording of NEXUS, the fields its gateway reads in it, and the gateway opened on its replay. */
final class RecordedNexus {
    static final String PEER = "NEXUS";

    private static final List<ReadField> CONTEXT_FIELDS = List.of(
            ReadField.text("project.id"),
            ReadField.text("project.name"),
            ReadField.text("query"),
            new ReadField("explain", Kind.BOOLEAN),
            new ReadField("durationMs", Kind.INTEGER),
            new ReadField("tokenBudget", Kind.INTEGER),
            new ReadField("estimatedTokens", Kind.INTEGER),
            new ReadField("items", Kind.FILLED_LIST),
            ReadField.text("items[].type"),
            ReadField.text("items[].path"),
            ReadField.text("items[].symbol"),
            new ReadField("items[].startLine", Kind.INTEGER),
            new ReadField("items[].endLine", Kind.INTEGER),
            ReadField.text("items[].content"),
            new ReadField("items[].score", Kind.NUMBER),
            new ReadField("items[].scoreComponents", Kind.OBJECT),
            new ReadField("items[].reasons", Kind.LIST),
            new ReadField("items[].estimatedTokens", Kind.INTEGER),
            new ReadField("items[].truncated", Kind.BOOLEAN),
            new ReadField("excluded", Kind.LIST),
            new ReadField("metadata", Kind.OBJECT));

    static final Map<String, List<ReadField>> READ_FIELDS = Map.of(
            NexusMcpContextGateway.TOOL_LIST_PROJECTS, List.of(
                    ReadField.text("[].id"),
                    ReadField.text("[].name"),
                    ReadField.text("[].indexStatus")),
            NexusMcpContextGateway.TOOL_BUILD_CONTEXT, CONTEXT_FIELDS,
            NexusMcpContextGateway.TOOL_EXPLAIN_CONTEXT, Stream.concat(CONTEXT_FIELDS.stream(), Stream.of(
                    ReadField.text("items[].reasons[]"),
                    ReadField.text("excluded[]"))).toList());

    private RecordedNexus() {
    }

    static Path directory() {
        try {
            return Path.of(RecordedNexus.class.getResource("/recorded/nexus").toURI());
        } catch (URISyntaxException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static PeerRecording recording() throws IOException {
        return PeerRecording.read(directory());
    }

    static NexusMcpContextGateway replay(Path recording) {
        return new NexusMcpContextGateway(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), serverArguments(recording),
                Map.of(), Duration.ofSeconds(30), OperationalRecorder.noop());
    }

    static List<String> serverArguments(Path recording) {
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        return List.of("-cp", classpath, RecordedPeerServer.class.getName(), recording.toString());
    }
}
