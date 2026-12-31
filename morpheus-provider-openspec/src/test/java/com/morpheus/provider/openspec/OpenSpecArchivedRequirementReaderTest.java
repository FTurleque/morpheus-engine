package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the archived changes declare to have written, read from the titles of their deltas alone. */
class OpenSpecArchivedRequirementReaderTest {
    private static final ProviderId PROVIDER = OpenSpecSpecificationProvider.ID;
    private static final String FIRST = "2026-01-01-first";
    private static final String DELTA = "openspec/changes/archive/" + FIRST + "/specs/auth/spec.md";

    @TempDir
    Path workspace;

    private final Map<String, DomainIdentity> identities = new HashMap<>();
    private final EntityIdentityResolver resolver = (provider, type, externalId) ->
            identities.computeIfAbsent(provider + "|" + type + "|" + externalId, key -> DomainIdentity.generate());

    @Test
    void anArchivedDeltaDeclaresEachNatureOnTheIdentityOfItsTitle() throws IOException {
        currentSpecification("Login");
        change(FIRST, """
                ## Purpose

                ## ADDED Requirements

                ### Requirement: Login
                Statement.

                ## MODIFIED Requirements

                ### Requirement: Logout

                ## REMOVED Requirements

                ### Requirement: Remember me

                ## RENAMED Requirements

                - FROM: `### Requirement: Sign out`
                - TO: `### Requirement: End the session`
                """);

        NormalizedProjectContent content = read();

        assertEquals(
                List.of("ADDED Login", "MODIFIED Logout", "REMOVED Remember me", "RENAMED End the session"),
                content.requirementHistory().writings().stream()
                        .map(writing -> writing.kind() + " " + writing.title()).toList());
        RequirementWriting added = content.requirementHistory().writings().getFirst();
        assertEquals(content.requirements().getFirst().id(), added.requirementId());
        assertEquals(content.changes().getFirst().id(), added.changeId());
        assertEquals("file:" + DELTA, added.source().toString());
        RequirementWriting renamed = content.requirementHistory().writings().getLast();
        assertEquals(Optional.of("Sign out"), renamed.previousTitle());
        assertEquals(Optional.of(requirementId("auth/sign-out")), renamed.previousRequirementId());
        assertEquals(requirementId("auth/end-the-session"), renamed.requirementId());
        assertEquals(Map.of(PROVIDER, RequirementHistoryCoverage.COMPLETE),
                content.requirementHistory().coverageByProvider());
        assertEquals(List.of(), content.requirementDeltas());
    }

    @Test
    void aScenarioWithoutThenRefusesNothing() throws IOException {
        change(FIRST, """
                ## ADDED Requirements

                ### Requirement: Login

                #### Scenario: Half written
                - **GIVEN** a user
                """);

        NormalizedProjectContent content = read();

        assertEquals(1, content.requirementHistory().writings().size());
        assertComplete(content);
        assertEquals(List.of(), content.diagnostics().stream()
                .filter(item -> item.severity() == DiagnosticSeverity.ERROR).toList());
    }

    @Test
    void aHeadingShownInACodeBlockIsNotAWriting() throws IOException {
        change(FIRST, """
                ## ADDED Requirements

                ### Requirement: Login

                ```markdown
                ## REMOVED Requirements
                ### Requirement: Only an example
                ```

                ### Requirement: Logout
                """);

        NormalizedProjectContent content = read();

        assertEquals(List.of("ADDED Login", "ADDED Logout"), content.requirementHistory().writings().stream()
                .map(writing -> writing.kind() + " " + writing.title()).toList());
        assertComplete(content);
    }

    @Test
    void aRequirementOutsideAnySectionIsLeftAsideAndNamed() throws IOException {
        change(FIRST, """
                ### Requirement: Before any section

                ## ADDED Requirements

                ### Requirement: Login
                """);

        assertLeftAside(read(), List.of("ADDED Login"));
    }

    @Test
    void aRequirementAfterACodeFenceNeverClosedIsLeftAside() throws IOException {
        change(FIRST, """
                ## ADDED Requirements

                ### Requirement: Login

                ```
                ### Requirement: Hidden
                """);

        assertLeftAside(read(), List.of("ADDED Login"));
    }

    @Test
    void aRenamingWithoutItsNewTitleIsNotGuessed() throws IOException {
        change(FIRST, """
                ## RENAMED Requirements

                - FROM: `### Requirement: Alone`
                - FROM: `### Requirement: Sign out`
                - TO: `### Requirement: End the session`
                - FROM: `### Requirement: Last`
                """);

        assertLeftAside(read(), List.of("RENAMED End the session"));
    }

