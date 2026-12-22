package com.morpheus.api.local;

import com.morpheus.application.files.LocalWritePermissionHardener;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/**
 * The file that hands the capability of a running local server to the clients of the account that runs it.
 *
 * <p>The file is created empty with owner-only permissions, verified, and only then given the token: at no moment can
 * another account open it, so none holds a descriptor through which to read the token. It is replaced at every start,
 * retired when the server stops, and a server that cannot publish it does not start: a local server left open for want
 * of a file would be a silent fallback.</p>
 */
final class LocalApiCapabilityFile {
    static final String REFUSAL = "local API capability file cannot be written with owner-only permissions";

    private final Path file;

    private LocalApiCapabilityFile(Path file) {
        this.file = file;
    }

    static LocalApiCapabilityFile publish(Path file, MorpheusInternalCapability capability) {
        Objects.requireNonNull(capability, "capability");
        Path target = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        Path parent = target.getParent();
        if (parent == null) {
            throw new IllegalStateException(REFUSAL);
        }
        LocalApiCapabilityFile published = new LocalApiCapabilityFile(target);
        try {
            LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
            hardener.hardenDirectory(parent);
            Files.deleteIfExists(target);
            hardener.createPrivateFile(target);
            hardener.requireWriteProtectedFile(target);
            Files.writeString(
                    target,
                    capability.token(),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    LinkOption.NOFOLLOW_LINKS);
            return published;
        } catch (IOException | RuntimeException failure) {
            published.retire();
            throw new IllegalStateException(REFUSAL, failure);
        }
    }

    void retire() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException unremovable) {
            // The file holds the token of a process that no longer serves: the next start replaces it.
        }
    }
}
