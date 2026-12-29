package com.morpheus.provider.openspec;

import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A directory or a document of the workspace that is reached by a link is refused under the name of the link alone. */
class OpenSpecLinkedDirectoryRefusalTest {
    private static final String SECRET = "dossier-client-alpha";
    private static final String CHANGES = "openspec/changes";
    private static final String ARCHIVE = "openspec/changes/archive";
    private static final String SPECS = "openspec/specs";

    @TempDir
    Path workspace;
    @TempDir
    Path outside;

    private final TestLinks links = new TestLinks();

    @BeforeEach
    void aWorkspaceBesideADirectoryItDoesNotOwn() throws IOException {
        write(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        write(outside, SECRET + "/kept.txt", "kept");
    }

    @AfterEach
    void theLinksAreRemovedAndTheirTargetIsKept() throws IOException {
        links.close();
        assertEquals("kept", Files.readString(outside.resolve(SECRET).resolve("kept.txt")));
    }

    @Test
    void aLinkedArchiveIsRefusedByItsNameAndNothingItHoldsIsNamed() throws Exception {
        change(CHANGES + "/add-audit");
        links.link(at(ARCHIVE), outside);

        ProviderReadResult result = read();

        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.ARCHIVES);
        assertStatus(ReadCategoryStatus.PARTIAL, result, ReadCategory.CHANGES);
        assertEquals(List.of("add-audit"), keys(result));
        assertEquals(0, result.content().orElseThrow().archivedChangesLeftOut());
        assertOnlyRefusal(result, ARCHIVE);
        assertNothingIsPublished();
    }

