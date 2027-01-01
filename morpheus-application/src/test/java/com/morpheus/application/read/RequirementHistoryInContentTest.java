package com.morpheus.application.read;

import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.version.SpecificationVersionId;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequirementHistoryInContentTest {
    private static final ProviderId PROVIDER = new ProviderId("openspec");
    private static final SourceLocator SOURCE = SourceLocator.file("openspec/changes/archive/a/proposal.md");

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final Evidence evidence = new Evidence(EvidenceId.generate(), SOURCE, Optional.empty(), Optional.empty());
    private final ChangeProposal archived = change(ChangeSourceFiling.archived(Optional.of(LocalDate.of(2026, 1, 1))));
    private final ChangeProposal active = change(ChangeSourceFiling.notArchived());

    @Test
    void theContentKeepsTheWritingsOfItsArchivedChanges() {
        RequirementHistory history = history(archived.id());

        assertEquals(history, content(history).requirementHistory());
    }

    @Test
    void aWritingOfAnActiveChangeIsRefused() {
        RequirementHistory ofAnActiveChange = history(active.id());
        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> content(ofAnActiveChange));

        assertTrue(refusal.getMessage().contains("not archived"), refusal.getMessage());
    }

    @Test
    void aWritingOfAnUnknownChangeIsRefused() {
        RequirementHistory ofAnUnknownChange = history(ChangeId.generate());
        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> content(ofAnUnknownChange));

        assertTrue(refusal.getMessage().contains("unknown change"), refusal.getMessage());
    }

    @Test
    void aSnapshotContentRefusesAWritingOfAnActiveChange() {
        RequirementHistory ofAnActiveChange = history(active.id());
        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> snapshot(ofAnActiveChange));

        assertTrue(refusal.getMessage().contains("not archived"), refusal.getMessage());
    }

    @Test
    void aSnapshotContentWithoutArchivedChangesHoldsNoWritingAndKeepsTheCoverage() {
        SnapshotBusinessContent current = snapshot(history(archived.id())).withoutArchivedChanges();

        assertEquals(List.of(), current.requirementHistory().writings());
        assertEquals(history(archived.id()).coverageByProvider(), current.requirementHistory().coverageByProvider());
    }

    @Test
    void otherDiagnosticsKeepTheHistory() {
        RequirementHistory history = history(archived.id());

        assertEquals(history, content(history).withDiagnostics(List.of()).requirementHistory());
    }

    private NormalizedProjectContent content(RequirementHistory history) {
        return new NormalizedProjectContent(
                new ProjectSpecification(projectId, "demo", SourceLocator.file("demo")),
                List.of(), List.of(), List.of(), List.of(archived, active), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(evidence), List.of(), 0, history);
    }

    private SnapshotBusinessContent snapshot(RequirementHistory history) {
        return new SnapshotBusinessContent(
                KnowledgeSnapshotId.generate(), SpecificationVersionId.generate(), List.of(), List.of(),
                List.of(archived, active), List.of(), List.of(), List.of(), List.of(), List.of(evidence), 0, history);
    }

    private static RequirementHistory history(ChangeId changeId) {
        return new RequirementHistory(
                List.of(new RequirementWriting(changeId, 0, RequirementWritingKind.ADDED, RequirementId.generate(),
                        Optional.empty(), Optional.empty(), "Title", SOURCE)),
                Map.of(PROVIDER, RequirementHistoryCoverage.COMPLETE));
    }

    private ChangeProposal change(ChangeSourceFiling filing) {
        ChangeId id = ChangeId.generate();
        return new ChangeProposal(id, projectId, Optional.of("c-" + id), "Change", "Intent", List.of(), List.of(),
                List.of(), filing, new Provenance(PROVIDER, Optional.empty(), SOURCE, Optional.of("change:" + id),
                Optional.empty(), evidence.id()));
    }
}
