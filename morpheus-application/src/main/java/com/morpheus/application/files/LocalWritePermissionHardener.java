package com.morpheus.application.files;

import java.io.Closeable;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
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

/**
 * Applies and verifies permissions reserved for the account that runs MORPHEUS, for local sensitive storage.
 *
 * <p>On a POSIX file system that account is the owner. On an ACL one the access is given to the account itself, whoever
 * owns the entry: an elevated Windows process creates files the Administrators group owns, and the other processes of
 * the same account cannot use that group. The owner is then a trusted principal, checked before any restriction, and
 * keeps the right Windows gives every owner to change the permissions back.</p>
 */
public final class LocalWritePermissionHardener {
    private static final Set<PosixFilePermission> OWNER_DIRECTORY = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> OWNER_FILE = PosixFilePermissions.fromString("rw-------");
    private static final String CANNOT_CREATE_PRIVATE_FILE = "Cannot create a private local file";
    private static final String CLOSED_TO_THIS_PROCESS =
            "Local storage restricted to the account running MORPHEUS is closed to this process";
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
                requireTrustedSensitiveOwner(path, Files.getOwner(path, LinkOption.NOFOLLOW_LINKS));
                requireHardened(path, true);
            }
            requireWriteProtectedDirectory(normalized);
            return Result.HARDENED;
        } catch (IOException exception) {
            throw new LocalWritePermissionException("Cannot harden local directory permissions", exception);
        }
    }

    /**
     * Creates an empty file that the account alone can open from the moment it exists. Permissions are checked when a
     * file is opened: a descriptor obtained before a later restriction would read whatever is written afterwards. An
     * existing file is refused and left unchanged. A location where the file does not come out private is refused too,
     * and the file this call created is removed: a file system may accept the permissions and ignore them.
     */
    public Result createPrivateFile(Path file) {
        Path normalized = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        try {
            return createPrivate(normalized, false);
        } catch (FileAlreadyExistsException present) {
            throw new LocalWritePermissionException(CANNOT_CREATE_PRIVATE_FILE, present);
        }
    }

    /**
     * Creates the file as {@link #createPrivateFile} does, or leaves the one already there as it is, whether it was
     * there before this call or another process created it meanwhile. The permissions of a file already there are not
     * read: the caller restricts it when it must be private. Another process may use the file as soon as it exists, so
     * a creation refused afterwards removes it only while it is empty.
     */
    public Result createPrivateFileIfAbsent(Path file) {
        Path normalized = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        if (Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) {
            return Result.PREEXISTING_PRESERVED;
        }
        try {
            return createPrivate(normalized, true);
        } catch (FileAlreadyExistsException createdMeanwhile) {
            return Result.PREEXISTING_PRESERVED;
        }
    }

    /**
     * Creates an empty file under a new name of the temporary directory, private and checked as
     * {@link #createPrivateFile} does. The permissions are given to the temporary-file factory itself: the name is
     * never that of a file another account can open, not even before it is restricted.
     *
     * @throws IOException when the temporary directory takes no new file
     */
    public Path createPrivateTemporaryFile(String prefix, String suffix) throws IOException {
        Path directory = Path.of(System.getProperty("java.io.tmpdir"));
        Path file;
        try {
            file = Files.createTempFile(prefix, suffix, ownerOnlyFileAttribute(supportsPosix(directory), runtimePrincipal));
        } catch (UnsupportedOperationException failure) {
            throw new LocalWritePermissionException(CANNOT_CREATE_PRIVATE_FILE, failure);
        }
        verifyCreated(file, false);
        return file;
    }

    private Result createPrivate(Path file, boolean shared) throws FileAlreadyExistsException {
        try {
            fileCreationObserver.beforeCreate(file);
            Files.createFile(file, ownerOnlyFileAttribute(supportsPosix(file), runtimePrincipal));
        } catch (FileAlreadyExistsException present) {
            throw present;
        } catch (IOException | UnsupportedOperationException failure) {
            throw new LocalWritePermissionException(CANNOT_CREATE_PRIVATE_FILE, failure);
        }
        return verifyCreated(file, shared);
    }

    /** A file system may accept the permissions of a new file and ignore them: they are read back. */
    private Result verifyCreated(Path file, boolean shared) {
        try {
            fileCreationObserver.afterCreate(file);
            if (!isPrivate(file)) {
                throw new LocalWritePermissionException(
                        "A private local file is open to other accounts after its creation");
            }
            return hardenExistingFile(file);
        } catch (IOException failure) {
            removeRefused(file, shared, failure);
            throw new LocalWritePermissionException(CANNOT_CREATE_PRIVATE_FILE, failure);
        } catch (RuntimeException failure) {
            removeRefused(file, shared, failure);
            throw failure;
        }
    }

    private static void removeRefused(Path file, boolean shared, Exception refusal) {
        try {
            if (!shared || Files.size(file) == 0) {
                Files.deleteIfExists(file);
            }
        } catch (IOException unremovable) {
            refusal.addSuppressed(unremovable);
        }
    }

    private boolean isPrivate(Path file) throws IOException {
        if (supportsPosix(file)) {
            return OWNER_FILE.containsAll(Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS));
        }
        AclFileAttributeView view = Files.getFileAttributeView(
                file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        return view != null && grantsAccessOnlyTo(Set.of(runtimePrincipal), view.getAcl());
    }

    /** An empty list is refused: it is also what a file without any access control reads as. */
    static boolean grantsAccessOnlyTo(Set<UserPrincipal> accounts, List<AclEntry> acl) {
        List<AclEntry> grants = acl.stream().filter(entry -> entry.type() == AclEntryType.ALLOW).toList();
        return !grants.isEmpty() && grants.stream().allMatch(entry -> accounts.contains(entry.principal()));
    }

    static FileAttribute<?> ownerOnlyFileAttribute(boolean posix, UserPrincipal owner) {
        if (posix) {
            return PosixFilePermissions.asFileAttribute(OWNER_FILE);
        }
        if (owner == null) {
            throw new UnusableAccountException(
                    "Cannot create a private local file: the account running MORPHEUS cannot be resolved", null);
        }
        return aclAttribute(ownerOnlyAcl(owner, false));
    }

    private static FileAttribute<List<AclEntry>> aclAttribute(List<AclEntry> acl) {
        return new FileAttribute<>() {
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

    /**
     * Restricts an existing file to the account that runs MORPHEUS, then reads its permissions back: a file system that
     * accepts the restriction and ignores it is refused. On an ACL file system a restriction that closes the file to
     * this process, whose account was then resolved by mistake, is undone and refused.
     */
    public Result hardenFile(Path file) {
        Objects.requireNonNull(file, "file");
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("file must exist before hardening");
        }
        Path normalized = file.toAbsolutePath().normalize();
        try {
            return hardenExistingFile(normalized);
        } catch (IOException exception) {
            throw new LocalWritePermissionException("Cannot harden local file permissions", exception);
        }
    }

    private Result hardenExistingFile(Path file) throws IOException {
        rejectSymbolicLink(file);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new LocalWritePermissionException("Refusing to harden a non-regular file");
        }
        requireTrustedSensitiveOwner(file, Files.getOwner(file, LinkOption.NOFOLLOW_LINKS));
        requireHardened(file, false);
        fileCreationObserver.afterRestriction(file);
        if (!isPrivate(file)) {
            throw new LocalWritePermissionException("A local file stays open to other accounts after its restriction");
        }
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
                Files.createDirectory(path, ownerOnlyDirectoryAttributes(path));
                if (!supportsPosix(path) && isClosedToThisProcess(path, true)) {
                    Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                            .setAcl(ownerOnlyAcl(Files.getOwner(path, LinkOption.NOFOLLOW_LINKS), true));
                    Files.delete(path);
                    throw new UnusableAccountException(CLOSED_TO_THIS_PROCESS, null);
                }
                creationObserver.afterCreate(path);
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

    /**
     * The permissions a directory is created with, so that no other account opens it before it is restricted. A file
     * system without permission controls receives none here, and the restriction that follows refuses it.
     */
    private FileAttribute<?>[] ownerOnlyDirectoryAttributes(Path directory) {
        if (supportsPosix(directory)) {
            return new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(OWNER_DIRECTORY)};
        }
        if (Files.getFileAttributeView(directory, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) == null) {
            return new FileAttribute<?>[0];
        }
        requireResolvedAccount();
        return new FileAttribute<?>[]{aclAttribute(ownerOnlyAcl(runtimePrincipal, true))};
    }

    private void requireHardened(Path path, boolean directory) throws IOException {
        if (!harden(path, directory)) {
            throw new LocalWritePermissionException(
                    "Sensitive local storage requires POSIX or ACL permission controls: " + path);
        }
    }

    private boolean harden(Path path, boolean directory) throws IOException {
        if (supportsPosix(path)) {
            Files.setPosixFilePermissions(path, directory ? OWNER_DIRECTORY : OWNER_FILE);
            return true;
        }
        return hardenAcl(path, directory);
    }

    private boolean supportsPosix(Path path) {
        return Files.getFileAttributeView(path, java.nio.file.attribute.PosixFileAttributeView.class,
                LinkOption.NOFOLLOW_LINKS) != null;
    }

    private void requireTrustedSensitiveOwner(Path path, UserPrincipal owner) {
        if (isTrustedOwnerIdentity(owner, runtimePrincipal, trustedAclPrincipals)) return;
        if (supportsPosix(path) && isTrustedPosixAdministrator(owner)) return;
        requireResolvedAccount();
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

    private boolean hardenAcl(Path path, boolean directory) throws IOException {
        AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            return false;
        }
        requireResolvedAccount();
        List<AclEntry> before = view.getAcl();
        view.setAcl(ownerOnlyAcl(runtimePrincipal, directory));
        if (isClosedToThisProcess(path, directory)) {
            throw closedToThisProcess(view::setAcl, before);
        }
        return true;
    }

    /**
     * Any other failure to open comes after the access check, such as a file another process holds for itself. Asked on
     * an ACL file system only: closing a descriptor on a POSIX one would release the locks this process has on the file.
     */
    private static boolean isClosedToThisProcess(Path path, boolean directory) {
        try (Closeable ignored = directory ? Files.newDirectoryStream(path)
                : FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        } catch (AccessDeniedException denied) {
            return true;
        } catch (IOException openedByAnother) {
            return false;
        }
    }

    /** The owner alone may write the permissions once the account they name is not the one this process runs as. */
    static UnusableAccountException closedToThisProcess(AclWriter writer, List<AclEntry> before) {
        try {
            writer.write(before);
            return new UnusableAccountException(CLOSED_TO_THIS_PROCESS, null);
        } catch (IOException kept) {
            return new UnusableAccountException(
                    CLOSED_TO_THIS_PROCESS + ", and its former permissions cannot be given back", kept);
        }
    }

    private void requireResolvedAccount() {
        if (runtimePrincipal == null) {
            throw new UnusableAccountException(
                    "Cannot restrict local storage: the account running MORPHEUS cannot be resolved", null);
        }
    }

    private static List<AclEntry> ownerOnlyAcl(UserPrincipal account, boolean directory) {
        EnumSet<AclEntryPermission> permissions = EnumSet.allOf(AclEntryPermission.class);
        if (!directory) {
            permissions.remove(AclEntryPermission.DELETE_CHILD);
        }
        return List.of(AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(account)
                .setPermissions(permissions)
                .build());
    }

    private void rejectSymbolicLink(Path path) throws IOException {
        if (Files.isSymbolicLink(path)) {
            throw new LocalWritePermissionException("Refusing to harden a symbolic-link path");
        }
    }

    @FunctionalInterface
    interface AclWriter {
        void write(List<AclEntry> acl) throws IOException;
    }

    @FunctionalInterface
    interface DirectoryCreationObserver {
        DirectoryCreationObserver NONE = ignored -> { };

        void beforeCreate(Path path) throws IOException;

        default void afterCreate(Path path) throws IOException {
        }
    }

    @FunctionalInterface
    interface FileCreationObserver {
        FileCreationObserver NONE = ignored -> { };

        void afterCreate(Path path) throws IOException;

        default void beforeCreate(Path path) throws IOException {
        }

        default void afterRestriction(Path path) throws IOException {
        }
    }

    public enum Result {
        HARDENED,
        PREEXISTING_PRESERVED,
        WRITE_PROTECTED,
        UNSUPPORTED
    }

    public static class LocalWritePermissionException extends RuntimeException {
        public LocalWritePermissionException(String message) {
            super(message);
        }

        public LocalWritePermissionException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** The account that runs MORPHEUS has no resolvable name, or the one resolved is not the one of this process. */
    public static final class UnusableAccountException extends LocalWritePermissionException {
        public UnusableAccountException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
