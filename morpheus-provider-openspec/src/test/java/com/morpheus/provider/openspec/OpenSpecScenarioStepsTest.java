package com.morpheus.provider.openspec;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenSpecScenarioStepsTest {

    @Test
    void anAndBeforeTheActionIsAPreconditionAndAnAndAfterEachSectionJoinsIt() {
        OpenSpecScenarioSteps steps = OpenSpecScenarioSteps.read(List.of(
                "#### Scenario: Login",
                "- **GIVEN** a registered user",
                "- **AND** a verified email",
                "- **WHEN** the user signs in",
                "- **AND** the password is right",
                "- **THEN** a session opens",
                "- **AND** the login is audited"), 1, 7);

        assertEquals(List.of("a registered user", "a verified email"), steps.preconditions());
        assertEquals("the user signs in AND the password is right", steps.action());
        assertEquals("a session opens AND the login is audited", steps.expectedOutcome());
        assertTrue(steps.statesAnActionAndAnOutcome());
    }

    @Test
    void aLineThatIsNotAStepIsIgnoredAndTheKeywordIsReadWhateverItsCase() {
        OpenSpecScenarioSteps steps = OpenSpecScenarioSteps.read(List.of(
                "Free text between steps.",
                "  - **when** the reader runs  ",
                "- **WHEN**missing space is not a step",
                "- **Then** it answers"), 0, 4);

        assertEquals(List.of(), steps.preconditions());
        assertEquals("the reader runs", steps.action());
        assertEquals("it answers", steps.expectedOutcome());
    }

    @Test
    void aScenarioWithoutAnActionOrWithoutAnOutcomeDoesNotStateBoth() {
        assertFalse(OpenSpecScenarioSteps.read(List.of("- **WHEN** it runs"), 0, 1).statesAnActionAndAnOutcome());
        assertFalse(OpenSpecScenarioSteps.read(List.of("- **THEN** it answers"), 0, 1).statesAnActionAndAnOutcome());
    }

    @Test
    void onlyTheLinesOfTheRangeAreRead() {
        OpenSpecScenarioSteps steps = OpenSpecScenarioSteps.read(List.of(
                "- **WHEN** before",
                "- **WHEN** inside",
                "- **THEN** inside too",
                "- **THEN** after"), 1, 3);

        assertEquals("inside", steps.action());
        assertEquals("inside too", steps.expectedOutcome());
    }
}
