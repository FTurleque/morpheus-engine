package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.application.read.ReadCategoryReport;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The changes under {@code openspec/changes/archive} are read as archived changes, without their requirement deltas. */
class OpenSpecArchivedChangesTest {
    private static final String DATED = "2026-03-01-add-login";

    @TempDir
    Path workspace;

    @Test
    void anArchivedChangeIsReadWithItsTitleIntentDecisionsTasksAndTheDateItsDirectoryStates() throws IOException {
        activeChange("add-audit");
        archivedChange(DATED);
        archivedChange("drop-legacy");

        NormalizedProjectContent content = readEverything().content().orElseThrow();

        Map<String, ChangeSourceFiling> filings = content.changes().stream()
                .collect(Collectors.toMap(change -> change.key().orElseThrow(), ChangeProposal::filing));
        assertEquals(Map.of(
                "add-audit", ChangeSourceFiling.notArchived(),
                DATED, ChangeSourceFiling.archived(Optional.of(LocalDate.of(2026, 3, 1))),
                "drop-legacy", ChangeSourceFiling.archived(Optional.empty())), filings);
        ChangeProposal archived = change(content, DATED);
        assertEquals("Title of " + DATED, archived.title());
        assertEquals("Intent of " + DATED, archived.intent());
        assertEquals("openspec/changes/archive/" + DATED + "/proposal.md",
                archived.provenance().source().value().replace('\\', '/'));
        assertEquals(List.of("Decision of " + DATED), content.designDecisions().stream()
                .filter(decision -> decision.changeId().equals(archived.id())).map(item -> item.title()).toList());
        assertEquals(List.of(DATED + "/task-1"), content.tasks().stream()
                .filter(task -> task.changeId().equals(archived.id())).map(item -> item.key().orElseThrow()).toList());
    }

    @Test
    void theArchivesCategoryCountsTheArchivedChangesItRead() throws IOException {
        activeChange("add-audit");
        archivedChange(DATED);
        archivedChange("drop-legacy");

        ProviderReadResult result = readEverything();

        assertEquals(ReadCategoryReport.of(ReadCategory.ARCHIVES, ReadCategoryStatus.READ, 2),
                result.report(ReadCategory.ARCHIVES).orElseThrow());
        assertEquals(3, result.report(ReadCategory.CHANGES).orElseThrow().itemCount());
    }

    @Test
    void aWorkspaceWithoutArchiveReportsTheCategoryAbsent() throws IOException {
        activeChange("add-audit");

        assertEquals(ReadCategoryReport.of(ReadCategory.ARCHIVES, ReadCategoryStatus.ABSENT, 0),
                readEverything().report(ReadCategory.ARCHIVES).orElseThrow());
    }

    @Test
    void theArchivesCategoryAloneReadsTheArchiveAndNoActiveChange() throws IOException {
        activeChange("add-audit");
        archivedChange(DATED);

        ProviderReadResult result = read(EnumSet.of(ReadCategory.ARCHIVES));

        assertEquals(List.of(DATED), result.content().orElseThrow().changes().stream()
                .map(change -> change.key().orElseThrow()).toList());
    }

