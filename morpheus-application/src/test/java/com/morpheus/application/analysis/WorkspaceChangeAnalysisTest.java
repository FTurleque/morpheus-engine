package com.morpheus.application.analysis;

import com.morpheus.application.identity.EntityIdentityBinding;
import com.morpheus.application.identity.EntityIdentityKey;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.ingestion.SnapshotPublicationSteps;
import com.morpheus.application.provider.FixedPublishableProvider;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategoryReport;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.store.InMemorySnapshotStores;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementDelta;
import com.morpheus.domain.requirement.RequirementDeltaId;
import com.morpheus.domain.requirement.RequirementDeltaKind;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The analysis of a change a workspace proposes: what it answers, and that the stores keep exactly what they held. */
class WorkspaceChangeAnalysisTest {
    private static final Path WORKSPACE = Path.of("workspace").toAbsolutePath();
    private static final ProviderId PROVIDER = new ProviderId("scripted");
    private static final String ARCHIVED = "2026-01-01-sessions";

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final InMemorySnapshotStores stores = new InMemorySnapshotStores();
    private final Identities identities = new Identities();
    private final ScriptedReader reader = new ScriptedReader();
    private final WorkspaceChangeAnalysis analysis =
            new WorkspaceChangeAnalysis(stores, stores, stores, stores, identities);

    @Test
    void aRequirementNoStoreKnowsIsAnalyzedUnderItsKeyAndNothingIsRecorded() {
        ChangeId changeId = publish();
        KnowledgeSnapshotId active = stores.activeSnapshot(projectId).orElseThrow().id();
        Map<EntityIdentityKey, DomainIdentity> bindings = Map.copyOf(identities.bindings);
        reader.proposed = List.of("R-1", "R-2");

        ChangeAnalysisResult result = analyze(changeId).orElseThrow();
        ChangeAnalysisResult again = analyze(changeId).orElseThrow();

        assertEquals(active, result.baselineSnapshot().id());
        RequirementChangeImpact known = impact(result, "R-1");
        RequirementChangeImpact unknown = impact(result, "R-2");
        assertEquals(bindings.get(key("requirement", "R-1")), known.delta().requirementId().value());
        assertEquals(List.of(ChangeAnalysisWarningCode.PROPOSED_ONLY_REQUIREMENT_TRACEABILITY_UNAVAILABLE),
                unknown.warnings().stream().map(ChangeAnalysisWarning::code).toList());
        assertNotEquals(unknown.delta().requirementId(), impact(again, "R-2").delta().requirementId(),
                "an unrecorded identity lives as long as its analysis");
        assertEquals(bindings, identities.bindings);
        assertEquals(active, stores.activeSnapshot(projectId).orElseThrow().id());
    }

    @Test
    void aProjectWithoutAnActiveSnapshotHasNoAnalysisAndItsWorkspaceIsNotRead() {
        assertEquals(Optional.empty(), analyze(ChangeId.generate()));
        assertEquals(0, reader.reads);
    }

    @Test
    void aChangeTheWorkspaceDoesNotHoldIsRefusedByName() {
        publish();
        ChangeId absent = ChangeId.generate();

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> analyze(absent));

