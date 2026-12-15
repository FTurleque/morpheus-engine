package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The workflow cuts that the time-limit and concurrency contracts rely on, proved on fabricated workflows. */
@CoherenceCheck
class WorkflowTextTest {

    private static final String WORKFLOW = """
            name: Sample

            on:
              push:

            concurrency:
              group: sample-${{ github.ref }}
              cancel-in-progress: true

            jobs:
              bounded:
                runs-on: ubuntu-latest
                timeout-minutes: 10
                steps:
                  - run: echo bounded
              unbounded:
                runs-on: ubuntu-latest
                steps:
                  - run: echo unbounded
              stepOnly:
                runs-on: ubuntu-latest
                steps:
                  - run: echo step
                    timeout-minutes: 5
              reusable:
                uses: ./.github/workflows/other.yml
            """;

    @Test
    void theConcurrencyBlockIsTheTopLevelKeyAndItsIndentedLines() {
        String block = WorkflowText.concurrencyBlock(WORKFLOW);

        assertTrue(block.contains("group: sample-${{ github.ref }}"), block);
        assertTrue(block.contains("cancel-in-progress: true"), block);
        assertFalse(block.contains("jobs:"), block);
        assertEquals("", WorkflowText.concurrencyBlock("name: none\njobs:\n  a:\n    runs-on: x\n"));
    }

    @Test
    void everyJobIsCutAtItsKeyInTheOrderOfTheFile() {
        Map<String, String> jobs = WorkflowText.jobs(WORKFLOW);

        assertEquals(List.of("bounded", "unbounded", "stepOnly", "reusable"), List.copyOf(jobs.keySet()));
        assertTrue(jobs.get("bounded").contains("echo bounded"));
        assertFalse(jobs.get("bounded").contains("echo unbounded"));
    }

    @Test
    void aTimeLimitCountsOnlyAtTheLevelOfTheJob() {
        Map<String, String> jobs = WorkflowText.jobs(WORKFLOW);

        assertTrue(WorkflowText.declaresItsOwnTimeLimit(jobs.get("bounded")));
        assertFalse(WorkflowText.declaresItsOwnTimeLimit(jobs.get("unbounded")));
        assertFalse(WorkflowText.declaresItsOwnTimeLimit(jobs.get("stepOnly")),
                "a limit on a step does not bound the job");
    }

    @Test
    void aJobThatOnlyCallsAReusableWorkflowIsRecognised() {
        Map<String, String> jobs = WorkflowText.jobs(WORKFLOW);

        assertTrue(WorkflowText.callsAReusableWorkflow(jobs.get("reusable")));
        assertFalse(WorkflowText.callsAReusableWorkflow(jobs.get("bounded")));
    }

    @Test
    void aWorkflowWithoutAJobsSectionYieldsNoJobSoTheCallerCanRefuseIt() {
        assertEquals(Map.of(), WorkflowText.jobs("name: none\non:\n  push:\n"));
    }
}
