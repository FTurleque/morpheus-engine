package com.morpheus.integration.nexus;

import com.morpheus.application.foundation.TextDigest;
import com.morpheus.transport.mcp.McpPeerLaunch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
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
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The recorder against a peer that serves an altered copy of the versioned recording. */
class PeerResponseRecorderTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PROJECTS = PeerRecording.responseOf(NexusMcpContextGateway.TOOL_LIST_PROJECTS);
    private static final String CONTEXT = PeerRecording.responseOf(NexusMcpContextGateway.TOOL_BUILD_CONTEXT);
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
    private Path neutral;

    @BeforeEach
    void prepareDirectories() throws IOException {
        served = work.resolve("served");
        process = work.resolve("process");
        output = work.resolve("output");
        dedicated = Files.createDirectories(work.resolve("dedicated"));
        neutral = Files.createDirectories(work.resolve("neutral"));
        usual = Files.createDirectories(work.resolve("account/.nexus"));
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
        for (Path given : List.of(usual, inside, usual.getParent(), dedicated.resolve("../account/.nexus"))) {
            assertEquals("the peer was not launched: -Drecorder.dataDirectory names the data directory the peer uses"
                    + " by default", refusal(Optional.of(given), NEVER_LAUNCHED));
        }
    }

    @Test
    void theUsualDataDirectoriesAreThoseOfTheAccountTheEnvironmentAndTheInstallation() {
        assertEquals(List.of(Path.of("account", ".nexus")),
                PeerResponseRecorder.usualDataDirectories("account", Map.of("NEXUS_HOME", " ")));
        assertEquals(List.of(Path.of("account", ".nexus"), Path.of("configured"), Path.of("local", "NEXUS")),
                PeerResponseRecorder.usualDataDirectories(
                        "account", Map.of("NEXUS_HOME", "configured", "LOCALAPPDATA", "local")));
    }

    @Test
    void theRootOfTheNeutralProjectIsReplacedAndTheSheetSaysSo() throws IOException {
        serve(RecordedNexus.recording().with(CONTEXT, noted(CONTEXT, neutralRoot().resolve("src/$1").toString())));

        PeerResponseRecorder.capture(request(Optional.of(dedicated), served()));

        PeerRecording written = PeerRecording.read(output);
        assertEquals("<neutral-project>/src/$1",
                JSON.readTree(written.files().get(CONTEXT)).path("note").stringValue());
        Properties sheet = PeerRecording.properties(written.files().get(PeerRecording.SHEET));
        assertEquals("<neutral-project>", sheet.getProperty("neutral-project.root.replaced-by"));
        assertEquals("1", sheet.getProperty("neutral-project.root.replacements"));
        assertEquals("9.9.9", sheet.getProperty("peer.version"));
        assertEquals("deduced", sheet.getProperty("peer.commit.source"));
        assertEquals(List.of(), written.problems(RecordedNexus.PEER, RecordedNexus.READ_FIELDS));
        assertEquals(RecordedNexus.recording().files().get(PROJECTS).stripTrailing(),
                written.files().get(PROJECTS).stripTrailing());
    }

    @Test
    void theDigestIsTheOneOfThePathsOfTheProjectRecordedAndTranslatesNone() throws IOException {
        serve(RecordedNexus.recording());
        Path project = work.resolve("misplaced");
        Files.createDirectories(project.resolve("main"));
        Files.writeString(project.resolve("main/Greeter.java.txt"), "class Greeter {}");

        PeerResponseRecorder.capture(request(Optional.of(dedicated), served(), project));

        assertEquals(TextDigest.sha256("main/Greeter.java.txt\0class Greeter {}\0"),
                PeerRecording.properties(PeerRecording.read(output).files().get(PeerRecording.SHEET))
                        .getProperty(PeerRecording.NEUTRAL_PROJECT_SHA256));
    }

    @Test
    void anotherLocationIsRefusedByItsToolWithoutBeingCopied() throws IOException {
        serve(RecordedNexus.recording().with(CONTEXT, noted(CONTEXT, "/home/someone/elsewhere")));

        String refusal = refusal(Optional.of(dedicated), served());

        assertEquals("nothing was written: [build_context.response.json: names a location of the machine it was"
                + " recorded on]", refusal);
        assertFalse(refusal.contains("someone"));
    }

    @Test
    void aDirectoryWhoseNameOnlyBeginsOrEndsLikeTheRootIsRefusedWithoutBeingCopied() throws IOException {
        for (String location : List.of(neutralRoot() + "-private/x", "/mnt" + neutralRoot() + "/x",
                neutralRoot() + "/../other/x")) {
            serve(RecordedNexus.recording().with(CONTEXT, noted(CONTEXT, location)));

            assertEquals("nothing was written: [build_context.response.json: names a location of the machine it was"
                    + " recorded on]", refusal(Optional.of(dedicated), served()), location);
        }
    }

    @Test
    void thePeerNoLongerRunsOnceItsAnswersAreRecorded() throws IOException {
        serve(RecordedNexus.recording());

        PeerResponseRecorder.capture(request(Optional.of(dedicated), served()));

        assertFalse(thePeerRuns());
    }

    @Test
    void thePeerNoLongerRunsOnceItIsRefused() throws IOException {
        serve(RecordedNexus.recording().without(PROJECTS));

        refusal(Optional.of(dedicated), served());

        assertFalse(thePeerRuns());
    }

    @Test
    void anAnswerThatNamesTheAccountIsRefused() throws IOException {
        serve(RecordedNexus.recording().with(CONTEXT, noted(CONTEXT, "indexed by Recording-Account.")));

        assertEquals("nothing was written: build_context.response.json names the account that records",
                refusal(Optional.of(dedicated), served()));
    }

    @Test
    void aPeerThatKnowsOtherProjectsIsRefusedWithTheirNumberAlone() throws IOException {
        ArrayNode projects = (ArrayNode) JSON.readTree(RecordedNexus.recording().files().get(PROJECTS));
        projects.addObject().put("name", "another-project");
        projects.addObject().put("name", "a-third-project");
        serve(RecordedNexus.recording().with(PROJECTS, projects.toString()));

        assertEquals("nothing was written: the peer knows 2 other project(s)",
                refusal(Optional.of(dedicated), served()));
    }

    @Test
    void anIndexThatIsNotReadyIsRefusedWithItsState() throws IOException {
        ArrayNode projects = (ArrayNode) JSON.readTree(RecordedNexus.recording().files().get(PROJECTS));
        ((ObjectNode) projects.path(0)).put("indexStatus", "NOT_INDEXED");
        serve(RecordedNexus.recording().with(PROJECTS, projects.toString()));

        assertEquals("nothing was written: the index of the neutral project is NOT_INDEXED",
                refusal(Optional.of(dedicated), served()));
    }

    @Test
    void aToolThatFailsIsNamed() throws IOException {
        serve(RecordedNexus.recording().without(PROJECTS));

        assertEquals("nothing was written: list_projects did not answer with one text",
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
        return request(dataDirectory, launch, neutral);
    }

    private PeerResponseRecorder.Request request(
            Optional<Path> dataDirectory, Function<Path, McpPeerLaunch> launch, Path project) {
        return new PeerResponseRecorder.Request(dataDirectory, List.of(usual), launch, project,
                "9.9.9", "a".repeat(40), "deduced", "b".repeat(64), "recording-account", output);
    }

    private Function<Path, McpPeerLaunch> served() {
        List<String> arguments = new ArrayList<>(RecordedNexus.serverArguments(served));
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

    private Path neutralRoot() throws IOException {
        return neutral.toRealPath();
    }

    private static String noted(String file, String note) throws IOException {
        ObjectNode answer = (ObjectNode) JSON.readTree(RecordedNexus.recording().files().get(file));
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