    @Test
    void aRenamingWithoutItsFormerTitleIsNotGuessed() throws IOException {
        change(FIRST, """
                ## RENAMED Requirements

                - TO: `### Requirement: End the session`
                """);

        assertLeftAside(read(), List.of());
    }

    @Test
    void aRenamingThatKeepsTheSameKeyIsLeftAside() throws IOException {
        change(FIRST, """
                ## RENAMED Requirements

                - FROM: `### Requirement: Sign out`
                - TO: `### Requirement: Sign OUT`
                """);

        assertLeftAside(read(), List.of());
    }

    @Test
    void anyListMarkOfUpstreamDeclaresARemovalOrARenaming() throws IOException {
        change(FIRST, """
                ## REMOVED Requirements

                - `### Requirement: One`
                * `### Requirement: Two`
                + ### Requirement: Three

                ## RENAMED Requirements

                * FROM: `### Requirement: Sign out`
                + TO: `### Requirement: End the session`
                """);

        NormalizedProjectContent content = read();

        assertEquals(
                List.of("REMOVED One", "REMOVED Two", "REMOVED Three", "RENAMED End the session"),
                content.requirementHistory().writings().stream()
                        .map(writing -> writing.kind() + " " + writing.title()).toList());
        assertComplete(content);
    }

    @Test
    void aDeclarationWrittenInAnotherFormIsLeftAsideAndNamed() throws IOException {
        for (String line : List.of(
                "###Requirement: Glued", "### requirement: Lower case", "#### Requirement: Too deep",
                "- `###Requirement: Glued bullet`", "Requirement: Bare", "**Requirement:** Bold",
                "## Requirement: Level two", "The delta also writes Requirement: Somewhere")) {
            change(FIRST, "## ADDED Requirements\n\n### Requirement: Login\n\n" + line + "\n");

            assertLeftAside(read(), List.of("ADDED Login"));
        }
    }

    @Test
    void aHeadingQuotedAsInlineCodeInAStatementDeclaresNothing() throws IOException {
        change(FIRST, """
                ## ADDED Requirements

                ### Requirement: Login
                A heading such as `### Requirement: X` is read.

                #### Scenario: Quoted
                - **WHEN** a specification shows `### Requirement: Y` in its purpose
                - **THEN** nothing is written
                """);

        NormalizedProjectContent content = read();

        assertEquals(1, content.requirementHistory().writings().size());
        assertComplete(content);
    }

    @Test
    void anUnreadMentionInARemovalOrRenamingSectionIsLeftAsideEvenQuoted() throws IOException {
        for (String declaration : List.of(
                "## REMOVED Requirements\n\n- Removed: `### Requirement: X`\n",
                "## REMOVED Requirements\n\nReplaced by `### Requirement: X` since.\n",
                "## RENAMED Requirements\n\n**FROM:** `### Requirement: X`\n")) {
            change(FIRST, "## ADDED Requirements\n\n### Requirement: Login\n\n" + declaration);

            assertLeftAside(read(), List.of("ADDED Login"));
        }
    }

    @Test
    void aListedTitleFollowedByTextIsNotPublishedWithThatText() throws IOException {
        for (String declaration : List.of(
                "## REMOVED Requirements\n\n- `### Requirement: Old` \u2014 replaced\n",
                "## REMOVED Requirements\n\n- `### Requirement: Old` replaced by `New`\n",
                "## RENAMED Requirements\n\n- FROM: `### Requirement: Old` (legacy)\n- TO: `### Requirement: New`\n",
                "## RENAMED Requirements\n\n- FROM: `### Requirement: Old`\n- TO: `### Requirement: New` (soon)\n")) {
            change(FIRST, "## ADDED Requirements\n\n### Requirement: Login\n\n" + declaration);

            assertLeftAside(read(), List.of("ADDED Login"));
        }
    }

    @Test
    void aListedTitleKeepsTheInlineCodeItHolds() throws IOException {
        change(FIRST, """
                ## REMOVED Requirements

                - ### Requirement: Reject `null`
                - `### Requirement: Reject `blank``
                - `### Requirement: Reject `empty` keys`
                - `### Requirement: Never closed
                * ### Requirement: Stray mark`
                """);

        NormalizedProjectContent content = read();

        assertEquals(
                List.of("Reject `null`", "Reject `blank`", "Reject `empty` keys", "Never closed", "Stray mark"),
                content.requirementHistory().writings().stream().map(RequirementWriting::title).toList());
        assertComplete(content);
    }

