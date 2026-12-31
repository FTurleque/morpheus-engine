package com.morpheus.integration.minos;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.integration.minos.PeerRecording.ReadField;
import com.morpheus.integration.minos.PeerRecording.ReadField.Kind;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** The versioned recording of MINOS, the fields its gateway reads in it, and the gateway opened on its replay. */
final class RecordedMinos {
    static final String PEER = "MINOS";

    static final Map<String, List<ReadField>> READ_FIELDS = Map.of(
            MinosMcpCodeGateway.TOOL_INDEX_STATUS, List.of(
                    ReadField.text("projectId"),
                    ReadField.text("projectName"),
                    ReadField.text("state"),
                    ReadField.text("activeSnapshotId"),
                    ReadField.text("providerId"),
                    ReadField.text("providerVersion")),
            MinosMcpCodeGateway.TOOL_FIND_SYMBOLS, List.of(
                    new ReadField("count", Kind.INTEGER),
                    new ReadField("symbols", Kind.FILLED_LIST),
                    ReadField.text("symbols[].id"),
                    ReadField.text("symbols[].symbolKey"),
                    ReadField.text("symbols[].projectId"),
                    ReadField.text("symbols[].moduleId"),
                    ReadField.text("symbols[].fileId"),
                    ReadField.text("symbols[].kind"),
                    ReadField.text("symbols[].name"),
                    ReadField.text("symbols[].qualifiedName"),
                    ReadField.text("symbols[].signature"),
                    ReadField.text("symbols[].language"),
                    ReadField.text("symbols[].resolutionStatus"),
                    ReadField.text("symbols[].origin.providerId"),
                    ReadField.text("symbols[].origin.providerVersion"),
                    ReadField.text("symbols[].origin.indexRunId")));

    private RecordedMinos() {
    }

    static Path directory() {
        return resource("/recorded/minos");
    }

    static Path neutralProject() {
        return resource("/recorded/neutral-project");
    }

    static PeerRecording recording() throws IOException {
        return PeerRecording.read(directory());
    }

    static MinosMcpCodeGateway replay(Path recording) {
        return new MinosMcpCodeGateway(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), serverArguments(recording),
                Map.of(), Duration.ofSeconds(30), OperationalRecorder.noop());
    }

    static List<String> serverArguments(Path recording) {
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        return List.of("-cp", classpath, RecordedPeerServer.class.getName(), recording.toString());
    }

    private static Path resource(String name) {
        try {
            return Path.of(RecordedMinos.class.getResource(name).toURI());
        } catch (URISyntaxException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
