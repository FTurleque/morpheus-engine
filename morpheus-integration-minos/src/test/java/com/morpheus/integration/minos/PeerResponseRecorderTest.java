package com.morpheus.integration.minos;

import com.morpheus.transport.mcp.McpPeerLaunch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The recorder against a peer that serves an altered copy of the versioned recording. */
class PeerResponseRecorderTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String STATUS = PeerRecording.responseOf(MinosMcpCodeGateway.TOOL_INDEX_STATUS);
    private static final String SYMBOLS = PeerRecording.responseOf(MinosMcpCodeGateway.TOOL_FIND_SYMBOLS);
    private static final Function<Path, McpPeerLaunch> NEVER_LAUNCHED = dataDirectory -> {
        throw new AssertionError("the peer must not be launched");
    };

    @TempDir
    private Path work;
    private Path served;
    private Path process;
    private Path output;
    private Path dedicated;
    private Path usual;

    @BeforeEach
    void prepareDirectories() throws IOException {
        served = work.resolve("served");
        process = work.resolve("process");
        output = work.resolve("output");
        dedicated = Files.createDirectories(work.resolve("dedicated"));
        usual = Files.createDirectories(work.resolve("account/.minos"));
    }

    @Test
    void aMissingDataDirectoryIsRefusedBeforeThePeerIsLaunched() {
        for (Optional<Path> given : List.of(Optional.<Path>empty(), Optional.of(work.resolve("absent")))) {
            assertEquals("the peer was not launched: set -Drecorder.dataDirectory to an existing dedicated directory",
                    refusal(given, NEVER_LAUNCHED));
        }
    }

    @Test
    void theDataDirectoryThePeerUsesByDefaultIsRefusedBeforeThePeerIsLaunched() throws IOException {
        Path inside = Files.createDirectories(usual.resolve("nested"));
        for (Path given : List.of(usual, inside, usual.getParent(), dedicated.resolve("../account/.minos"))) {
            assertEquals("the peer was not launched: -Drecorder.dataDirectory names the data directory the peer uses"
                    + " by default", refusal(Optional.of(given), NEVER_LAUNCHED));
        }
    }

    @Test
    void theUsualDataDirectoriesAreThoseOfTheAccountTheEnvironmentAndTheInstallation() {
        assertEquals(List.of(Path.of("account", ".minos")),
                PeerResponseRecorder.usualDataDirectories("account", Map.of("MINOS_HOME", " ")));
        assertEquals(List.of(Path.of("account", ".minos"), Path.of("configured"), Path.of("local", "MINOS")),
                PeerResponseRecorder.usualDataDirectories(
                        "account", Map.of("MINOS_HOME", "configured", "LOCALAPPDATA", "local")));
    }

    @Test
    void theRootOfTheNeutralProjectIsReplacedAndTheSheetSaysSo() throws IOException {
        serve(RecordedMinos.recording().with(STATUS, noted(STATUS, neutralRoot().resolve("src/$1").toString())));

        PeerResponseRecorder.capture(request(Optional.of(dedicated), served()));

        PeerRecording written = PeerRecording.read(output);
        assertEquals("<neutral-project>/src/$1",
                JSON.readTree(written.files().get(STATUS)).path("note").stringValue());
        Properties sheet = PeerRecording.properties(written.files().get(PeerRecording.SHEET));
        assertEquals("<neutral-project>", sheet.getProperty("neutral-project.root.replaced-by"));
        assertEquals("1", sheet.getProperty("neutral-project.root.replacements"));
        assertEquals("9.9.9", sheet.getProperty("peer.version"));
        assertEquals("deduced", sheet.getProperty("peer.commit.source"));
        assertEquals(List.of(), written.problems(RecordedMinos.PEER, RecordedMinos.READ_FIELDS));
        assertEquals(RecordedMinos.recording().files().get(SYMBOLS).stripTrailing(),
                written.files().get(SYMBOLS).stripTrailing());
    }

    @Test
    void theDigestIsTheOneOfTheProjectRecordedSoThatACopyLeftInTheVersionedLayoutIsSeen() throws IOException {
        serve(RecordedMinos.recording());
        Path versioned = RecordedMinos.neutralProject();
        Path arranged = work.resolve("arranged");
        for (Map.Entry<String, String> file : Map.of(
                "pom.xml.txt", "pom.xml",
                "main/org/example/greeting/Greeter.java.txt", "src/main/java/org/example/greeting/Greeter.java",
                "test/org/example/greeting/GreeterTest.java.txt", "src/test/java/org/example/greeting/GreeterTest.java")
                .entrySet()) {
            Path target = arranged.resolve(file.getValue());
            Files.createDirectories(target.getParent());
            Files.copy(versioned.resolve(file.getKey()), target);
        }
        String recorded = digest(RecordedMinos.recording());

        assertEquals(recorded, digestRecordedOn(arranged));
        assertNotEquals(recorded, digestRecordedOn(versioned));
    }

    private String digestRecordedOn(Path project) throws IOException {
        PeerResponseRecorder.capture(request(Optional.of(dedicated), served(), project));
        return digest(PeerRecording.read(output));
    }

    private static String digest(PeerRecording recording) {
        return PeerRecording.properties(recording.files().get(PeerRecording.SHEET))
                .getProperty(PeerRecording.NEUTRAL_PROJECT_SHA256);
    }

    @Test
    void anotherLocationIsRefusedByItsToolWithoutBeingCopied() throws IOException {
        serve(RecordedMinos.recording().with(STATUS, noted(STATUS, "/home/someone/elsewhere")));

        String refusal = refusal(Optional.of(dedicated), served());

        assertEquals("nothing was written: [minos_index_status.response.json: names a location of the machine it was"
                + " recorded on]", refusal);
        assertFalse(refusal.contains("someone"));
    }

    @Test
    void aDirectoryWhoseNameOnlyBeginsOrEndsLikeTheRootIsRefusedWithoutBeingCopied() throws IOException {
        for (String location : List.of(neutralRoot() + "-private/x", "/mnt" + neutralRoot() + "/x",
                neutralRoot() + "/../other/x")) {
            serve(RecordedMinos.recording().with(STATUS, noted(STATUS, location)));

            assertEquals("nothing was written: [minos_index_status.response.json: names a location of the machine it was"
                    + " recorded on]", refusal(Optional.of(dedicated), served()), location);
        }
    }

    @Test
    void thePeerNoLongerRunsOnceItsAnswersAreRecorded() throws IOException {
        serve(RecordedMinos.recording());

        PeerResponseRecorder.capture(request(Optional.of(dedicated), served()));

        assertFalse(thePeerRuns());
    }

    @Test
    void thePeerNoLongerRunsOnceItIsRefused() throws IOException {
        serve(RecordedMinos.recording().without(SYMBOLS));

        refusal(Optional.of(dedicated), served());

        assertFalse(thePeerRuns());
    }

    @Test
    void anAnswerThatNamesTheAccountIsRefused() throws IOException {
        serve(RecordedMinos.recording().with(STATUS, noted(STATUS, "indexed by Recording-Account.")));

        assertEquals("nothing was written: minos_index_status.response.json names the account that records",
                refusal(Optional.of(dedicated), served()));
    }

    @Test
    void anAnswerAboutAnotherProjectIsRefusedWithTheirNumberAlone() throws IOException {
        ObjectNode symbols = (ObjectNode) JSON.readTree(RecordedMinos.recording().files().get(SYMBOLS));
        ((ObjectNode) symbols.path("symbols").path(1)).put("projectId", "another-project");
        serve(RecordedMinos.recording().with(SYMBOLS, symbols.toString()));

        assertEquals("nothing was written: the peer answered about 1 other project(s)",
                refusal(Optional.of(dedicated), served()));

        ObjectNode status = (ObjectNode) JSON.readTree(RecordedMinos.recording().files().get(STATUS));
        status.put("projectName", "another-name");
        serve(RecordedMinos.recording().with(STATUS, status.toString()));

        assertEquals("nothing was written: the peer answered about 1 other project(s)",
                refusal(Optional.of(dedicated), served()));
    }

    @Test
    void anIndexThatIsNotReadyIsRefusedWithItsState() throws IOException {
        ObjectNode status = (ObjectNode) JSON.readTree(RecordedMinos.recording().files().get(STATUS));
        status.put("state", "NEVER_INDEXED");
        serve(RecordedMinos.recording().with(STATUS, status.toString()));

        assertEquals("nothing was written: the index of the neutral project is NEVER_INDEXED",
                refusal(Optional.of(dedicated), served()));
    }

    @Test
    void aToolThatFailsIsNamed() throws IOException {
        serve(RecordedMinos.recording().without(SYMBOLS));

        assertEquals("nothing was written: minos_find_symbols did not answer with one text",
                refusal(Optional.of(dedicated), served()));
    }

    private String refusal(Optional<Path> dataDirectory, Function<Path, McpPeerLaunch> launch) {
        var request = request(dataDirectory, launch);
        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> PeerResponseRecorder.capture(request));
        assertFalse(Files.exists(output), "a refusal writes no file");
        return refused.getMessage();
    }

    private PeerResponseRecorder.Request request(Optional<Path> dataDirectory, Function<Path, McpPeerLaunch> launch) {
        return request(dataDirectory, launch, RecordedMinos.neutralProject());
    }

    private PeerResponseRecorder.Request request(
            Optional<Path> dataDirectory, Function<Path, McpPeerLaunch> launch, Path project) {
        return new PeerResponseRecorder.Request(dataDirectory, List.of(usual), launch, project,
                "9.9.9", "a".repeat(40), "deduced", "b".repeat(64), "recording-account", output);
    }

    private Function<Path, McpPeerLaunch> served() {
        List<String> arguments = new ArrayList<>(RecordedMinos.serverArguments(served));
        arguments.set(arguments.indexOf(RecordedPeerServer.class.getName()), ServerThatNamesItsProcess.class.getName());
        arguments.add(process.toString());
        return dataDirectory -> new McpPeerLaunch(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), arguments, Map.of());
    }

    private boolean thePeerRuns() throws IOException {
        return ProcessHandle.of(Long.parseLong(Files.readString(process))).map(ProcessHandle::isAlive).orElse(false);
    }

    private void serve(PeerRecording recording) throws IOException {
        recording.write(served);
    }

    private static Path neutralRoot() throws IOException {
        return RecordedMinos.neutralProject().toRealPath();
    }

    private static String noted(String file, String note) throws IOException {
        ObjectNode answer = (ObjectNode) JSON.readTree(RecordedMinos.recording().files().get(file));
        answer.put("note", note);
        return answer.toString();
    }

    /** The recorded peer, which first writes the identifier of its process to the file named last. */
    public static final class ServerThatNamesItsProcess {
        private ServerThatNamesItsProcess() {
        }

        public static void main(String[] args) throws Exception {
            Files.writeString(Path.of(args[args.length - 1]), Long.toString(ProcessHandle.current().pid()));
            RecordedPeerServer.main(args);
        }
    }
}
