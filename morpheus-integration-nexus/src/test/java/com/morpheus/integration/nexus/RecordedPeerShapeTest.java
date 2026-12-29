package com.morpheus.integration.nexus;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the versioned recording must hold, and that each way of losing it is named. */
class RecordedPeerShapeTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CONTEXT = PeerRecording.responseOf(NexusMcpContextGateway.TOOL_BUILD_CONTEXT);

    @Test
    void theVersionedRecordingIsFit() throws IOException {
        assertEquals(List.of(), problems(RecordedNexus.recording()));
    }

    @Test
    void theRecordedToolsAreTheOnesTheGatewayRequires() {
        assertEquals(NexusMcpContextGateway.PEER.requiredTools(), RecordedNexus.READ_FIELDS.keySet());
    }

    @Test
    void eachReadFieldThatIsRenamedOrChangesTypeIsNamedWithItsTool() throws IOException {
        PeerRecording recording = RecordedNexus.recording();
        for (Map.Entry<String, List<PeerRecording.ReadField>> tool : RecordedNexus.READ_FIELDS.entrySet()) {
            String file = PeerRecording.responseOf(tool.getKey());
            for (PeerRecording.ReadField field : tool.getValue()) {
                String subject = "NEXUS " + tool.getKey() + ": field " + field.path();

                PeerRecording renamed = recording.with(file, altered(recording, file, field.path(), Alteration.RENAMED));
                assertTrue(problems(renamed).contains(subject + " is absent"), subject);

                for (Alteration alteration : List.of(Alteration.EMPTIED, Alteration.RETYPED)) {
                    PeerRecording changed = recording.with(file, altered(recording, file, field.path(), alteration));
                    assertTrue(problems(changed).contains(subject + " is not " + field.kind()),
                            subject + " " + alteration);
                }
            }
        }
    }

    @Test
    void anEmptyListOfAReadFamilyProvesNothingAndIsRefused() throws IOException {
        PeerRecording emptied = RecordedNexus.recording().with(CONTEXT, "{\"items\":[]}");

        assertTrue(problems(emptied).contains("NEXUS build_context: field items is not FILLED_LIST"));
    }

    @Test
    void aFieldThePeerAddsIsAccepted() throws IOException {
        PeerRecording recording = RecordedNexus.recording();
        ObjectNode answer = (ObjectNode) JSON.readTree(recording.files().get(CONTEXT));
        answer.put("addedByThePeer", "value");
        ((ObjectNode) answer.path("items").path(0)).put("addedByThePeer", 1);

        assertEquals(List.of(), problems(recording.with(CONTEXT, answer.toString())));
    }

    @Test
    void aRequiredToolWithoutARecordedAnswerOrAbsentFromTheListIsNamed() throws IOException {
        PeerRecording recording = RecordedNexus.recording();

        assertEquals(List.of("NEXUS build_context: has no recorded answer"), problems(recording.without(CONTEXT)));
        assertEquals(List.of("NEXUS build_context: is absent from tools-list.json"),
                problems(withoutListedTool(recording, NexusMcpContextGateway.TOOL_BUILD_CONTEXT)));
        assertTrue(problems(recording.without(PeerRecording.TOOLS_LIST)).contains("tools-list.json: is missing"));
        assertTrue(problems(recording.with(CONTEXT, "not json")).contains(CONTEXT + ": is not JSON"));
    }

    @Test
    void aSheetWithoutOneOfItsValuesIsNamedWithTheValue() throws IOException {
        PeerRecording recording = RecordedNexus.recording();
        String sheet = recording.files().get(PeerRecording.SHEET);
        List<String> keys = PeerRecording.properties(sheet).stringPropertyNames().stream().sorted().toList();
        assertTrue(keys.containsAll(List.of(
                PeerRecording.PEER_VERSION, PeerRecording.PEER_COMMIT, PeerRecording.PEER_COMMIT_SOURCE,
                PeerRecording.PEER_JAR_SHA256)));

        for (String key : keys) {
            String line = "(?m)^" + key.replace(".", "\\.") + "=.*$";
            assertEquals(List.of("peer.properties: " + key + " is missing"),
                    problems(recording.with(PeerRecording.SHEET, sheet.replaceAll(line, ""))));
        }
        assertEquals(List.of("peer.properties: peer.commit is malformed"), problems(recording.with(
                PeerRecording.SHEET, sheet.replaceAll("(?m)^peer\\.commit=.*$", "peer.commit=main"))));
        assertEquals(List.of("peer.properties: peer.commit.source is malformed"), problems(recording.with(
                PeerRecording.SHEET, sheet.replaceAll("(?m)^peer\\.commit\\.source=.*$", "peer.commit.source=known"))));
        assertEquals(List.of("peer.properties: peer.name is not NEXUS"), problems(recording.with(
                PeerRecording.SHEET, sheet.replaceAll("(?m)^peer\\.name=.*$", "peer.name=OTHER"))));
        assertEquals(List.of("peer.properties: is missing"), problems(recording.without(PeerRecording.SHEET)));
    }

    @Test
    void aLocationOfAnySystemIsNamedByItsFileInADecodedValueAKeyOrTheSheet() throws IOException {
        PeerRecording recording = RecordedNexus.recording();
        String sheet = recording.files().get(PeerRecording.SHEET);
        for (String location : List.of(
                "C:\\work\\project", "D:/work/project", "\\\\host\\share", "/home/someone/project",
                "/Users/someone/project", "read\n/home/someone/project", "<b>/var/lib/data", "~/project",
                "file:///srv/project", "https:///home/someone")) {
            ObjectNode value = (ObjectNode) JSON.readTree(recording.files().get(CONTEXT));
            value.put("note", location);
            ObjectNode key = (ObjectNode) JSON.readTree(recording.files().get(CONTEXT));
            key.put(location, 1);

            List<String> named = List.of(CONTEXT + ": names a location of the machine it was recorded on");
            assertEquals(named, problems(recording.with(CONTEXT, value.toString())), location);
            assertEquals(named, problems(recording.with(CONTEXT, key.toString())), location);
        }
        assertEquals(List.of("peer.properties: names a location of the machine it was recorded on"),
                problems(recording.with(PeerRecording.SHEET, sheet + "note=/home/someone\n")));
        // The solidus written as its JSON escape is invisible to a search of the text.
        String escaped = "{\"note\":\"" + "\\u002fhome\\u002fsomeone" + "\"}";
        assertTrue(PeerRecording.namesALocation("escaped.json", escaped));
        assertTrue(PeerRecording.namesALocation("notes.txt", "see /home/someone"));
    }

    @Test
    void aWebAddressARelativePathAndALoneSlashAreNoLocation() {
        for (String text : List.of("https://json-schema.org/draft/2020-12/schema", "2026-07-27 / v0.3",
                "src/main/java/org/example/greeting/Greeter.java", PeerRecording.ROOT_MARKER + "/pom.xml")) {
            assertFalse(PeerRecording.namesALocation("value.json", JSON.writeValueAsString(text)), text);
        }
    }

    private static List<String> problems(PeerRecording recording) {
        return recording.problems(RecordedNexus.PEER, RecordedNexus.READ_FIELDS);
    }

    static PeerRecording withoutListedTool(PeerRecording recording, String name) {
        ObjectNode list = (ObjectNode) JSON.readTree(recording.files().get(PeerRecording.TOOLS_LIST));
        ArrayNode kept = JSON.createArrayNode();
        list.path("tools").valueStream().filter(tool -> !name.equals(tool.path("name").asString(""))).forEach(kept::add);
        list.set("tools", kept);
        return recording.with(PeerRecording.TOOLS_LIST, list.toString());
    }

    /** The answer whose first value at {@code path} is altered. */
    private static String altered(PeerRecording recording, String file, String path, Alteration alteration) {
        JsonNode answer = JSON.readTree(recording.files().get(file));
        JsonNode parent = answer;
        String[] steps = path.split("\\.");
        for (int step = 0; step < steps.length - 1; step++) {
            parent = steps[step].endsWith("[]")
                    ? named(parent, steps[step].substring(0, steps[step].length() - 2)).path(0)
                    : parent.path(steps[step]);
        }
        ObjectNode holder = (ObjectNode) parent;
        String name = steps[steps.length - 1].replace("[]", "");
        JsonNode value = holder.remove(name);
        boolean everyElement = steps[steps.length - 1].endsWith("[]");
        switch (alteration) {
            case RENAMED -> holder.set(name + "Renamed", value);
            case EMPTIED -> holder.set(name, everyElement ? JSON.createArrayNode().addNull() : JSON.nullNode());
            case RETYPED -> holder.set(name, everyElement
                    ? JSON.createArrayNode().add(ofAnotherType(value.path(0))) : ofAnotherType(value));
        }
        return answer.toString();
    }

    private static JsonNode named(JsonNode parent, String name) {
        return name.isEmpty() ? parent : parent.path(name);
    }

    /** A text becomes a number; a number becomes the text that writes it, and so does any other value. */
    private static JsonNode ofAnotherType(JsonNode value) {
        return value.isString() ? JSON.valueToTree(7) : JSON.valueToTree(value.toString());
    }

    private enum Alteration { RENAMED, EMPTIED, RETYPED }
}
