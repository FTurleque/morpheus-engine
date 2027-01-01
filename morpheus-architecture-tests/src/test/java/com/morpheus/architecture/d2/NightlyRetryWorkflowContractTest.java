package com.morpheus.architecture.d2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.WorkflowText;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The workflow that runs a failed nightly run again can do that once, and nothing else.
 *
 * <p>Intent: its token can write to the runs of the repository and it reads logs, so it holds no other write permission
 * and no secret, executes no code of the run it judges, expands no text of that run in a script, and asks for a retry at
 * one place, for a first attempt that failed. The target is a {@code .yml} file, where the text is the only hold; the
 * decision itself is tested by {@code scripts/tests/test_classify_nightly_failure.py}.</p>
 *
 * <p>A second attempt also has to judge the commit of the first: a branch name given to the checkout of the nightly
 * workflow would take the head that branch has when the job runs again.</p>
 *
 * <p>Each rule is a function of the text it reads, and each planted violation goes through that same function.</p>
 */
@CoherenceCheck
class NightlyRetryWorkflowContractTest {

    private static final String RETRY = ".github/workflows/nightly-retry.yml";
    private static final String NIGHTLY = ".github/workflows/nightly.yml";
    private static final String CONDITION = "github.event.workflow_run.conclusion == 'failure' "
            + "&& github.event.workflow_run.run_attempt == 1 "
            + "&& (github.event.workflow_run.event == 'schedule' "
            + "|| github.event.workflow_run.event == 'workflow_dispatch')";
    private static final Set<String> PERMISSIONS = Set.of("actions: write", "checks: read", "contents: read");
    private static final Set<String> EXPRESSIONS = Set.of("github.token", "github.repository",
            "github.event.workflow_run.id");
    private static final String REQUEST =
            "gh api --method POST \"repos/${REPOSITORY}/actions/runs/${RUN_ID}/rerun-failed-jobs\"";
    private static final String LOG_REQUEST =
            "gh api \"repos/${REPOSITORY}/actions/jobs/${job}/logs\" \"${escapes[@]}\"";
    private static final String ESCAPES_ASKED = "if [[ \"$(gh api --help)\" == *--allow-escape-sequences* ]]; then\n"
            + "            escapes=(--allow-escape-sequences)";
    private static final Pattern WRITING_REQUEST = Pattern.compile(
            "--method|\\s--(?:raw-)?field|--input|\\s-[A-Za-z]*[fFX]|gh (?!api\\b)[a-z]+|\\b(?:curl|wget)\\b");

    @Test
    void theRetryWorkflowCanRunAFailedNightlyRunAgainOnceAndNothingElse() throws IOException {
        assertEquals(List.of(), violations(read(RETRY), read(NIGHTLY)));
    }

    @Test
    void aRetryThatCouldRepeatItselfOrRunForAnotherReasonIsRefused() throws IOException {
        String workflow = read(RETRY);
        Map<String, String> planted = new TreeMap<>(Map.of(
                "started by", workflow.replace("types: [completed]", "types: [requested]"),
                "'MORPHEUS Nightly'", workflow.replace("[MORPHEUS Nightly]", "[MORPHEUS CI]"),
                "pull_request_target", workflow.replace("on:\n", "on:\n  pull_request_target:\n"),
                "run_attempt", workflow.replace("run_attempt == 1", "run_attempt <= 2"),
                "conclusion", workflow.replace("conclusion == 'failure'", "conclusion != 'success'"),
                "workflow_dispatch", workflow.replace("event == 'workflow_dispatch'", "event != ''"),
                "2 requests", workflow.replace(REQUEST, REQUEST + " || " + REQUEST),
                "decision", workflow.replace("if: steps.classify.outputs.decision == 'retry'", "if: always()"),
                "concurrency group", workflow.replace("${{ github.event.workflow_run.id }}\n  cancel",
                        "${{ github.token }}\n  cancel"),
                "continue-on-error", workflow.replace("    steps:\n", "    continue-on-error: true\n    steps:\n")));
        for (Map.Entry<String, String> violation : planted.entrySet()) {
            assertRefused(violation.getKey(), workflow, violation.getValue());
        }
    }

