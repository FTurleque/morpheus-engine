package com.morpheus.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A shell rule that the shared agent settings allow names exactly the command it approves.
 *
 * <p>In a rule, {@code *} stands for any text, options included: before the name of a script it approves any command that
 * merely mentions the script. The only wildcard admitted is therefore the last word, right after the name of a script,
 * where it stands for arguments; a script that a rule names is a file of the repository, reached without {@code ..}.
 * Every rule is judged by its shape; there is no list of exceptions. What Claude Code does with a rule is not proven
 * here. Intent: the content of a configuration file - text.</p>
 */
@CoherenceCheck
class AgentConfigurationTrustTest {
    private static final String SETTINGS = ".claude/settings.json";
    private static final Pattern SHELL_RULE = Pattern.compile("(?:Bash|PowerShell)(?:\\((.*)\\))?", Pattern.DOTALL);
    private static final Pattern SHELL_TOOL = Pattern.compile("(?:Bash|PowerShell)\\b.*", Pattern.DOTALL);
    private static final Pattern SCRIPT_WITH_ANY_ARGUMENTS = Pattern.compile(
            "(?:bash |powershell (?:-NoProfile |-ExecutionPolicy Bypass )*-File )?"
                    + "(?:\\./\\S+|\\S+\\.(?:sh|ps1|cmd)) \\*");
    private static final Pattern SCRIPT = Pattern.compile("\\./.+|.+\\.(?:sh|ps1|cmd|bat|py)");
    private static final String VALIDATOR = "Bash(bash scripts/validate-m21.sh *)";

    @TempDir
    private Path directory;

    @Test
    void everySharedShellRuleNamesExactlyTheCommandItApproves() throws IOException {
        assertEquals(List.of(), violations(RepositoryRoot.locate().resolve(SETTINGS)));
    }

    @Test
    void aWildcardBeforeTheNameOfTheScriptIsRefusedAndTheRuleIsCited() throws IOException {
        for (String rule : List.of("Bash(powershell * .claude/hooks/*.ps1*)", "Bash(powershell * scripts/*.ps1*)",
                "Bash(bash scripts/*.sh *)", "Bash(powershell * scripts/validate-m21.ps1 *)",
                "PowerShell(* scripts/validate-m21.ps1)")) {
            assertOnlyRefusal(rule, "a wildcard is admitted only as the last word, after a space");
        }
    }

    @Test
    void aWildcardJoinedToTheNameOfTheScriptIsRefusedAndTheRuleIsCited() throws IOException {
        for (String rule : List.of("Bash(bash scripts/validate-m21.sh*)", "Bash(bash scripts/validate-m21.sh:*)")) {
            assertOnlyRefusal(rule, "a wildcard is admitted only as the last word, after a space");
        }
    }

    @Test
    void aWildcardThatDoesNotFollowAScriptOfTheRepositoryIsRefusedAndTheRuleIsCited() throws IOException {
        for (String rule : List.of("Bash(bash *)", "Bash(powershell -Command *)", "Bash(python *)", "Bash(git *)",
                "Bash(powershell -Command scripts/validate-m21.ps1 *)", "Bash(bash -c scripts/validate-m21.sh *)",
                "Bash(bash scripts/validate-m21.sh && bash *)", "PowerShell(powershell -File *)")) {
            assertOnlyRefusal(rule, "a wildcard is admitted only after the name of a script of the repository");
        }
    }

    @Test
    void aMalformedShellRuleIsRefusedAndAnotherToolIsNotAShellRule() throws IOException {
        for (String rule : List.of("Bash(bash *", "Bash bash *", "PowerShell(./mvnw *) ")) {
            assertOnlyRefusal(rule, "it is malformed");
        }
        assertEquals(List.of(), violations(settings("BashOutput")));
    }

    @Test
    void aRuleThatNamesNoCommandIsRefused() throws IOException {
        assertOnlyRefusal("Bash", "it approves every command");
        assertOnlyRefusal("PowerShell()", "it approves every command");
        assertOnlyRefusal("Bash(*)", "a wildcard is admitted only as the last word, after a space");
    }

    @Test
    void aScriptAbsentFromTheRepositoryIsRefusedWithTheRuleAndTheScript() throws IOException {
        assertOnlyRefusal("Bash(bash scripts/validate-absent.sh *)", "scripts/validate-absent.sh is not a file of the "
                + "repository");
        assertOnlyRefusal("Bash(./absent *)", "./absent is not a file of the repository");
    }

