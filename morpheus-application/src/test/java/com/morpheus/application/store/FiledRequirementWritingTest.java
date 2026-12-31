package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FiledRequirementWritingTest {
    private static final SourceLocator SOURCE = SourceLocator.file("openspec/changes/archive/a/specs/auth/spec.md");

    private final ChangeId changeId = new ChangeId(identity(1));
    private final RequirementWriting writing = new RequirementWriting(changeId, 0, RequirementWritingKind.ADDED,
            new RequirementId(identity(2)), Optional.empty(), Optional.empty(), "Added", SOURCE);

    @Test
    void aWritingIsFiledUnderTheKeyTitleAndArchiveDateOfItsChange() {
        ChangeProposal change = change(Optional.of("add-auth"), Optional.of(LocalDate.of(2026, 1, 31)));

        assertEquals(new FiledRequirementWriting(writing, Optional.of("add-auth"), "Add authentication",
                Optional.of(LocalDate.of(2026, 1, 31))), FiledRequirementWriting.of(writing, change));
    }

    @Test
    void aKeyOrADateTheChangeDoesNotGiveStaysAbsent() {
        FiledRequirementWriting filed = FiledRequirementWriting.of(writing, change(Optional.empty(), Optional.empty()));

        assertEquals(Optional.empty(), filed.changeKey());
        assertEquals(Optional.empty(), filed.archivedOn());
    }

    @Test
    void aMissingPartIsRefusedByItsName() {
        assertRefused("writing", () -> new FiledRequirementWriting(null, Optional.empty(), "Title", Optional.empty()));
        assertRefused("changeKey", () -> new FiledRequirementWriting(writing, null, "Title", Optional.empty()));
        assertRefused("changeTitle",
                () -> new FiledRequirementWriting(writing, Optional.empty(), null, Optional.empty()));
        assertRefused("archivedOn", () -> new FiledRequirementWriting(writing, Optional.empty(), "Title", null));
    }

    private static void assertRefused(String name, Runnable call) {
        NullPointerException refusal = assertThrows(NullPointerException.class, call::run);
        assertEquals(name, refusal.getMessage());
    }

    private ChangeProposal change(Optional<String> key, Optional<LocalDate> archivedOn) {
        return new ChangeProposal(changeId, new ProjectSpecificationId(identity(3)), key, "Add authentication",
                "Intent", List.of(), List.of(), List.of(), ChangeSourceFiling.archived(archivedOn),
                new Provenance(new ProviderId("world-provider"), Optional.empty(), SOURCE, Optional.empty(),
                        Optional.empty(), new EvidenceId(identity(4))));
    }

    private static DomainIdentity identity(int sequence) {
        return DomainIdentity.parse("00000000-0000-7000-8000-%012d".formatted(sequence));
    }
}
