package com.morpheus.domain.change;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChangeSourceFilingTest {
    private static final LocalDate DAY = LocalDate.of(2026, 3, 1);

    @Test
    void anArchivedChangeKeepsTheDateItsSourceStatesOrNone() {
        assertEquals(Optional.of(DAY), ChangeSourceFiling.archived(Optional.of(DAY)).archivedOn());
        assertTrue(ChangeSourceFiling.archived(Optional.empty()).archived());
        assertEquals(Optional.empty(), ChangeSourceFiling.archived(Optional.empty()).archivedOn());
    }

    @Test
    void aChangeThatIsNotArchivedHasNoArchiveDate() {
        assertFalse(ChangeSourceFiling.notArchived().archived());
        assertEquals(Optional.empty(), ChangeSourceFiling.notArchived().archivedOn());
        assertEquals("only an archived change has an archive date: 2026-03-01",
                assertThrows(IllegalArgumentException.class,
                        () -> new ChangeSourceFiling(false, Optional.of(DAY))).getMessage());
    }
}