    @Test
    void aPathThatClimbsIsRefusedEvenWhenItReachesAFileOfTheRepository() throws IOException {
        for (String script : List.of("scripts/../scripts/validate-m21.sh", "scripts\\..\\mvnw.cmd")) {
            assertOnlyRefusal("Bash(bash " + script + " *)", script + " climbs with ..");
        }
    }

    @Test
    void exactRulesAreAcceptedAndARuleOfAnotherToolIsNotJudged() throws IOException {
        assertEquals(List.of(), violations(settings("Bash(./mvnw *)", "Bash(mvnw.cmd *)", VALIDATOR,
                "Bash(powershell -NoProfile -ExecutionPolicy Bypass -File scripts/validate-m21.ps1 *)",
                "Bash(bash .claude/skills/live-numbers/numbers.sh)", "Read(docs/**)")));
    }

    @Test
    void anEmptyMissingOrUnreadableListFailsInsteadOfPassing() throws IOException {
        for (String content : List.of("{}", "{\"permissions\":{}}", "{\"permissions\":{\"allow\":[]}}",
                "{\"permissions\":{\"allow\":\"Bash\"}}", "{\"permissions\":{\"allow\":[1]}}")) {
            Path settings = write(content);
            AssertionError refusal = assertThrows(AssertionError.class, () -> violations(settings), content);
            assertTrue(refusal.getMessage().contains("permissions.allow must be a non-empty list of rules"),
                    refusal::getMessage);
        }
        Path truncated = write("{\"permissions\":{\"allow\":[");
        JacksonException unreadable = assertThrows(JacksonException.class, () -> violations(truncated));
        assertTrue(unreadable.getMessage().contains("end-of-input"), unreadable::getMessage);
    }

    /** The refused rule is the only one cited: the conforming rule beside it is not. */
    private void assertOnlyRefusal(String rule, String reason) throws IOException {
        assertEquals(List.of(rule + ": " + reason), violations(settings(VALIDATOR, rule)));
    }

    private Path settings(String... rules) throws IOException {
        return write(new ObjectMapper().writeValueAsString(
                Map.of("permissions", Map.of("allow", List.of(rules)))));
    }

    private Path write(String content) throws IOException {
        return Files.writeString(directory.resolve("settings.json"), content);
    }

    private static List<String> violations(Path settings) throws IOException {
        JsonNode allow = new ObjectMapper().readTree(Files.readString(settings)).path("permissions").path("allow");
        assertTrue(allow.isArray() && !allow.isEmpty() && allow.valueStream().allMatch(JsonNode::isString),
                () -> settings + ": permissions.allow must be a non-empty list of rules");
        List<String> violations = new ArrayList<>();
        for (JsonNode rule : allow) {
            refusal(rule.stringValue()).ifPresent(reason -> violations.add(rule.stringValue() + ": " + reason));
        }
        return violations;
    }

    private static Optional<String> refusal(String rule) {
        Matcher shell = SHELL_RULE.matcher(rule);
        if (!shell.matches()) {
            return SHELL_TOOL.matcher(rule).matches() ? Optional.of("it is malformed") : Optional.empty();
        }
        String command = shell.group(1);
        if (command == null || command.isBlank()) {
            return Optional.of("it approves every command");
        }
        int wildcard = command.indexOf('*');
        if (wildcard >= 0 && (wildcard != command.length() - 1 || !command.endsWith(" *"))) {
            return Optional.of("a wildcard is admitted only as the last word, after a space");
        }
        for (String word : command.split("\\s+")) {
            if (List.of(word.split("[/\\\\]")).contains("..")) {
                return Optional.of(word + " climbs with ..");
            }
            if (SCRIPT.matcher(word).matches() && !isRepositoryFile(word)) {
                return Optional.of(word + " is not a file of the repository");
            }
        }
        if (wildcard >= 0 && !SCRIPT_WITH_ANY_ARGUMENTS.matcher(command).matches()) {
            return Optional.of("a wildcard is admitted only after the name of a script of the repository");
        }
        return Optional.empty();
    }

    private static boolean isRepositoryFile(String script) {
        Path root = RepositoryRoot.locate();
        Path file = root.resolve(script).normalize();
        return file.startsWith(root) && Files.isRegularFile(file);
    }
}
