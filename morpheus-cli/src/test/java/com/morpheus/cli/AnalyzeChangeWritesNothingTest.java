package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code analyze-change} is declared {@code READ}: whatever the workspace proposes, the database keeps its rows.
 *
 * <p>The change analyzed here gains a requirement after the last synchronization, so the database has no identity for
 * it: that is the one case where resolving the identities of a read can write.</p>
 */
class AnalyzeChangeWritesNothingTest {
    private static final String PROPOSED_KEY = "auth-session/device-listing";

    @TempDir
    Path tempDir;

    private Path data;
    private String project;
    private String change;

    @BeforeEach
    void aSynchronizedProjectWhoseChangeThenProposesOneMoreRequirement() throws IOException {
        data = tempDir.resolve("data");
        Path workspace = tempDir.resolve("workspace");
        copy(RepositoryRoot.fixture("openspec-basic"), workspace);
        project = lineValue(answered("projects", "add", "--workspace", workspace.toString()), "projectId=");
        answered("sync", "--project", project);
        change = answered("changes", "list", "--project", project).lines()
                .filter(line -> line.contains("\tadd-remember-me\t")).findFirst().orElseThrow().split("\t")[0];
        Files.writeString(workspace.resolve("openspec/changes/add-remember-me/specs/auth-session/spec.md"), """

                ### Requirement: Device listing

                The system SHALL list the devices that hold a persistent credential.

                #### Scenario: Two trusted devices

                - **GIVEN** two devices that hold a persistent credential
                - **WHEN** the user opens the list
                - **THEN** the system SHALL name both devices
                """, StandardOpenOption.APPEND);
    }

    @Test
    void aRequirementTheDatabaseDoesNotKnowIsAnalyzedAndBoundToNoIdentity() throws Exception {
        Map<String, String> bindings = identityBindings();
        Path before = Files.copy(database(), tempDir.resolve("before.db"));

        String json = answered("--json", "analyze-change", "--project", project, "--change", change);
        String text = answered("analyze-change", "--project", project, "--change", change);

        assertTrue(json.contains("\"key\":\"" + PROPOSED_KEY + "\""), json);
        assertTrue(text.contains("added=3"), text);
        assertEquals(bindings, identityBindings());
        assertEquals(-1L, Files.mismatch(before, database()), "the database file changed");
    }

    @Test
    void theSynchronizationThatFollowsAnAnalysisKeepsEveryIdentityAndBindsTheNewRequirement() throws Exception {
        Map<String, String> bindings = identityBindings();
        assertFalse(bindings.isEmpty(), "the fixture binds no identity");
        answered("analyze-change", "--project", project, "--change", change);

        answered("sync", "--project", project);

        Map<String, String> after = identityBindings();
        assertTrue(after.keySet().stream().anyMatch(key -> key.contains(PROPOSED_KEY)), after.keySet()::toString);
        after.keySet().retainAll(bindings.keySet());
        assertEquals(bindings, after);
        assertTrue(answered("--json", "analyze-change", "--project", project, "--change", change)
                .contains(identityBindings().entrySet().stream()
                        .filter(binding -> binding.getKey().endsWith("requirement:" + PROPOSED_KEY))
                        .findFirst().orElseThrow().getValue()), "the analysis does not use the persisted identity");
    }

    @Test
    void aRequirementWrittenUnderTwoSectionsIsRefusedAsAStateByItsKeyAndNothingIsWritten() throws Exception {
        Path delta = tempDir.resolve("workspace/openspec/changes/add-remember-me/specs/auth-session/spec.md");
        Files.writeString(delta, """

                ### Requirement: Session expiration

                The system SHALL expire a session after an hour.
                """, StandardOpenOption.APPEND);
        Path before = Files.copy(database(), tempDir.resolve("before.db"));

        Answer refused = run("analyze-change", "--project", project, "--change", change);

        assertEquals(4, refused.exitCode(), refused.error());
        assertEquals("", refused.output());
        assertTrue(refused.error().contains("change " + change + " has more than one delta for the requirement"
                + " auth-session/session-expiration (ADDED, MODIFIED); write one"), refused.error());
        assertEquals(-1L, Files.mismatch(before, database()), "the database file changed");
    }

    private Map<String, String> identityBindings() throws SQLException {
        Map<String, String> bindings = new TreeMap<>();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database());
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT provider_id, entity_type, external_id, domain_identity FROM entity_identity_bindings")) {
            while (rows.next()) {
                bindings.put(rows.getString(1) + " " + rows.getString(2) + " " + rows.getString(3), rows.getString(4));
            }
        }
        return bindings;
    }

    private Path database() {
        return data.resolve("morpheus.db");
    }

    private String answered(String... command) {
        Answer answer = run(command);
        assertEquals(0, answer.exitCode(), answer.error());
        return answer.output();
    }

    private Answer run(String... command) {
        String[] args = new String[command.length + 2];
        args[0] = "--data-dir";
        args[1] = data.toString();
        System.arraycopy(command, 0, args, 2, command.length);
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name"));
        properties.setProperty("user.home", tempDir.resolve("home").toString());
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream error = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(error, true, StandardCharsets.UTF_8)) {
            int exit = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), args, out, err, Map.of(), properties);
            return new Answer(exit, output.toString(StandardCharsets.UTF_8), error.toString(StandardCharsets.UTF_8));
        }
    }

    private record Answer(int exitCode, String output, String error) {
    }

    private static String lineValue(String text, String prefix) {
        return text.lines().filter(line -> line.startsWith(prefix)).findFirst().orElseThrow().substring(prefix.length());
    }

    private static void copy(Path source, Path target) throws IOException {
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.toList()) {
                Files.copy(file, target.resolve(source.relativize(file).toString()));
            }
        }
    }
}
