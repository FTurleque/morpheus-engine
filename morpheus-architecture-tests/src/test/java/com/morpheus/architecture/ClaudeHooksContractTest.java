package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The two Claude Code hooks read the input Claude Code sends and are launched by a command that finds them.
 *
 * <p>Both hooks fail open, so a hook that reads the wrong field, or that its launcher does not find, allows everything
 * without a word: reading {@code command} at the root of the input instead of under {@code tool_input} had made every
 * guard inert. The behaviour is proven on Windows, where the hooks run; elsewhere the text is the only hold.</p>
 */
@CoherenceCheck
class ClaudeHooksContractTest {
    private static final String BEFORE = ".claude/hooks/pre-bash.ps1";
    private static final String AFTER = ".claude/hooks/post-edit.ps1";
    private static final int ALLOWED = 0;
    private static final int BLOCKED = 2;

    @Test
    void theSettingsLaunchBothHooksByTheirProjectPathOnTheToolsTheyJudge() throws IOException {
        String settings = Files.readString(RepositoryRoot.locate().resolve(".claude/settings.json"));
        for (String hook : List.of(BEFORE, AFTER)) {
            assertTrue(settings.contains("\\\"$CLAUDE_PROJECT_DIR/" + hook + "\\\""),
                    () -> ".claude/settings.json must launch " + hook + " from the project directory, not from the "
                            + "current one");
        }
        assertTrue(settings.contains("$SYSTEMROOT/System32/WindowsPowerShell/v1.0/powershell.exe"),
                "the launcher must be named by its path: the shell that runs a hook need not have it on its PATH");
        assertEquals(2, settings.split("-ExecutionPolicy Bypass -File", -1).length - 1,
                "a machine whose policy refuses scripts would run neither hook, and allow everything without a word");
        assertTrue(settings.contains("\"matcher\": \"Bash|PowerShell\""), "both shell tools must be judged");
        assertTrue(settings.contains("\"matcher\": \"Edit|Write\""), "both editing tools must be judged");
    }

    @Test
    void bothHooksReadTheToolArgumentsWhereClaudeCodePutsThem() throws IOException {
        Path root = RepositoryRoot.locate();
        assertTrue(Files.readString(root.resolve(BEFORE)).contains("$json.tool_input.command"),
                BEFORE + " must read the command under tool_input");
        assertTrue(Files.readString(root.resolve(AFTER)).contains("$json.tool_input.file_path"),
                AFTER + " must read the edited path under tool_input");
    }

    @Test
    void theShellHookBlocksADestructiveCommandAndLeavesAnOrdinaryOneAlone() throws Exception {
        for (String command : List.of("git push --force origin main", "git push -f origin main",
                "git push origin --delete main", "FOO=1 git --no-pager push -f origin main",
                "bash -c 'git status; git push --force origin main'", "rm -rf /", "rm -rf .git", "rm -rf morpheus-api",
                "Remove-Item -Force -r morpheus-api")) {
            assertVerdict(BLOCKED, "[DANGER]", command);
        }
        for (String command : List.of("git status", "git push --force origin fix/domain", "rm -rf morpheus-api/target",
                "rm -rf .claude/worktrees/morpheus-fix",
                "git commit -m 'refuser ceci ; git push --force origin main' -- a.md",
                "git commit -F - -- a.md <<'E'\\nrm -rf / est refuse\\nE")) {
            assertVerdict(ALLOWED, "", command);
        }
        assertVerdict(ALLOWED, "\"additionalContext\":\"[WARNING]", "git reset --hard HEAD");
    }

    @Test
    void theEditingHookTellsTheModelThatAGovernanceFileChanged() throws Exception {
        if (!windows()) {
            return;
        }
        Verdict verdict = run(AFTER, "{\"tool_name\":\"Edit\",\"tool_input\":{\"file_path\":"
                + "\"contracts/public-surfaces.tsv\"}}");
        assertEquals(ALLOWED, verdict.exit(), verdict::output);
        assertTrue(verdict.output().contains("\"additionalContext\":\"[GOVERNANCE]"), verdict::output);
    }

    private static void assertVerdict(int exit, String output, String command) throws Exception {
        if (!windows()) {
            return;
        }
        Verdict verdict = run(BEFORE,
                "{\"tool_name\":\"Bash\",\"tool_input\":{\"command\":\"" + command + "\"}}");
        assertEquals(exit, verdict.exit(), () -> command + " -> " + verdict.output());
        assertTrue(output.isEmpty() ? verdict.output().isBlank() : verdict.output().contains(output),
                () -> command + " -> " + verdict.output());
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static Verdict run(String hook, String input) throws IOException, InterruptedException {
        Path powershell = Path.of(System.getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0",
                "powershell.exe");
        Path output = Files.createTempFile("claude-hook", ".txt");
        Process process = new ProcessBuilder(powershell.toString(), "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-File", RepositoryRoot.locate().resolve(hook).toString())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
        try (var stdin = process.getOutputStream()) {
            stdin.write(input.getBytes(StandardCharsets.UTF_8));
        }
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), () -> hook + " did not end");
            return new Verdict(process.exitValue(), new String(Files.readAllBytes(output), StandardCharsets.UTF_8));
        } finally {
            process.destroyForcibly().waitFor();
            Files.delete(output);
        }
    }

    private record Verdict(int exit, String output) {
    }
}
