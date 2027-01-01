package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.identity.IdentityContinuityException;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.read.ProviderProjectRoot;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenSpecSpecificationContentReaderTest {

    @Test
    void basicFixtureReportsAllImplementedM2CategoriesAsRead() {
        var result = new OpenSpecSpecificationContentReader().read(
                request(RepositoryRoot.fixture("openspec-basic"), EnumSet.of(
                        ReadCategory.CURRENT_SPECIFICATIONS,
                        ReadCategory.REQUIREMENTS,
                        ReadCategory.SCENARIOS,
                        ReadCategory.CHANGES,
                        ReadCategory.REQUIREMENT_DELTAS,
                        ReadCategory.CONSTRAINTS,
                        ReadCategory.DESIGN_DECISIONS,
                        ReadCategory.IMPLEMENTATION_TASKS)),
                new StableTestIdentityResolver());

        assertTrue(result.content().isPresent());
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.REQUIREMENTS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.SCENARIOS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CHANGES));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.REQUIREMENT_DELTAS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CONSTRAINTS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.DESIGN_DECISIONS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.IMPLEMENTATION_TASKS));

        assertEquals(1, count(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(2, count(result, ReadCategory.REQUIREMENTS));
        assertEquals(2, count(result, ReadCategory.SCENARIOS));
        assertEquals(2, count(result, ReadCategory.CHANGES), "one active change and one archived");
        assertEquals(3, count(result, ReadCategory.REQUIREMENT_DELTAS));
        assertEquals(2, count(result, ReadCategory.CONSTRAINTS));
        assertEquals(2, count(result, ReadCategory.DESIGN_DECISIONS));
        assertEquals(9, count(result, ReadCategory.IMPLEMENTATION_TASKS));
        assertTrue(result.diagnostics().isEmpty());
    }

    /**
     * A workspace written by the OpenSpec CLI's own {@code spec-driven} templates (see the fixture's README for the
     * CLI version): {@code # Proposal}, {@code ## Why}, a current specification written by {@code openspec archive}.
     * The probe declares this schema supported, so the reader has to read what the tool produces.
     */
    @Test
    void aWorkspaceProducedByTheOpenSpecCliIsRead() {
        var result = new OpenSpecSpecificationContentReader().read(
                request(RepositoryRoot.fixture("openspec-upstream-cli"), EnumSet.of(
                        ReadCategory.CURRENT_SPECIFICATIONS,
                        ReadCategory.REQUIREMENTS,
                        ReadCategory.SCENARIOS,
                        ReadCategory.CHANGES,
                        ReadCategory.REQUIREMENT_DELTAS,
                        ReadCategory.CONSTRAINTS,
                        ReadCategory.DESIGN_DECISIONS,
                        ReadCategory.IMPLEMENTATION_TASKS)),
                new StableTestIdentityResolver());

        assertEquals(List.of(), result.diagnostics());
        // The CLI templates have no constraints section and write design decisions as free text: those two
        // categories have no source in this dialect, which ABSENT states, rather than FAILED or an invented READ.
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.REQUIREMENTS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.SCENARIOS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CHANGES));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.REQUIREMENT_DELTAS));
        assertEquals(ReadCategoryStatus.ABSENT, status(result, ReadCategory.CONSTRAINTS));
        assertEquals(ReadCategoryStatus.ABSENT, status(result, ReadCategory.DESIGN_DECISIONS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.IMPLEMENTATION_TASKS));
        assertEquals(1, count(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(1, count(result, ReadCategory.REQUIREMENTS));
        assertEquals(1, count(result, ReadCategory.SCENARIOS));
        assertEquals(2, count(result, ReadCategory.CHANGES), "one active change and one archived");
        assertEquals(2, count(result, ReadCategory.REQUIREMENT_DELTAS));
        assertEquals(5, count(result, ReadCategory.IMPLEMENTATION_TASKS));
    }

    @Test
    void aRequirementDuplicatedInADeltaFailsItsCategoryAndNamesTheFileWithoutThrowing(@TempDir Path workspace)
            throws Exception {
        writeWorkspaceFile(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        writeWorkspaceFile(workspace, "openspec/changes/c/proposal.md", """
                # Proposal: Remember me

                ## Intent

                Let the user stay authenticated.
                """);
        writeWorkspaceFile(workspace, "openspec/changes/c/specs/auth/spec.md", """
                # Spec Delta

                ## ADDED Requirements

                ### Requirement: Remember me
                The system SHALL remember the user.

                ### Requirement: Remember me
                The system SHALL remember the user again.
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.REQUIREMENT_DELTAS)), new StableTestIdentityResolver());

        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.REQUIREMENT_DELTAS));
        Diagnostic failure = result.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == DiagnosticCode.INVALID_SOURCE)
                .findFirst()
                .orElseThrow();
        assertEquals("openspec/changes/c/specs/auth/spec.md", failure.source().orElseThrow().toString());
    }

    @Test
    void aScenarioDuplicatedInADeltaFailsItsCategoryAndNamesTheFile(@TempDir Path workspace) throws Exception {
        writeWorkspaceFile(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        writeWorkspaceFile(workspace, "openspec/changes/c/proposal.md", """
                # Proposal: Remember me

                ## Intent

                Let the user stay authenticated.
                """);
        writeWorkspaceFile(workspace, "openspec/changes/c/specs/auth/spec.md", """
                # Spec Delta

                ## ADDED Requirements

                ### Requirement: Remember me
                The system SHALL remember the user.

                #### Scenario: Opt in
                - **WHEN** the user selects remember-me
                - **THEN** the session SHALL persist

                #### Scenario: Opt in
                - **WHEN** the user selects remember-me again
                - **THEN** the session SHALL persist again
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.REQUIREMENT_DELTAS)), new StableTestIdentityResolver());

        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.REQUIREMENT_DELTAS));
        assertEquals("openspec/changes/c/specs/auth/spec.md", invalidSource(result).source().orElseThrow().toString());
    }

    @Test
    void oneMalformedChangeNamesItsProposalAndLeavesTheValidChangeReadAsPartial(@TempDir Path workspace)
            throws Exception {
        writeWorkspaceFile(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        writeWorkspaceFile(workspace, "openspec/changes/broken/proposal.md", """
                # Proposal: Broken

                ## Scope

                - nothing
                """);
        writeWorkspaceFile(workspace, "openspec/changes/broken/tasks.md", "- [ ] 1.1 Lost task\n");
        writeWorkspaceFile(workspace, "openspec/changes/broken/specs/auth/spec.md", """
                # Spec Delta

                ## ADDED Requirements

                ### Requirement: Orphan
                The system SHALL never publish a delta of a change it did not read.
                """);
        writeWorkspaceFile(workspace, "openspec/changes/valid/proposal.md", """
                # Proposal: Remember me

                ## Intent

                Let the user stay authenticated.
                """);
        writeWorkspaceFile(workspace, "openspec/changes/valid/tasks.md", "- [ ] 1.1 Add the flag\n");
        writeWorkspaceFile(workspace, "openspec/changes/valid/specs/auth/spec.md", """
                # Spec Delta

                ## ADDED Requirements

                ### Requirement: Remember me
                The system SHALL remember the user.
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(
                        ReadCategory.CHANGES,
                        ReadCategory.REQUIREMENT_DELTAS,
                        ReadCategory.CONSTRAINTS,
                        ReadCategory.IMPLEMENTATION_TASKS)),
                new StableTestIdentityResolver());

        Diagnostic failure = singleInvalidSource(result);
        assertEquals(Optional.of("openspec/changes/broken/proposal.md"), failure.source());
        assertEquals("changes", failure.details().get("group"));
        assertNamesNoServerLocation(failure);
        assertEquals(ReadCategoryStatus.PARTIAL, status(result, ReadCategory.CHANGES));
        assertEquals(1, count(result, ReadCategory.CHANGES));
        assertEquals(ReadCategoryStatus.PARTIAL, status(result, ReadCategory.IMPLEMENTATION_TASKS));
        assertEquals(1, count(result, ReadCategory.IMPLEMENTATION_TASKS));
        // The rejected change may have held constraints: its silence is not an absence.
        assertEquals(ReadCategoryStatus.PARTIAL, status(result, ReadCategory.CONSTRAINTS));
        assertEquals(0, count(result, ReadCategory.CONSTRAINTS));
        assertEquals(ReadCategoryStatus.PARTIAL, status(result, ReadCategory.REQUIREMENT_DELTAS));
        assertEquals(1, count(result, ReadCategory.REQUIREMENT_DELTAS));
        var content = result.content().orElseThrow();
        assertEquals(List.of("Remember me"), content.changes().stream().map(change -> change.title()).toList());
        assertEquals(List.of("1.1 Add the flag"), content.tasks().stream().map(task -> task.title()).toList());
        assertTrue(content.evidence().stream().noneMatch(item -> item.source().toString().contains("broken")),
                content.evidence().toString());
    }

    @Test
    void whenEveryChangeIsMalformedTheChangeCategoriesFail(@TempDir Path workspace) throws Exception {
        writeChange(workspace, "# Proposal: Missing intent\n\n## Scope\n\n- nothing\n", null, null);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CHANGES, ReadCategory.IMPLEMENTATION_TASKS)),
                new StableTestIdentityResolver());

        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CHANGES));
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.IMPLEMENTATION_TASKS));
    }

    @Test
    void aRequirementDuplicatedInACurrentSpecificationFailsAndNamesTheFile(@TempDir Path workspace) throws Exception {
        writeWorkspaceFile(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        writeWorkspaceFile(workspace, "openspec/specs/auth/spec.md", """
                # Auth Specification

                ## Requirements

                ### Requirement: Session expiration
                The system SHALL expire inactive sessions.

                ### Requirement: Session expiration
                The system SHALL expire inactive sessions again.
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CURRENT_SPECIFICATIONS, ReadCategory.REQUIREMENTS)),
                new StableTestIdentityResolver());

        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.REQUIREMENTS));
        assertEquals("openspec/specs/auth/spec.md", invalidSource(result).source().orElseThrow().toString());
    }

    private static Diagnostic invalidSource(ProviderReadResult result) {
        return result.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == DiagnosticCode.INVALID_SOURCE)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void aByteOrderMarkBeforeTheSchemaIsAccepted(@TempDir Path workspace) throws Exception {
        writeWorkspaceFile(workspace, "openspec/config.yaml", "\uFEFFschema: spec-driven\n");

        var probe = new OpenSpecSpecificationProvider().probe(workspace);

        assertEquals(ProviderProbeStatus.SUPPORTED, probe.status());
        assertEquals(Optional.of("spec-driven"), probe.schema());
    }

    @Test
    void aByteOrderMarkBeforeASpecificationTitleIsAccepted(@TempDir Path workspace) throws Exception {
        writeWorkspaceFile(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        writeWorkspaceFile(workspace, "openspec/specs/auth/spec.md", """
                \uFEFF# Auth Specification

                ## Purpose

                Authentication.

                ## Requirements

                ### Requirement: Session expiration
                The system SHALL expire inactive sessions.

                #### Scenario: Expire
                - **WHEN** a session is inactive for 30 minutes
                - **THEN** it SHALL require authentication again
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CURRENT_SPECIFICATIONS, ReadCategory.REQUIREMENTS)),
                new StableTestIdentityResolver());

        assertEquals(List.of(), result.diagnostics());
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(1, count(result, ReadCategory.REQUIREMENTS));
    }

    private static void writeWorkspaceFile(Path workspace, String relative, String content) throws Exception {
        Path file = workspace.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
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

        var content = new OpenSpecSpecificationContentReader().read(
                ProviderReadRequest.all(workspace.resolve("openspec").resolve(".."), ProjectSpecificationId.generate()),
                new StableTestIdentityResolver())
                .content()
                .orElseThrow();

        assertEquals(ProviderProjectRoot.locator(workspace), content.project().rootLocator());
    }

    @Test
    void partialFixtureKeepsReadableRequirementsAndMarksScenariosPartial() {
        var result = new OpenSpecSpecificationContentReader().read(
                request(RepositoryRoot.fixture("openspec-partial"), EnumSet.of(
                        ReadCategory.CURRENT_SPECIFICATIONS,
                        ReadCategory.REQUIREMENTS,
                        ReadCategory.SCENARIOS,
                        ReadCategory.CHANGES)),
                new StableTestIdentityResolver());

        var content = result.content().orElseThrow();
        assertEquals(1, content.specifications().size());
        assertEquals(2, content.requirements().size());
        assertEquals(1, content.scenarios().size());

        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.REQUIREMENTS));
        assertEquals(ReadCategoryStatus.PARTIAL, status(result, ReadCategory.SCENARIOS));
        assertEquals(ReadCategoryStatus.ABSENT, status(result, ReadCategory.CHANGES));
        assertTrue(result.diagnostics().stream().anyMatch(diagnostic -> diagnostic.code() == DiagnosticCode.PARTIAL_INGESTION));
        assertFalse(result.diagnostics().stream().anyMatch(diagnostic -> diagnostic.code() == DiagnosticCode.INVALID_SOURCE));
    }

    @Test
    void unsupportedSemanticCategoriesAreExplicitAndScenarioIsNeverAcceptanceCriterion() {
        var result = new OpenSpecSpecificationContentReader().read(
                request(RepositoryRoot.fixture("openspec-basic"), EnumSet.of(
                        ReadCategory.SCENARIOS,
                        ReadCategory.ACCEPTANCE_CRITERIA,
                        ReadCategory.EXTERNAL_REFERENCES,
                        ReadCategory.ARCHIVES)),
                new StableTestIdentityResolver());

        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.SCENARIOS));
        assertEquals(ReadCategoryStatus.UNSUPPORTED, status(result, ReadCategory.ACCEPTANCE_CRITERIA));
        assertEquals(ReadCategoryStatus.UNSUPPORTED, status(result, ReadCategory.EXTERNAL_REFERENCES));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.ARCHIVES));
        assertEquals(2, result.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == DiagnosticCode.OPTIONAL_CAPABILITY_UNAVAILABLE)
                .count());
    }

    @Test
    void malformedCurrentSourceFailsRequestedCurrentCategoriesWithoutThrowing(@TempDir Path workspace) throws Exception {
        Path spec = workspace.resolve("openspec/specs/demo/spec.md");
        Files.createDirectories(spec.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(spec, """
                # Broken Specification

                ## Requirements

                ### Requirement: Broken scenario
                The system SHALL expose an invalid scenario for this test.

                #### Scenario: Missing then
                - **WHEN** reading the source
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(
                        ReadCategory.CURRENT_SPECIFICATIONS,
                        ReadCategory.REQUIREMENTS,
                        ReadCategory.SCENARIOS)),
                new StableTestIdentityResolver());

        assertTrue(result.content().isPresent());
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.REQUIREMENTS));
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.SCENARIOS));
        assertTrue(result.diagnostics().stream().anyMatch(diagnostic -> diagnostic.code() == DiagnosticCode.INVALID_SOURCE));
        assertFalse(result.diagnostics().stream().anyMatch(diagnostic -> diagnostic.code() == DiagnosticCode.PARTIAL_INGESTION));
    }

    @Test
    void aFileWithoutTitleIsNamedRelativeToTheWorkspaceAndItsCauseIsReported(@TempDir Path workspace) throws Exception {
        writeValidSpecification(workspace, "alpha");
        writeValidSpecification(workspace, "beta");
        Path broken = workspace.resolve("openspec/specs/broken/spec.md");
        Files.createDirectories(broken.getParent());
        Files.writeString(broken, """
                ## Requirements

                ### Requirement: Untitled
                The system SHALL reject a specification without a title.
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CURRENT_SPECIFICATIONS, ReadCategory.REQUIREMENTS)),
                new StableTestIdentityResolver());

        Diagnostic failure = singleInvalidSource(result);
        assertEquals(Optional.of("openspec/specs/broken/spec.md"), failure.source());
        assertTrue(failure.message().contains("openspec/specs/broken/spec.md"), failure.message());
        assertTrue(failure.message().contains("has no title"), failure.message());
        assertEquals("IllegalArgumentException", failure.details().get("exception"));
        assertNamesNoServerLocation(failure);
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(0, result.content().orElseThrow().specifications().size(),
                "a failed group publishes nothing, so the two valid files read before it are not partially kept");
    }

    @Test
    void aPlatformFailureNamingAnAbsolutePathIsAttributedWithoutRelayingThatPath(@TempDir Path workspace)
            throws Exception {
        writeValidSpecification(workspace, "alpha");
        String absolute = workspace.resolve("openspec/specs/alpha/spec.md").toAbsolutePath().toString();
        EntityIdentityResolver failing = (providerId, entityType, externalId) -> {
            throw new UncheckedIOException(new NoSuchFileException(absolute));
        };

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CURRENT_SPECIFICATIONS)),
                failing);

        Diagnostic failure = singleInvalidSource(result);
        assertEquals(Optional.of("openspec/specs/alpha/spec.md"), failure.source());
        assertTrue(failure.message().contains("openspec/specs/alpha/spec.md"), failure.message());
        assertTrue(failure.message().contains("UncheckedIOException"), failure.message());
        assertFalse(failure.message().contains(absolute), failure.message());
        assertEquals("UncheckedIOException", failure.details().get("exception"));
        assertNamesNoServerLocation(failure);
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
    }

    @Test
    void aFailureThatIsNotTheFilesLeavesTheReadUnchangedAndFailsNoCategory() {
        RuntimeException defect = new ArithmeticException("integer overflow");
        RuntimeException collaborator = new RuntimeException("identity store unavailable");
        for (RuntimeException failure : List.of(defect, collaborator)) {
            EntityIdentityResolver failing = (providerId, entityType, externalId) -> {
                throw failure;
            };
            for (Set<ReadCategory> categories : List.of(
                    EnumSet.of(ReadCategory.CURRENT_SPECIFICATIONS),
                    EnumSet.of(ReadCategory.CHANGES),
                    EnumSet.of(ReadCategory.REQUIREMENT_DELTAS))) {
                assertSame(failure, assertThrows(RuntimeException.class, () -> new OpenSpecSpecificationContentReader()
                        .read(request(RepositoryRoot.fixture("openspec-basic"), categories), failing)), categories.toString());
            }
        }
    }

    /** An identity refusal comes from the store of identities, whatever file was being read when it was raised. */
    @Test
    void aRefusalOfTheIdentityStoreAccusesNoFileOfTheWorkspace() {
        for (RuntimeException refusal : List.of(
                new IdentityCollisionException("one key, two identities"),
                new IdentityContinuityException("no declared rename"))) {
            EntityIdentityResolver refusing = (providerId, entityType, externalId) -> {
                throw refusal;
            };
            for (Set<ReadCategory> categories : List.of(
                    EnumSet.of(ReadCategory.CURRENT_SPECIFICATIONS),
                    EnumSet.of(ReadCategory.CHANGES),
                    EnumSet.of(ReadCategory.REQUIREMENT_DELTAS))) {
                OpenSpecSpecificationContentReader reader = new OpenSpecSpecificationContentReader();
                var request = request(RepositoryRoot.fixture("openspec-basic"), categories);
                assertSame(refusal, assertThrows(RuntimeException.class, () -> reader.read(request, refusing)),
                        categories.toString());
            }
        }
    }

    @Test
    void aRefusedReadKeepsItsCauseAndNamesTheFileWithForwardSlashesOnEveryPlatform(@TempDir Path workspace)
            throws Exception {
        writeValidSpecification(workspace, "alpha");
        Files.write(workspace.resolve("openspec/specs/alpha/spec.md"), new byte[] {'#', ' ', (byte) 0xC3, (byte) 0x28});

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CURRENT_SPECIFICATIONS)),
                new StableTestIdentityResolver());

        Diagnostic failure = singleInvalidSource(result);
        assertEquals(Optional.of("openspec/specs/alpha/spec.md"), failure.source());
        assertTrue(failure.message().contains(
                "openspec/specs/alpha/spec.md: workspace file is not valid UTF-8: openspec/specs/alpha/spec.md"),
                failure.message());
        assertNamesNoServerLocation(failure);
    }

    @Test
    void aProposalWithoutIntentIsNamedAsTheFileAtFault(@TempDir Path workspace) throws Exception {
        writeChange(workspace, "# Proposal: Missing intent\n\n## Scope\n\n- nothing\n", null, null);

        Diagnostic failure = singleInvalidSource(new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CHANGES)), new StableTestIdentityResolver()));

        assertEquals(Optional.of("openspec/changes/demo/proposal.md"), failure.source());
        assertTrue(failure.message().contains("openspec/changes/demo/proposal.md: OpenSpec change has no Intent"),
                failure.message());
        assertNamesNoServerLocation(failure);
    }

    @Test
    void aDesignDecisionWithoutBodyIsNamedAsTheDesignFileNotTheProposal(@TempDir Path workspace) throws Exception {
        writeChange(workspace, VALID_PROPOSAL, "# Design\n\n## Decisions\n\n### Empty decision\n", null);

        Diagnostic failure = singleInvalidSource(new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.DESIGN_DECISIONS)), new StableTestIdentityResolver()));

        assertEquals(Optional.of("openspec/changes/demo/design.md"), failure.source());
        assertTrue(failure.message().contains("openspec/changes/demo/design.md: OpenSpec design decision has no body"),
                failure.message());
        assertNamesNoServerLocation(failure);
    }

    @Test
    void aMalformedRequirementDeltaIsNamedAsItsDeltaFile(@TempDir Path workspace) throws Exception {
        writeChange(workspace, VALID_PROPOSAL, null, """
                # Delta

                ## ADDED Requirements

                ### Requirement: Half a scenario
                The system SHALL describe a complete scenario.

                #### Scenario: Missing then
                - **WHEN** the delta is read
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.REQUIREMENT_DELTAS)), new StableTestIdentityResolver());

        Diagnostic failure = singleInvalidSource(result);
        assertEquals(Optional.of("openspec/changes/demo/specs/auth/spec.md"), failure.source());
        assertTrue(failure.message().contains("openspec/changes/demo/specs/auth/spec.md: OpenSpec delta scenario"),
                failure.message());
        assertEquals("requirement-deltas", failure.details().get("group"));
        assertNamesNoServerLocation(failure);
    }

    @Test
    void unsupportedProviderProbeReturnsNoContentAndExplicitFailure(@TempDir Path workspace) throws Exception {
        Path openspec = workspace.resolve("openspec");
        Files.createDirectories(openspec);
        Files.writeString(openspec.resolve("config.yaml"), "schema: research-first\n");

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, Set.of(ReadCategory.REQUIREMENTS)),
                new StableTestIdentityResolver());

        assertTrue(result.content().isEmpty());
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.REQUIREMENTS));
        assertTrue(result.diagnostics().stream().anyMatch(
                diagnostic -> diagnostic.code() == DiagnosticCode.UNSUPPORTED_PROVIDER_SCHEMA));
    }

    @Test
    void budgetFailureDiscardsAlreadyNormalizedGroups(@TempDir Path workspace) throws Exception {
        Path spec = workspace.resolve("openspec/specs/demo/spec.md");
        Path proposal = workspace.resolve("openspec/changes/oversized/proposal.md");
        Files.createDirectories(spec.getParent());
        Files.createDirectories(proposal.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(spec, """
                # Valid Specification

                ## Requirements

                ### Requirement: Preserve atomicity
                The system SHALL discard partial provider snapshots.

                #### Scenario: Oversized later group
                - **WHEN** a later group exceeds its budget
                - **THEN** no earlier group is published
                """);
        Files.writeString(proposal, "x".repeat((1024 * 1024) + 1));

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(
                        ReadCategory.CURRENT_SPECIFICATIONS,
                        ReadCategory.REQUIREMENTS,
                        ReadCategory.CHANGES)),
                new StableTestIdentityResolver());

        assertTrue(result.content().isEmpty());
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.REQUIREMENTS));
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CHANGES));
        assertTrue(result.diagnostics().stream().anyMatch(
                diagnostic -> diagnostic.code() == DiagnosticCode.INVALID_SOURCE));
        assertFalse(result.diagnostics().stream().anyMatch(
                diagnostic -> diagnostic.code() == DiagnosticCode.PARTIAL_INGESTION));
    }

    @Test
    void aSkippedRequirementDeltaMakesTheCategoryPartialInsteadOfRead(@TempDir Path workspace) throws Exception {
        Path change = workspace.resolve("openspec/changes/early");
        Path delta = change.resolve("specs/auth-session/spec.md");
        Files.createDirectories(delta.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(change.resolve("proposal.md"), """
                # Proposal: Early requirement

                ## Intent

                Show that a requirement outside a delta section is named.
                """);
        Files.writeString(delta, """
                # Delta

                ### Requirement: Orphan requirement
                The system SHALL be read.

                ## ADDED Requirements

                ### Requirement: Placed requirement
                The system SHALL be placed.
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CHANGES, ReadCategory.REQUIREMENT_DELTAS)),
                new StableTestIdentityResolver());

        var report = result.report(ReadCategory.REQUIREMENT_DELTAS).orElseThrow();
        assertEquals(ReadCategoryStatus.PARTIAL, report.status());
        assertEquals(1, report.itemCount());
        assertEquals(java.util.List.of(DiagnosticCode.PARTIAL_INGESTION), report.diagnosticCodes());
        assertEquals(Optional.of("at least one requirement was not normalized"), report.detail());
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CHANGES));
        assertEquals(1, result.content().orElseThrow().requirementDeltas().size());
        assertTrue(result.diagnostics().stream().anyMatch(diagnostic ->
                diagnostic.code() == DiagnosticCode.PARTIAL_INGESTION
                        && "Orphan requirement".equals(diagnostic.details().get("requirement"))));
    }

    @Test
    void aFencedRequirementExampleBeforeTheFirstDeltaSectionLeavesTheCategoryRead(
            @TempDir Path workspace) throws Exception {
        writeWorkspaceFile(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        writeWorkspaceFile(workspace, "openspec/changes/fenced/proposal.md", """
                # Proposal: Fenced example

                ## Intent

                Show the format of a requirement before the first delta section.
                """);
        writeWorkspaceFile(workspace, "openspec/changes/fenced/specs/renderer/spec.md", """
                # Delta

                ```markdown
                ### Requirement: Example
                The system SHALL be an example.
                ```

                ## ADDED Requirements

                ### Requirement: Render lists
                The renderer SHALL render lists.
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CHANGES, ReadCategory.REQUIREMENT_DELTAS)),
                new StableTestIdentityResolver());

        var report = result.report(ReadCategory.REQUIREMENT_DELTAS).orElseThrow();
        assertEquals(ReadCategoryStatus.READ, report.status());
        assertEquals(1, report.itemCount());
        assertTrue(result.diagnostics().isEmpty(), result.diagnostics().toString());
    }

    @Test
    void aLevelTwoLineInsideACodeFenceLeavesTheCategoryRead(@TempDir Path workspace) throws Exception {
        Path change = workspace.resolve("openspec/changes/fenced");
        Path delta = change.resolve("specs/renderer/spec.md");
        Files.createDirectories(delta.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(change.resolve("proposal.md"), """
                # Proposal: Fenced example

                ## Intent

                Show a Markdown example inside a requirement.
                """);
        Files.writeString(delta, """
                # Delta

                ## ADDED Requirements

                ### Requirement: Render headings
                The renderer SHALL render level-two headings, for example:
                ```markdown
                ## Overview
                ```

                ### Requirement: Render lists
                The renderer SHALL render lists.
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CHANGES, ReadCategory.REQUIREMENT_DELTAS)),
                new StableTestIdentityResolver());

        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.REQUIREMENT_DELTAS));
        assertEquals(2, count(result, ReadCategory.REQUIREMENT_DELTAS));
        assertTrue(result.diagnostics().isEmpty());
    }

    /** Nothing follows the fence, so nothing is skipped: the category is PARTIAL because the structure escaped the reader. */
    @Test
    void anUnclosedFenceMakesTheCategoryPartialEvenWhenNoRequirementFollowsIt(@TempDir Path workspace)
            throws Exception {
        Path change = workspace.resolve("openspec/changes/unclosed");
        Path delta = change.resolve("specs/renderer/spec.md");
        Files.createDirectories(delta.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(change.resolve("proposal.md"), """
                # Proposal: Unclosed example

                ## Intent

                Show a code example whose fence is never closed.
                """);
        Files.writeString(delta, """
                # Delta

                ## ADDED Requirements

                ### Requirement: Render headings
                The renderer SHALL render level-two headings, for example:
                ```markdown
                ## Overview
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CHANGES, ReadCategory.REQUIREMENT_DELTAS)),
                new StableTestIdentityResolver());

        var report = result.report(ReadCategory.REQUIREMENT_DELTAS).orElseThrow();
        assertEquals(ReadCategoryStatus.PARTIAL, report.status());
        assertEquals(1, report.itemCount());
        assertEquals(List.of(DiagnosticCode.PARTIAL_INGESTION, DiagnosticCode.UNCLOSED_CODE_FENCE),
                report.diagnosticCodes());
        assertEquals(Optional.of("at least one delta file opens a code fence that is never closed"), report.detail());
        assertTrue(result.diagnostics().stream().anyMatch(diagnostic ->
                diagnostic.code() == DiagnosticCode.UNCLOSED_CODE_FENCE
                        && "7".equals(diagnostic.details().get("line"))
                        && "openspec/changes/unclosed/specs/renderer/spec.md".equals(diagnostic.source().orElseThrow())));
        assertTrue(result.diagnostics().stream().noneMatch(diagnostic ->
                diagnostic.code() == DiagnosticCode.PARTIAL_INGESTION && diagnostic.details().containsKey("requirement")));
    }

    @Test
    void anUnclosedFenceInACurrentSpecificationMakesItsCategoriesPartial(@TempDir Path workspace) throws Exception {
        writeWorkspaceFile(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        writeWorkspaceFile(workspace, "openspec/specs/auth/spec.md", """
                # Auth Specification

                ## Requirements

                ### Requirement: Session expiration
                The system SHALL expire inactive sessions.

                #### Scenario: Idle
                - **WHEN** the session is idle
                - **THEN** it SHALL expire

                ```text
                an example that is never closed

                ### Requirement: Hidden by the fence
                The system SHALL not be read.
                """);

        var result = new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.of(ReadCategory.CURRENT_SPECIFICATIONS, ReadCategory.REQUIREMENTS)),
                new StableTestIdentityResolver());

        assertEquals(ReadCategoryStatus.PARTIAL, status(result, ReadCategory.REQUIREMENTS));
        assertEquals(1, count(result, ReadCategory.REQUIREMENTS));
        assertEquals(ReadCategoryStatus.PARTIAL, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        Diagnostic fence = result.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == DiagnosticCode.UNCLOSED_CODE_FENCE)
                .findFirst()
                .orElseThrow();
        assertEquals(Optional.of("openspec/specs/auth/spec.md"), fence.source());
        assertEquals("12", fence.details().get("line"));
    }

    @Test
    void currentSpecificationsNestedTooDeepFailTheirGroupAndLeaveTheChangesRead(@TempDir Path workspace) throws Exception {
        writeChange(workspace, VALID_PROPOSAL, null, null);
        nestBeyondTheDepthBound(workspace.resolve("openspec/specs"));

        ProviderReadResult result = readEverything(workspace);

        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CHANGES));
        assertTraversalRefusal(result, "openspec/specs", "OpenSpec traversal exceeds maximum depth 64");
        IncompleteProjectReadException refused = assertThrows(IncompleteProjectReadException.class,
                () -> new ProjectContentIngestion(new OpenSpecSpecificationContentReader()).read(
                        workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver()));
        assertTrue(refused.getMessage().contains("maximum depth 64"), refused.getMessage());
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void anUnreadableDirectoryOfSpecificationsFailsItsGroupAndLeavesTheChangesRead(@TempDir Path workspace)
            throws Exception {
        writeValidSpecification(workspace, "auth");
        writeChange(workspace, VALID_PROPOSAL, null, null);
        Path unreadable = workspace.resolve("openspec/specs/auth");
        Files.setPosixFilePermissions(unreadable, Set.of());
        try {
            assertFalse(Files.isReadable(unreadable), "this account reads a directory without any permission");

            ProviderReadResult result = readEverything(workspace);

            assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
            assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CHANGES));
            assertTraversalRefusal(
                    result, "openspec/specs", "Cannot enumerate OpenSpec specifications for openspec/current");
        } finally {
            Files.setPosixFilePermissions(unreadable, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void theSpecificationsOfAChangeNestedTooDeepFailTheDeltasAlone(@TempDir Path workspace) throws Exception {
        writeValidSpecification(workspace, "auth");
        writeChange(workspace, VALID_PROPOSAL, null, null);
        nestBeyondTheDepthBound(workspace.resolve("openspec/changes/demo/specs"));

        ProviderReadResult result = readEverything(workspace);

        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CHANGES));
        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.REQUIREMENT_DELTAS));
        assertTraversalRefusal(
                result, "openspec/changes/demo/specs", "OpenSpec traversal exceeds maximum depth 64");
    }

    @Test
    void currentSpecificationsOfTooManyEntriesFailTheirGroupAndLeaveTheChangesRead(@TempDir Path workspace)
            throws Exception {
        writeChange(workspace, VALID_PROPOSAL, null, null);
        Path specs = Files.createDirectories(workspace.resolve("openspec/specs"));
        for (int index = 0; index < OpenSpecBoundedTraversal.MAX_VISITED_ENTRIES; index++) {
            Files.createFile(specs.resolve("note-" + index));
        }

        ProviderReadResult result = readEverything(workspace);

        assertEquals(ReadCategoryStatus.FAILED, status(result, ReadCategory.CURRENT_SPECIFICATIONS));
        assertEquals(ReadCategoryStatus.READ, status(result, ReadCategory.CHANGES));
        assertTraversalRefusal(result, "openspec/specs", "OpenSpec traversal exceeds visited-entry budget 8192");
    }

    private static void nestBeyondTheDepthBound(Path root) throws Exception {
        Path deepest = root;
        for (int depth = 0; depth <= OpenSpecBoundedTraversal.MAX_DEPTH; depth++) {
            deepest = deepest.resolve("d");
        }
        Files.createDirectories(deepest);
    }

    private static void assertTraversalRefusal(ProviderReadResult result, String source, String refusal) {
        Diagnostic diagnostic = singleInvalidSource(result);
        assertEquals(Optional.of(source), diagnostic.source());
        assertTrue(diagnostic.message().endsWith(": " + source + ": " + refusal), diagnostic.message());
        assertNamesNoServerLocation(diagnostic);
    }

    private ProviderReadResult readEverything(Path workspace) {
        return new OpenSpecSpecificationContentReader().read(
                request(workspace, EnumSet.allOf(ReadCategory.class)), new StableTestIdentityResolver());
    }

    private static void writeValidSpecification(Path workspace, String key) throws Exception {
        Path spec = workspace.resolve("openspec/specs/" + key + "/spec.md");
        Files.createDirectories(spec.getParent());
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(spec, """
                # Specification %s

                ## Requirements

                ### Requirement: Readable %s
                The system SHALL read %s.

                #### Scenario: Read %s
                - **WHEN** the reader runs
                - **THEN** %s is normalized
                """.formatted(key, key, key, key, key));
    }

    private static final String VALID_PROPOSAL = "# Proposal: Demo\n\n## Intent\n\nExercise attribution.\n";

    private static void writeChange(Path workspace, String proposal, String design, String delta) throws Exception {
        Path change = Files.createDirectories(workspace.resolve("openspec/changes/demo"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(change.resolve("proposal.md"), proposal);
        if (design != null) {
            Files.writeString(change.resolve("design.md"), design);
        }
        if (delta != null) {
            Path deltaFile = change.resolve("specs/auth/spec.md");
            Files.createDirectories(deltaFile.getParent());
            Files.writeString(deltaFile, delta);
        }
    }

    private static Diagnostic singleInvalidSource(ProviderReadResult result) {
        List<Diagnostic> failures = result.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == DiagnosticCode.INVALID_SOURCE)
                .toList();
        assertEquals(1, failures.size(), failures.toString());
        return failures.getFirst();
    }

    private static void assertNamesNoServerLocation(Diagnostic diagnostic) {
        assertFalse(ServerLocationDisclosure.namesAServerLocation(diagnostic.message()), diagnostic.message());
        diagnostic.source().ifPresent(source ->
                assertFalse(ServerLocationDisclosure.namesAServerLocation(source), source));
        diagnostic.details().values().forEach(value ->
                assertFalse(ServerLocationDisclosure.namesAServerLocation(value), value));
    }

    private ProviderReadRequest request(Path workspace, Set<ReadCategory> categories) {
        return new ProviderReadRequest(workspace, ProjectSpecificationId.generate(), categories);
    }

    private ReadCategoryStatus status(com.morpheus.application.read.ProviderReadResult result, ReadCategory category) {
        return result.report(category).orElseThrow().status();
    }

    private int count(com.morpheus.application.read.ProviderReadResult result, ReadCategory category) {
        return result.report(category).orElseThrow().itemCount();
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
