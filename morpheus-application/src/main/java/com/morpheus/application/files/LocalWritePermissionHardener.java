package com.morpheus.application.files;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Applies and verifies owner-controlled permissions for local sensitive storage. */
public final class LocalWritePermissionHardener {
    private static final Set<PosixFilePermission> OWNER_DIRECTORY = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> OWNER_FILE = PosixFilePermissions.fromString("rw-------");
    private static final int UNIX_STICKY_BIT = 01000;
    private static final Set<AclEntryPermission> TARGET_DIRECTORY_MUTATION_PERMISSIONS = EnumSet.of(
            AclEntryPermission.WRITE_DATA,
            AclEntryPermission.APPEND_DATA,
            AclEntryPermission.WRITE_NAMED_ATTRS,
            AclEntryPermission.WRITE_ATTRIBUTES,
            AclEntryPermission.DELETE,
            AclEntryPermission.DELETE_CHILD,
            AclEntryPermission.WRITE_ACL,
            AclEntryPermission.WRITE_OWNER);
    private static final Set<AclEntryPermission> ANCESTOR_REPLACEMENT_PERMISSIONS = EnumSet.of(
            AclEntryPermission.DELETE,
            AclEntryPermission.DELETE_CHILD,
            AclEntryPermission.WRITE_ACL,
            AclEntryPermission.WRITE_OWNER);

    private final DirectoryCreationObserver creationObserver;
    private final FileCreationObserver fileCreationObserver;
    private final Set<UserPrincipal> trustedAclPrincipals;
    private final UserPrincipal runtimePrincipal;

    public LocalWritePermissionHardener() {
        this(DirectoryCreationObserver.NONE);
    }

    LocalWritePermissionHardener(DirectoryCreationObserver creationObserver) {
        this(creationObserver, FileCreationObserver.NONE);
    }

    LocalWritePermissionHardener(
            DirectoryCreationObserver creationObserver,
            FileCreationObserver fileCreationObserver) {
        this(
                creationObserver,
                fileCreationObserver,
                resolveTrustedWindowsPrincipals(),
                resolveCurrentRuntimePrincipal());
    }

    LocalWritePermissionHardener(
            DirectoryCreationObserver creationObserver,
            FileCreationObserver fileCreationObserver,
            Set<UserPrincipal> trustedAclPrincipals,
            UserPrincipal runtimePrincipal) {
        this.creationObserver = Objects.requireNonNull(creationObserver, "creationObserver");
        this.fileCreationObserver = Objects.requireNonNull(fileCreationObserver, "fileCreationObserver");
        this.trustedAclPrincipals = Set.copyOf(Objects.requireNonNull(trustedAclPrincipals, "trustedAclPrincipals"));
        this.runtimePrincipal = runtimePrincipal;
    }

    public Result hardenDirectory(Path directory) {
        Objects.requireNonNull(directory, "directory");
        Path normalized = directory.toAbsolutePath().normalize();
        try {
            List<Path> created = createMissingDirectories(normalized);
            if (created.isEmpty()) {
                requireWriteProtectedDirectory(normalized);
                return Result.PREEXISTING_PRESERVED;
            }
            for (Path path : created) {
                requireHardened(path, true, Files.getOwner(path, LinkOption.NOFOLLOW_LINKS));
            }
            requireWriteProtectedDirectory(normalized);
            return Result.HARDENED;
        } catch (IOException exception) {
            throw new LocalWritePermissionException("Cannot harden local directory permissions", exception);
        }
    }

    /**
     * Creates an empty file that its owner alone can open from the moment it exists. Permissions are checked when a
     * file is opened: a descriptor obtained before a later restriction would read whatever is written afterwards. An
     * existing file is refused, and so is a location where the file does not come out private: a file system may accept
     * the permissions and ignore them.
     *
     * <p>On an ACL file system the access stays with the account that runs MORPHEUS, whoever owns the file: an elevated
     * Windows process creates files the Administrators group owns, and the other processes of the same account cannot
     * use that group. An access given to an account resolved by mistake would shut this process out of its own file.</p>
     */
    public Result createPrivateFile(Path file) {
        Objects.requireNonNull(file, "file");
        Path normalized = file.toAbsolutePath().normalize();
        try {
            Files.createFile(normalized, ownerOnlyFileAttribute(supportsPosix(normalized), runtimePrincipal));
            fileCreationObserver.afterCreate(normalized);
            requirePrivateFile(normalized);
            return hardenExistingFile(normalized, runtimePrincipal);
        } catch (IOException | UnsupportedOperationException exception) {
            throw new LocalWritePermissionException("Cannot create a private local file", exception);
        }
    }

