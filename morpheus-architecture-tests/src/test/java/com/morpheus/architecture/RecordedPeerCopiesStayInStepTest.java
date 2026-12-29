package com.morpheus.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/**
 * The MINOS and NEXUS modules each replay the recorded answers of their peer with their own copy of the same two test
 * classes, for the reason {@link RepositoryRootOwnershipTest} gives: test support is shared neither by a new module nor
 * by an edge between test modules. The copies stay equal but for their package, and both recordings describe one
 * neutral project.
 */
@CoherenceCheck
class RecordedPeerCopiesStayInStepTest {
    private static final String NEUTRAL_PROJECT = "neutral-project.sha256";

    @Test
    void theCopiesDifferByTheirPackageAlone() throws IOException {
        for (String name : List.of("PeerRecording.java", "RecordedPeerServer.java")) {
            assertEquals(withoutPackage(read("minos", "java/com/morpheus/integration/minos/" + name)),
                    withoutPackage(read("nexus", "java/com/morpheus/integration/nexus/" + name)),
                    () -> name + " must stay the same in both integration modules, its package apart");
        }
    }

    @Test
    void aDifferenceOutsideThePackageIsSeenAndALineEndingIsNot() {
        String copy = "package a.b;\n\nclass C {\n}\n";

        assertEquals(withoutPackage(copy), withoutPackage("package a.c;\r\n\r\nclass C {\r\n}\r\n"));
        assertNotEquals(withoutPackage(copy), withoutPackage("package a.c;\n\nclass C {\n    int d;\n}\n"));
    }

    /** The MINOS module, which holds the project, compares it with its own sheet: {@code RecordedPeerShapeTest}. */
    @Test
    void bothPeersWereRecordedOnTheSameNeutralProject() throws IOException {
        String minos = neutralProject("minos");

        assertTrue(minos.matches("[0-9a-f]{64}"), () -> "the MINOS sheet states no " + NEUTRAL_PROJECT + ": " + minos);
        assertEquals(minos, neutralProject("nexus"),
                "the peers were recorded on two neutral projects: record both again");
    }

    private static String neutralProject(String peer) throws IOException {
        Properties sheet = new Properties();
        sheet.load(new StringReader(read(peer, "resources/recorded/" + peer + "/peer.properties")));
        return sheet.getProperty(NEUTRAL_PROJECT, "");
    }

    private static String withoutPackage(String source) {
        return source.replace("\r\n", "\n").replaceFirst("(?m)^package [a-z.]+;$", "");
    }

    private static String read(String peer, String testFile) throws IOException {
        return Files.readString(RepositoryRoot.locate().resolve(
                Path.of("morpheus-integration-" + peer, "src/test", testFile)));
    }
}
