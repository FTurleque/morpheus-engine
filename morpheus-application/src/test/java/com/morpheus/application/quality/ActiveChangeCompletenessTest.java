package com.morpheus.application.quality;

import com.morpheus.application.query.PublishedSnapshotWorld;
import com.morpheus.application.store.ArchivedChangeException;
import com.morpheus.application.store.InMemorySnapshotStores;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static com.morpheus.application.query.PublishedSnapshotWorld.ref;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** One change of the ACTIVE snapshot is assessed on one snapshot, which the result names. */
class ActiveChangeCompletenessTest {
    private final PublishedSnapshotWorld world = new PublishedSnapshotWorld();

    @Test
    void aSnapshotPublishedAfterTheFirstReadChangesNeitherTheIdentifierNorTheFindings() {
        ChangeProposal change = world.change("payment");
        KnowledgeSnapshotId first = world.active().id();
        InMemorySnapshotStores stores = storesHoldingTheWorld();
        KnowledgeSnapshotMetadata second = world.snapshot(KnowledgeSnapshotState.READY);
        stores.putSnapshot(second);
        world.withContentOf(second.id());
        world.constraint(change.id());
        stores.putSnapshotContent(world.content());
        AtomicInteger activeReads = new AtomicInteger();
        SpecificationKnowledgeStore publishingAfterTheFirstRead = afterEachActiveRead(stores, () -> {
            if (activeReads.incrementAndGet() == 1) {
                stores.activateSnapshot(second.id(), Optional.of(first));
            }
        });

        ActiveChangeCompleteness read = new ChangeCompletenessService(publishingAfterTheFirstRead, stores, stores, stores)
                .assessActiveChange(world.projectId(), change.id());

        assertEquals(first, read.snapshotId());
        assertEquals(0, read.assessment().constraintCount(), "the constraint belongs to the snapshot published since");
        assertEquals(List.of(first.toString()), read.assessment().findings().stream()
                .map(finding -> finding.details().get("snapshotId")).distinct().toList());
        assertEquals(1, activeReads.get(), "the ACTIVE snapshot is read once");
        assertEquals(1, service(stores).assessActiveChange(world.projectId(), change.id()).assessment().constraintCount(),
                "the next read is answered on the new snapshot");
    }

    @Test
    void everyChangeOfTheSnapshotIsAssessedAsTheWholeReportAssessesIt() {
        RequirementId verified = world.requirement(world.specification("auth").id(), "R1", "shall login")
                .entityVersion().content().id();
        ChangeProposal owning = world.change("owning");
        world.constraint(owning.id());
        world.decision(owning.id());
        world.task(owning.id());
        ChangeProposal linked = world.change("linked");
        world.criterion(Optional.of(verified), Optional.empty());
        world.link(ref(TraceabilityEntityKind.CHANGE, linked.id().value()), TraceabilityRelationType.AFFECTS,
                ref(TraceabilityEntityKind.REQUIREMENT, verified.value()));
        world.change("bare");
        ChangeCompletenessService service = service();

        ChangeCompletenessReport report = service.assessSnapshot(world.active().id());

        assertEquals(3, report.changes().size());
        for (ChangeCompletenessAssessment expected : report.changes()) {
            assertEquals(new ActiveChangeCompleteness(report.snapshot().id(), expected),
                    service.assessActiveChange(world.projectId(), expected.change().id()));
        }
    }

    @Test
    void anAbsentProjectIsNotFound() {
        ProjectSpecificationId absent = ProjectSpecificationId.generate();

        var service = service();
        ChangeId anyChange = ChangeId.generate();
        ProjectEntityNotFoundException refused = assertThrows(ProjectEntityNotFoundException.class,
                () -> service.assessActiveChange(absent, anyChange));

        assertEquals("project not found: " + absent, refused.getMessage());
    }

    @Test
    void aProjectThatPublishedNothingIsAStateRefusal() {
        InMemorySnapshotStores stores = new InMemorySnapshotStores();
        stores.putProject(project());

        var service = service(stores);
        ProjectSpecificationId projectId = world.projectId();
        ChangeId anyChange = ChangeId.generate();
        KnowledgeStoreException refused = assertThrows(KnowledgeStoreException.class,
                () -> service.assessActiveChange(projectId, anyChange));

        assertEquals("project has no ACTIVE snapshot: " + world.projectId(), refused.getMessage());
    }

    @Test
    void aChangeTheSnapshotDoesNotHoldIsRefusedAsTheOtherReadsRefuseIt() {
        ChangeId absent = ChangeId.generate();
        world.leaveOutArchivedChanges(2);

        var service = service();
        ProjectSpecificationId projectId = world.projectId();
        ProjectEntityNotFoundException refused = assertThrows(ProjectEntityNotFoundException.class,
                () -> service.assessActiveChange(projectId, absent));

        assertEquals("change not found: " + absent + "; archived changes left out of this snapshot: 2",
                refused.getMessage());
    }