    /** Without the option a recent gh prints no log, and every failure of the infrastructure reads as unknown. */
    @Test
    void aLogRequestThatDoesNotAllowTheEscapeSequencesOfALogIsRefused() throws IOException {
        String workflow = read(RETRY);
        for (String planted : List.of(workflow.replace(" \"${escapes[@]}\"", ""),
                workflow.replace("escapes=(--allow-escape-sequences)", "escapes=()"))) {
            assertRefused("terminal escape sequences", workflow, planted);
        }
    }

    @Test
    void aPermissionOrASecretTooManyIsRefusedByName() throws IOException {
        String workflow = read(RETRY);
        for (String permission : List.of("contents: write", "issues: write", "id-token: write", "packages: read")) {
            assertRefused("'" + permission + "'", workflow,
                    workflow.replace("      checks: read\n", "      checks: read\n      " + permission + "\n"));
        }
        assertRefused("'write-all'", workflow, workflow.replace("permissions: {}", "permissions: write-all"));
        assertRefused("lacks the permission 'actions: write'", workflow,
                workflow.replace("      actions: write\n", ""));
        String token = "GH_TOKEN: ${{ github.token }}";
        assertRefused("secrets.NVD_API_KEY", workflow,
                workflow.replaceFirst(Pattern.quote(token), "GH_TOKEN: \\${{ secrets.NVD_API_KEY }}"));
        assertRefused("toJSON(secrets)", workflow,
                workflow.replaceFirst(Pattern.quote(token), "GH_TOKEN: \\${{ toJSON(secrets) }}"));
    }

    @Test
    void codeOrTextOfTheJudgedRunThatReachesAShellIsRefused() throws IOException {
        String workflow = read(RETRY);
        String credentials = "          persist-credentials: false\n";
        Map<String, String> planted = new TreeMap<>(Map.of(
                "checks out", workflow.replace(credentials,
                        credentials + "          ref: ${{ github.event.workflow_run.head_sha }}\n"),
                "persist-credentials", workflow.replace(credentials, ""),
                "actions/download-artifact", workflow.replace("      - name: Give each failed job a cause\n",
                        "      - uses: actions/download-artifact@" + "a".repeat(40)
                                + "\n      - name: Give each failed job a cause\n"),
                "github.event.workflow_run.display_title", workflow.replace("GH_TOKEN: ${{ github.token }}",
                        "GH_TOKEN: ${{ github.token }}\n          TITLE: ${{ github.event.workflow_run.display_title }}"),
                "expands an expression in a script", workflow.replace("repos/${REPOSITORY}/",
                        "repos/${{ github.repository }}/"),
                "scripts/validate-m21.sh", workflow.replace("scripts/classify-nightly-failure.py decide",
                        "scripts/validate-m21.sh")));
        for (Map.Entry<String, String> violation : planted.entrySet()) {
            assertRefused(violation.getKey(), workflow, violation.getValue());
        }
    }

    @Test
    void everyOtherRequestThatCouldWriteIsRefused() throws IOException {
        String workflow = read(RETRY);
        for (String request : List.of("gh run delete \"${RUN_ID}\"", "gh api -XDELETE repos/x", "gh api repos/x -f cle=valeur",
                "gh api repos/x -fcle=valeur", "gh api repos/x -Fcle=valeur", "gh api repos/x -iXDELETE",
                "gh api repos/x --field cle=valeur", "gh api repos/x --input corps.json",
                "curl https://api.github.com/x", "wget https://api.github.com/x")) {
            assertRefused("writes to GitHub", workflow, workflow.replace(REQUEST, request + "; " + REQUEST));
        }
    }

    @Test
    void everyCheckoutOfTheNightlyWorkflowTakesTheCommitOfTheRun() throws IOException {
        assertEquals(List.of(), checkoutsOfAnotherCommit(read(NIGHTLY)));
    }

