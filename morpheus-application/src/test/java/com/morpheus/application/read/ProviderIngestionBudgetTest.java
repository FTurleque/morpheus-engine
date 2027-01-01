package com.morpheus.application.read;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.function.Executable;

import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.provider.ProviderId;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProviderIngestionBudgetTest {

    @Test
    void acceptsExactBoundariesAndRejectsPlusOne() {
        ProviderIngestionBudget budget = new ProviderIngestionBudget(10, 2, 20, 3, 4, 5, 6);

        assertDoesNotThrow(() -> budget.requireDocumentBytes(10, "doc"));
        assertDoesNotThrow(() -> budget.requireFiles(2, "corpus"));
        assertDoesNotThrow(() -> budget.requireAggregateBytes(20, "corpus"));
        assertDoesNotThrow(() -> budget.requireLines(3, "doc"));
        assertDoesNotThrow(() -> budget.requireBlocks(4, "doc"));
        assertDoesNotThrow(() -> budget.requireEntities(5, "doc"));
        assertDoesNotThrow(() -> budget.requireEvidenceBytes(6, "evidence"));

        IllegalArgumentException documentBytes = assertThrows(
                IllegalArgumentException.class, () -> budget.requireDocumentBytes(11, "doc"));
        assertEquals("provider ingestion document bytes exceeds budget for doc: 11 > 10", documentBytes.getMessage());
        IllegalArgumentException files = assertThrows(
                IllegalArgumentException.class, () -> budget.requireFiles(3, "corpus"));
        assertEquals("provider ingestion file count for the whole read exceeds the budget: "
                + "3 > 2, reached while reading corpus", files.getMessage());
        IllegalArgumentException aggregateBytes = assertThrows(
                IllegalArgumentException.class, () -> budget.requireAggregateBytes(21, "corpus"));
        assertEquals("provider ingestion aggregate bytes for the whole read exceeds the budget: "
                + "21 > 20, reached while reading corpus",
                aggregateBytes.getMessage());
        IllegalArgumentException lines = assertThrows(
                IllegalArgumentException.class, () -> budget.requireLines(4, "doc"));
        assertEquals("provider ingestion line count for the whole read exceeds the budget: "
                + "4 > 3, reached while reading doc", lines.getMessage());
        IllegalArgumentException blocks = assertThrows(
                IllegalArgumentException.class, () -> budget.requireBlocks(5, "doc"));
        assertEquals("provider ingestion block count for the whole read exceeds the budget: "
                + "5 > 4, reached while reading doc", blocks.getMessage());
        IllegalArgumentException entities = assertThrows(
                IllegalArgumentException.class, () -> budget.requireEntities(6, "doc"));
        assertEquals("provider ingestion entity count for the whole read exceeds the budget: "
                + "6 > 5, reached while reading doc", entities.getMessage());
        IllegalArgumentException evidenceBytes = assertThrows(
                IllegalArgumentException.class, () -> budget.requireEvidenceBytes(7, "evidence"));
        assertEquals("provider ingestion evidence bytes for the whole read exceeds the budget: "
                + "7 > 6, reached while reading evidence",
                evidenceBytes.getMessage());
    }

    /**
     * The six quantities counted over the whole session: the refusal states the total of the whole read, and names the
     * source only as where the read stopped, never as the cause.
     */
    @Test
    void everyCumulativeQuantityIsRefusedForTheWholeRead() {
        ProviderIngestionBudget budget = new ProviderIngestionBudget(10, 2, 20, 3, 4, 5, 6);

        assertWholeRead("file count", "3 > 2", () -> budget.requireFiles(3, "small.md"));
        assertWholeRead("aggregate bytes", "21 > 20", () -> budget.requireAggregateBytes(21, "small.md"));
        assertWholeRead("line count", "4 > 3", () -> budget.requireLines(4, "small.md"));
        assertWholeRead("block count", "5 > 4", () -> budget.requireBlocks(5, "small.md"));
        assertWholeRead("entity count", "6 > 5", () -> budget.requireEntities(6, "small.md"));
        assertWholeRead("evidence bytes", "7 > 6", () -> budget.requireEvidenceBytes(7, "small.md"));
    }

    private static void assertWholeRead(
            String metric, String totalAndMaximum, org.junit.jupiter.api.function.Executable check) {
        ProviderIngestionLimitException refused = assertThrows(ProviderIngestionLimitException.class, check);
        assertEquals("provider ingestion " + metric + " for the whole read exceeds the budget: " + totalAndMaximum
                + ", reached while reading small.md", refused.getMessage());
        assertFalse(refused.getMessage().contains("exceeds budget for small.md"), refused::getMessage);
    }

    @Test
    void rejectsIncoherentConfiguration() {
        IllegalArgumentException documentAboveAggregate = assertThrows(IllegalArgumentException.class,
                () -> new ProviderIngestionBudget(21, 2, 20, 3, 4, 5, 6));
        assertEquals("maxDocumentBytes must not exceed maxAggregateBytes", documentAboveAggregate.getMessage());
        IllegalArgumentException noDocumentBytes = assertThrows(IllegalArgumentException.class,
                () -> new ProviderIngestionBudget(0, 2, 20, 3, 4, 5, 6));
        assertEquals("maxDocumentBytes must be >= 1", noDocumentBytes.getMessage());
    }

    @Test
    void sessionRejectsManySmallFilesAndDoesNotAdvanceAfterFailure(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("a.md"), "12345");
        Files.writeString(workspace.resolve("b.md"), "67890");
        Files.writeString(workspace.resolve("c.md"), "x");
        ProviderIngestionBudget budget = new ProviderIngestionBudget(5, 2, 10, 3, 3, 3, 10);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        assertEquals("12345", session.readDocument(Path.of("a.md")));
        assertEquals("67890", session.readDocument(Path.of("b.md")));
        assertThrows(ProviderIngestionLimitException.class, () -> session.readDocument(Path.of("c.md")));
        assertEquals(2, session.fileCount());
        assertEquals(10, session.aggregateBytes());
    }

    /**
     * The file budget alone: every other budget has room, so only the file count can refuse the second read. The test
     * above also exhausts the aggregate bytes, which refused the read even with the file check removed (PIT-AUD-3).
     */
    @Test
    void theFileBudgetAloneRefusesTheReadPastIt(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("a.md"), "a");
        Files.writeString(workspace.resolve("b.md"), "b");
        var session = new ProviderIngestionBudget(10, 1, 100, 10, 10, 10, 10)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));

        assertEquals("a", session.readDocument(Path.of("a.md")));
        ProviderIngestionLimitException refused = assertThrows(ProviderIngestionLimitException.class,
                () -> session.readDocument(Path.of("b.md")));

        assertEquals("provider ingestion file count for the whole read exceeds the budget: "
                + "2 > 1, reached while reading b.md", refused.getMessage());
        assertEquals(1, session.fileCount());
    }

    /** The exact half of a bound is not announced; one unit more of any of them is, by one warning. */
    @Test
    void aSessionAnnouncesEachBoundOfWhichItUsedMoreThanHalf(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("a.md"), "1\n2\n");
        Files.writeString(workspace.resolve("b.md"), "3\n");
        var session = new ProviderIngestionBudget(10, 10, 100, 4, 10, 10, 10)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
        ProviderId provider = new ProviderId("some");

        session.readDocument(Path.of("a.md"));
        assertEquals(2, session.lineCount());
        assertEquals(List.of(), session.halfUsedWarnings(provider, "current"), "two of four lines");

        session.readDocument(Path.of("b.md"));
        assertEquals(List.of(new Diagnostic(DiagnosticCode.INGESTION_BUDGET_HALF_USED, DiagnosticSeverity.WARNING,
                        "The current session of the read used more than half of its budget: line count 3 of 4",
                        Map.of("provider", "some", "group", "current"), Optional.empty())),
                session.halfUsedWarnings(provider, "current"));
    }

    @Test
    void everyCumulativeBoundIsAnnouncedUnderItsNameInTheOrderTheyAreDeclared(@TempDir Path workspace)
            throws Exception {
        Files.writeString(workspace.resolve("a.md"), "12345");
        var session = new ProviderIngestionBudget(5, 1, 5, 1, 1, 1, 10)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
        session.readDocument(Path.of("a.md"));
        session.addBlocks(1, "a.md");
        session.addEntities(1, "a.md");
        session.addEvidenceLines(List.of("12345"), 1, 1);

        assertEquals(List.of("file count 1 of 1", "aggregate bytes 5 of 5", "line count 1 of 1", "block count 1 of 1",
                        "entity count 1 of 1", "evidence bytes 6 of 10"),
                session.halfUsedWarnings(new ProviderId("some"), "archive").stream()
                        .map(warning -> warning.message().replace(
                                "The archive session of the read used more than half of its budget: ", ""))
                        .toList());
    }

    /** The line budget alone, across two reads: one line short of it after the first, two lines past it after. */
    @Test
    void theLineBudgetAloneRefusesTheReadPastIt(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("a.md"), "1\n2\n");
        Files.writeString(workspace.resolve("b.md"), "3\n4\n");
        var session = new ProviderIngestionBudget(10, 10, 100, 3, 10, 10, 10)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));

        session.readDocument(Path.of("a.md"));
        ProviderIngestionLimitException refused = assertThrows(ProviderIngestionLimitException.class,
                () -> session.readDocument(Path.of("b.md")));

        assertEquals("provider ingestion line count for the whole read exceeds the budget: "
                + "4 > 3, reached while reading b.md", refused.getMessage());
        assertEquals(2, session.lineCount());
    }

    /** A reader that may leave an item out needs to know whether it would fit in an empty session. */
    @Test
    void aRefusalSaysWhetherTheItemExceedsTheBoundByItselfAndThenGivesItsOwnAmount(@TempDir Path workspace)
            throws Exception {
        Files.writeString(workspace.resolve("a.md"), "1\n2\n");
        Files.writeString(workspace.resolve("long.md"), "1\n2\n3\n4\n");
        var session = new ProviderIngestionBudget(10, 10, 100, 3, 3, 3, 10)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
        session.readDocument(Path.of("a.md"));
        session.addBlocks(2, "a.md");
        session.addEntities(2, "a.md");

        assertAlone("line count", () -> session.readDocument(Path.of("long.md")));
        assertAlone("block count", () -> session.addBlocks(4, "long.md"));
        assertAlone("entity count", () -> session.addEntities(4, "long.md"));
        for (Executable fitting : List.<Executable>of(
                () -> session.readDocument(Path.of("a.md")),
                () -> session.addBlocks(3, "a.md"),
                () -> session.addEntities(3, "a.md"))) {
            assertFalse(assertThrows(ProviderIngestionLimitException.class, fitting).exceededAlone());
        }
    }

    /** Each document was read whole before its lines were counted: refusing it does not give its bytes back. */
    @Test
    void documentsRefusedForTheirOwnLinesStillUseUpTheAggregateBytes(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("long.md"), "1\n2\n3\n4\n");
        var session = new ProviderIngestionBudget(10, 10, 20, 3, 3, 3, 10)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));

        assertTrue(refusedLongDocument(session).exceededAlone());
        assertEquals(1, session.fileCount());
        assertEquals(8, session.aggregateBytes());
        assertTrue(refusedLongDocument(session).exceededAlone());

        ProviderIngestionLimitException stop = refusedLongDocument(session);
        assertFalse(stop.exceededAlone());
        assertEquals("aggregate bytes", stop.metric());
        assertEquals(16, session.aggregateBytes());
    }

    private static ProviderIngestionLimitException refusedLongDocument(ProviderIngestionBudget.Session session) {
        Path document = Path.of("long.md");
        return assertThrows(ProviderIngestionLimitException.class, () -> session.readDocument(document));
    }

    private static void assertAlone(String metric, Executable read) {
        ProviderIngestionLimitException refused = assertThrows(ProviderIngestionLimitException.class, read);
        assertTrue(refused.exceededAlone(), metric);
        assertEquals(metric, refused.metric());
        assertEquals("4 > 3", refused.amount());
        assertEquals("provider ingestion " + metric + " for the whole read exceeds the budget: 6 > 3, "
                + "reached while reading long.md", refused.getMessage());
    }

    @Test
    void sessionRejectsAggregateBytesAcrossManySmallFiles(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("a.md"), "12345");
        Files.writeString(workspace.resolve("b.md"), "67890");
        Files.writeString(workspace.resolve("c.md"), "x");
        ProviderIngestionBudget budget = new ProviderIngestionBudget(5, 3, 10, 3, 3, 3, 10);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        session.readDocument(Path.of("a.md"));
        session.readDocument(Path.of("b.md"));

        assertThrows(ProviderIngestionLimitException.class, () -> session.readDocument(Path.of("c.md")));
        assertEquals(2, session.fileCount());
        assertEquals(10, session.aggregateBytes());
    }

    @Test
    void sessionRejectsOversizedDocumentWithoutAdvancingCounters(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("large.md"), "123456");
        ProviderIngestionBudget budget = new ProviderIngestionBudget(5, 1, 10, 1, 1, 1, 5);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        assertThrows(
                ProviderIngestionLimitException.class,
                () -> session.readDocument(Path.of("large.md")));
        assertEquals(0, session.fileCount());
        assertEquals(0, session.aggregateBytes());
    }

    @Test
    void sessionRejectsCumulativeEvidenceFilesAndDoesNotAdvanceAfterFailure(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("a.txt"), "1234");
        Files.writeString(workspace.resolve("b.txt"), "5678");
        ProviderIngestionBudget budget = new ProviderIngestionBudget(10, 3, 30, 10, 10, 10, 6);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        assertEquals("1234", session.readEvidence(Path.of("a.txt")));
        assertThrows(ProviderIngestionLimitException.class, () -> session.readEvidence(Path.of("b.txt")));

        assertEquals(1, session.fileCount());
        assertEquals(4, session.aggregateBytes());
        assertEquals(4, session.evidenceBytes());
    }

    @Test
    void sessionRejectsCumulativeInlineEvidenceFragmentsWithoutAdvancingCounter(@TempDir Path workspace) throws Exception {
        ProviderIngestionBudget budget = new ProviderIngestionBudget(10, 3, 30, 10, 10, 10, 6);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        session.addEvidenceFragment("1234", "blocks.md");
        assertThrows(
                ProviderIngestionLimitException.class,
                () -> session.addEvidenceFragment("567", "blocks.md"));

        assertEquals(4, session.evidenceBytes());
    }

    @Test
    void aFileLargerThanTheRemainingAggregateIsReportedAsAnAggregateOverrun(@TempDir Path workspace)
            throws Exception {
        Files.writeString(workspace.resolve("a.md"), "12345678");
        Files.writeString(workspace.resolve("b.md"), "123456");
        ProviderIngestionBudget budget = new ProviderIngestionBudget(10, 3, 12, 10, 10, 10, 10);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        session.readDocument(Path.of("a.md"));
        ProviderIngestionLimitException failure = assertThrows(
                ProviderIngestionLimitException.class, () -> session.readDocument(Path.of("b.md")));

        assertTrue(failure.getMessage().contains("aggregate bytes"), failure::getMessage);
        assertEquals(1, session.fileCount());
        assertEquals(8, session.aggregateBytes());
    }

    @Test
    void anEvidenceFileLargerThanTheDocumentBoundIsReportedAsADocumentOverrun(@TempDir Path workspace)
            throws Exception {
        Files.writeString(workspace.resolve("large.txt"), "123456");
        ProviderIngestionBudget budget = new ProviderIngestionBudget(5, 3, 30, 10, 10, 10, 10);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        ProviderIngestionLimitException failure = assertThrows(
                ProviderIngestionLimitException.class, () -> session.readEvidence(Path.of("large.txt")));

        assertTrue(failure.getMessage().contains("document bytes"), failure::getMessage);
        assertEquals(0, session.evidenceBytes());
    }

    @Test
    void aBudgetRefusalNamesAFileInASubdirectoryWithForwardSlashesAndNoServerLocation(@TempDir Path workspace)
            throws Exception {
        Files.createDirectories(workspace.resolve("docs"));
        Files.writeString(workspace.resolve("docs/big.md"), "123456");
        ProviderIngestionBudget budget = new ProviderIngestionBudget(5, 3, 30, 10, 10, 10, 6);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        ProviderIngestionLimitException failure = assertThrows(
                ProviderIngestionLimitException.class, () -> session.readDocument(Path.of("docs", "big.md")));

        assertEquals("provider ingestion document bytes exceeds budget for docs/big.md: more than 5",
                failure.getMessage());
        assertFalse(ServerLocationDisclosure.namesAServerLocation(failure.getMessage()), failure::getMessage);
    }

    @Test
    void citedEvidenceLinesAreRefusedUnderTheNameOfTheDocumentTheSessionReadLast(@TempDir Path workspace)
            throws Exception {
        Files.createDirectories(workspace.resolve("docs"));
        Files.writeString(workspace.resolve("docs/spec.md"), "ab");
        Files.writeString(workspace.resolve("docs/other.md"), "abc");
        var session = new ProviderIngestionBudget(5, 3, 30, 10, 10, 10, 4)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));

        session.readDocument(Path.of("docs", "spec.md"));
        session.addEvidenceLines(List.of("a"), 1, 1);
        session.readDocument(Path.of("docs", "other.md"));
        ProviderIngestionLimitException failure = assertThrows(
                ProviderIngestionLimitException.class, () -> session.addEvidenceLines(List.of("abc"), 1, 1));

        assertEquals("provider ingestion evidence bytes for the whole read exceeds the budget: "
                + "6 > 4, reached while reading docs/other.md",
                failure.getMessage());
        assertEquals(2, session.evidenceBytes(), "refused lines do not advance the counter");
    }

    @Test
    void evidenceLinesWithoutADocumentReadByTheSessionAreRefusedAsAMisuse(@TempDir Path workspace)
            throws Exception {
        var session = new ProviderIngestionBudget(5, 3, 30, 10, 10, 10, 4)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));

        IllegalStateException failure = assertThrows(
                IllegalStateException.class, () -> session.addEvidenceLines(List.of("a"), 1, 1));

        assertEquals("evidence lines are cited from a document this session has read", failure.getMessage());
        assertEquals(0, session.evidenceBytes());
    }

    /**
     * A specification cites the whole file, then each requirement, then each scenario: a scenario line is cited three
     * times and counted once, at its bytes and one for its end.
     */
    @Test
    void aLineCitedSeveralTimesFromTheSameDocumentIsCountedOnce(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("spec.md"), "abc\ndé\nghi\n");
        var session = new ProviderIngestionBudget(50, 3, 50, 10, 10, 10, 50)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
        List<String> lines = session.readDocument(Path.of("spec.md")).lines().toList();

        session.addEvidenceLines(lines, 2, 3);
        session.addEvidenceLines(lines, 1, 3);
        session.addEvidenceLines(lines, 3, 3);
        session.addEvidenceLines(lines, 1, 2);

        assertEquals((3 + 1) + (3 + 1) + (3 + 1), session.evidenceBytes(),
                "three lines, each at its UTF-8 bytes and one for its end, whatever the citations");
    }

    @Test
    void theNextDocumentReadStartsItsCitedLinesAnew(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("a.md"), "abc\n");
        Files.writeString(workspace.resolve("b.md"), "abc\n");
        var session = new ProviderIngestionBudget(50, 3, 50, 10, 10, 10, 50)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));

        session.addEvidenceLines(session.readDocument(Path.of("a.md")).lines().toList(), 1, 1);
        session.addEvidenceLines(session.readDocument(Path.of("b.md")).lines().toList(), 1, 1);

        assertEquals(8, session.evidenceBytes(), "the same line of two documents is two cited lines");
    }

    @Test
    void refusedLinesAreNotRememberedAsCited(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("spec.md"), "abc\ndef\nghi\n");
        var session = new ProviderIngestionBudget(50, 3, 50, 10, 10, 10, 9)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
        List<String> lines = session.readDocument(Path.of("spec.md")).lines().toList();

        session.addEvidenceLines(lines, 1, 1);
        ProviderIngestionLimitException failure = assertThrows(
                ProviderIngestionLimitException.class, () -> session.addEvidenceLines(lines, 1, 3));
        assertEquals("provider ingestion evidence bytes for the whole read exceeds the budget: "
                + "12 > 9, reached while reading spec.md", failure.getMessage());
        session.addEvidenceLines(lines, 2, 2);

        assertEquals(8, session.evidenceBytes(), "the second line was refused, not counted, and is counted when cited");
    }

    @Test
    void citedLinesOutsideTheDocumentAreRefusedByName(@TempDir Path workspace) throws Exception {
        Files.writeString(workspace.resolve("spec.md"), "abc\n");
        var session = new ProviderIngestionBudget(50, 3, 50, 10, 10, 10, 50)
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
        List<String> lines = session.readDocument(Path.of("spec.md")).lines().toList();

        IllegalArgumentException beyond = assertThrows(
                IllegalArgumentException.class, () -> session.addEvidenceLines(lines, 1, 2));
        IllegalArgumentException reversed = assertThrows(
                IllegalArgumentException.class, () -> session.addEvidenceLines(lines, 1, 0));

        assertEquals("cited lines 1 to 2 are not lines of a document of 1 lines", beyond.getMessage());
        assertEquals("cited lines 1 to 0 are not lines of a document of 1 lines", reversed.getMessage());
        assertEquals(0, session.evidenceBytes());
    }

    /**
     * A limit is recognized by the resolver's exception type, never by a phrase in its message: a file whose name
     * happens to contain that phrase and fails for another reason keeps its own failure.
     */
    @Test
    void aFailureThatOnlyMentionsTheLimitPhraseIsNotReportedAsABudgetOverrun(@TempDir Path workspace)
            throws Exception {
        Path misleading = Path.of("exceeds maximum input size.md");
        Files.write(workspace.resolve(misleading), new byte[]{(byte) 0xC3, (byte) 0x28});
        ProviderIngestionBudget budget = new ProviderIngestionBudget(10, 3, 30, 10, 10, 10, 6);
        var session = budget.open(SafeWorkspaceFileResolver.rootedAt(workspace));

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> session.readDocument(misleading));

        assertFalse(failure instanceof ProviderIngestionLimitException, failure::toString);
        assertTrue(failure.getMessage().contains("not valid UTF-8"), failure::getMessage);
    }
}
