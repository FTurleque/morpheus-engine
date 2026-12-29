package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.files.LocalWritePermissionHardener.LocalWritePermissionException;
import com.morpheus.application.files.LocalWritePermissionHardener.UnusableAccountException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PrivateFileRefusalTest {
    private static final String LOCATION = "secret-location";

    @Test
    void eachRefusalOfTheHardenerHasItsOwnReasonWithoutItsMessage() {
        assertEquals(PrivateFileRefusal.NOT_PRIVATE,
                PrivateFileRefusal.of(new LocalWritePermissionException(LOCATION)));
        assertEquals(PrivateFileRefusal.NAME_TAKEN,
                PrivateFileRefusal.of(new LocalWritePermissionException(LOCATION, new FileAlreadyExistsException(LOCATION))));
        assertEquals(PrivateFileRefusal.NOT_CREATED,
                PrivateFileRefusal.of(new LocalWritePermissionException(LOCATION, new IOException(LOCATION))));
        assertEquals(PrivateFileRefusal.ACCOUNT_UNUSABLE,
                PrivateFileRefusal.of(new UnusableAccountException(LOCATION, null)));
        assertEquals(PrivateFileRefusal.ACCOUNT_UNUSABLE,
                PrivateFileRefusal.of(new UnusableAccountException(LOCATION, new IOException(LOCATION))));
        for (PrivateFileRefusal refusal : PrivateFileRefusal.values()) {
            assertFalse(refusal.words().contains(LOCATION), refusal.words());
        }
    }
}
