package com.morpheus.application.security;

import com.morpheus.application.files.BroadGroup;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * Child-process fixture whose temporary directory lets another account read what is created in it. It prints whether
 * that account is granted anything on the staged copy when it exists, still empty, and once it is filled: a descriptor
 * opened at either moment would outlive the restriction and the verification that follow.
 */
public final class StagedCopyPermissions {
    private StagedCopyPermissions() {
    }

    public static void main(String[] args) throws IOException {
        Path staged = ExternalJarIntegrity.createPrivateCopy();
        String empty = openToOthers(staged) + " " + Files.size(staged);
        ExternalJarIntegrity.fill(Path.of(args[0]), staged);
        System.out.println(empty + " " + openToOthers(staged) + " " + Files.readString(staged));
    }

    private static boolean openToOthers(Path file) throws IOException {
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            return !PosixFilePermissions.fromString("rw-------").containsAll(Files.getPosixFilePermissions(file));
        }
        return BroadGroup.isGrantedAnythingOn(BroadGroup.principal(), file);
    }
}