    @Test
    void aCheckoutOfTheNightlyWorkflowThatFollowsABranchIsRefusedByName() throws IOException {
        String nightly = read(NIGHTLY);
        Map<String, String> jobs = WorkflowText.jobs(nightly);
        String pinnedCheckout = "(?m)^(        uses: actions/checkout@.*\n        with:\n)(?:          ref: .*\n)?";
        for (String ref : List.of("${{ github.ref }}", "develop", "refs/heads/main", "${{ github.ref_name }}")) {
            jobs.forEach((name, job) -> {
                String planted = nightly.replace(job, job.replaceFirst(pinnedCheckout,
                        "$1          ref: " + ref.replace("$", "\\$") + "\n"));
                assertNotEquals(nightly, planted, () -> "the violation was not planted in " + name);
                assertEquals(List.of(name + " checks out '" + ref + "'"), checkoutsOfAnotherCommit(planted));
            });
        }
    }

    private static List<String> checkoutsOfAnotherCommit(String nightly) {
        List<String> violations = new ArrayList<>();
        WorkflowText.jobs(nightly).forEach((name, job) -> {
            List<String> checkouts = List.of(job.split("\n      - ")).stream()
                    .filter(step -> step.contains("uses: actions/checkout@")).toList();
            if (checkouts.isEmpty()) {
                violations.add(name + " has no checkout: the rule would pass on nothing");
            }
            checkouts.forEach(step -> Pattern.compile("[\\s{,][\"']?ref[\"']?\\s*:\\s*([^\\n]*)").matcher(step).results()
                    .map(ref -> ref.group(1).strip()).filter(ref -> !ref.equals("${{ github.sha }}"))
                    .forEach(ref -> violations.add(name + " checks out '" + ref + "'")));
        });
        return violations;
    }

    private static List<String> violations(String workflow, String nightly) {
        List<String> violations = new ArrayList<>();
        String nightlyName = nightly.lines().findFirst().orElse("").replaceFirst("^name: ", "");
        String trigger = "\non:\n  workflow_run:\n    workflows: [" + nightlyName + "]\n    types: [completed]\n";
        if (!block(workflow, "on:").equals(trigger.substring(1).strip())) {
            violations.add("the retry must be started by the end of '" + nightlyName + "' and by nothing else, not by "
                    + block(workflow, "on:"));
        }
        if (!block(workflow, "permissions:").equals("permissions: {}")) {
            violations.add("no permission may be granted at the top level: '"
                    + block(workflow, "permissions:").replaceFirst("permissions:\\s*", "") + "'");
        }
        if (!WorkflowText.concurrencyBlock(workflow).contains(
                "\n  group: morpheus-nightly-retry-${{ github.event.workflow_run.id }}\n")) {
            violations.add("the concurrency group must be the one of the judged run");
        }
        Map<String, String> jobs = WorkflowText.jobs(workflow);
        if (jobs.size() != 1) {
            violations.add("the retry has one job, not " + jobs.keySet());
            return violations;
        }
        String job = jobs.values().iterator().next();
        jobViolations(job, violations);
        List<String> steps = List.of(job.split("\n      - "));
        steps.subList(1, steps.size()).forEach(step -> stepViolations(step, violations));
        expressionViolations(workflow, violations);

        if (!workflow.contains(LOG_REQUEST) || !workflow.contains(ESCAPES_ASKED)) {
            violations.add("the log of a job must be asked for with the terminal escape sequences it holds allowed");
        }

        long requests = Pattern.compile("rerun").matcher(workflow).results().count();
        if (requests != 1 || !workflow.contains(REQUEST)) {
            violations.add(requests + " requests can run a run again: exactly one may, " + REQUEST);
        }
        return violations;
    }

