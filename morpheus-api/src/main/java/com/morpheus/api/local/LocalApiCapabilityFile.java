package com.morpheus.api.local;

import com.morpheus.application.files.LocalWritePermissionHardener;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.Objects;

/**
 * The file that hands the capability of a running local server to the clients of the account that runs it.
 *
 * <p>The file is created empty with owner-only permissions, verified, and only then given the token: at no moment can
 * another account open it, so none holds a descriptor through which to read the token. It is replaced at every start,
 * retired when the server stops unless another server has replaced it since, and a server that cannot publish it does
 * not start: a local server left open for want of a file would be a silent fallback.</p>
 */
final class LocalApiCapabilityFile {
    static final String REFUSAL = "local API capability file cannot be written with owner-only permissions";

    private final Path file;
    private final byte[] publishedToken;

    private LocalApiCapabilityFile(Path file, MorpheusInternalCapability capability) {
        this.file = file;
        this.publishedToken = capability.token().getBytes(StandardCharsets.UTF_8);
    }

    static LocalApiCapabilityFile publish(Path file, MorpheusInternalCapability capability) {
        Objects.requireNonNull(capability, "capability");
        Path target = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        Path parent = target.getParent();
        if (parent == null) {
            throw new IllegalStateException(REFUSAL);
        }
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
            return new LocalApiCapabilityFile(target, capability);
        } catch (IOException | RuntimeException failure) {
            removeAfterRefusal(target, failure);
            throw new IllegalStateException(REFUSAL, failure);
        }
    }

    /** A server that does not start leaves no capability behind, not even one a killed server left there. */
    private static void removeAfterRefusal(Path target, Exception refusal) {
        try {
            Files.deleteIfExists(target);
        } catch (IOException unremovable) {
            refusal.addSuppressed(unremovable);
        }
    }

    /**
     * Removes the file only while it holds the token of this server: two servers may share a data directory, and the
     * last one started owns the file.
     */
    void retire() {
        try {
            if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)
                    && MessageDigest.isEqual(publishedToken, Files.readAllBytes(file))) {
                Files.deleteIfExists(file);
            }
        } catch (IOException unremovable) {
            // The file holds the token of a process that no longer serves: the next start replaces it.
        }
    }
}
