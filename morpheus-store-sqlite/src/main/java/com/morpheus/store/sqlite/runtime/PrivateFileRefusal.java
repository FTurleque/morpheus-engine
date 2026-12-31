package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.files.LocalWritePermissionHardener.LocalWritePermissionException;
import com.morpheus.application.files.LocalWritePermissionHardener.UnusableAccountException;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;

/**
 * Why a copy of the database cannot be created private: a closed set of reasons, whose words go into the refusal an
 * operator reads. The message of the hardener is not repeated, because it can name a location and a refusal does not.
 */
enum PrivateFileRefusal {
    NOT_PRIVATE("the location does not guarantee permissions reserved for the account that runs MORPHEUS, choose a"
            + " local disk and a directory no other account can write in"),
    ACCOUNT_UNUSABLE("the account that runs MORPHEUS cannot be resolved, or is not the one this process runs as, start"
            + " MORPHEUS from an ordinary session of that account"),
    NAME_TAKEN("a file of that name exists already"),
    NOT_CREATED("a file cannot be created at that location, check the permissions of the directory and the free space");

    private final String words;

    PrivateFileRefusal(String words) {
        this.words = words;
    }

    static PrivateFileRefusal of(LocalWritePermissionException refused) {
        if (refused instanceof UnusableAccountException) {
            return ACCOUNT_UNUSABLE;
        }
        Throwable cause = refused.getCause();
        if (cause instanceof FileAlreadyExistsException) {
            return NAME_TAKEN;
        }
        return cause instanceof IOException ? NOT_CREATED : NOT_PRIVATE;
    }

    String words() {
        return words;
    }
}