    private static void jobViolations(String job, List<String> violations) {
        String condition = key(job, "if").replaceFirst("^>-\\s*", "");
        if (!condition.equals(CONDITION)) {
            violations.add("the job must be conditioned on [" + CONDITION + "], not on [" + condition + "]");
        }
        Set<String> granted = new TreeSet<>(List.of(key(job, "permissions").split("(?<=: (?:read|write|none)) ")));
        granted.stream().filter(permission -> !PERMISSIONS.contains(permission))
                .forEach(permission -> violations.add("the job holds the permission '" + permission + "'"));
        PERMISSIONS.stream().filter(permission -> !granted.contains(permission))
                .forEach(permission -> violations.add("the job lacks the permission '" + permission + "'"));
        if (job.contains("continue-on-error")) {
            violations.add("continue-on-error would hide a refused retry");
        }
    }

    private static void stepViolations(String step, List<String> violations) {
        String name = step.lines().findFirst().orElse("");
        if (step.contains("uses:")) {
            if (!Pattern.compile("uses: actions/checkout@[0-9a-f]{40}\\b").matcher(step).find()) {
                violations.add("the step [" + name + "] uses another action than a pinned checkout: " + step.strip());
            }
            if (step.contains("ref:") || step.contains("repository:")) {
                violations.add("the step [" + name + "] checks out something else than the default branch");
            }
            if (!step.contains("persist-credentials: false")) {
                violations.add("the checkout must declare persist-credentials: false");
            }
            return;
        }
        String[] parts = step.split("\n        run:", 2);
        String script = parts.length == 2 ? parts[1] : "";
        if (script.contains("${{")) {
            violations.add("the step [" + name + "] expands an expression in a script");
        }
        Pattern.compile("scripts/[\\w./-]+|distribution/[\\w./-]+|mvnw").matcher(script).results().map(MatchResult::group)
                .filter(launched -> !launched.equals("scripts/classify-nightly-failure.py"))
                .forEach(launched -> violations.add("the step [" + name + "] launches " + launched));
        String withoutTheRequest = script.replace(REQUEST, "");
        if (WRITING_REQUEST.matcher(withoutTheRequest).find()) {
            violations.add("the step [" + name + "] writes to GitHub beside the request for a retry");
        }
        if (script.contains(REQUEST) && !parts[0].contains("\n        if: steps.classify.outputs.decision == 'retry'")) {
            violations.add("the request for a retry must depend on the decision of the script, and on it alone");
        }
    }

    private static void expressionViolations(String workflow, List<String> violations) {
        Pattern.compile("\\$\\{\\{\\s*+((?:(?!\\s*+}}).)*+)\\s*+}}").matcher(workflow).results()
                .map(expression -> expression.group(1))
                .filter(expression -> !EXPRESSIONS.contains(expression))
                .forEach(expression -> violations.add("the workflow expands '" + expression + "': only " + EXPRESSIONS
                        + " may be, a secret or a text of the judged run may not"));
    }

    /** A top-level key and its lines, stripped. */
    private static String block(String workflow, String key) {
        StringBuilder block = new StringBuilder();
        for (String line : workflow.lines().toList()) {
            if (block.isEmpty() ? line.startsWith(key) : line.isEmpty() || Character.isWhitespace(line.charAt(0))) {
                block.append(line).append('\n');
            } else if (!block.isEmpty()) {
                break;
            }
        }
        return block.toString().strip();
    }

    /** The value of a key of the job, its lines joined by one space. */
    private static String key(String job, String key) {
        StringBuilder value = new StringBuilder();
        boolean inside = false;
        for (String line : job.lines().toList()) {
            if (line.startsWith("    " + key + ":")) {
                inside = true;
                value.append(line.substring(key.length() + 5).strip());
            } else if (inside && line.startsWith("      ")) {
                value.append(' ').append(line.strip());
            } else {
                inside = false;
            }
        }
        return value.toString().strip();
    }

    private static void assertRefused(String named, String workflow, String planted) throws IOException {
        assertNotEquals(workflow, planted, () -> "the violation was not planted: " + named);
        List<String> violations = violations(planted, read(NIGHTLY));
        assertTrue(violations.stream().anyMatch(violation -> violation.contains(named)),
                () -> "the workflow must be refused for '" + named + "', and gave " + violations);
    }

    private static String read(String relative) throws IOException {
        return WorkflowText.executableText(Files.readString(RepositoryRoot.locate().resolve(relative)));
    }
}
