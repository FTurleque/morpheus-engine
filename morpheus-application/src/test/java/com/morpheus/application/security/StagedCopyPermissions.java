package com.morpheus.application.security;

import com.morpheus.application.files.BroadGroup;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * Child-process fixture whose temporary directory lets another account read what is created in it. It prints whether
 * that account is granted anything on the staged copy when it exists, still empty, and once it is filled: a descriptor
 * opened at either moment would outlive the restriction and the verification that follow. Where the file system has
 * an ACL, that account is the group named by the second argument; a name that resolves to nothing ends this process.
 */
public final class StagedCopyPermissions {
    private StagedCopyPermissions() {
    }

    public static void main(String[] args) throws IOException {
        Path staged = ExternalJarIntegrity.createPrivateCopy();
        String empty = openToOthers(staged, args) + " " + Files.size(staged);
        ExternalJarIntegrity.fill(Path.of(args[0]), staged);
        System.out.println(empty + " " + openToOthers(staged, args) + " " + Files.readString(staged));
    }

    private static boolean openToOthers(Path file, String[] args) throws IOException {
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            return !PosixFilePermissions.fromString("rw-------").containsAll(Files.getPosixFilePermissions(file));
        }
        return BroadGroup.isGrantedAnythingOn(
                FileSystems.getDefault().getUserPrincipalLookupService().lookupPrincipalByGroupName(args[1]), file);
    }
}