    private void requirePrivateFile(Path file) throws IOException {
        boolean isPrivate = supportsPosix(file)
                ? OWNER_FILE.containsAll(Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS))
                : grantsAccessOnlyTo(runtimePrincipal, Files.getFileAttributeView(
                        file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).getAcl());
        if (!isPrivate) {
            throw new LocalWritePermissionException("A private local file is open to other accounts after its creation");
        }
    }

    /** An empty list is refused: it is also what a file without any access control reads as. */
    static boolean grantsAccessOnlyTo(UserPrincipal owner, List<AclEntry> acl) {
        List<AclEntry> grants = acl.stream().filter(entry -> entry.type() == AclEntryType.ALLOW).toList();
        return !grants.isEmpty() && grants.stream().allMatch(entry -> entry.principal().equals(owner));
    }

    static FileAttribute<?> ownerOnlyFileAttribute(boolean posix, UserPrincipal owner) {
        if (posix) {
            return PosixFilePermissions.asFileAttribute(OWNER_FILE);
        }
        if (owner == null) {
            throw new LocalWritePermissionException(
                    "Cannot create a private local file: the account running MORPHEUS cannot be resolved");
        }
        List<AclEntry> acl = ownerOnlyAcl(owner, false);
        return new FileAttribute<List<AclEntry>>() {
            @Override
            public String name() {
                return "acl:acl";
            }

            @Override
            public List<AclEntry> value() {
                return acl;
            }
        };
    }

    public Result hardenFile(Path file) {
        Objects.requireNonNull(file, "file");
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("file must exist before hardening");
        }
        Path normalized = file.toAbsolutePath().normalize();
        try {
            return hardenExistingFile(normalized, Files.getOwner(normalized, LinkOption.NOFOLLOW_LINKS));
        } catch (IOException exception) {
            throw new LocalWritePermissionException("Cannot harden local file permissions", exception);
        }
    }

    private Result hardenExistingFile(Path file, UserPrincipal aclHolder) throws IOException {
        rejectSymbolicLink(file);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new LocalWritePermissionException("Refusing to harden a non-regular file");
        }
        requireTrustedSensitiveOwner(file, Files.getOwner(file, LinkOption.NOFOLLOW_LINKS));
        requireHardened(file, false, aclHolder);
        Path parent = file.getParent();
        if (parent != null) {
            // A POSIX sticky parent (for example /tmp) protects an owner-controlled file entry from
            // cross-user replacement. This exception is deliberately file-only: a sensitive directory itself
            // still cannot rely on sticky semantics because arbitrary entries could be created inside it.
            requireWriteProtectedDirectory(parent, true);
        }
        return Result.HARDENED;
    }

    /**
     * Verifies, without changing anything, that a sensitive file is a regular file owned by the account running
     * MORPHEUS or by a trusted administrator and that no other principal can write it: no group or other write bit on
     * a POSIX file system, no allow entry granting a write right to an untrusted principal on an ACL file system.
     * Hardening at read time would erase the trace of a write by another account and accept what it wrote.
     */
    public Result requireWriteProtectedFile(Path file) {
        Objects.requireNonNull(file, "file");
        Path normalized = file.toAbsolutePath().normalize();
        try {
            if (Files.isSymbolicLink(normalized)) {
                throw new LocalWritePermissionException("Sensitive file must not be a symbolic link");
            }
            if (!Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
                throw new LocalWritePermissionException("Sensitive file must be a regular file");
            }
            UserPrincipal owner = Files.getOwner(normalized, LinkOption.NOFOLLOW_LINKS);
            requireTrustedSensitiveOwner(normalized, owner);
            if (supportsPosix(normalized)) {
                Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(normalized, LinkOption.NOFOLLOW_LINKS);
                if (permissions.contains(PosixFilePermission.GROUP_WRITE)
                        || permissions.contains(PosixFilePermission.OTHERS_WRITE)) {
                    throw new LocalWritePermissionException("Sensitive file must not be writable by group or other users");
                }
                return Result.WRITE_PROTECTED;
            }
            AclFileAttributeView acl = Files.getFileAttributeView(
                    normalized, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            if (acl == null) {
                throw new LocalWritePermissionException("Sensitive file permissions cannot be verified on this filesystem");
            }
            requireProtectedAclFile(acl, owner);
            return Result.WRITE_PROTECTED;
        } catch (IOException exception) {
            throw new LocalWritePermissionException("Cannot validate sensitive file permissions", exception);
        }
    }

    private void requireProtectedAclFile(AclFileAttributeView view, UserPrincipal owner) throws IOException {
        for (AclEntry entry : view.getAcl()) {
            if (entry.type() != AclEntryType.ALLOW || entry.flags().contains(AclEntryFlag.INHERIT_ONLY)) {
                continue;
            }
            if (isTrustedAclPrincipal(entry.principal(), owner, owner)) {
                continue;
            }
            if (!Collections.disjoint(entry.permissions(), TARGET_DIRECTORY_MUTATION_PERMISSIONS)) {
                throw new LocalWritePermissionException(
                        "Sensitive file ACL grants a write right to an untrusted principal (" + entry.principal().getName() + ")");
            }
        }
    }

    /**
     * Verifies the sensitive directory and every ancestor that could replace an entry in its pathname.
     * POSIX writable ancestors are accepted only when the sticky bit prevents cross-owner replacement.
     * ACL-backed filesystems are inspected fail-closed for non-trusted principals with mutation rights.
     */
    public Result requireWriteProtectedDirectory(Path directory) {
        return requireWriteProtectedDirectory(directory, false);
    }

    private Result requireWriteProtectedDirectory(Path directory, boolean allowStickyDirectParent) {
        Objects.requireNonNull(directory, "directory");
        Path normalized = directory.toAbsolutePath().normalize();
        try {
            rejectSymbolicLink(normalized);
            if (!Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS)) {
                throw new LocalWritePermissionException("Sensitive parent must be a regular directory");
            }
            UserPrincipal sensitiveOwner = Files.getOwner(normalized, LinkOption.NOFOLLOW_LINKS);
            requireTrustedSensitiveOwner(normalized, sensitiveOwner);
            Path current = normalized;
            boolean sensitiveDirectory = true;
            while (current != null) {
                rejectSymbolicLink(current);
                if (!Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
                    throw new LocalWritePermissionException("Sensitive path ancestor must be a regular directory: " + current);
                }
                if (supportsPosix(current)) {
                    requireProtectedPosixDirectory(
                            current,
                            sensitiveDirectory,
                            sensitiveOwner,
                            allowStickyDirectParent && sensitiveDirectory);
                } else {
                    AclFileAttributeView acl = Files.getFileAttributeView(
                            current, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
                    if (acl == null) {
                        throw new LocalWritePermissionException(
                                "Sensitive path permissions cannot be verified on this filesystem: " + current);
                    }
                    requireProtectedAclDirectory(current, acl, sensitiveDirectory, sensitiveOwner);
                }
                sensitiveDirectory = false;
                current = current.getParent();
            }
            return Result.WRITE_PROTECTED;
        } catch (IOException exception) {
            throw new LocalWritePermissionException("Cannot validate sensitive parent directory permissions", exception);
        }
    }

    private List<Path> createMissingDirectories(Path normalized) throws IOException {
        List<Path> missing = new ArrayList<>();
        Path current = normalized;
        while (current != null && !Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
            missing.add(current);
            current = current.getParent();
        }
        if (current != null) {
            rejectSymbolicLink(current);
            if (!Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
                throw new LocalWritePermissionException("Directory parent is not a regular directory");
            }
        }

        Collections.reverse(missing);
        List<Path> createdOrRaced = new ArrayList<>(missing.size());
        for (Path path : missing) {
            try {
                creationObserver.beforeCreate(path);
                Files.createDirectory(path);
            } catch (FileAlreadyExistsException concurrentCreation) {
                rejectSymbolicLink(path);
                if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                    throw new LocalWritePermissionException("Directory path was concurrently replaced");
                }
            }
            createdOrRaced.add(path);
        }
        return List.copyOf(createdOrRaced);
    }

    private void requireHardened(Path path, boolean directory, UserPrincipal aclHolder) throws IOException {
        if (!harden(path, directory, aclHolder)) {
            throw new LocalWritePermissionException(
                    "Sensitive local storage requires POSIX or ACL permission controls: " + path);
        }
    }

    private boolean harden(Path path, boolean directory, UserPrincipal aclHolder) throws IOException {
        if (supportsPosix(path)) {
            Files.setPosixFilePermissions(path, directory ? OWNER_DIRECTORY : OWNER_FILE);
            return true;
        }
        return hardenAcl(path, directory, aclHolder);
    }

    private boolean supportsPosix(Path path) {
        return Files.getFileAttributeView(path, java.nio.file.attribute.PosixFileAttributeView.class,
                LinkOption.NOFOLLOW_LINKS) != null;
    }

    private void requireTrustedSensitiveOwner(Path path, UserPrincipal owner) {
        if (isTrustedOwnerIdentity(owner, runtimePrincipal, trustedAclPrincipals)) return;
        if (supportsPosix(path) && isTrustedPosixAdministrator(owner)) return;
        throw new LocalWritePermissionException(
                "Sensitive local storage is owned by an untrusted principal: " + path + " (" + owner.getName() + ")");
    }

    static boolean isTrustedOwnerIdentity(
            UserPrincipal owner,
            UserPrincipal runtimePrincipal,
            Set<UserPrincipal> trustedPrincipals) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(trustedPrincipals, "trustedPrincipals");
        if (runtimePrincipal != null && samePrincipalIdentity(owner, runtimePrincipal)) return true;
        return trustedPrincipals.stream().anyMatch(trusted -> samePrincipalIdentity(owner, trusted));
    }

    private void requireProtectedPosixDirectory(
            Path path,
            boolean sensitiveDirectory,
            UserPrincipal sensitiveOwner,
            boolean stickyAllowedForSensitiveDirectory) throws IOException {
        Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS);
        boolean writableByOthers = permissions.contains(PosixFilePermission.GROUP_WRITE)
                || permissions.contains(PosixFilePermission.OTHERS_WRITE);
        if (!writableByOthers) {
            return;
        }
        boolean stickyProtectionAllowed = !sensitiveDirectory || stickyAllowedForSensitiveDirectory;
        if (!stickyProtectionAllowed || !hasUnixStickyBit(path)) {
            throw new LocalWritePermissionException(
                    "Sensitive path must not be replaceable by group or other users: " + path);
        }
        UserPrincipal owner = Files.getOwner(path, LinkOption.NOFOLLOW_LINKS);
        if (!samePrincipal(owner, sensitiveOwner) && !isTrustedPosixAdministrator(owner)) {
            throw new LocalWritePermissionException(
                    "Writable sticky ancestor is controlled by an untrusted owner: " + path);
        }
    }

    private boolean hasUnixStickyBit(Path path) {
        try {
            Object raw = Files.getAttribute(path, "unix:mode", LinkOption.NOFOLLOW_LINKS);
            return raw instanceof Number mode && (mode.intValue() & UNIX_STICKY_BIT) != 0;
        } catch (IOException | UnsupportedOperationException | IllegalArgumentException unavailable) {
            return false;
        }
    }

    private boolean isTrustedPosixAdministrator(UserPrincipal principal) {
        String name = principal.getName();
        return name.equals("root") || name.equals("0");
    }

    private void requireProtectedAclDirectory(
            Path path,
            AclFileAttributeView view,
            boolean sensitiveDirectory,
            UserPrincipal sensitiveOwner) throws IOException {
        UserPrincipal owner = Files.getOwner(path, LinkOption.NOFOLLOW_LINKS);
        Set<AclEntryPermission> dangerous = sensitiveDirectory
                ? TARGET_DIRECTORY_MUTATION_PERMISSIONS
                : ANCESTOR_REPLACEMENT_PERMISSIONS;
        for (AclEntry entry : view.getAcl()) {
            if (entry.type() != AclEntryType.ALLOW || entry.flags().contains(AclEntryFlag.INHERIT_ONLY)) {
                continue;
            }
            if (isTrustedAclPrincipal(entry.principal(), owner, sensitiveOwner)) {
                continue;
            }
            if (!Collections.disjoint(entry.permissions(), dangerous)) {
                throw new LocalWritePermissionException(
                        "Sensitive path ACL grants replacement or mutation rights to an untrusted principal: "
                                + path + " (" + entry.principal().getName() + ")");
            }
        }
    }

    private boolean isTrustedAclPrincipal(
            UserPrincipal principal,
            UserPrincipal owner,
            UserPrincipal sensitiveOwner) {
        if (samePrincipal(principal, owner)
                || samePrincipal(principal, sensitiveOwner)
                || isCurrentRuntimeUser(principal)) {
            return true;
        }
        return trustedAclPrincipals.stream().anyMatch(trusted -> samePrincipal(principal, trusted));
    }

    private boolean isCurrentRuntimeUser(UserPrincipal principal) {
        return runtimePrincipal != null && samePrincipal(principal, runtimePrincipal);
    }

    private boolean samePrincipal(UserPrincipal left, UserPrincipal right) {
        return samePrincipalIdentity(left, right);
    }

    /** Identity comparison intentionally does not fall back to display-name equality. */
    static boolean samePrincipalIdentity(UserPrincipal left, UserPrincipal right) {
        return Objects.requireNonNull(left, "left").equals(Objects.requireNonNull(right, "right"));
    }

    private static Set<UserPrincipal> resolveTrustedWindowsPrincipals() {
        return resolveTrustedWindowsPrincipals(
                FileSystems.getDefault().getUserPrincipalLookupService(),
                runningOnWindows());
    }

    private static boolean runningOnWindows() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    /** Resolves trusted ACL identities through the platform lookup service; unresolved aliases remain untrusted. */
    static Set<UserPrincipal> resolveTrustedWindowsPrincipals(
            UserPrincipalLookupService lookup,
            boolean windows) {
        Objects.requireNonNull(lookup, "lookup");
        if (!windows) return Set.of();
        Set<UserPrincipal> resolved = new LinkedHashSet<>();
        for (String name : List.of(
                "NT AUTHORITY\\SYSTEM",
                "SYSTEM",
                "NT SERVICE\\TrustedInstaller",
                "CREATOR OWNER",
                "CREATEUR PROPRIETAIRE",
                "PROPRIETAIRE CREATEUR")) {
            try {
                resolved.add(lookup.lookupPrincipalByName(name));
            } catch (IOException | UnsupportedOperationException ignored) {
                // Missing/localized identities are intentionally not trusted.
            }
        }
        for (String name : List.of("BUILTIN\\Administrators", "BUILTIN\\Administrateurs")) {
            try {
                resolved.add(lookup.lookupPrincipalByGroupName(name));
            } catch (IOException | UnsupportedOperationException ignored) {
                // Missing/localized identities are intentionally not trusted.
            }
        }
        return Set.copyOf(resolved);
    }

    private static UserPrincipal resolveCurrentRuntimePrincipal() {
        return resolveRuntimePrincipal(
                FileSystems.getDefault().getUserPrincipalLookupService(),
                System.getProperty("user.name", "").trim(),
                runningOnWindows() ? Objects.requireNonNullElse(System.getenv("USERDOMAIN"), "").trim() : "");
    }

    /**
     * Windows looks a bare name up among the local accounts before the domain, so it can designate another account of
     * the same name: the qualified name is asked first. The bare name remains for a session whose announced domain
     * qualifies no account, such as the workgroup.
     */
    static UserPrincipal resolveRuntimePrincipal(UserPrincipalLookupService lookup, String user, String domain) {
        if (user.isEmpty()) return null;
        List<String> names = domain.isEmpty() ? List.of(user) : List.of(domain + "\\" + user, user);
        for (String name : names) {
            try {
                return lookup.lookupPrincipalByName(name);
            } catch (IOException | UnsupportedOperationException ignored) {
                // The next name is asked; an account that no name designates is not trusted.
            }
        }
        return null;
    }

    private boolean hardenAcl(Path path, boolean directory, UserPrincipal aclHolder) throws IOException {
        AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            return false;
        }
        view.setAcl(ownerOnlyAcl(aclHolder, directory));
        return true;
    }

    private static List<AclEntry> ownerOnlyAcl(UserPrincipal owner, boolean directory) {
        EnumSet<AclEntryPermission> permissions = EnumSet.allOf(AclEntryPermission.class);
        if (!directory) {
            permissions.remove(AclEntryPermission.DELETE_CHILD);
        }
        return List.of(AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(owner)
                .setPermissions(permissions)
                .build());
    }

    private void rejectSymbolicLink(Path path) throws IOException {
        if (Files.isSymbolicLink(path)) {
            throw new LocalWritePermissionException("Refusing to harden a symbolic-link path");
        }
    }

    @FunctionalInterface
    interface DirectoryCreationObserver {
        DirectoryCreationObserver NONE = ignored -> { };

        void beforeCreate(Path path) throws IOException;
    }

    @FunctionalInterface
    interface FileCreationObserver {
        FileCreationObserver NONE = ignored -> { };

        void afterCreate(Path path) throws IOException;
    }

    public enum Result {
        HARDENED,
        PREEXISTING_PRESERVED,
        WRITE_PROTECTED,
        UNSUPPORTED
    }

    public static final class LocalWritePermissionException extends RuntimeException {
        public LocalWritePermissionException(String message) {
            super(message);
        }

        public LocalWritePermissionException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
