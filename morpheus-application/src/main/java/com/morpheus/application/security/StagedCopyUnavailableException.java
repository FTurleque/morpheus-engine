package com.morpheus.application.security;

import com.morpheus.application.files.LocalWritePermissionHardener.LocalWritePermissionException;
import com.morpheus.application.files.LocalWritePermissionHardener.UnusableAccountException;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;

/**
 * The private copy of a pinned JAR cannot be made, so the JAR is neither loaded nor launched. It says nothing about the
 * JAR, whose SHA-256 the copy was needed to compare: it is not an {@link IllegalArgumentException}, which a caller reads
 * as a wrong JAR. The message is one of three fixed sentences; a location or an account is named by the cause only.
 */
public final class StagedCopyUnavailableException extends RuntimeException {
    private static final String NO_COPY = "no private copy of the trusted external JAR could be made: ";
    private static final String NOT_PRIVATE = "the temporary directory is open to another account or does not guarantee a"
            + " private file, set java.io.tmpdir, or TMP and TEMP on Windows, to a directory reserved for the account that"
            + " runs MORPHEUS";
    private static final String ACCOUNT_UNUSABLE = "the account that runs MORPHEUS cannot be resolved, or is not the one"
            + " this process runs as, start MORPHEUS from an ordinary session of that account";
    private static final String NOT_WRITTEN = "the JAR cannot be read or its copy cannot be written or read back, check"
            + " the temporary directory and the free space";

    private StagedCopyUnavailableException(String reason, Exception cause) {
        super(NO_COPY + reason, cause);
    }

    static StagedCopyUnavailableException notWritten(IOException failure) {
        return new StagedCopyUnavailableException(NOT_WRITTEN, failure);
    }

    static StagedCopyUnavailableException refused(LocalWritePermissionException refusal) {
        if (refusal instanceof UnusableAccountException) {
            return new StagedCopyUnavailableException(ACCOUNT_UNUSABLE, refusal);
        }
        // The name was free a moment before: another process of the temporary directory took it.
        boolean nameTaken = refusal.getCause() instanceof FileAlreadyExistsException;
        boolean notWritten = refusal.getCause() instanceof IOException && !nameTaken;
        return new StagedCopyUnavailableException(notWritten ? NOT_WRITTEN : NOT_PRIVATE, refusal);
    }
}
