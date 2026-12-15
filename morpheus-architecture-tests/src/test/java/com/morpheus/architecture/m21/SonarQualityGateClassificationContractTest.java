package com.morpheus.architecture.m21;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.TextOrder;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@CoherenceCheck
class SonarQualityGateClassificationContractTest {
    private static final Pattern SCANNER_HOST = Pattern.compile("-Dsonar\\.host\\.url=(\\S+)");
    private static final Pattern CLASSIFIER_HOST = Pattern.compile("(?m)^sonar_host=\"([^\"]+)\"$");

    @Test
    void trustedMainSonarJobDistinguishesARealGateFailureFromNotComputed() throws IOException {
        Path root = RepositoryRoot.locate();
        String workflow = Files.readString(root.resolve(".github/workflows/ci.yml"));
        String classifier = Files.readString(root.resolve("scripts/classify-sonar-quality-gate.sh"));

        assertTrue(workflow.contains("id: sonar_scan"),
                "The scanner outcome must be available to the explicit classifier step");
        assertTrue(workflow.contains("continue-on-error: true"),
                "The scanner's generic non-zero status must not pre-empt explicit gate classification");
        assertTrue(workflow.contains("if: steps.sonar_scan.outcome == 'failure'"));
        assertTrue(workflow.contains("bash ./scripts/classify-sonar-quality-gate.sh"));
        assertTrue(workflow.contains("-Dsonar.qualitygate.wait=true"),
                "The scanner must still request a quality-gate verdict rather than becoming upload-only");

        assertTrue(classifier.contains("report-task.txt"),
                "Classification must be tied to the analysis produced by this scanner invocation");
        assertTrue(classifier.contains("ceTaskUrl"));
        assertTrue(classifier.contains("analysisId"));
        assertTrue(classifier.contains("qualitygates/project_status?analysisId="));
        assertTrue(classifier.contains("ERROR)"),
                "A genuinely failed Sonar quality gate must still fail the trusted-main job");
        assertTrue(classifier.contains("NONE)"),
                "Sonar's indeterminate/not-computed state must be handled explicitly");
        assertTrue(classifier.contains("refusing to hide a technical scanner failure"),
                "Scanner failures before an analysis is created must remain fail-closed");
    }

    /**
     * The classifier sends the durable token to the addresses a file written during the build names, so it reads that
     * file at the one path the scanner writes for the root module and refuses, before any request, an address that is
     * not under the host the scanner was told to use. The host is written in the script once and equals the one
     * {@code ci.yml} passes to the scanner, so a change of host is made in both places or fails here. Removing the
     * comparison of {@code ceTaskUrl} and putting the search of the workspace back were planted in the script: this
     * test failed naming the script each time, and passed once restored. {@code scripts/tests} runs the script itself
     * against a recording {@code curl} and proves that no request leaves for a refused host.
     */
    @Test
    void theClassifierReadsTheRootReportAndSendsTheTokenOnlyToTheConfiguredHost() throws IOException {
        Path root = RepositoryRoot.locate();
        String workflow = Files.readString(root.resolve(".github/workflows/ci.yml"));
        String classifier = Files.readString(root.resolve("scripts/classify-sonar-quality-gate.sh"));

        Matcher scannerHost = SCANNER_HOST.matcher(workflow);
        assertTrue(scannerHost.find(), "ci.yml must pass -Dsonar.host.url to the scanner");
        Matcher classifierHost = CLASSIFIER_HOST.matcher(classifier);
        assertTrue(classifierHost.find(), "scripts/classify-sonar-quality-gate.sh must declare the host it sends "
                + "SONAR_TOKEN to as sonar_host=\"...\"");
        assertEquals(scannerHost.group(1), classifierHost.group(1), "the host of the classifier must equal "
                + "-Dsonar.host.url of the scanner in ci.yml");

        assertTrue(classifier.contains("report_task=\"$workspace/target/sonar/report-task.txt\""),
                "scripts/classify-sonar-quality-gate.sh must read report-task.txt at the exact path of the root "
                        + "module, not the first file of that name found under the workspace");
        assertFalse(classifier.contains("find \"$workspace\""),
                "scripts/classify-sonar-quality-gate.sh must not search the workspace for the report: a file written "
                        + "during the build would choose where the token goes");
        assertTrue(classifier.contains("\"$ce_task_url\" != \"${sonar_host}/\"*"),
                "scripts/classify-sonar-quality-gate.sh must refuse a ceTaskUrl outside the configured host");
        assertTrue(classifier.contains("\"$server_url\" != \"$sonar_host\"")
                        && classifier.contains("\"$server_url\" != \"${sonar_host}/\"*"),
                "scripts/classify-sonar-quality-gate.sh must refuse a serverUrl outside the configured host");
        TextOrder.assertBefore("scripts/classify-sonar-quality-gate.sh", classifier,
                "\"$ce_task_url\" != \"${sonar_host}/\"*", "sonar_get()",
                "the host check must come before the first request");
    }

    /**
     * Only {@code main} is analysed, and it names no branch, so a refusal to read its quality gate -- which would
     * mean the token lost its rights -- is an error that names its status. No verdict is ever reported as unknown
     * because of the branch it was read for.
     */
    @Test
    void anUnreadableGateIsAnErrorBecauseOnlyMainIsAnalysed() throws IOException {
        Path root = RepositoryRoot.locate();
        String classifier = Files.readString(root.resolve("scripts/classify-sonar-quality-gate.sh"));

        assertFalse(classifier.contains("UNREADABLE_OFF_MAIN"),
                "no branch other than main is analysed, so no refusal to read a gate may become an unknown verdict");
        assertFalse(classifier.contains("SONAR_BRANCH_NAME"),
                "the classifier must not depend on a branch name that no workflow passes");
        assertTrue(classifier.contains("(HTTP ${gate_http})"),
                "every refusal to read the gate must stay an error that names its status");

        try (var workflows = Files.list(root.resolve(".github/workflows"))) {
            for (Path workflow : workflows.filter(path -> path.toString().endsWith(".yml")).sorted().toList()) {
                assertFalse(Files.readString(workflow).contains("SONAR_BRANCH_NAME"),
                        workflow.getFileName() + " names a SonarQube Cloud branch, but only main is analysed");
            }
        }
    }
}