    @Test
    void aLinkUnderTheSpecificationsOfAChangeRefusesTheChange() throws Exception {
        change(FIRST, "## ADDED Requirements\n\n### Requirement: Login\n");
        write("elsewhere/spec.md", "## ADDED Requirements\n\n### Requirement: Outside\n");
        try (TestLinks links = new TestLinks()) {
            try {
                links.link(workspace.resolve("openspec/changes/archive/" + FIRST + "/specs/linked"),
                        workspace.resolve("elsewhere"));
            } catch (UnsupportedOperationException | IOException unavailable) {
                Assumptions.abort("links cannot be created in this environment");
            }

            NormalizedProjectContent content = read();

            assertTrue(content.diagnostics().stream().anyMatch(item -> item.severity() == DiagnosticSeverity.ERROR
                    && item.source().orElse("").contains("specs/linked")), () -> "diagnostics: " + content.diagnostics());
            assertEquals(List.of(), content.changes());
            assertEquals(List.of(), content.requirementHistory().writings());
        }
    }

    @Test
    void aDeltaBeyondTheBoundOfOneDocumentLeavesItsChangeOut() throws IOException {
        change(FIRST, "## ADDED Requirements\n\n### Requirement: Login\n");
        change("2026-01-02-second",
                "## MODIFIED Requirements\n\n### Requirement: Login\n\n" + "Long statement.\n".repeat(100));

        NormalizedProjectContent content = readWithin(new ProviderIngestionBudget(
                1_000, 100, 100_000, 10_000, 1_000, 1_000, 10_000));

        assertEquals(1, content.archivedChangesLeftOut());
        assertEquals(List.of("ADDED Login"), content.requirementHistory().writings().stream()
                .map(writing -> writing.kind() + " " + writing.title()).toList());
        assertEquals(Map.of(PROVIDER, RequirementHistoryCoverage.PARTIAL),
                content.requirementHistory().coverageByProvider());
    }

    @Test
    void aLineAsLongAsADocumentMayBeIsReadInLinearTime() throws IOException {
        String blanks = " ".repeat(500_000);
        change(FIRST, "## RENAMED Requirements\n\n" + blanks + "x\n"
                + "- FROM: `### Requirement: a" + blanks.substring(200) + "b`\n- TO: `### Requirement: c`\n");

        NormalizedProjectContent content = assertTimeoutPreemptively(Duration.ofSeconds(30), this::read);

        assertEquals(1, content.requirementHistory().writings().size());
    }

    @Test
    void aDeltaFileThatIsNotUtf8RefusesTheChangeAndNamesTheFile() throws IOException {
        change(FIRST, "## ADDED Requirements\n");
        Files.write(workspace.resolve(DELTA), new byte[] {'#', (byte) 0xC3, (byte) 0x28});

        NormalizedProjectContent content = read();

        Diagnostic error = content.diagnostics().stream()
                .filter(item -> item.severity() == DiagnosticSeverity.ERROR).findFirst().orElseThrow();
        assertEquals(DiagnosticCode.INVALID_SOURCE, error.code());
        assertEquals(Optional.of(DELTA), error.source());
        assertEquals(List.of(), content.changes());
        assertEquals(List.of(), content.requirementHistory().writings());
    }

    @Test
    void anActiveChangeWritesNoHistory() throws IOException {
        currentSpecification("Login");
        write("openspec/changes/add-audit/proposal.md", "# Proposal: Audit\n\n## Intent\n\nAudit.\n");
        write("openspec/changes/add-audit/specs/auth/spec.md", "## ADDED Requirements\n\n### Requirement: Audit\n\nX.\n");

        NormalizedProjectContent content = read();

        assertEquals(List.of(), content.requirementHistory().writings());
        assertComplete(content);
    }

    @Test
    void aWorkspaceWhoseArchiveIsNotAskedForHasReadNoHistory() throws IOException {
        change(FIRST, "## ADDED Requirements\n\n### Requirement: Login\n");

        NormalizedProjectContent content = new OpenSpecSpecificationContentReader()
                .read(new ProviderReadRequest(workspace, ProjectSpecificationId.generate(),
                        EnumSet.complementOf(EnumSet.of(ReadCategory.ARCHIVES))).withoutArchivedChanges(), resolver)
                .content().orElseThrow();

        assertEquals(List.of(), content.requirementHistory().writings());
        assertEquals(Map.of(), content.requirementHistory().coverageByProvider());
    }

