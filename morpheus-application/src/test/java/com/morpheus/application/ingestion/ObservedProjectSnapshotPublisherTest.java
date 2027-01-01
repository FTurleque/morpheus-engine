package com.morpheus.application.ingestion;

import com.morpheus.application.operability.OperationalEvent;
import com.morpheus.application.operability.OperationalEventCode;
import com.morpheus.application.operability.OperationalMetrics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.store.InMemorySnapshotStores;
import com.morpheus.application.snapshot.SnapshotValidationException;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Observing a publication adds counts and a timed outcome, and changes neither its result nor its refusal. */
class ObservedProjectSnapshotPublisherTest {
    private static final Instant AT = Instant.parse("2026-10-30T08:00:00Z");

    private final InMemorySnapshotStores stores = new InMemorySnapshotStores();
    private final OperationalMetrics metrics = new OperationalMetrics();
    private final List<OperationalEvent> events = new ArrayList<>();
    private final ObservedProjectSnapshotPublisher publisher = new ObservedProjectSnapshotPublisher(
            new ProjectSnapshotImportService(stores, stores, stores, stores),
            new OperationalRecorder(events::add, metrics));
    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();

    @Test
    void aPublicationIsTimedAndCountedAndReturnsTheDelegatesReceipt() {
        ProjectSnapshotImportResult result =
                publisher.publishFull(content(List.of()), Optional.of("rev-1"), AT, SnapshotPublicationSteps.none());

        assertEquals(KnowledgeSnapshotState.ACTIVE, result.snapshot().state());
        assertEquals(1, result.requirementCount());
        assertEquals(result.snapshot(), stores.activeSnapshot(projectId).orElseThrow());
        OperationalMetrics.Snapshot snapshot = metrics.snapshot();
        assertEquals(1L, snapshot.counters().get("snapshot.publish.success"));
        assertEquals(1L, snapshot.counters().get("snapshot.publish.requirement_count"));
        assertEquals((long) result.traceabilityLinkCount(),
                snapshot.counters().getOrDefault("snapshot.publish.traceability_link_count", 0L));
        assertEquals(List.of(OperationalEventCode.SNAPSHOT_PUBLISH_STARTED, OperationalEventCode.SNAPSHOT_PUBLISH_COMPLETED),
                events.stream().map(OperationalEvent::code).toList());
        Map<String, String> completed = events.getLast().attributes();
        assertEquals(result.snapshot().id().toString(), completed.get("snapshotId"));
        assertEquals("1", completed.get("requirementCount"));
        assertEquals(projectId.toString(), completed.get("projectId"));
    }

    @Test
    void aRefusedPublicationIsRecordedAsAFailureAndPropagatedUnchanged() {
        Diagnostic blocking = Diagnostic.error(DiagnosticCode.INVALID_SOURCE, "broken heading", Map.of());
        NormalizedProjectContent content = content(List.of(blocking));
        Optional<String> revision = Optional.of("rev-2");

        SnapshotPublicationSteps steps = SnapshotPublicationSteps.none();
        KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                () -> publisher.publishFull(content, revision, AT, steps));

