package com.morpheus.provider.synthetic;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderProjectRoot;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.domain.acceptance.VerificationStatus;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.ConstraintBlockingMode;
import com.morpheus.domain.constraint.ConstraintSatisfaction;
import com.morpheus.domain.constraint.ConstraintSeverity;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

class SyntheticSpecificationContentReaderTest {
    @TempDir
    Path temp;

    private final SyntheticSpecificationContentReader reader = new SyntheticSpecificationContentReader();

    @Test
    void rejectsSourceSymlinkThatEscapesWorkspace() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Path outside = Files.writeString(temp.resolve("outside.json"), "{\"format_version\":1}");
        Path source = workspace.resolve(SyntheticSpecificationProvider.SOURCE_FILE);
        try {
            Files.createSymbolicLink(source, outside);
        } catch (UnsupportedOperationException | java.io.IOException | SecurityException unsupported) {
            abort("symbolic links cannot be created in this environment");
        }

        assertEquals(
                com.morpheus.domain.provider.ProviderProbeStatus.INVALID,
                new SyntheticSpecificationProvider().probe(workspace).status());
        var result = reader.read(
                ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new InMemoryResolver());
        assertTrue(result.content().isEmpty());
        assertFalse(result.diagnostics().isEmpty());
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
        Path workspace = RepositoryRoot.fixture("synthetic-basic");

        var content = reader.read(
                ProviderReadRequest.all(workspace.resolve("nested").resolve(".."), ProjectSpecificationId.generate()),
                new InMemoryResolver())
                .content()
                .orElseThrow();

