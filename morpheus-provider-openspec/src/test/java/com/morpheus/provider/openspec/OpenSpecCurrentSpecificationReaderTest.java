package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderProjectRoot;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

class OpenSpecCurrentSpecificationReaderTest {

    @Test
    void normalizesCurrentSpecificationRequirementsScenariosAndEvidenceFromM0Fixture() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StableTestIdentityResolver identities = new StableTestIdentityResolver();

        var content = new OpenSpecCurrentSpecificationReader().read(
                RepositoryRoot.fixture("openspec-basic"),
                projectId,
                identities);

        assertEquals(projectId, content.project().id());
        assertEquals(1, content.specifications().size());
        assertEquals(2, content.requirements().size());
        assertEquals(2, content.scenarios().size());
        assertEquals(5, content.evidence().size());
        assertTrue(content.diagnostics().isEmpty());

        var specification = content.specifications().getFirst();
        assertEquals("auth-session", specification.key());
        assertEquals("Authentication Session Specification", specification.title());
        assertEquals("Décrire le comportement courant de la session authentifiée.", specification.description().orElseThrow());
        assertEquals("openspec", specification.provenance().providerId().value());
        assertEquals("file:openspec/specs/auth-session/spec.md", specification.provenance().source().toString());

        var expiration = content.requirements().stream()
                .filter(requirement -> requirement.key().orElse("").equals("auth-session/session-expiration"))
                .findFirst()
                .orElseThrow();
        assertEquals("Session expiration", expiration.title());
        assertEquals(
                "The system SHALL expire an authenticated session after 30 minutes of inactivity.",
                expiration.statement());

        var expirationScenario = content.scenarios().stream()
                .filter(scenario -> scenario.title().equals("Expire an inactive session"))
                .findFirst()
                .orElseThrow();
        assertEquals(expiration.id(), expirationScenario.requirementId().orElseThrow());
        assertEquals(2, expirationScenario.preconditions().size());
        assertEquals("an authenticated user session", expirationScenario.preconditions().get(0));
        assertEquals("no activity has occurred for 30 minutes", expirationScenario.preconditions().get(1));
        assertEquals("the user attempts a protected action", expirationScenario.action());
        assertEquals("the system SHALL require authentication again", expirationScenario.expectedOutcome());

        content.evidence().forEach(item -> {
            assertTrue(item.range().isPresent());
            assertEquals(64, item.excerptHash().orElseThrow().length());
        });

