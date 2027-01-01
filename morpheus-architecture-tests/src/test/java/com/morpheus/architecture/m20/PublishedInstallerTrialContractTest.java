package com.morpheus.architecture.m20;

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
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The trial of a release installs the installer GitHub published, under both PowerShells, and cannot hide a failure.
 *
 * <p>Intent: the only proof that the bytes a user downloads can be installed is a green run of this workflow. A workflow
 * that built its own installer, lost an interpreter, or went green on a refusal would still be named by the
 * qualification record. The target is a {@code .yml} file, which no bytecode rule sees.</p>
 */
@CoherenceCheck
class PublishedInstallerTrialContractTest {

    private static final String TRIAL = ".github/workflows/published-installer-trial.yml";
    private static final String JOB = "trial";
    private static final String COMMAND = "./scripts/verify-published-windows-installer.ps1"
            + " -Tag $env:TAG -ExpectedEdition $env:EXPECTED_EDITION";
    private static final String TRY_STEP = """
            Try the published installer
                    env:
                      GH_TOKEN: ${{ github.token }}
                      TAG: ${{ inputs.tag }}
                      EXPECTED_EDITION: ${{ matrix.edition }}
                    run:\s""" + COMMAND + "\n";
    private static final String INTERPRETERS = """
                    include:
                      - edition: Core
                        shell: pwsh
                      - edition: Desktop
                        shell: powershell
                defaults:
                  run:
                    shell: ${{ matrix.shell }}
            """;

    @Test
    void theTrialRunsThePublishedInstallerUnderBothPowerShells() throws IOException {
        assertEquals(List.of(), violations(workflow()));
    }

    @Test
    void aTrialThatBuildsLosesAnInterpreterOrMasksAFailureIsRefused() throws IOException {
        String workflow = workflow();
        String upload = "      - name: Keep the record";
        Map<String, String> planted = new TreeMap<>(Map.of(
                "builds an installer", workflow.replace(upload,
                        "      - run: ./distribution/build-release.ps1 -Version 1.2.6\n\n" + upload),
                "sets up a build", workflow.replace(upload,
                        "      - uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0\n\n" + upload),
                "both PowerShells", workflow.replace("          - edition: Desktop\n            shell: powershell\n", ""),
                "continue-on-error", workflow.replace("    timeout-minutes:", "    continue-on-error: true\n    timeout-minutes:"),
                "a condition", workflow.replace("    runs-on:", "    if: github.actor == 'someone'\n    runs-on:"),
                "on demand only", workflow.replace("  workflow_dispatch:\n", "  push:\n  workflow_dispatch:\n"),
                "permissions", workflow.replace("  contents: read\n", "  contents: write\n"),
                "always()", workflow.replace("        if: always()\n", ""),
                "windows-latest", workflow.replace("runs-on: windows-latest", "runs-on: self-hosted"),
                "persist-credentials", workflow.replace("          persist-credentials: false\n", "")));
        planted.putAll(Map.of(
                "secrets.", workflow.replace("GH_TOKEN: ${{ github.token }}", "GH_TOKEN: ${{ secrets.TOKEN }}"),
                "expands an expression", workflow.replace("-Tag $env:TAG", "-Tag ${{ inputs.tag }}"),
                "the trial step", workflow.replace(COMMAND, COMMAND + " -ProfileRoot $env:RUNNER_TEMP"),
                "fetch-depth", workflow.replace("          fetch-depth: 0\n", "")));
        planted.putAll(Map.of(
                "the trial step must be", workflow.replace(COMMAND, "try { " + COMMAND + " } catch { }"),
                "both PowerShells, each", workflow.replace("            shell: pwsh\n", "            shell: powershell\n")));
        planted.forEach((named, text) -> {
            assertNotEquals(workflow, text, () -> "the violation was not planted: " + named);
            List<String> violations = violations(text);
            assertTrue(violations.stream().anyMatch(violation -> violation.contains(named)),
                    () -> "the workflow must be refused for '" + named + "', and gave " + violations);
        });
    }

