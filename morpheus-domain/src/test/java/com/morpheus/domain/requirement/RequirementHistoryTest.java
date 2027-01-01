package com.morpheus.domain.requirement;

import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequirementHistoryTest {
    private static final SourceLocator SOURCE = SourceLocator.file("openspec/changes/archive/a/specs/auth/spec.md");

    private final ChangeId change = ChangeId.generate();
    private final RequirementId requirement = RequirementId.generate();

    @Test
    void aRenamingCarriesTheIdentityAndTheTitleItRenames() {
        RequirementId before = RequirementId.generate();

        RequirementWriting writing = writing(RequirementWritingKind.RENAMED, Optional.of(before), Optional.of("Old"));

        assertEquals(Optional.of(before), writing.previousRequirementId());
        assertEquals(Optional.of("Old"), writing.previousTitle());
    }

    @Test
    void aRenamingWithoutItsFormerIdentityOrTitleIsRefused() {
        String incomplete = "a requirement writing carries a former identity and title if and only if it renames: " + "RENAMED";
        assertRefused(incomplete, () -> writing(
                RequirementWritingKind.RENAMED, Optional.empty(), Optional.of("Old")));
        assertRefused(incomplete, () -> writing(
                RequirementWritingKind.RENAMED, Optional.of(RequirementId.generate()), Optional.empty()));
        assertRefused("previousTitle must not be blank", () -> writing(
                RequirementWritingKind.RENAMED, Optional.of(RequirementId.generate()), Optional.of("  ")));
    }

    @Test
    void aRenamingOfAnIdentityIntoItselfIsRefused() {
        assertRefused("a renaming changes the identity of the requirement: " + requirement, () -> writing(
                RequirementWritingKind.RENAMED, Optional.of(requirement), Optional.of("Old")));
    }

    @Test
    void noOtherNatureCarriesAFormerIdentityOrTitle() {
        for (RequirementWritingKind kind : List.of(
                RequirementWritingKind.ADDED, RequirementWritingKind.MODIFIED, RequirementWritingKind.REMOVED)) {
            assertRefused("a requirement writing carries a former identity and title if and only if it renames: " + kind, () -> writing(
                    kind, Optional.of(RequirementId.generate()), Optional.empty()));
            assertRefused("a requirement writing carries a former identity and title if and only if it renames: " + kind, () -> writing(
                    kind, Optional.empty(), Optional.of("Old")));
        }
    }

    @Test
    void anOrdinalIsNotNegativeAndATitleNotBlank() {
        assertRefused("ordinal must be >= 0", () -> new RequirementWriting(change, -1,
                RequirementWritingKind.ADDED, requirement, Optional.empty(), Optional.empty(), "Title", SOURCE));
        assertRefused("title must not be blank", () -> new RequirementWriting(change, 0,
                RequirementWritingKind.ADDED, requirement, Optional.empty(), Optional.empty(), " ", SOURCE));
    }

    @Test
    void aHistoryKeepsItsWritingsByChangeThenOrdinalAndItsCoverageByProvider() {
        ChangeId later = ChangeId.generate();
        RequirementWriting second = added(change, 1);
        RequirementWriting first = added(change, 0);
        RequirementWriting other = added(later, 0);
        Map<ProviderId, RequirementHistoryCoverage> coverage = new LinkedHashMap<>();
        coverage.put(new ProviderId("z"), RequirementHistoryCoverage.PARTIAL);
        coverage.put(new ProviderId("a"), RequirementHistoryCoverage.COMPLETE);

        RequirementHistory history = new RequirementHistory(new ArrayList<>(List.of(other, second, first)), coverage);

        assertEquals(List.of(first, second, other), history.writings());
        assertEquals(List.of(new ProviderId("a"), new ProviderId("z")), List.copyOf(history.coverageByProvider().keySet()));
        var byProvider = history.coverageByProvider();
        UnsupportedOperationException refusal =
                assertThrows(UnsupportedOperationException.class, byProvider::clear);
        assertTrue(refusal.getStackTrace()[0].getClassName().startsWith("java.util.Collections"), refusal.toString());
    }

    @Test
    void twoWritingsOfOneChangeNeverShareAnOrdinal() {
        assertRefused("duplicate requirement writing of change " + change + " at 0", () -> new RequirementHistory(
                List.of(added(change, 0), added(change, 0)), Map.of()));
    }

    @Test
    void noneHoldsNoWritingAndNoProvider() {
        assertTrue(RequirementHistory.none().writings().isEmpty());
        assertTrue(RequirementHistory.none().coverageByProvider().isEmpty());
    }

    private static void assertRefused(String message, Executable construction) {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class, construction);
        assertEquals(message, refusal.getMessage());
    }

    private RequirementWriting added(ChangeId owner, int ordinal) {
        return new RequirementWriting(owner, ordinal, RequirementWritingKind.ADDED, requirement,
                Optional.empty(), Optional.empty(), "Title", SOURCE);
    }

    private RequirementWriting writing(
            RequirementWritingKind kind, Optional<RequirementId> previousId, Optional<String> previousTitle) {
        return new RequirementWriting(change, 0, kind, requirement, previousId, previousTitle, "Title", SOURCE);
    }
}