    @Test
    void theRequirementDeltasOfAnArchivedChangeAreNotRead() throws IOException {
        activeChange("add-audit");
        archivedChange(DATED);

        ProviderReadResult result = readEverything();

        NormalizedProjectContent content = result.content().orElseThrow();
        assertEquals(List.of(change(content, "add-audit").id()),
                content.requirementDeltas().stream().map(delta -> delta.changeId()).toList());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.REQUIREMENT_DELTAS).orElseThrow().status());
    }

    @Test
    void anArchivedChangeAndAnActiveOneOfTheSameNameAreTwoChanges() throws IOException {
        activeChange("add-audit");
        archivedChange("add-audit");

        NormalizedProjectContent content = readEverything().content().orElseThrow();

        assertEquals(2, content.changes().stream().map(ChangeProposal::id).distinct().count());
        assertEquals(Set.of(true, false), content.changes().stream()
                .map(change -> change.filing().archived()).collect(Collectors.toSet()));
    }

    @Test
    void onlyACalendarDayAtTheStartOfTheNameIsAnArchiveDate() throws IOException {
        archivedChange("2026-02-30-odd");
        archivedChange("2026-03-021");
        archivedChange("before-2026-03-02");
        archivedChange("2026-03-02");

        NormalizedProjectContent content = readEverything().content().orElseThrow();

        assertEquals(ChangeSourceFiling.archived(Optional.of(LocalDate.of(2026, 3, 2))),
                change(content, "2026-03-02").filing());
        for (String undated : List.of("2026-02-30-odd", "2026-03-021", "before-2026-03-02")) {
            assertEquals(ChangeSourceFiling.archived(Optional.empty()), change(content, undated).filing(), undated);
        }
    }

    @Test
    void anArchivedChangeThatCannotBeReadRefusesThePublicationAndNamesItsFile() throws IOException {
        activeChange("add-audit");
        archivedChange(DATED);
        write("openspec/changes/archive/2026-02-02-broken/proposal.md", "# Proposal: Broken\n");

        ProviderReadResult result = readEverything();
        IncompleteProjectReadException refused = assertThrows(IncompleteProjectReadException.class,
                () -> new ProjectContentIngestion(new OpenSpecSpecificationContentReader()).read(
                        workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver()));

        ReadCategoryReport archives = result.report(ReadCategory.ARCHIVES).orElseThrow();
        assertEquals(ReadCategoryStatus.PARTIAL, archives.status());
        assertEquals(1, archives.itemCount());
        assertTrue(archives.diagnosticCodes().contains(DiagnosticCode.INVALID_SOURCE), archives.toString());
        assertTrue(refused.getMessage().contains("openspec/changes/archive/2026-02-02-broken/proposal.md"),
                refused.getMessage());
    }

    @Test
    void anArchiveWithoutOneReadableChangeIsReportedFailed() throws IOException {
        activeChange("add-audit");
        write("openspec/changes/archive/2026-02-02-broken/proposal.md", "# Proposal: Broken\n");

        assertEquals(ReadCategoryStatus.FAILED,
                readEverything().report(ReadCategory.ARCHIVES).orElseThrow().status());
    }

    private ProviderReadResult readEverything() {
        return read(EnumSet.allOf(ReadCategory.class));
    }

    private ProviderReadResult read(Set<ReadCategory> categories) {
        return new OpenSpecSpecificationContentReader().read(
                new ProviderReadRequest(workspace, ProjectSpecificationId.generate(), categories),
                new StableTestIdentityResolver());
    }

    private static ChangeProposal change(NormalizedProjectContent content, String key) {
        return content.changes().stream()
                .filter(change -> change.key().equals(Optional.of(key))).findFirst().orElseThrow();
    }

    private void activeChange(String name) throws IOException {
        change("openspec/changes/", name);
    }

    private void archivedChange(String name) throws IOException {
        change("openspec/changes/archive/", name);
    }

    private void change(String parent, String name) throws IOException {
        write("openspec/config.yaml", "schema: spec-driven\n");
        write(parent + name + "/proposal.md", "# Proposal: Title of " + name + "\n\n## Intent\n\nIntent of " + name + "\n");
        write(parent + name + "/design.md", "## Decisions\n\n### Decision of " + name + "\n\nBecause.\n");
        write(parent + name + "/tasks.md", "- [x] 1.1 Do it\n");
        write(parent + name + "/specs/audit/spec.md", """
                ## ADDED Requirements

                ### Requirement: Audit
                The system SHALL audit.

                #### Scenario: Audited
                - **WHEN** it acts
                - **THEN** it is audited
                """);
    }

    private void write(String path, String text) throws IOException {
        Path file = workspace.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private static final class StableTestIdentityResolver implements EntityIdentityResolver {
        private final Map<String, DomainIdentity> identities = new HashMap<>();

        @Override
        public DomainIdentity resolve(ProviderId providerId, String entityType, String externalId) {
            return identities.computeIfAbsent(
                    providerId.value() + '|' + entityType + '|' + externalId, ignored -> DomainIdentity.generate());
        }
    }
}