        assertTrue(content.specifications().stream()
                .allMatch(item -> content.evidence().stream()
                        .anyMatch(evidence -> evidence.id().equals(item.provenance().evidenceId()))));
        assertTrue(content.requirements().stream()
                .allMatch(item -> content.evidence().stream()
                        .anyMatch(evidence -> evidence.id().equals(item.provenance().evidenceId()))));
        assertTrue(content.scenarios().stream()
                .allMatch(item -> content.evidence().stream()
                        .anyMatch(evidence -> evidence.id().equals(item.provenance().evidenceId()))));
    }

    @Test
    void aRequirementHeadingInsideACodeFenceIsNotARequirement(@TempDir Path workspace) throws Exception {
        writeSpecification(workspace, """
                # Auth Specification

                ## Purpose

                Authentication. A requirement is written like this:

                ```markdown
                ### Requirement: Example only
                The system SHALL be an example.
                ```

                ## Requirements

                ### Requirement: Session expiration
                The system SHALL expire inactive sessions.
                """);

        var content = new OpenSpecCurrentSpecificationReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals(List.of("Session expiration"),
                content.requirements().stream().map(requirement -> requirement.title()).toList());
    }

    @Test
    void aScenarioHeadingInsideACodeFenceIsNotAScenario(@TempDir Path workspace) throws Exception {
        writeSpecification(workspace, """
                # Auth Specification

                ## Requirements

                ### Requirement: Document scenarios
                The guide SHALL show a scenario, for example:
                ```markdown
                #### Scenario: Example
                - **WHEN** the example is read
                - **THEN** nothing is published
                ```

                #### Scenario: Show the example
                - **WHEN** a reader opens the guide
                - **THEN** the example is displayed
                """);

        var content = new OpenSpecCurrentSpecificationReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals(List.of("Show the example"),
                content.scenarios().stream().map(scenario -> scenario.title()).toList());
        assertEquals(
                "The guide SHALL show a scenario, for example: ```markdown - **WHEN** the example is read "
                        + "- **THEN** nothing is published ```",
                content.requirements().getFirst().statement());
    }

    @Test
    void aLevelTwoSectionAfterTheLastRequirementIsNotPartOfIt(@TempDir Path workspace) throws Exception {
        writeSpecification(workspace, """
                # Auth Specification

                ## Requirements

                ### Requirement: Session expiration
                The system SHALL expire inactive sessions.

                ## Notes

                Sessions were introduced in 2024.
                """);

        var content = new OpenSpecCurrentSpecificationReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals(List.of("The system SHALL expire inactive sessions."),
                content.requirements().stream().map(requirement -> requirement.statement()).toList());
    }

    private static void writeSpecification(Path workspace, String specification) throws Exception {
        Path spec = workspace.resolve("openspec/specs/auth/spec.md");
        Files.createDirectories(spec.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(spec, specification);
    }

    /**
     * The project root is the workspace this reader received, spelled by the single point.
     *
     * <p>The architecture scan holds the argument to the forms it admits and follows a named root to its bindings
     * in this reader's file, but not through a method parameter, and it reads only the source; this test holds
     * what the reader actually publishes. The workspace is handed over un-normalized on purpose.</p>
     */
    @Test
    void publishesTheWorkspaceItReceivedAsProjectRoot() {
        Path workspace = RepositoryRoot.fixture("openspec-basic");

        var content = new OpenSpecCurrentSpecificationReader().read(
                workspace.resolve("openspec").resolve(".."),
                ProjectSpecificationId.generate(),
                new StableTestIdentityResolver());

        assertEquals(ProviderProjectRoot.locator(workspace), content.project().rootLocator());
    }

    @Test
    void repeatedReadWithSameIdentityResolverPreservesMorpheusIdentities() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StableTestIdentityResolver identities = new StableTestIdentityResolver();
        OpenSpecCurrentSpecificationReader reader = new OpenSpecCurrentSpecificationReader();

        var first = reader.read(RepositoryRoot.fixture("openspec-basic"), projectId, identities);
        var second = reader.read(RepositoryRoot.fixture("openspec-basic"), projectId, identities);

        assertEquals(first.specifications().getFirst().id(), second.specifications().getFirst().id());
        assertEquals(first.requirements().getFirst().id(), second.requirements().getFirst().id());
        assertEquals(first.scenarios().getFirst().id(), second.scenarios().getFirst().id());
        assertEquals(first.evidence().getFirst().id(), second.evidence().getFirst().id());
    }

    @Test
    void differentSemanticExternalKeysProduceDifferentDomainIdentities() {
        StableTestIdentityResolver identities = new StableTestIdentityResolver();
        DomainIdentity specification = identities.resolve(
                OpenSpecSpecificationProvider.ID,
                "specification",
                "specification:auth-session");
        DomainIdentity requirement = identities.resolve(
                OpenSpecSpecificationProvider.ID,
                "requirement",
                "requirement:auth-session/session-expiration");

        assertNotEquals(specification, requirement);
        assertFalse(specification.toString().contains("auth-session"));
        assertFalse(requirement.toString().contains("session-expiration"));
    }

    @Test
    void aSectionWhoseHashesAreFollowedByATabStartsAndEndsLikeAnyOther(@TempDir Path workspace) throws Exception {
        Path specification = workspace.resolve("openspec/specs/tab/spec.md");
        Files.createDirectories(specification.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(specification, """
                # Tab

                ##\tPurpose

                Read tabs.

                ##\tRequirements

                The requirements follow.

                ### Requirement: A
                The system SHALL a.

                ##\tNotes

                Nothing here belongs to A.
                """);

        var content = new OpenSpecCurrentSpecificationReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals("Read tabs.", content.specifications().getFirst().description().orElseThrow());
        assertEquals("The system SHALL a.", content.requirements().getFirst().statement());
    }

    @Test
    void headingsSeparatedByAnyBlankOfUpstreamAreReadWithTheirTitleStripped(@TempDir Path workspace) throws Exception {
        Path specification = workspace.resolve("openspec/specs/blank/spec.md");
        Files.createDirectories(specification.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(specification, """
                # Blank

                ##  Purpose

                Read blanks.

                ##\u00A0Requirements

                ###\u00A0Requirement:\u00A0A\u00A0
                The system SHALL a.

                ####\u00A0Scenario:\u00A0First\u00A0
                - **WHEN** a runs
                - **THEN** a answers

                ##\u00A0Notes

                Nothing here belongs to A.
                """);

        var content = new OpenSpecCurrentSpecificationReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals("Read blanks.", content.specifications().getFirst().description().orElseThrow());
        assertEquals(List.of("A"), content.requirements().stream().map(r -> r.title()).toList());
        assertEquals("The system SHALL a.", content.requirements().getFirst().statement());
        assertEquals(List.of("First"), content.scenarios().stream().map(s -> s.title()).toList());
        assertEquals("a answers", content.scenarios().getFirst().expectedOutcome());
    }

    @Test
    void rejectsSpecificationSymlinkThatEscapesWorkspace(@TempDir Path temp) throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Files.createDirectories(workspace.resolve("openspec/specs/example"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Path outside = Files.writeString(temp.resolve("outside-spec.md"), "# Outside specification\n");
        Path source = workspace.resolve("openspec/specs/example/spec.md");
        try {
            Files.createSymbolicLink(source, outside);
        } catch (UnsupportedOperationException | java.io.IOException | SecurityException unsupported) {
            abort("symbolic links cannot be created in this environment");
        }

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> new OpenSpecCurrentSpecificationReader().read(
                        workspace,
                        ProjectSpecificationId.generate(),
                        new StableTestIdentityResolver()));
        assertTrue(refused.getMessage().startsWith("OpenSpec traversal refuses symbolic link: "), refused.getMessage());
        assertTrue(refused.getMessage().endsWith("spec.md"), refused.getMessage());
    }

    private static final class StableTestIdentityResolver implements EntityIdentityResolver {
        private final Map<String, DomainIdentity> identities = new HashMap<>();

        @Override
        public DomainIdentity resolve(ProviderId providerId, String entityType, String externalId) {
            String key = providerId.value() + "|" + entityType + "|" + externalId;
            return identities.computeIfAbsent(key, ignored -> DomainIdentity.generate());
        }
    }
}
