package com.morpheus.provider.openspec;

import com.morpheus.domain.change.ChangeSourceFiling;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One change directory and how the workspace files it: {@code openspec/changes/<name>} is an active change,
 * {@code openspec/changes/archive/<name>} an archived one.
 */
record OpenSpecChangeRoot(Path directory, ChangeSourceFiling filing) {
    static final String ARCHIVE = "archive";
    /** The name {@code openspec archive} gives: the day of the archiving, then the name the change had. */
    private static final Pattern DATED_NAME = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})(?:-.*)?");

    OpenSpecChangeRoot {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(filing, "filing");
    }

    static OpenSpecChangeRoot active(Path directory) {
        return new OpenSpecChangeRoot(directory, ChangeSourceFiling.notArchived());
    }

    static OpenSpecChangeRoot archived(Path directory) {
        return new OpenSpecChangeRoot(directory, ChangeSourceFiling.archived(archivedOn(directory.getFileName().toString())));
    }

    /** The key of the change: the name of its directory. */
    String key() {
        return directory.getFileName().toString();
    }

    /** What the external identities of the change and of its items start from: an archived and an active change differ. */
    String identityKey() {
        return filing.archived() ? ARCHIVE + "/" + key() : key();
    }

    private static Optional<LocalDate> archivedOn(String name) {
        Matcher dated = DATED_NAME.matcher(name);
        if (!dated.matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(dated.group(1)));
        } catch (DateTimeParseException noCalendarDay) {
            return Optional.empty();
        }
    }
}
