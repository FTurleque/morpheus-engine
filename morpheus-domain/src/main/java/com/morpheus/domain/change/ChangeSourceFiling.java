package com.morpheus.domain.change;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * Whether the source keeps a change among its archived ones and, when it says so, since which day.
 *
 * <p>It is a structural fact of the source, like the completion mark of a task: neither a temporal state nor a
 * lifecycle state follows from it.</p>
 */
public record ChangeSourceFiling(boolean archived, Optional<LocalDate> archivedOn) {

    public ChangeSourceFiling {
        Objects.requireNonNull(archivedOn, "archivedOn");
        if (!archived && archivedOn.isPresent()) {
            throw new IllegalArgumentException("only an archived change has an archive date: " + archivedOn.get());
        }
    }

    public static ChangeSourceFiling notArchived() {
        return new ChangeSourceFiling(false, Optional.empty());
    }

    /** A change the source keeps as archived; the date is empty when the source does not state it. */
    public static ChangeSourceFiling archived(Optional<LocalDate> archivedOn) {
        return new ChangeSourceFiling(true, archivedOn);
    }
}