        assertTrue(refusal.getMessage().startsWith("normalized content contains blocking diagnostics"),
                refusal.getMessage());
        assertEquals(1L, metrics.snapshot().counters().get("snapshot.publish.failure"));
        assertEquals(OperationalEventCode.SNAPSHOT_PUBLISH_FAILED, events.getLast().code());
        assertEquals("KnowledgeStoreException", events.getLast().attributes().get("errorType"));
        assertFalse(events.getLast().attributes().containsKey("causeType"), events.getLast().attributes().toString());
        assertEquals(Optional.empty(), stores.activeSnapshot(projectId));
    }

    /**
     * A validation that fails is refused under one type whatever broke it, so the event names what did: its type only,
     * because the message of a cause may name a location.
     */
    @Test
    void aFailedValidationIsRecordedWithTheTypeOfItsCauseAndNeverItsMessage() {
        IllegalStateException broken = new IllegalStateException("cannot write /home/someone/morpheus.db");
        ObservedProjectSnapshotPublisher failing = new ObservedProjectSnapshotPublisher(
                new ProjectSnapshotImportService(new StoreWhoseValidationBreaks(stores, broken), stores, stores, stores),
                new OperationalRecorder(events::add, metrics));
        NormalizedProjectContent content = content(List.of());
        Optional<String> revision = Optional.of("rev-3");

        SnapshotPublicationSteps steps = SnapshotPublicationSteps.none();
        SnapshotValidationException refusal = assertThrows(SnapshotValidationException.class,
                () -> failing.publishFull(content, revision, AT, steps));

        assertSame(broken, refusal.getCause());
        OperationalEvent failed = events.getLast();
        assertEquals(OperationalEventCode.SNAPSHOT_PUBLISH_FAILED, failed.code());
        assertEquals("SnapshotValidationException", failed.attributes().get("errorType"));
        assertEquals("IllegalStateException", failed.attributes().get("causeType"));
        assertFalse(failed.attributes().toString().contains("someone"), failed.attributes().toString());
    }

    @Test
    void aReceiptRefusesNegativeCounts() {
        ProjectSnapshotImportResult published = publisher.publishFull(content(List.of()), Optional.empty(), AT, SnapshotPublicationSteps.none());

        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> new ProjectSnapshotImportResult(
                        published.snapshot(), published.specificationVersion(), -1, 0, List.of()));

        assertEquals("import counts must be non-negative", refusal.getMessage());
    }

    private NormalizedProjectContent content(List<Diagnostic> diagnostics) {
        Evidence evidence = new Evidence(
                EvidenceId.generate(), SourceLocator.file("specs/auth.md"), Optional.empty(), Optional.of("sha256:a"));
        Provenance provenance = new Provenance(new ProviderId("test-provider"), Optional.of("1"),
                SourceLocator.file("specs/auth.md"), Optional.of("auth"), Optional.empty(), evidence.id());
        Specification specification = new Specification(
                SpecificationId.generate(), projectId, "auth", "Authentication", Optional.empty(), provenance);
        Requirement requirement = new Requirement(RequirementId.generate(), specification.id(), Optional.of("R-1"),
                "Session expiry", "Sessions expire.", provenance);
        return NormalizedProjectContent.currentSpecificationsOnly(
                new ProjectSpecification(projectId, "observed", SourceLocator.file("workspace")),
                List.of(specification), List.of(requirement), List.of(), List.of(evidence), diagnostics);
    }

    /** The stores of the test, except that a snapshot under validation never becomes READY. */
    private record StoreWhoseValidationBreaks(InMemorySnapshotStores stores, RuntimeException failure)
            implements SpecificationKnowledgeStore {
        @Override
        public void putProject(ProjectStoreEntry project) {
            stores.putProject(project);
        }

        @Override
        public Optional<ProjectStoreEntry> findProject(ProjectSpecificationId projectId) {
            return stores.findProject(projectId);
        }

        @Override
        public Optional<ProjectStoreEntry> findProjectByRoot(SourceLocator rootLocator) {
            return stores.findProjectByRoot(rootLocator);
        }

        @Override
        public List<ProjectStoreEntry> listProjects() {
            return stores.listProjects();
        }

        @Override
        public void putSnapshot(KnowledgeSnapshotMetadata snapshot) {
            stores.putSnapshot(snapshot);
        }

        @Override
        public Optional<KnowledgeSnapshotMetadata> findSnapshot(KnowledgeSnapshotId snapshotId) {
            return stores.findSnapshot(snapshotId);
        }

        @Override
        public Optional<KnowledgeSnapshotMetadata> activeSnapshot(ProjectSpecificationId projectId) {
            return stores.activeSnapshot(projectId);
        }

        @Override
        public KnowledgeSnapshotMetadata transitionSnapshotState(
                KnowledgeSnapshotId snapshotId,
                KnowledgeSnapshotState expectedState,
                KnowledgeSnapshotState targetState) {
            if (targetState == KnowledgeSnapshotState.READY) {
                throw failure;
            }
            return stores.transitionSnapshotState(snapshotId, expectedState, targetState);
        }

        @Override
        public KnowledgeSnapshotMetadata activateSnapshot(
                KnowledgeSnapshotId snapshotId, Optional<KnowledgeSnapshotId> expectedActiveSnapshotId) {
            return stores.activateSnapshot(snapshotId, expectedActiveSnapshotId);
        }
    }
}
