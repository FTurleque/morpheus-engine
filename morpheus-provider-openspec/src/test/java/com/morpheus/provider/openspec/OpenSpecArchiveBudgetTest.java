package com.morpheus.provider.openspec;

import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderIngestionLimitException;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.application.read.ReadCategoryReport;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The archive is read under a budget session of its own, the most recently archived changes first. */
class OpenSpecArchiveBudgetTest {
    /** Under the default line bound, three archived changes of this length fit and four do not. */
    private static final int LONG = 30_000;
    private static final String PROPOSAL = "# Proposal: Demo\n\n## Intent\n\nExercise the budget.\n";

    @TempDir
    Path workspace;

    @Test
    void anArchiveLargerThanItsBudgetLeavesTheCurrentContentWholeAndKeepsTheMostRecentChanges() throws IOException {
        specification(0);
        change("openspec/changes/add-audit", 0);
        for (String name : List.of("2026-01-01-a", "2026-01-02-b", "2026-01-03-c", "2026-01-04-d")) {
            change("openspec/changes/archive/" + name, LONG);
        }

        NormalizedProjectContent content = ingest();

        assertEquals(1, content.requirements().size());
        assertEquals(List.of("2026-01-02-b", "2026-01-03-c", "2026-01-04-d", "add-audit"), keys(content));
        assertEquals(1, content.archivedChangesLeftOut());
        Diagnostic warning = only(content.diagnostics());
        assertEquals(DiagnosticCode.PARTIAL_INGESTION, warning.code());
        assertEquals("The archive was read in part, older archived changes left out: 1; the line count "
                + "exceeds the budget of the archive: 120044 > 100000", warning.message());
        assertEquals(Map.of("provider", "openspec", "group", "archive", "category", "ARCHIVES"), warning.details());
        assertFalse(warning.message().contains("/"), "the warning names the bound, not a path");
    }

