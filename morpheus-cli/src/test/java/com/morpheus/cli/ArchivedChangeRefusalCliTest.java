package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.cli.command.CliExitCode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the commands that work on current changes answer when the change they name is archived, absent, or current with
 * nothing attached to it.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ArchivedChangeRefusalCliTest {
    private static final String ABSENT = "01900000-0000-7000-8000-000000000001";

    private Path directory;
    private String project;
    private String archived;
    private String bare;

    @BeforeAll
    void publishAnArchivedChangeWithAConstraintAndACurrentOneWithout(@TempDir Path temporary) throws IOException {
        directory = temporary;
        Path workspace = directory.resolve("workspace");
        write(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        write(workspace.resolve("openspec/specs/session/spec.md"), """
                # Session

                ## Purpose

                Sessions.

                ## Requirements

                ### Requirement: Session expiration

                The system SHALL expire an inactive session.
                """);
        write(workspace.resolve("openspec/changes/archive/2026-03-01-old/proposal.md"), """
                # Proposal: Old change

                ## Intent

                Keep a finished change.

                ## Constraints

                - The session format does not change.
                """);
        write(workspace.resolve("openspec/changes/bare/proposal.md"), """
                # Proposal: Bare change

                ## Intent

                Own nothing.
                """);
        project = succeed("projects", "add", "--workspace", workspace.toString()).lines()
                .filter(line -> line.startsWith("projectId=")).findFirst().orElseThrow()
                .substring("projectId=".length()).trim();
        succeed("sync", "--project", project);
        archived = onlyChange("changes", "list", "--project", project, "--archived");
        bare = onlyChange("changes", "list", "--project", project);
    }

    @Test
    void theEvaluationOfAnArchivedChangeIsAStateRefusalThatWritesNoPage() {
        assertTrue(succeed("constraints", "list", "--project", project, "--change", archived).contains(" total=1 "),
                "the archived change owns the constraint an empty page would hide");
        String refusal = "change is archived: " + archived + "; only changes in progress are assessed";

        Invocation text = evaluate(archived);
        Invocation json = invoke("--json", "constraints", "evaluate", "--project", project, "--change", archived,
                "--target", "PROPOSED");

        assertEquals(CliExitCode.STATE_ERROR.code(), text.exitCode(), text.stdout() + text.stderr());
        assertEquals("", text.stdout());
        assertEquals("MORPHEUS error [4]: " + refusal, text.stderr().trim());
        assertEquals(CliExitCode.STATE_ERROR.code(), json.exitCode(), json.stdout() + json.stderr());
        assertEquals("", json.stdout());
        assertEquals("{\"exitCode\":4,\"code\":\"STATE_ERROR\",\"message\":\"" + refusal + "\"}", json.stderr().trim());
    }

    @Test
    void theEvaluationOfAnAbsentChangeIsStillNotFound() {
        for (Invocation answer : List.of(evaluate(ABSENT), invoke("--json", "constraints", "evaluate",
                "--project", project, "--change", ABSENT, "--target", "PROPOSED"))) {
            assertEquals(CliExitCode.NOT_FOUND.code(), answer.exitCode(), answer.stdout() + answer.stderr());
            assertEquals("", answer.stdout());
            assertTrue(answer.stderr().contains("change not found: " + ABSENT), answer.stderr());
        }
    }

    @Test
    void theEvaluationOfACurrentChangeWithoutConstraintIsAnEmptyPage() {
        Invocation text = evaluate(bare);
        Invocation json = invoke("--json", "constraints", "evaluate", "--project", project, "--change", bare,
                "--target", "PROPOSED");

        assertEquals(CliExitCode.SUCCESS.code(), text.exitCode(), text.stderr());
        assertTrue(text.stdout().contains(" total=0 "), text.stdout());
        assertEquals(CliExitCode.SUCCESS.code(), json.exitCode(), json.stderr());
        assertTrue(json.stdout().contains("\"totalMatches\":0"), json.stdout());
    }

    @Test
    void theOrchestrationAndTheTransitionOfAnArchivedChangeAreStillNotFound() {
        for (Invocation answer : List.of(
                invoke("change-orchestration", "state", "--project", project, "--change", archived),
                invoke("change-orchestration", "transition-check", "--project", project, "--change", archived,
                        "--from", "DRAFT", "--to", "PROPOSED"))) {
            assertEquals(CliExitCode.NOT_FOUND.code(), answer.exitCode(), answer.stdout() + answer.stderr());
            assertTrue(answer.stderr().contains("change not found: " + archived), answer.stderr());
        }
    }

    private Invocation evaluate(String change) {
        return invoke("constraints", "evaluate", "--project", project, "--change", change, "--target", "PROPOSED");
    }

    private String onlyChange(String... command) {
        List<String> changes = succeed(command).lines().filter(line -> line.contains("\t")).toList();
        assertEquals(1, changes.size(), changes::toString);
        return changes.getFirst().split("\t", 2)[0];
    }

    private String succeed(String... command) {
        Invocation answer = invoke(command);
        assertEquals(CliExitCode.SUCCESS.code(), answer.exitCode(), answer.stdout() + answer.stderr());
        return answer.stdout();
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private Invocation invoke(String... command) {
        List<String> args = new ArrayList<>(List.of("--data-dir", directory.resolve("data").toString()));
        args.addAll(List.of(command));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            Properties properties = new Properties();
            properties.setProperty("os.name", System.getProperty("os.name"));
            properties.setProperty("user.home", directory.resolve("home").toString());
            int exitCode = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF),
                    args.toArray(String[]::new), out, err, Map.of(), properties);
            return new Invocation(exitCode, output.toString(StandardCharsets.UTF_8),
                    errors.toString(StandardCharsets.UTF_8));
        }
    }

    private record Invocation(int exitCode, String stdout, String stderr) {
    }
}