    @Test
    void aLinkedArchiveWithoutAnyActiveChangeFailsTheChanges() throws Exception {
        Files.createDirectories(at(CHANGES));
        links.link(at(ARCHIVE), outside);

        ProviderReadResult result = read();

        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.ARCHIVES);
        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.CHANGES);
        assertOnlyRefusal(result, ARCHIVE);
    }

    @Test
    void aLinkedChangesDirectoryIsRefusedOnceWhetherItsTargetHoldsAnArchiveOrNot() throws Exception {
        links.link(at(CHANGES), outside);

        ProviderReadResult withoutArchive = read();
        Files.createDirectories(outside.resolve("archive").resolve("2026-01-01-" + SECRET));
        ProviderReadResult withArchive = read();

        for (ProviderReadResult result : List.of(withoutArchive, withArchive)) {
            assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.CHANGES);
            assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.ARCHIVES);
            assertOnlyRefusal(result, CHANGES);
        }
        assertEquals(withoutArchive.categoryReports(), withArchive.categoryReports());
        assertNothingIsPublished();
    }

    @Test
    void aLinkedChangeIsRefusedInTheSameWordsWhateverItsTargetIs() throws Exception {
        change(CHANGES + "/add-audit");
        links.link(at(CHANGES + "/linked"), outside);

        ProviderReadResult withoutProposal = read();
        write(outside, "proposal.md", "# Proposal: Outside\n\n## Intent\n\nOutside.\n");
        ProviderReadResult withProposal = read();
        links.close();
        links.link(at(CHANGES + "/linked"), outside.resolve("absent-" + SECRET));
        ProviderReadResult broken = read();

        for (ProviderReadResult result : List.of(withoutProposal, withProposal, broken)) {
            assertStatus(ReadCategoryStatus.PARTIAL, result, ReadCategory.CHANGES);
            assertStatus(ReadCategoryStatus.PARTIAL, result, ReadCategory.REQUIREMENT_DELTAS);
            assertEquals(List.of("add-audit"), keys(result));
            assertEquals(refusals(withoutProposal), refusals(result));
            assertOnlyRefusal(result, CHANGES + "/linked");
        }
        assertNothingIsPublished();
    }

    @Test
    void aLinkToAFileAmongTheChangesIsRefusedLikeAnyOther() throws Exception {
        change(CHANGES + "/add-audit");
        links.link(at(CHANGES + "/linked"), outside.resolve(SECRET).resolve("kept.txt"));

        ProviderReadResult result = read();

        assertStatus(ReadCategoryStatus.PARTIAL, result, ReadCategory.CHANGES);
        assertOnlyRefusal(result, CHANGES + "/linked");
    }

    @Test
    void aBrokenLinkIsRefusedAndNeverReadAsAnAbsence() throws Exception {
        for (String directory : List.of(CHANGES, SPECS)) {
            links.link(at(directory), outside.resolve("absent-" + SECRET));
        }

        ProviderReadResult result = read();

        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.CHANGES);
        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.CURRENT_SPECIFICATIONS);
        assertEquals(List.of(SPECS, CHANGES),
                refusals(result).stream().map(refusal -> refusal.source().orElseThrow()).toList());
        assertNothingOutsideIsNamed(result);
        assertNothingIsPublished();
    }

    @Test
    void aBrokenLinkToTheArchiveIsRefused() throws Exception {
        change(CHANGES + "/add-audit");
        links.link(at(ARCHIVE), outside.resolve("absent-" + SECRET));

        ProviderReadResult result = read();

        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.ARCHIVES);
        assertOnlyRefusal(result, ARCHIVE);
    }

    @Test
    void aLinkedSpecificationsDirectoryIsRefusedWithoutAnExceptionLeavingTheRead() throws Exception {
        write(outside, SECRET + "/spec.md", "# Outside\n");
        links.link(at(SPECS), outside);

        ProviderReadResult result = read();

        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.CURRENT_SPECIFICATIONS);
        assertOnlyRefusal(result, SPECS);
        assertNothingIsPublished();
    }

    @Test
    void theLinkedSpecificationsOfAChangeAreRefusedByTheirName() throws Exception {
        change(CHANGES + "/add-audit");
        write(outside, SECRET + "/spec.md", "## ADDED Requirements\n");
        links.link(at(CHANGES + "/add-audit/specs"), outside);

        ProviderReadResult result = read();
        links.close();
        links.link(at(CHANGES + "/add-audit/specs"), outside.resolve("absent-" + SECRET));
        ProviderReadResult broken = read();

        for (ProviderReadResult refused : List.of(result, broken)) {
            assertStatus(ReadCategoryStatus.FAILED, refused, ReadCategory.REQUIREMENT_DELTAS);
            assertStatus(ReadCategoryStatus.READ, refused, ReadCategory.CHANGES);
            assertOnlyRefusal(refused, CHANGES + "/add-audit/specs");
        }
        assertNothingIsPublished();
    }

    @Test
    void aLinkFurtherDownTheSpecificationsIsRefusedByItsNameBrokenOrNot() throws Exception {
        Files.createDirectories(at(SPECS + "/demo"));
        write(outside, SECRET + "/spec.md", "# Outside\n");
        links.link(at(SPECS + "/demo/linked"), outside);

        ProviderReadResult result = read();
        links.close();
        links.link(at(SPECS + "/demo/linked"), outside.resolve("absent-" + SECRET));
        ProviderReadResult broken = read();

        for (ProviderReadResult refused : List.of(result, broken)) {
            assertStatus(ReadCategoryStatus.FAILED, refused, ReadCategory.CURRENT_SPECIFICATIONS);
            assertOnlyRefusal(refused, SPECS + "/demo/linked", "OpenSpec traversal refuses symbolic link: ");
        }
    }

    @Test
    void aLinkedArchivedChangeIsRefusedInTheWindowReadAndOnlyCountedOutsideIt() throws Exception {
        change(ARCHIVE + "/2026-01-02-b");
        change(ARCHIVE + "/2026-01-03-c");
        links.link(at(ARCHIVE + "/2026-01-01-linked"), outside);

        ProviderReadResult beyondTheFiles = read(archiveBudget(2, 100_000));
        ProviderReadResult beyondTheLines = read(archiveBudget(100, 8));
        ProviderReadResult inTheWindow = read(archiveBudget(100, 100_000));

        assertEquals(List.of("2026-01-02-b", "2026-01-03-c"), keys(beyondTheFiles));
        assertEquals(1, beyondTheFiles.content().orElseThrow().archivedChangesLeftOut());
        assertEquals(List.of("2026-01-03-c"), keys(beyondTheLines));
        assertEquals(2, beyondTheLines.content().orElseThrow().archivedChangesLeftOut());
        for (ProviderReadResult truncated : List.of(beyondTheFiles, beyondTheLines)) {
            assertStatus(ReadCategoryStatus.PARTIAL, truncated, ReadCategory.ARCHIVES);
            assertEquals(List.of(), refusals(truncated));
            assertFalse(texts(truncated).contains("linked"), texts(truncated));
        }
        assertStatus(ReadCategoryStatus.PARTIAL, inTheWindow, ReadCategory.ARCHIVES);
        assertEquals(List.of("2026-01-02-b", "2026-01-03-c"), keys(inTheWindow));
        assertEquals(0, inTheWindow.content().orElseThrow().archivedChangesLeftOut());
        assertOnlyRefusal(inTheWindow, ARCHIVE + "/2026-01-01-linked");
        assertNothingIsPublished();
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "junctions exist on Windows only")
    void aWindowsJunctionIsRefusedAsASymbolicLinkIs() throws Exception {
        change(CHANGES + "/add-audit");
        links.junction(at(ARCHIVE), outside);

        ProviderReadResult result = read();

        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.ARCHIVES);
        assertStatus(ReadCategoryStatus.PARTIAL, result, ReadCategory.CHANGES);
        assertOnlyRefusal(result, ARCHIVE);
        assertNothingIsPublished();
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "junctions exist on Windows only")
    void aBrokenWindowsJunctionIsRefusedWhereverItStands() throws Exception {
        change(CHANGES + "/add-audit");
        Files.createDirectories(at(SPECS + "/demo"));
        for (String directory : List.of(CHANGES + "/linked", ARCHIVE, SPECS + "/demo/linked")) {
            links.junction(at(directory), outside.resolve("absent-" + SECRET));
        }

        ProviderReadResult result = read();

        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.CURRENT_SPECIFICATIONS);
        assertStatus(ReadCategoryStatus.PARTIAL, result, ReadCategory.CHANGES);
        assertStatus(ReadCategoryStatus.FAILED, result, ReadCategory.ARCHIVES);
        assertEquals(List.of(SPECS + "/demo/linked", CHANGES + "/linked", ARCHIVE),
                refusals(result).stream().map(refusal -> refusal.source().orElseThrow()).toList());
        assertNothingOutsideIsNamed(result);
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "junctions exist on Windows only")
    void aWindowsJunctionToAChangeOrToSpecificationsIsRefusedByItsName() throws Exception {
        change(CHANGES + "/add-audit");
        write(outside, SECRET + "/spec.md", "# Outside\n");
        for (String directory : List.of(CHANGES + "/linked", CHANGES + "/add-audit/specs", SPECS)) {
            links.junction(at(directory), outside);
        }

        ProviderReadResult result = read();

        assertEquals(List.of(SPECS, CHANGES + "/linked", CHANGES + "/add-audit/specs"),
                refusals(result).stream().map(refusal -> refusal.source().orElseThrow()).toList());
        assertNothingOutsideIsNamed(result);
    }

    @Test
    void aDirectReadThrowsTheRefusalOfTheLink() throws Exception {
        change(CHANGES + "/add-audit");
        links.link(at(CHANGES + "/linked"), outside);

        for (RuntimeException refusal : List.of(
                assertThrows(OpenSpecSourceAttribution.InvalidOpenSpecSource.class,
                        () -> new OpenSpecChangeMetadataReader().read(
                                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver())),
                assertThrows(OpenSpecSourceAttribution.InvalidOpenSpecSource.class,
                        () -> new OpenSpecRequirementDeltaReader().read(workspace, new StableTestIdentityResolver())))) {
            assertEquals("symbolic workspace path is not allowed: openspec/changes/linked",
                    refusal.getMessage());
        }
    }

    @Test
    void aLinkedDocumentOfAChangeIsRefusedInTheSameWordsWhateverItsTargetIs() throws Exception {
        change(CHANGES + "/add-audit");
        write(outside, "document.md", "# Proposal: Outside\n\n## Intent\n\nOutside.\n");
        write(workspace, "notes/document.md", "# Proposal: Inside\n\n## Intent\n\nInside.\n");
        for (String root : List.of(CHANGES + "/linked", ARCHIVE + "/2026-01-01-linked")) {
            change(root);
            for (String document : List.of("proposal.md", "design.md", "tasks.md")) {
                String link = root + "/" + document;
                Files.deleteIfExists(at(link));
                List<Diagnostic> expected = null;
                for (Path target : List.of(outside.resolve("document.md"), outside.resolve("absent-" + SECRET),
                        outside, workspace.resolve("notes/document.md"))) {
                    links.link(at(link), target);

                    ProviderReadResult result = read();

                    assertStatus(ReadCategoryStatus.PARTIAL, result, ReadCategory.CHANGES);
                    assertEquals(List.of("add-audit"), keys(result), link);
                    assertOnlyRefusal(result, link);
                    expected = expected == null ? refusals(result) : expected;
                    assertEquals(expected, refusals(result));
                    assertNothingIsPublished();
                    links.close();
                }
                change(root);
            }
            Files.delete(at(root + "/proposal.md"));
            Files.delete(at(root));
        }
    }

    @Test
    void aLinkedConfigurationIsRefusedInTheSameWordsWhateverItsTargetIs() throws Exception {
        write(outside, "config.yaml", "schema: spec-driven\n");
        write(workspace, "notes/config.yaml", "schema: spec-driven\n");
        Files.delete(at("openspec/config.yaml"));

        assertRefusedByTheProbe("openspec/config.yaml", outside.resolve("config.yaml"),
                outside.resolve("absent-" + SECRET), outside, workspace.resolve("notes/config.yaml"));
    }

    @Test
    void aLinkedOpenSpecDirectoryIsRefusedInTheSameWordsWhateverItsTargetIs() throws Exception {
        write(outside, "with/config.yaml", "schema: spec-driven\n");
        write(workspace, "notes/config.yaml", "schema: spec-driven\n");
        Files.delete(at("openspec/config.yaml"));
        Files.delete(at("openspec"));

        assertRefusedByTheProbe("openspec", outside.resolve("with"), outside, outside.resolve("absent-" + SECRET),
                outside.resolve("with/config.yaml"), workspace.resolve("notes"));
    }

    @Test
    void aLinkOnTheWayToASchemaDefinitionIsRefusedInTheSameWordsWhateverItsTargetIs() throws Exception {
        write(workspace, "openspec/config.yaml", "schema: house\n");
        write(outside, "with/house/schema.yaml", "derives: spec-driven\n");

        String refusal = "OpenSpec schema definition is not a readable regular file.";
        Path absent = outside.resolve("absent-" + SECRET);
        assertRefusedByTheProbe(refusal, "openspec/schemas", outside.resolve("with"), outside, absent);
        assertRefusedByTheProbe(refusal, "openspec/schemas/house", outside.resolve("with/house"), outside, absent);
        assertRefusedByTheProbe(refusal, "openspec/schemas/house/schema.yaml",
                outside.resolve("with/house/schema.yaml"), outside, absent);
    }

    private void assertRefusedByTheProbe(String link, Path... targets) throws Exception {
        assertRefusedByTheProbe("symbolic workspace path is not allowed: " + link, link, targets);
    }

    private void assertRefusedByTheProbe(String message, String link, Path... targets) throws Exception {
        for (Path target : targets) {
            links.link(at(link), target);

            ProviderReadResult result = read();

            assertEquals(1, result.diagnostics().size(), target + ": " + result);
            assertEquals(DiagnosticCode.INVALID_SOURCE, result.diagnostics().getFirst().code());
            assertEquals(message, result.diagnostics().getFirst().message());
            assertEquals(Optional.of(link), result.diagnostics().getFirst().source());
            assertTrue(result.content().isEmpty());
            assertNothingOutsideIsNamed(result);
            links.close();
        }
    }

    @Test
    void aFileWhereADirectoryIsExpectedStaysAnAbsence() throws Exception {
        write(workspace, SPECS, "not a directory");
        write(workspace, CHANGES + "/README.md", "not a change");
        write(workspace, ARCHIVE, "not a directory");

        ProviderReadResult result = read();

        for (ReadCategory category : List.of(
                ReadCategory.CURRENT_SPECIFICATIONS, ReadCategory.CHANGES, ReadCategory.ARCHIVES)) {
            assertStatus(ReadCategoryStatus.ABSENT, result, category);
        }
        assertEquals(List.of(), refusals(result));
    }

    private void assertOnlyRefusal(ProviderReadResult result, String link) {
        assertOnlyRefusal(result, link, "symbolic workspace path is not allowed: ");
    }

    private void assertOnlyRefusal(ProviderReadResult result, String link, String refused) {
        assertEquals(1, refusals(result).size(), result.diagnostics().toString());
        Diagnostic refusal = refusals(result).getFirst();
        assertEquals(Optional.of(link), refusal.source());
        assertTrue(refusal.message().endsWith(refused + link),
                refusal.message());
        assertNothingOutsideIsNamed(result);
    }

    private void assertNothingOutsideIsNamed(ProviderReadResult result) {
        String texts = texts(result);
        assertFalse(texts.contains(SECRET), texts);
        for (Path directory : List.of(outside, workspace)) {
            assertFalse(texts.contains(directory.getFileName().toString()), texts);
        }
    }

    private void assertNothingIsPublished() {
        IncompleteProjectReadException refused = assertThrows(IncompleteProjectReadException.class,
                () -> new ProjectContentIngestion(new OpenSpecSpecificationContentReader()).read(
                        workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver()));
        assertTrue(refused.getMessage().contains("symbolic workspace path is not allowed"), refused.getMessage());
        assertFalse(refused.getMessage().contains(SECRET), refused.getMessage());
    }

    private static void assertStatus(ReadCategoryStatus expected, ProviderReadResult result, ReadCategory category) {
        assertEquals(expected, result.report(category).orElseThrow().status(), result.toString());
    }

    private static List<Diagnostic> refusals(ProviderReadResult result) {
        return result.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == DiagnosticCode.INVALID_SOURCE).toList();
    }

    private static String texts(ProviderReadResult result) {
        return result.diagnostics() + " " + result.categoryReports();
    }

    private static List<String> keys(ProviderReadResult result) {
        NormalizedProjectContent content = result.content().orElseThrow();
        return content.changes().stream().map(ChangeProposal::key).map(Optional::orElseThrow).sorted().toList();
    }

    private ProviderReadResult read() throws IOException {
        return read(ProviderIngestionBudget.DEFAULT.open(SafeWorkspaceFileResolver.rootedAt(workspace)));
    }

    private ProviderReadResult read(ProviderIngestionBudget.Session archive) throws IOException {
        return new OpenSpecSpecificationContentReader().read(
                ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new StableTestIdentityResolver(),
                ProviderIngestionBudget.DEFAULT.open(SafeWorkspaceFileResolver.rootedAt(workspace)),
                archive);
    }

    private ProviderIngestionBudget.Session archiveBudget(int maxFiles, int maxLines) throws IOException {
        ProviderIngestionBudget defaults = ProviderIngestionBudget.DEFAULT;
        return new ProviderIngestionBudget(defaults.maxDocumentBytes(), maxFiles, defaults.maxAggregateBytes(), maxLines,
                defaults.maxBlocks(), defaults.maxEntities(), defaults.maxEvidenceBytes())
                .open(SafeWorkspaceFileResolver.rootedAt(workspace));
    }

    private void change(String directory) throws IOException {
        write(workspace, directory + "/proposal.md", "# Proposal: Demo\n\n## Intent\n\nExercise the refusal.\n");
    }

    private Path at(String relative) throws IOException {
        Path path = workspace.resolve(relative);
        Files.createDirectories(path.getParent());
        return path;
    }

    private static void write(Path root, String path, String text) throws IOException {
        Path file = root.resolve(path);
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