    @Test
    void anArchivedChangeIsRefusedAsArchivedAndNotAsAbsent() {
        ChangeId archived = world.change(
                "old", ChangeSourceFiling.archived(Optional.empty()), world.definition()).id();
        world.leaveOutArchivedChanges(2);

        var service = service();
        ProjectSpecificationId projectId = world.projectId();
        ArchivedChangeException refused = assertThrows(ArchivedChangeException.class,
                () -> service.assessActiveChange(projectId, archived));

        assertEquals("change is archived: " + archived + "; only changes in progress are assessed", refused.getMessage());
    }

    @Test
    void theStandingIsReadOnceAndOnlyForAChangeTheCurrentContentLacks() {
        ChangeId current = world.change("new").id();
        ChangeId archived = world.change(
                "old", ChangeSourceFiling.archived(Optional.empty()), world.definition()).id();
        CountingContents contents = new CountingContents(world.contentStore());
        ChangeCompletenessService service = new ChangeCompletenessService(
                world.snapshots(), contents, world.requirementStore(), world.traceabilityStore());

        service.assessActiveChange(world.projectId(), current);
        assertEquals(List.of("findUnarchivedContent"), contents.reads);

        contents.reads.clear();
        ProjectSpecificationId projectId = world.projectId();
        ArchivedChangeException refused = assertThrows(ArchivedChangeException.class,
                () -> service.assessActiveChange(projectId, archived));
        assertEquals("change is archived: " + archived + "; only changes in progress are assessed", refused.getMessage());
        assertEquals(List.of("findUnarchivedContent", "standingOf"), contents.reads);

        contents.reads.clear();
        ChangeId absent = ChangeId.generate();
        ProjectEntityNotFoundException unknown = assertThrows(ProjectEntityNotFoundException.class,
                () -> service.assessActiveChange(projectId, absent));
        assertEquals("change not found: " + absent, unknown.getMessage());
        assertEquals(List.of("findUnarchivedContent", "standingOf"), contents.reads);
    }

    /** Records each read a caller asks of the store, not the ones the store makes to answer it. */
    private static final class CountingContents implements SnapshotBusinessContentStore {
        private final SnapshotBusinessContentStore store;
        private final List<String> reads = new ArrayList<>();

        private CountingContents(SnapshotBusinessContentStore store) {
            this.store = store;
        }

        @Override
        public void putSnapshotContent(SnapshotBusinessContent content) {
            throw new UnsupportedOperationException("an assessment only reads");
        }

        @Override
        public Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId) {
            reads.add("findSnapshotContent");
            return store.findSnapshotContent(snapshotId);
        }

        @Override
        public Optional<SnapshotBusinessContent> findUnarchivedContent(KnowledgeSnapshotId snapshotId) {
            reads.add("findUnarchivedContent");
            return store.findUnarchivedContent(snapshotId);
        }

        @Override
        public int findArchivedChangesLeftOut(KnowledgeSnapshotId snapshotId) {
            reads.add("findArchivedChangesLeftOut");
            return store.findArchivedChangesLeftOut(snapshotId);
        }

        @Override
        public NamedChangeStanding standingOf(KnowledgeSnapshotId snapshotId, ChangeId changeId) {
            reads.add("standingOf");
            return store.standingOf(snapshotId, changeId);
        }
    }

    private ChangeCompletenessService service() {
        return new ChangeCompletenessService(
                world.snapshots(), world.contentStore(), world.requirementStore(), world.traceabilityStore());
    }

    private static ChangeCompletenessService service(InMemorySnapshotStores stores) {
        return new ChangeCompletenessService(stores, stores, stores, stores);
    }

    private InMemorySnapshotStores storesHoldingTheWorld() {
        InMemorySnapshotStores stores = new InMemorySnapshotStores();
        stores.putProject(project());
        stores.putSnapshot(world.active());
        stores.putSnapshotContent(world.content());
        return stores;
    }

    private ProjectStoreEntry project() {
        return new ProjectStoreEntry(world.projectId(), SourceLocator.file("workspace"), new ProviderId("world-provider"));
    }

    private static SpecificationKnowledgeStore afterEachActiveRead(SpecificationKnowledgeStore store, Runnable then) {
        Class<SpecificationKnowledgeStore> port = SpecificationKnowledgeStore.class;
        return port.cast(Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[] {port},
                (proxy, method, arguments) -> {
                    try {
                        Object answer = method.invoke(store, arguments);
                        if (method.getName().equals("activeSnapshot")) {
                            then.run();
                        }
                        return answer;
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                }));
    }
}
