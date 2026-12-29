package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A registered OpenSpec workspace with one small archived change, the oldest, and the means to make its archive larger
 * than its budget: five recent archived changes of which three fit, so that two of them and the oldest are left out.
 */
final class TruncatedArchiveFixture {
    static final int LEFT_OUT = 3;
    static final String OLDEST = "2026-01-01-oldest";
    private static final int RECENT_CHANGES = 5;
    /** Under the default line bound of the archive, three changes of this length fit and four do not. */
    private static final int LINES = 30_000;

    private final Path root;
    private final Path workspace;
    private final String projectId;

    TruncatedArchiveFixture(Path root) throws IOException {
        this.root = root;
        this.workspace = root.resolve("workspace");
        write("openspec/config.yaml", "schema: spec-driven\n");
        write("openspec/specs/demo/spec.md", """
                # Specification demo

                ## Requirements

                ### Requirement: Readable
                The system SHALL read it.

                #### Scenario: Read
                - **WHEN** it is read
                - **THEN** it is normalized
                """);
        change("openspec/changes/add-audit", 0);
        change("openspec/changes/archive/" + OLDEST, 0);
        this.projectId = value(answered("projects", "add", "--workspace", workspace.toString()), "projectId");
    }

    String projectId() {
        return projectId;
    }

    Path database() {
        return root.resolve("data").resolve("morpheus.db");
    }

    void addTheRecentArchivedChanges() throws IOException {
        for (int day = 1; day <= RECENT_CHANGES; day++) {
            change(recent(day), LINES);
        }
    }

    void removeTheRecentArchivedChanges() throws IOException {
        for (int day = 1; day <= RECENT_CHANGES; day++) {
            Path directory = workspace.resolve(recent(day));
            for (String file : new String[] {"proposal.md", "design.md", "tasks.md"}) {
                Files.delete(directory.resolve(file));
            }
            Files.delete(directory);
        }
    }

    void changeTheSpecification(String text) throws IOException {
        Path file = workspace.resolve("openspec/specs/demo/spec.md");
        Files.writeString(file, Files.readString(file) + "\n" + text + "\n");
    }

    /** The identity the archived list of the CLI gives {@link #OLDEST}. */
    String oldestChangeId() {
        String page = answered("--json", "changes", "list", "--project", projectId, "--archived");
        Matcher change = Pattern.compile("\\{\"id\":\"([^\"]+)\",\"key\":\"" + OLDEST + "\"").matcher(page);
        assertTrue(change.find(), page);
        return change.group(1);
    }

    record Answer(int exitCode, String out, String err) {
    }

    String answered(String... command) {
        Answer answer = cli(command);
        assertEquals(0, answer.exitCode(), answer.err());
        return answer.out();
    }

    Answer cli(String... command) {
        String[] arguments = new String[command.length + 2];
        arguments[0] = "--data-dir";
        arguments[1] = root.resolve("data").toString();
        System.arraycopy(command, 0, arguments, 2, command.length);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name"));
        properties.setProperty("user.home", root.resolve("home").toString());
        try (PrintStream out = new PrintStream(stdout, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(stderr, true, StandardCharsets.UTF_8)) {
            int exitCode = MorpheusMain.run(
                    OperationalRuntime.of(OperationalLogMode.OFF), arguments, out, err, Map.of(), properties);
            return new Answer(exitCode, text(stdout), text(stderr));
        }
    }

    static String value(String output, String key) {
        String prefix = key + "=";
        return output.lines().filter(line -> line.startsWith(prefix)).findFirst()
                .map(line -> line.substring(prefix.length()).trim())
                .orElseThrow(() -> new AssertionError("missing " + key + " in output: " + output));
    }

    private static String text(ByteArrayOutputStream stream) {
        return stream.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String recent(int day) {
        return "openspec/changes/archive/2026-02-0" + day + "-recent";
    }

    private void change(String directory, int fillerLines) throws IOException {
        write(directory + "/proposal.md", "# Proposal: Demo\n\n## Intent\n\nExercise the budget.\n");
        write(directory + "/design.md", "## Decisions\n\n### Decide\n\nBecause.\n");
        write(directory + "/tasks.md", "- [x] 1.1 Do it\n" + "\n".repeat(fillerLines));
    }

    private void write(String path, String text) throws IOException {
        Path file = workspace.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }
}
