package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** The same requirement text, written once as a delta and once as a current specification, reads as one statement. */
class OpenSpecDeltaAndCurrentStatementParityTest {
    private static final String REQUIREMENTS = """
            ### Requirement: Render headings
            The renderer SHALL render headings, for example:
            ```markdown
            ## Overview
            ### Requirement: Example
            #### Scenario: Example scenario
            The example is only an example.
            ```
            ~~~~
            ```
            ## Still inside
            ~~~~

            #### Scenario: Render a heading
            - **GIVEN** a document with a heading
            - **WHEN** the renderer runs
            - **THEN** the heading is rendered

            ### Requirement: Render lists
            The renderer SHALL render lists.

            #### Scenario: Render a list
            - **WHEN** the renderer runs
            - **THEN** the list is rendered
            """;

    @Test
    void theSameTextReadAsADeltaAndAsACurrentSpecificationGivesTheSameStatementsAndScenarios(
            @TempDir Path deltaWorkspace, @TempDir Path currentWorkspace) throws Exception {
        write(deltaWorkspace, "openspec/changes/render/specs/render/spec.md",
                "# Delta\n\n## ADDED Requirements\n\n" + REQUIREMENTS);
        write(currentWorkspace, "openspec/specs/render/spec.md",
                "# Render\n\n## Requirements\n\n" + REQUIREMENTS);

        var deltas = new OpenSpecRequirementDeltaReader()
                .read(deltaWorkspace, new StableTestIdentityResolver())
                .requirementDeltas();
        var current = new OpenSpecCurrentSpecificationReader()
                .read(currentWorkspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals(List.of("Render headings", "Render lists"), deltas.stream().map(delta -> delta.title()).toList());
        assertEquals(
                current.requirements().stream().map(requirement -> requirement.title()).toList(),
                deltas.stream().map(delta -> delta.title()).toList());
        assertEquals(
                current.requirements().stream().map(requirement -> requirement.statement()).toList(),
                deltas.stream().map(delta -> delta.statement().orElseThrow()).toList());
        assertEquals(
                current.scenarios().stream().map(scenario -> scenario.title()).toList(),
                deltas.stream().flatMap(delta -> delta.scenarios().stream()).map(scenario -> scenario.title()).toList());
        assertFalse(deltas.getFirst().statement().orElseThrow().isBlank());
    }

    private static void write(Path workspace, String file, String content) throws Exception {
        Path target = workspace.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(target, content);
    }

    private static final class StableTestIdentityResolver implements EntityIdentityResolver {
        private final Map<String, DomainIdentity> identities = new HashMap<>();

        @Override
        public DomainIdentity resolve(ProviderId providerId, String entityType, String externalId) {
            return identities.computeIfAbsent(
                    providerId.value() + "|" + entityType + "|" + externalId, ignored -> DomainIdentity.generate());
        }
    }
}