    @Test
    void theArchiveReadInPartIsReportedPartialAndNeverAsAnInvalidSource() throws IOException {
        specification(0);
        archivedChanges("2026-01-01-a", "2026-01-02-b", "2026-01-03-c");

        ProviderReadResult result = read(linesUpTo(20));

        for (ReadCategory category : List.of(ReadCategory.ARCHIVES, ReadCategory.CHANGES)) {
            ReadCategoryReport report = result.report(category).orElseThrow();
            assertEquals(ReadCategoryStatus.PARTIAL, report.status(), report.toString());
            assertEquals(List.of(DiagnosticCode.PARTIAL_INGESTION), report.diagnosticCodes(), report.toString());
        }
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.REQUIREMENTS).orElseThrow().status());
        assertEquals(List.of("2026-01-03-c"), keys(result.content().orElseThrow()));
        assertEquals(2, result.content().orElseThrow().archivedChangesLeftOut());
    }

    @Test
    void anArchiveOfWhichNothingFitsIsPartialAndNotAbsent() throws IOException {
        specification(0);
        archivedChanges("2026-01-01-a", "2026-01-02-b");

        ProviderReadResult result = read(linesUpTo(1));

        assertEquals(ReadCategoryStatus.PARTIAL, result.report(ReadCategory.ARCHIVES).orElseThrow().status());
        assertEquals(List.of(), result.content().orElseThrow().changes());
        assertEquals(2, result.content().orElseThrow().archivedChangesLeftOut());
        assertEquals(1, result.content().orElseThrow().requirements().size());
    }

    @Test
    void anAbsentAndAnEmptyArchiveLeaveNothingOut() throws IOException {
        specification(0);

        ProviderReadResult absent = read(linesUpTo(1));
        Files.createDirectories(workspace.resolve("openspec/changes/archive"));
        ProviderReadResult empty = read(linesUpTo(1));

        for (ProviderReadResult result : List.of(absent, empty)) {
            assertEquals(ReadCategoryStatus.ABSENT, result.report(ReadCategory.ARCHIVES).orElseThrow().status());
            assertEquals(0, result.content().orElseThrow().archivedChangesLeftOut());
            assertEquals(List.of(), budgetWarnings(result));
        }
    }

    /** The second change would fit alone. Its proposal and its design fit in the room left; its tasks do not. */
    @Test
    void aChangeThatDoesNotFitLeavesNothingBehindAndNoOlderOneIsRead() throws IOException {
        specification(0);
        change("openspec/changes/archive/2026-01-01-small-and-older", 0);
        change("openspec/changes/archive/2026-01-02-too-long", 25);
        change("openspec/changes/archive/2026-01-03-read", 0);

        ProviderReadResult result = read(linesUpTo(40));

        NormalizedProjectContent content = result.content().orElseThrow();
        assertEquals(List.of("2026-01-03-read"), keys(content));
        assertEquals(2, content.archivedChangesLeftOut());
        assertEquals(1, content.designDecisions().size());
        assertEquals(1, content.tasks().size());
        assertEquals(List.of(), content.evidence().stream().map(evidence -> evidence.source().value())
                .filter(source -> source.contains("too-long") || source.contains("small-and-older")).toList());
    }

    @Test
    void aDocumentLargerThanItsBoundLeavesOutItsChangeAloneAndTheNeighboursAreRead() throws IOException {
        specification(0);
        change("openspec/changes/archive/2026-01-01-older", 0);
        change("openspec/changes/archive/2026-01-02-too-large", 2_000);
        change("openspec/changes/archive/2026-01-03-newer", 0);

        ProviderReadResult result = read(archiveBudget(1_000, 100, 100_000));

        NormalizedProjectContent content = result.content().orElseThrow();
        assertEquals(List.of("2026-01-01-older", "2026-01-03-newer"), keys(content));
        assertEquals(1, content.archivedChangesLeftOut());
        assertEquals(ReadCategoryStatus.PARTIAL, result.report(ReadCategory.ARCHIVES).orElseThrow().status());
        Diagnostic warning = only(budgetWarnings(result));
        assertEquals(DiagnosticCode.PARTIAL_INGESTION, warning.code());
        assertEquals("2026-01-02-too-large", warning.details().get("change"));
        assertEquals("An archived change was left out, too large by itself: document bytes more than 1000",
                warning.message());
    }

    /** Shorter than the byte bound, one document may still hold more lines than the whole archive may. */
    @Test
    void aDocumentLongerThanTheWholeLineBoundLeavesOutItsChangeAlone() throws IOException {
        specification(0);
        change("openspec/changes/archive/2026-01-01-older", 0);
        change("openspec/changes/archive/2026-01-02-too-long", ProviderIngestionBudget.DEFAULT.maxLines());
        change("openspec/changes/archive/2026-01-03-newer", 0);

        NormalizedProjectContent content = ingest();

        assertEquals(List.of("2026-01-01-older", "2026-01-03-newer"), keys(content));
        assertEquals(1, content.archivedChangesLeftOut());
        Diagnostic warning = only(content.diagnostics());
        assertEquals("An archived change was left out, too large by itself: line count 100001 > 100000",
                warning.message());
        assertEquals("2026-01-02-too-long", warning.details().get("change"));
    }

    /** Every document too long by itself is read whole first: their bytes add up, and the third one ends the read. */
    @Test
    void documentsTooLongByThemselvesStillEndTheReadAtTheAggregateBytes() throws IOException {
        specification(0);
        change("openspec/changes/archive/2026-01-01-older", 0);
        for (String name : List.of("2026-01-02-long", "2026-01-03-long", "2026-01-04-long")) {
            change("openspec/changes/archive/" + name, 100);
        }

        ProviderReadResult result = read(archiveBudget(500, 100, 580, 40));

        assertEquals(List.of(), keys(result.content().orElseThrow()));
        assertEquals(4, result.content().orElseThrow().archivedChangesLeftOut());
        assertEquals(List.of("The archive was read in part, older archived changes left out: 2; the aggregate bytes "
                        + "exceeds the budget of the archive: more than 580",
                "An archived change was left out, too large by itself: line count 101 > 40",
                "An archived change was left out, too large by itself: line count 101 > 40"),
                budgetWarnings(result).stream().map(Diagnostic::message).toList());
    }

    @Test
    void aChangeOfMoreBlocksOrEntitiesThanTheWholeArchiveMayHoldIsLeftOutAlone() throws IOException {
        specification(0);
        change("openspec/changes/archive/2026-01-01-older", 0);
        change("openspec/changes/archive/2026-01-02-too-many", 0);
        write("openspec/changes/archive/2026-01-02-too-many/tasks.md", "- [x] 1.1 Do it\n".repeat(30));
        change("openspec/changes/archive/2026-01-03-newer", 0);
        ProviderIngestionBudget defaults = ProviderIngestionBudget.DEFAULT;

        ProviderReadResult blocks = read(counting(20, defaults.maxEntities()));
        ProviderReadResult entities = read(counting(defaults.maxBlocks(), 30));

        for (ProviderReadResult result : List.of(blocks, entities)) {
            assertEquals(List.of("2026-01-01-older", "2026-01-03-newer"), keys(result.content().orElseThrow()));
            assertEquals("2026-01-02-too-many", budgetWarnings(result).getFirst().details().get("change"));
        }
    }

    @Test
    void aReadPastHalfOfABoundIsAnnouncedBesideAChangeLeftOutAlone() throws IOException {
        specification(0);
        change("openspec/changes/archive/2026-01-01-older", 0);
        change("openspec/changes/archive/2026-01-02-too-large", 2_000);
        change("openspec/changes/archive/2026-01-03-newer", 0);

        List<Diagnostic> warnings = budgetWarnings(read(archiveBudget(1_000, 100, 40)));

        assertEquals(List.of(DiagnosticCode.PARTIAL_INGESTION, DiagnosticCode.INGESTION_BUDGET_HALF_USED),
                warnings.stream().map(Diagnostic::code).toList(), warnings.toString());
    }

    /** A receipt relays a bounded number of warnings: the one that says where the history stops comes first. */
    @Test
    void theWarningOfTheTruncatedHistoryPrecedesThoseOfTheChangesLeftOutAloneAndOfTheCurrentContent() throws IOException {
        specification(0);
        Files.writeString(workspace.resolve("openspec/specs/demo/spec.md"),
                Files.readString(workspace.resolve("openspec/specs/demo/spec.md")) + "\n```\nnever closed\n");
        archivedChanges("2026-01-01-a", "2026-01-02-b", "2026-01-03-c");
        change("openspec/changes/archive/2026-01-04-too-large", 2_000);

        ProviderReadResult result = read(archiveBudget(1_000, 100, 25));

        NormalizedProjectContent content = result.content().orElseThrow();
        List<Diagnostic> warnings = budgetWarnings(result);
        assertEquals(List.of("2026-01-03-c"), keys(content));
        assertEquals(3, content.archivedChangesLeftOut());
        assertTrue(warnings.getFirst().message().startsWith(
                "The archive was read in part, older archived changes left out: 2; the line count exceeds"),
                warnings.toString());
        assertTrue(warnings.stream().anyMatch(warning -> warning.code() == DiagnosticCode.UNCLOSED_CODE_FENCE));
        assertTrue(warnings.stream().anyMatch(
                warning -> "2026-01-04-too-large".equals(warning.details().get("change"))), warnings.toString());
    }

    /** A link under the archive is no way out of the workspace, whatever it is dated. */
    @Test
    void anArchivedDirectoryThatIsALinkOutOfTheWorkspaceIsRefusedAndNothingOfItIsRead(@TempDir Path outside)
            throws Exception {
        specification(0);
        archivedChanges("2026-01-01-a");
        Files.writeString(outside.resolve("proposal.md"), PROPOSAL.replace("Demo", "Outside"));
        assumeTrue(linked(workspace.resolve("openspec/changes/archive/2026-01-02-link"), outside),
                "links cannot be created in this environment");

        ProviderReadResult result = read(linesUpTo(1_000));

        assertEquals(List.of("2026-01-01-a"), keys(result.content().orElseThrow()));
        assertTrue(result.report(ReadCategory.ARCHIVES).orElseThrow().diagnosticCodes()
                .contains(DiagnosticCode.INVALID_SOURCE), result.toString());
        assertEquals(0, result.content().orElseThrow().archivedChangesLeftOut());
    }

    @Test
    void moreArchivedDirectoriesThanTheFileBoundKeepTheMostRecentOnesWithoutARefusal() throws IOException {
        specification(0);
        List<String> names = List.of("2026-01-05-e", "undated", "2026-01-01-a", "2026-01-04-d", "2026-01-03-c");
        for (String name : names) {
            write("openspec/changes/archive/" + name + "/proposal.md", PROPOSAL);
        }

        ProviderReadResult result = read(archiveBudget(1_000_000, 3, 100_000));

        assertEquals(List.of("2026-01-03-c", "2026-01-04-d", "2026-01-05-e"), keys(result.content().orElseThrow()));
        assertEquals(2, result.content().orElseThrow().archivedChangesLeftOut());
        assertEquals("The archive was read in part, older archived changes left out: 2; the file count "
                + "exceeds the budget of the archive: 5 > 3",
                only(budgetWarnings(result)).message());
    }

    /** What is kept depends on the names alone: the day first, the name on one day, the undated names last. */
    @Test
    void theWindowOfTheArchiveDoesNotDependOnTheOrderTheDirectoriesAreEnumeratedIn() {
        List<Path> directories = Stream.of(
                "2026-01-01-a", "2026-01-02-c", "2026-01-02-b", "undated-b", "undated-a", "2025-12-31-z")
                .map(name -> workspace.resolve("openspec/changes/archive").resolve(name)).toList();
        List<String> expected = List.of("2026-01-02-b", "2026-01-02-c", "2026-01-01-a", "2025-12-31-z", "undated-a");
        List<Path> shuffled = new ArrayList<>(directories);

        for (int seed = 0; seed < 20; seed++) {
            Collections.shuffle(shuffled, new Random(seed));
            OpenSpecWorkspaceListing.ArchiveWindow window = OpenSpecWorkspaceListing.mostRecent(
                    shuffled.stream(), 5, OpenSpecWorkspaceListing.MAX_ARCHIVED_DIRECTORIES);

            assertEquals(expected, window.mostRecentFirst().stream().map(OpenSpecChangeRoot::key).toList());
            assertEquals(6, window.directories());
        }
    }

    @Test
    void anArchiveOfMoreDirectoriesThanASourceScanAdmitsIsRefusedBecauseItsCountIsUnknown() {
        Path archive = workspace.resolve("openspec/changes/archive");
        int bound = OpenSpecWorkspaceListing.MAX_ARCHIVED_DIRECTORIES;

        assertEquals(bound, OpenSpecWorkspaceListing.mostRecent(
                IntStream.range(0, bound).mapToObj(index -> archive.resolve("c" + index)), 1, bound).directories());
        ProviderIngestionLimitException refused = assertThrows(ProviderIngestionLimitException.class,
                () -> OpenSpecWorkspaceListing.mostRecent(
                        IntStream.rangeClosed(0, bound).mapToObj(index -> archive.resolve("c" + index)), 1, bound));

        assertEquals("directory count", refused.metric());
        assertFalse(refused.exceededAlone());
    }

    /** The one bound of the archive that refuses the current content: a truncation nobody can count would be silent. */
    @Test
    void anArchiveOfMoreDirectoriesThanTheScanAdmitsRefusesTheWholeReadAndPublishesNothing() throws IOException {
        specification(0);
        archivedChanges("2026-01-01-a", "2026-01-02-b", "2026-01-03-c");

        ProviderReadResult admitted = readWithAtMost(3);
        ProviderReadResult refused = readWithAtMost(2);

        assertEquals(3, admitted.content().orElseThrow().changes().size());
        assertTrue(refused.content().isEmpty());
        assertTrue(refused.categoryReports().stream().allMatch(report -> report.status() == ReadCategoryStatus.FAILED),
                refused.categoryReports().toString());
        Diagnostic refusal = only(refused.diagnostics());
        assertEquals(DiagnosticCode.INVALID_SOURCE, refusal.code());
        assertTrue(refusal.message().contains("directory count exceeds the bound of a source scan: more than 2"),
                refusal.message());
    }

    @Test
    void theCurrentContentPastHalfOfABoundIsAnnouncedAndPublished() throws IOException {
        specification(ProviderIngestionBudget.DEFAULT.maxLines() / 2);

        NormalizedProjectContent content = ingest();

        assertEquals(1, content.requirements().size());
        Diagnostic warning = only(content.diagnostics());
        assertEquals(DiagnosticCode.INGESTION_BUDGET_HALF_USED, warning.code());
        assertEquals(DiagnosticSeverity.WARNING, warning.severity());
        assertEquals(Map.of("provider", "openspec", "group", "current"), warning.details());
        assertTrue(warning.message().startsWith("The current session of the read used more than half of its budget: line count"),
                warning.message());
        assertTrue(warning.message().endsWith(" of 100000"), warning.message());
    }

    @Test
    void anArchivePastHalfOfABoundIsAnnouncedOnlyWhenItWasReadWhole() throws IOException {
        specification(0);
        archivedChanges("2026-01-01-a", "2026-01-02-b");

        List<Diagnostic> whole = budgetWarnings(read(linesUpTo(30)));
        List<Diagnostic> partial = budgetWarnings(read(linesUpTo(20)));
        List<Diagnostic> underHalf = budgetWarnings(read(linesUpTo(1_000)));

        assertEquals(DiagnosticCode.INGESTION_BUDGET_HALF_USED, only(whole).code());
        assertEquals("archive", only(whole).details().get("group"));
        assertEquals(DiagnosticCode.PARTIAL_INGESTION, only(partial).code());
        assertEquals(List.of(), underHalf);
    }

    @Test
    void anArchiveAndACurrentContentThatFitApartButNotTogetherAreBothReadWhole() throws IOException {
        specification(2 * LONG);
        change("openspec/changes/archive/2026-01-01-a", LONG);
        change("openspec/changes/archive/2026-01-02-b", LONG);

        NormalizedProjectContent content = ingest();

        assertEquals(1, content.requirements().size());
        assertEquals(List.of("2026-01-01-a", "2026-01-02-b"), keys(content));
    }

    private NormalizedProjectContent ingest() {
        return new ProjectContentIngestion(new OpenSpecSpecificationContentReader()).read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());
    }

    private ProviderReadResult readWithAtMost(int archivedDirectories) {
        return new OpenSpecSpecificationContentReader(archivedDirectories).read(
                new ProviderReadRequest(workspace, ProjectSpecificationId.generate(), EnumSet.allOf(ReadCategory.class)),
                new StableTestIdentityResolver());
    }

    private ProviderReadResult read(ProviderIngestionBudget.Session archive) throws IOException {
        return new OpenSpecSpecificationContentReader().read(
                new ProviderReadRequest(workspace, ProjectSpecificationId.generate(), EnumSet.allOf(ReadCategory.class)),
                new StableTestIdentityResolver(),
                ProviderIngestionBudget.DEFAULT.open(SafeWorkspaceFileResolver.rootedAt(workspace)),
                archive);
    }

    private ProviderIngestionBudget.Session linesUpTo(int maxLines) throws IOException {
        return archiveBudget(1_000_000, 100, maxLines);
    }

    private ProviderIngestionBudget.Session archiveBudget(int maxDocumentBytes, int maxFiles, int maxLines)
            throws IOException {
        return archiveBudget(maxDocumentBytes, maxFiles, ProviderIngestionBudget.DEFAULT.maxAggregateBytes(), maxLines);
    }

    private ProviderIngestionBudget.Session archiveBudget(
            int maxDocumentBytes, int maxFiles, long maxAggregateBytes, int maxLines) throws IOException {
        ProviderIngestionBudget defaults = ProviderIngestionBudget.DEFAULT;
        return new ProviderIngestionBudget(maxDocumentBytes, maxFiles, maxAggregateBytes, maxLines,
                defaults.maxBlocks(), defaults.maxEntities(), defaults.maxEvidenceBytes())
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
    }

    private ProviderIngestionBudget.Session counting(int maxBlocks, int maxEntities) throws IOException {
        ProviderIngestionBudget defaults = ProviderIngestionBudget.DEFAULT;
        return new ProviderIngestionBudget(defaults.maxDocumentBytes(), defaults.maxFiles(),
                defaults.maxAggregateBytes(), defaults.maxLines(), maxBlocks, maxEntities, defaults.maxEvidenceBytes())
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
    }

    /** Links {@code link} to a directory: by a junction on a Windows account without the symbolic-link privilege. */
    private static boolean linked(Path link, Path target) throws Exception {
        try {
            Files.createSymbolicLink(link, target);
            return true;
        } catch (UnsupportedOperationException | IOException | SecurityException unsupported) {
            Path shell = Path.of(System.getenv().getOrDefault("SystemRoot", ""), "System32", "cmd.exe");
            if (!Files.isRegularFile(shell)) {
                return false;
            }
            Process junction = new ProcessBuilder(
                    shell.toString(), "/d", "/c", "mklink", "/J", link.toString(), target.toString())
                    .redirectErrorStream(true).start();
            junction.getInputStream().readAllBytes();
            return junction.waitFor() == 0;
        }
    }

    /** What the read says beside the categories no OpenSpec workspace provides, which every full request names. */
    private static List<Diagnostic> budgetWarnings(ProviderReadResult result) {
        return result.content().orElseThrow().diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() != DiagnosticCode.OPTIONAL_CAPABILITY_UNAVAILABLE).toList();
    }

    private static Diagnostic only(List<Diagnostic> diagnostics) {
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        return diagnostics.getFirst();
    }

    private void archivedChanges(String... names) throws IOException {
        for (String name : names) {
            change("openspec/changes/archive/" + name, 0);
        }
    }

    private static List<String> keys(NormalizedProjectContent content) {
        return content.changes().stream().map(ChangeProposal::key).map(key -> key.orElseThrow()).sorted().toList();
    }

    private void specification(int fillerLines) throws IOException {
        write("openspec/config.yaml", "schema: spec-driven\n");
        write("openspec/specs/demo/spec.md", """
                # Specification demo

                ## Requirements

                ### Requirement: Readable
                The system SHALL read it.

                #### Scenario: Read
                - **WHEN** it is read
                - **THEN** it is normalized
                """ + "\n".repeat(fillerLines));
    }

    private void change(String directory, int fillerLines) throws IOException {
        write(directory + "/proposal.md", PROPOSAL);
        write(directory + "/design.md", "## Decisions\n\n### Decide\n\nBecause.\n");
        write(directory + "/tasks.md", "- [x] 1.1 Do it\n" + "\n".repeat(fillerLines));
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