        assertTrue(refused.getMessage().contains(absent.toString()), refused::getMessage);
    }

    @Test
    void aWorkspaceTheProviderCannotReadWholeIsRefused() {
        ChangeId changeId = publish();
        reader.status = ReadCategoryStatus.FAILED;

        IncompleteProjectReadException refused =
                assertThrows(IncompleteProjectReadException.class, () -> analyze(changeId));

        assertTrue(refused.getMessage().contains("scripted"), refused::getMessage);
    }

    @Test
    void theAnalysisAsksForNoArchivedChangeAndItsResultIsTheOneOfAWholeRead() {
        reader.archived = Archive.READABLE;
        ChangeId changeId = publish();
        assertTrue(reader.request.includesArchivedChanges(), "a publication keeps the archive");
        identities.searched.clear();

        ChangeAnalysisResult current = analyze(changeId).orElseThrow();

        assertFalse(reader.request.includesArchivedChanges());
        assertEquals(List.of(), identities.searched.stream()
                .filter(key -> key.externalId().equals(ARCHIVED)).toList());
        reader.ignoresTheRequest = true;
        ChangeAnalysisResult whole = analyze(changeId).orElseThrow();
        assertEquals(1, identities.searched.stream().filter(key -> key.externalId().equals(ARCHIVED)).count());
        assertEquals(List.of("R-1"), current.requirementImpacts().stream()
                .map(item -> item.delta().key().orElseThrow()).toList());
        assertEquals(whole, current);
    }

    @Test
    void anUnreadableArchiveRefusesAPublicationAndNotTheAnalysisOfACurrentChange() {
        ChangeId changeId = publish();
        reader.archived = Archive.UNREADABLE;

        assertEquals(changeId, analyze(changeId).orElseThrow().change().id());
        IncompleteProjectReadException refused = assertThrows(IncompleteProjectReadException.class, this::publish);
        assertTrue(refused.getMessage().contains("scripted"), refused::getMessage);
    }

    /** Whether or not the provider honours the request, an archived change proposes nothing. */
    @Test
    void anArchivedChangeIsUnknownToTheAnalysisEvenFromAProviderThatReturnsIt() {
        reader.archived = Archive.READABLE;
        publish();
        ChangeId archived = new ChangeId(identities.bindings.get(key("change", ARCHIVED)));

        for (boolean ignored : new boolean[] {false, true}) {
            reader.ignoresTheRequest = ignored;
            UnknownChangeException refused = assertThrows(UnknownChangeException.class, () -> analyze(archived));
            assertEquals("change not found in the workspace: " + archived, refused.getMessage());
        }
    }

    /** Publishes the workspace with the one proposed requirement {@code R-1}; answers the identity of its change. */
    private ChangeId publish() {
        reader.proposed = List.of("R-1");
        NormalizedProjectContent content = PersistentEntityIdentityResolver.readAndRecord(
                identities, resolver -> new ProjectContentIngestion(reader)
                    .read(WORKSPACE, projectId, resolver));
        new ProjectSnapshotImportService(stores, stores, stores, stores)
                .publishFull(content, Optional.empty(), Instant.parse("2026-12-26T08:00:00Z"),
                        SnapshotPublicationSteps.none());
        reader.reads = 0;
        return content.changes().getFirst().id();
    }

    private Optional<ChangeAnalysisResult> analyze(ChangeId changeId) {
        PublishableProvider described = FixedPublishableProvider.supporting(PROVIDER.value()).publishedAt(0);
        return analysis.analyze(projectId,
                new PublishableProvider(described.provider(), reader, described.sourceDirectories(), 0),
                WORKSPACE, changeId, 1);
    }

    private static RequirementChangeImpact impact(ChangeAnalysisResult result, String key) {
        return result.requirementImpacts().stream()
                .filter(impact -> impact.delta().key().equals(Optional.of(key))).findFirst().orElseThrow();
    }

    private static EntityIdentityKey key(String entityType, String externalId) {
        return new EntityIdentityKey(PROVIDER, entityType, externalId);
    }

    private enum Archive { NONE, READABLE, UNREADABLE }

    /** One requirement, one change that adds the {@code proposed} ones, and an archived change when there is an archive. */
    private static final class ScriptedReader implements SpecificationContentReader {
        private List<String> proposed = List.of();
        private ReadCategoryStatus status = ReadCategoryStatus.READ;
        private int reads;
        private Archive archived = Archive.NONE;
        private boolean ignoresTheRequest;
        private ProviderReadRequest request;

        @Override
        public ProviderId providerId() {
            return PROVIDER;
        }

        @Override
        public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver resolver) {
            reads++;
            this.request = request;
            boolean archiveRead = request.includesArchivedChanges() || ignoresTheRequest;
            ReadCategoryStatus reported =
                    archiveRead && archived == Archive.UNREADABLE ? ReadCategoryStatus.FAILED : status;
            List<ReadCategoryReport> reports = ProjectContentIngestion.PUBLISHED_CATEGORIES.stream()
                    .map(category -> ReadCategoryReport.of(category, reported, 0)).toList();
            NormalizedProjectContent content =
                    content(request, resolver, archiveRead && archived == Archive.READABLE);
            return new ProviderReadResult(PROVIDER, Optional.of(content), reports, List.of());
        }

        private NormalizedProjectContent content(
                ProviderReadRequest request, EntityIdentityResolver resolver, boolean withArchive) {
            SourceLocator source = SourceLocator.file("sources/auth.md");
            Evidence evidence = new Evidence(
                    new EvidenceId(resolver.resolve(PROVIDER, "evidence", "auth")), source, Optional.empty(), Optional.empty());
            Provenance provenance = new Provenance(
                    PROVIDER, Optional.of("1"), source, Optional.of("auth"), Optional.empty(), evidence.id());
            Specification specification = new Specification(
                    new SpecificationId(resolver.resolve(PROVIDER, "specification", "auth")), request.projectId(),
                    "auth", "Authentication", Optional.empty(), provenance);
            Requirement current = new Requirement(
                    new RequirementId(resolver.resolve(PROVIDER, "requirement", "R-0")), specification.id(),
                    Optional.of("R-0"), "Session expiry", "Sessions expire.", provenance);
            ChangeProposal change = ChangeProposal.notArchived(
                    new ChangeId(resolver.resolve(PROVIDER, "change", "remember-me")), request.projectId(),
                    Optional.of("remember-me"), "Remember me", "Keep a session", List.of(), List.of(), List.of(),
                    provenance);
            List<ChangeProposal> changes = new ArrayList<>(List.of(change));
            if (withArchive) {
                changes.add(new ChangeProposal(
                        new ChangeId(resolver.resolve(PROVIDER, "change", ARCHIVED)), request.projectId(),
                        Optional.of(ARCHIVED), "Archived", "Done", List.of(), List.of(), List.of(),
                        ChangeSourceFiling.archived(Optional.empty()), provenance));
            }
            List<RequirementDelta> deltas = proposed.stream()
                    .map(key -> new RequirementDelta(
                            new RequirementDeltaId(resolver.resolve(PROVIDER, "requirement-delta", key)), change.id(),
                            RequirementDeltaKind.ADDED, "auth",
                            new RequirementId(resolver.resolve(PROVIDER, "requirement", key)),
                            Optional.of(key), key, Optional.of("Statement of " + key), List.of(), provenance))
                    .toList();
            return new NormalizedProjectContent(
                    new ProjectSpecification(request.projectId(), "analyzed", SourceLocator.file("workspace")),
                    List.of(specification), List.of(current), List.of(), changes, deltas, List.of(), List.of(),
                    List.of(), List.of(), List.of(evidence), List.of(), 0, RequirementHistory.none());
        }
    }

    private static final class Identities implements EntityIdentityStore {
        private final Map<EntityIdentityKey, DomainIdentity> bindings = new HashMap<>();
        private final List<EntityIdentityKey> searched = new ArrayList<>();

        @Override
        public Optional<DomainIdentity> find(EntityIdentityKey key) {
            searched.add(key);
            return Optional.ofNullable(bindings.get(key));
        }

        @Override
        public void putAll(Collection<EntityIdentityBinding> batch) {
            batch.forEach(binding -> bindings.put(binding.key(), binding.identity()));
        }
    }
}