    @Test
    void anArchivePastItsBudgetIsReadInPartAndAnArchiveAtItsBoundWhole() throws IOException {
        change(FIRST, "## ADDED Requirements\n\n### Requirement: Login\n");
        change("2026-01-02-second", "## MODIFIED Requirements\n\n### Requirement: Login\n");
        int archiveLines = 0;
        for (String file : List.of("proposal.md", "specs/auth/spec.md")) {
            for (String name : List.of(FIRST, "2026-01-02-second")) {
                archiveLines += Files.readAllLines(
                        workspace.resolve("openspec/changes/archive/" + name + "/" + file)).size();
            }
        }

        NormalizedProjectContent atTheBound = readWithin(archiveLines);
        NormalizedProjectContent beyond = readWithin(archiveLines - 1);

        assertEquals(2, atTheBound.requirementHistory().writings().size());
        assertComplete(atTheBound);
        assertEquals(1, beyond.archivedChangesLeftOut());
        assertEquals(List.of("MODIFIED Login"), beyond.requirementHistory().writings().stream()
                .map(writing -> writing.kind() + " " + writing.title()).toList());
        assertEquals(Map.of(PROVIDER, RequirementHistoryCoverage.PARTIAL),
                beyond.requirementHistory().coverageByProvider());
    }

    private void assertComplete(NormalizedProjectContent content) {
        assertEquals(Map.of(PROVIDER, RequirementHistoryCoverage.COMPLETE),
                content.requirementHistory().coverageByProvider());
    }

    private void assertLeftAside(NormalizedProjectContent content, List<String> kept) {
        assertEquals(kept, content.requirementHistory().writings().stream()
                .map(writing -> writing.kind() + " " + writing.title()).toList());
        assertEquals(Map.of(PROVIDER, RequirementHistoryCoverage.PARTIAL),
                content.requirementHistory().coverageByProvider());
        assertTrue(content.diagnostics().stream().anyMatch(item -> item.severity() == DiagnosticSeverity.WARNING
                        && item.source().equals(Optional.of(DELTA))),
                () -> "a diagnostic names the file: " + content.diagnostics());
        assertEquals(List.of(), content.diagnostics().stream()
                .filter(item -> item.severity() == DiagnosticSeverity.ERROR).toList());
    }

    private RequirementId requirementId(String key) {
        return new RequirementId(resolver.resolve(PROVIDER, "requirement", "requirement:" + key));
    }

    private NormalizedProjectContent read() {
        ProviderReadResult result = new OpenSpecSpecificationContentReader().read(request(), resolver);
        return result.content().orElseThrow();
    }

    private NormalizedProjectContent readWithin(int archiveLines) throws IOException {
        return readWithin(new ProviderIngestionBudget(1_000, 100, 100_000, archiveLines, 1_000, 1_000, 10_000));
    }

    private NormalizedProjectContent readWithin(ProviderIngestionBudget archiveBounds) throws IOException {
        ProviderIngestionBudget.Session current = OpenSpecIngestionBudgets.open(workspace);
        ProviderIngestionBudget.Session archive = archiveBounds.open(SafeWorkspaceFileResolver.rootedAt(workspace));
        return new OpenSpecSpecificationContentReader()
                .read(request(), resolver, current, archive)
                .content().orElseThrow();
    }

    private ProviderReadRequest request() {
        return new ProviderReadRequest(workspace, ProjectSpecificationId.generate(), EnumSet.allOf(ReadCategory.class));
    }

    private void currentSpecification(String title) throws IOException {
        write("openspec/config.yaml", "schema: spec-driven\n");
        write("openspec/specs/auth/spec.md", "# Auth\n\n## Requirements\n\n### Requirement: " + title
                + "\n\nThe system SHALL work.\n\n#### Scenario: Works\n- **WHEN** used\n- **THEN** it works\n");
    }

    private void change(String name, String delta) throws IOException {
        if (!Files.exists(workspace.resolve("openspec/specs/auth/spec.md"))) {
            currentSpecification("Login");
        }
        write("openspec/changes/archive/" + name + "/proposal.md", "# Proposal: " + name + "\n\n## Intent\n\nX.\n");
        write("openspec/changes/archive/" + name + "/specs/auth/spec.md", delta);
    }

    private void write(String relative, String content) throws IOException {
        Path file = workspace.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }
}