        assertEquals(ProviderProjectRoot.locator(workspace), content.project().rootLocator());
    }

    @Test
    void rejectsOversizedEvidenceWithoutPublishingContent() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("oversized-evidence"));
        Files.copy(
                RepositoryRoot.fixture("synthetic-basic").resolve(SyntheticSpecificationProvider.SOURCE_FILE),
                workspace.resolve(SyntheticSpecificationProvider.SOURCE_FILE));
        Files.createDirectories(workspace.resolve("reviews"));
        Files.createDirectories(workspace.resolve("tests"));
        // One evidence file is bounded by the smaller of the document and evidence bounds.
        long evidenceFileBound = Math.min(
                ProviderIngestionBudget.DEFAULT.maxDocumentBytes(), ProviderIngestionBudget.DEFAULT.maxEvidenceBytes());
        Files.writeString(
                workspace.resolve("reviews/security-review.txt"), "x".repeat(Math.toIntExact(evidenceFileBound + 1)));
        Files.writeString(workspace.resolve("reviews/documentation.txt"), "documented");
        Files.writeString(workspace.resolve("tests/billing-retention.txt"), "verified");

        var result = reader.read(
                ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new InMemoryResolver());

        assertTrue(result.content().isEmpty());
        assertFalse(result.diagnostics().isEmpty());
    }

    /**
     * A budget refusal is a refusal of the whole read, not a malformed source: it fails every category under the
     * {@code ingestion-budget} group, keeps the refusal text, and names no file, since the budget is not one file's.
     */
    @Test
    void aBudgetRefusalFailsEveryCategoryUnderTheIngestionBudgetGroupWithoutAttribution() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("budget-refusal"));
        Files.copy(
                RepositoryRoot.fixture("synthetic-basic").resolve(SyntheticSpecificationProvider.SOURCE_FILE),
                workspace.resolve(SyntheticSpecificationProvider.SOURCE_FILE));
        Files.createDirectories(workspace.resolve("reviews"));
        Files.createDirectories(workspace.resolve("tests"));
        Files.writeString(
                workspace.resolve("reviews/security-review.txt"),
                "x".repeat(Math.toIntExact(oneEvidenceFileBound() + 1)));
        Files.writeString(workspace.resolve("reviews/documentation.txt"), "documented");
        Files.writeString(workspace.resolve("tests/billing-retention.txt"), "verified");

        var result = reader.read(
                ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new InMemoryResolver());

        assertTrue(result.content().isEmpty());
        assertEquals(1, result.diagnostics().size());
        var refusal = result.diagnostics().getFirst();
        assertEquals(DiagnosticCode.INVALID_SOURCE, refusal.code());
        assertEquals("ingestion-budget", refusal.details().get("group"));
        assertEquals("ProviderIngestionLimitException", refusal.details().get("exception"));
        assertTrue(refusal.source().isEmpty(), refusal.toString());
        assertTrue(refusal.message().startsWith(
                        "Synthetic content reader failed for group ingestion-budget: provider ingestion ")
                        && refusal.message().contains("reviews/security-review.txt"),
                refusal.message());
        assertEquals(EnumSet.allOf(ReadCategory.class), EnumSet.copyOf(result.categoryReports().stream()
                .map(report -> report.category())
                .toList()));
        result.categoryReports().forEach(report -> {
            assertEquals(ReadCategoryStatus.FAILED, report.status(), report.toString());
            assertEquals(Optional.of("provider ingestion budget exceeded"), report.detail(), report.toString());
        });
    }

    /** A malformed source, unlike a budget refusal, fails every category as an invalid source with its cause. */
    @Test
    void aMalformedSourceFailsEveryCategoryAsAnInvalidSourceOutsideTheBudgetGroup() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("malformed"));
        Files.writeString(workspace.resolve(SyntheticSpecificationProvider.SOURCE_FILE), "{\"format_version\":1}");

        var result = reader.read(
                ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new InMemoryResolver());

        assertTrue(result.content().isEmpty());
        assertEquals(1, result.diagnostics().size());
        var refusal = result.diagnostics().getFirst();
        assertEquals(DiagnosticCode.INVALID_SOURCE, refusal.code());
        assertEquals("Synthetic source read failed: current must be an object", refusal.message());
        assertFalse(refusal.details().containsKey("group"), refusal.toString());
        assertEquals(Map.of("provider", SyntheticSpecificationProvider.ID.value(),
                "source", SyntheticSpecificationProvider.SOURCE_FILE), refusal.details());
        result.categoryReports().forEach(report -> {
            assertEquals(ReadCategoryStatus.FAILED, report.status(), report.toString());
            assertEquals(Optional.of("provider source could not be read"), report.detail(), report.toString());
        });
    }

    @Test
    void normalizesSyntheticFixtureThroughPublicReadContract() {
        Path root = RepositoryRoot.fixture("synthetic-basic");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();

        var result = reader.read(
                ProviderReadRequest.all(root, projectId),
                new InMemoryResolver());

        assertEquals(SyntheticSpecificationProvider.ID, result.providerId());
        var content = result.content().orElseThrow();
        assertEquals(projectId, content.project().id());
        assertEquals(1, content.specifications().size());
        assertEquals(1, content.requirements().size());
        assertEquals(1, content.scenarios().size());
        assertEquals(1, content.changes().size());
        assertEquals(2, content.constraints().size());
        assertEquals(2, content.acceptanceCriteria().size());
        assertEquals(11, content.evidence().size());

        var specification = content.specifications().getFirst();
        assertEquals("billing", specification.key());
        assertEquals("Billing", specification.title());
        assertEquals(SyntheticSpecificationProvider.ID, specification.provenance().providerId());

        var requirement = content.requirements().getFirst();
        assertEquals("billing/invoice-retention", requirement.key().orElseThrow());
        assertEquals("Invoice retention", requirement.title());
        assertTrue(requirement.statement().contains("retain invoices"));

        var scenario = content.scenarios().getFirst();
        assertEquals("Retain invoice", scenario.title());
        assertEquals("the retention policy is evaluated", scenario.action());
        assertEquals("retain it", scenario.expectedOutcome());

        var change = content.changes().getFirst();
        assertEquals("extend-retention", change.key().orElseThrow());
        assertEquals("Extend retention", change.title());
        assertEquals("Extend retention", change.intent());

        var blocking = content.constraints().stream()
                .filter(item -> item.blockingPolicy().mode() == ConstraintBlockingMode.BLOCK_WHEN_VIOLATED)
                .findFirst()
                .orElseThrow();
        assertEquals(change.id(), blocking.changeId());
        assertEquals(ConstraintSeverity.CRITICAL, blocking.severity());
        assertEquals(ConstraintSatisfaction.VIOLATED, blocking.satisfaction());
        assertEquals(java.util.List.of(ChangeLifecycleState.VERIFYING), blocking.blockingPolicy().targetStates());
        assertEquals(1, blocking.supportingEvidenceIds().size());
        assertEquals("reviews/security-review.txt", content.evidence().stream()
                .filter(item -> item.id().equals(blocking.supportingEvidenceIds().getFirst()))
                .findFirst().orElseThrow().source().value());

        var warning = content.constraints().stream()
                .filter(item -> item.severity() == ConstraintSeverity.WARNING)
                .findFirst()
                .orElseThrow();
        assertEquals(ConstraintBlockingMode.NON_BLOCKING, warning.blockingPolicy().mode());
        assertEquals(ConstraintSatisfaction.VIOLATED, warning.satisfaction());
        assertTrue(warning.blockingPolicy().targetStates().isEmpty());

        var requirementCriterion = content.acceptanceCriteria().stream()
                .filter(criterion -> criterion.requirementId().isPresent())
                .findFirst()
                .orElseThrow();
        assertEquals(requirement.id(), requirementCriterion.requirementId().orElseThrow());
        assertTrue(requirementCriterion.changeId().isEmpty());
        assertEquals(VerificationStatus.VERIFIED, requirementCriterion.verificationStatus());
        assertEquals(1, requirementCriterion.verificationEvidenceIds().size());
        assertEquals("tests/billing-retention.txt", content.evidence().stream()
                .filter(item -> item.id().equals(requirementCriterion.verificationEvidenceIds().getFirst()))
                .findFirst()
                .orElseThrow()
                .source()
                .value());

        var changeCriterion = content.acceptanceCriteria().stream()
                .filter(criterion -> criterion.changeId().isPresent())
                .findFirst()
                .orElseThrow();
        assertEquals(change.id(), changeCriterion.changeId().orElseThrow());
        assertTrue(changeCriterion.requirementId().isEmpty());
        assertEquals(VerificationStatus.NOT_VERIFIED, changeCriterion.verificationStatus());
        assertTrue(changeCriterion.verificationEvidenceIds().isEmpty());

        assertFalse(content.acceptanceCriteria().stream()
                .anyMatch(criterion -> criterion.title().equals(scenario.title())));
    }

    @Test
    void reportsImplementedAndUnsupportedCategoriesExplicitly() {
        var result = reader.read(
                ProviderReadRequest.all(RepositoryRoot.fixture("synthetic-basic"), ProjectSpecificationId.generate()),
                new InMemoryResolver());

        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.CURRENT_SPECIFICATIONS).orElseThrow().status());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.REQUIREMENTS).orElseThrow().status());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.SCENARIOS).orElseThrow().status());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.CHANGES).orElseThrow().status());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.CONSTRAINTS).orElseThrow().status());
        assertEquals(2, result.report(ReadCategory.CONSTRAINTS).orElseThrow().itemCount());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.ACCEPTANCE_CRITERIA).orElseThrow().status());
        assertEquals(2, result.report(ReadCategory.ACCEPTANCE_CRITERIA).orElseThrow().itemCount());
        assertEquals(ReadCategoryStatus.UNSUPPORTED, result.report(ReadCategory.EXTERNAL_REFERENCES).orElseThrow().status());
        assertEquals(ReadCategoryStatus.UNSUPPORTED, result.report(ReadCategory.ARCHIVES).orElseThrow().status());
    }

    @Test
    void returnsOnlyRequestedCategoryReports() {
        var request = new ProviderReadRequest(
                RepositoryRoot.fixture("synthetic-basic"),
                ProjectSpecificationId.generate(),
                EnumSet.of(ReadCategory.REQUIREMENTS, ReadCategory.CONSTRAINTS, ReadCategory.ACCEPTANCE_CRITERIA));
        var result = reader.read(request, new InMemoryResolver());

        assertEquals(3, result.categoryReports().size());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.REQUIREMENTS).orElseThrow().status());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.CONSTRAINTS).orElseThrow().status());
        assertEquals(ReadCategoryStatus.READ, result.report(ReadCategory.ACCEPTANCE_CRITERIA).orElseThrow().status());
        assertFalse(result.report(ReadCategory.SCENARIOS).isPresent());
    }

    @Test
    void reusesSyntheticIdentitiesAcrossRepeatedReads() {
        Path root = RepositoryRoot.fixture("synthetic-basic");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        InMemoryResolver resolver = new InMemoryResolver();
        ProviderReadRequest request = ProviderReadRequest.all(root, projectId);

        var first = reader.read(request, resolver).content().orElseThrow();
        var second = reader.read(request, resolver).content().orElseThrow();

        assertEquals(first.specifications().getFirst().id(), second.specifications().getFirst().id());
        assertEquals(first.requirements().getFirst().id(), second.requirements().getFirst().id());
        assertEquals(first.scenarios().getFirst().id(), second.scenarios().getFirst().id());
        assertEquals(first.changes().getFirst().id(), second.changes().getFirst().id());
        assertEquals(first.constraints(), second.constraints());
        assertEquals(first.acceptanceCriteria().getFirst().id(), second.acceptanceCriteria().getFirst().id());
        assertEquals(
                first.acceptanceCriteria().getFirst().verificationEvidenceIds(),
                second.acceptanceCriteria().getFirst().verificationEvidenceIds());
    }

    @Test
    void anAccentedScenarioTitleKeepsTheKeyItsPersistedIdentityWasDerivedFrom() throws Exception {
        Path workspace = fixtureWithScenarioTitle("accented-title", "Conserver la facture émise");

        var content = reader.read(ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new InMemoryResolver()).content().orElseThrow();

        assertEquals("scenario:billing/invoice-retention/conserver-la-facture-mise",
                content.scenarios().getFirst().provenance().externalId().orElseThrow());
    }

    @Test
    void aScenarioTitleThatLeavesNoKeyKeepsTheIdentityOfItsRequirementPrefix() throws Exception {
        Path workspace = fixtureWithScenarioTitle("keyless-title", "!! ?? !!");

        var content = reader.read(ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new InMemoryResolver()).content().orElseThrow();

        assertEquals("scenario:billing/invoice-retention/",
                content.scenarios().getFirst().provenance().externalId().orElseThrow());
    }

    @Test
    void aReadPastHalfOfTheLineBoundIsPublishedWithOneWarningMore() throws Exception {
        Path workspace = fixtureWithScenarioTitle("half-used", "Retain every invoice");
        var request = ProviderReadRequest.all(workspace, ProjectSpecificationId.generate());
        var before = reader.read(request, new InMemoryResolver());
        Path source = workspace.resolve(SyntheticSpecificationProvider.SOURCE_FILE);
        Files.writeString(source, Files.readString(source)
                + "\n".repeat(ProviderIngestionBudget.DEFAULT.maxLines() / 2));

        var after = reader.read(request, new InMemoryResolver());

        assertFalse(before.diagnostics().stream()
                .anyMatch(item -> item.code() == DiagnosticCode.INGESTION_BUDGET_HALF_USED));
        assertEquals(1, after.content().orElseThrow().diagnostics().stream()
                .filter(item -> item.code() == DiagnosticCode.INGESTION_BUDGET_HALF_USED).count());
        assertEquals(before.categoryReports(), after.categoryReports(), "the warning changes no category");
    }

    private Path fixtureWithScenarioTitle(String directory, String title) throws Exception {
        Path source = RepositoryRoot.fixture("synthetic-basic");
        Path workspace = Files.createDirectory(temp.resolve(directory));
        for (String file : List.of("reviews/security-review.txt", "reviews/documentation.txt",
                "tests/billing-retention.txt")) {
            Files.createDirectories(workspace.resolve(file).getParent());
            Files.copy(source.resolve(file), workspace.resolve(file));
        }
        String json = Files.readString(source.resolve(SyntheticSpecificationProvider.SOURCE_FILE));
        String retitled = json.replace("\"title\": \"Retain invoice\"", "\"title\": \"" + title + "\"");
        assertFalse(retitled.equals(json), "the fixture no longer names the scenario this test retitles");
        Files.writeString(workspace.resolve(SyntheticSpecificationProvider.SOURCE_FILE), retitled);
        return workspace;
    }

    private static final class InMemoryResolver implements EntityIdentityResolver {
        private final Map<String, DomainIdentity> identities = new HashMap<>();

        @Override
        public DomainIdentity resolve(com.morpheus.domain.provider.ProviderId providerId, String entityType, String externalId) {
            String key = providerId + "|" + entityType + "|" + externalId;
            return identities.computeIfAbsent(key, ignored -> DomainIdentity.generate());
        }
    }

    /** One evidence file is bounded by the smaller of the document and evidence bounds. */
    private static long oneEvidenceFileBound() {
        return Math.min(
                ProviderIngestionBudget.DEFAULT.maxDocumentBytes(), ProviderIngestionBudget.DEFAULT.maxEvidenceBytes());
    }
}