    private static List<String> violations(String workflow) {
        String text = WorkflowText.executableText(workflow);
        Map<String, String> jobs = WorkflowText.jobs(text);
        String job = jobs.getOrDefault(JOB, "");
        String header = text.substring(0, Math.max(0, text.indexOf("\njobs:")));
        List<String> violations = new ArrayList<>();
        require(violations, jobs.keySet().equals(Set.of(JOB)), "the workflow must hold the job " + JOB + " alone: "
                + jobs.keySet());
        require(violations, header.contains("\non:\n  workflow_dispatch:\n    inputs:\n      tag:\n")
                        && Pattern.compile("(?m)^ {2}\\w+:").matcher(section(header, "on:")).results().count() == 1,
                "the trial runs on demand only, with a tag: a release published by its workflow triggers no other one");
        require(violations, section(header, "permissions:").equals("  contents: read\n  attestations: read\n")
                && !job.contains("permissions:"), "the permissions must be contents: read and attestations: read");
        require(violations, job.contains("\n    runs-on: windows-latest\n"),
                "the trial must run on windows-latest, a machine that never had MORPHEUS");
        require(violations, job.contains(INTERPRETERS),
                "the trial must run under both PowerShells, each on a machine of its own");
        require(violations, !text.contains("continue-on-error"), "continue-on-error would hide a refused installer");
        require(violations, !text.contains("secrets."), "the trial needs no secret: secrets. is not read");
        require(violations, Pattern.compile("(?m)^\\s+(?:- )?if:").matcher(job).results().count() <= 1,
                "a condition can switch the trial off");
        require(violations, !Pattern.compile("build-(?:release|installer|portable)|mvnw|jpackage|iscc", Pattern.CASE_INSENSITIVE)
                .matcher(job).find(), "the trial builds an installer instead of trying the published one");
        require(violations, !job.contains("actions/setup-java@"),
                "the trial sets up a build: the installer must serve without a Java of the machine");
        require(violations, Pattern.compile("(?m)^\\s+(?:- )?run:.*$").matcher(job).results()
                        .noneMatch(run -> run.group().contains("${{")),
                "a run: block expands an expression: the tag must pass through env:");
        List<String> steps = List.of(job.split("\n      - "));
        require(violations, steps.stream().map(step -> step.stripTrailing() + "\n").filter(("name: " + TRY_STEP)::equals).count() == 1
                        && Pattern.compile("(?m)^\\s+(?:- )?run: ").matcher(job).results().count() == 1,
                "the trial step must be the only one to run a command, and exactly: " + COMMAND);
        require(violations, steps.stream().anyMatch(step -> step.contains("uses: actions/checkout@")
                && step.contains("\n          fetch-depth: 0")), "the checkout must declare fetch-depth: 0, or the tag is missing");
        require(violations, steps.stream().anyMatch(step -> step.contains("uses: actions/checkout@")
                && step.contains("\n          persist-credentials: false")), "the checkout must declare persist-credentials: false");
        require(violations, steps.stream().anyMatch(step -> step.contains("uses: actions/upload-artifact@")
                        && step.contains("\n        if: always()\n")
                        && step.contains("\n          path: validation-output/published-installer-trial/\n")
                        && step.contains("\n          if-no-files-found: error\n")),
                "the record must be uploaded with if: always(), and its absence must fail");
        return violations;
    }

    private static void require(List<String> violations, boolean held, String violation) {
        if (!held) {
            violations.add(violation);
        }
    }

    /** The lines of a top-level block, its key excluded. */
    private static String section(String header, String key) {
        StringBuilder lines = new StringBuilder();
        boolean inside = false;
        for (String line : header.lines().toList()) {
            if (inside && !line.isBlank() && !line.startsWith(" ")) {
                break;
            }
            if (inside && !line.isBlank()) {
                lines.append(line).append('\n');
            }
            inside |= line.equals(key);
        }
        return lines.toString();
    }

    private static String workflow() throws IOException {
        return Files.readString(RepositoryRoot.locate().resolve(TRIAL)).replace("\r\n", "\n");
    }
}
