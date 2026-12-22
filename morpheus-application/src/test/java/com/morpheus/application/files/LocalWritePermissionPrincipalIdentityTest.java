package com.morpheus.application.files;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.attribute.GroupPrincipal;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalWritePermissionPrincipalIdentityTest {

    @Test
    void sameDisplayNameDoesNotMakeTwoDifferentPrincipalsTrusted() {
        UserPrincipal first = new NamedPrincipal("BUILTIN\\Administrators");
        UserPrincipal lookalike = new NamedPrincipal("BUILTIN\\Administrators");

        assertFalse(LocalWritePermissionHardener.samePrincipalIdentity(first, lookalike));
        assertTrue(LocalWritePermissionHardener.samePrincipalIdentity(first, first));
    }

    @Test
    void resolvesWindowsTrustByLookupIdentityWithoutDependingOnHostPlatform() {
        Set<UserPrincipal> resolved = LocalWritePermissionHardener.resolveTrustedWindowsPrincipals(
                new SuccessfulLookupService(), true);

        assertEquals(8, resolved.size());
        assertTrue(resolved.stream().anyMatch(principal -> principal.getName().equals("NT AUTHORITY\\SYSTEM")));
        assertTrue(resolved.stream().anyMatch(principal -> principal.getName().equals("BUILTIN\\Administrators")));
        assertTrue(LocalWritePermissionHardener.resolveTrustedWindowsPrincipals(
                new SuccessfulLookupService(), false).isEmpty());
    }

    @Test
    void unresolvedWindowsAliasesRemainUntrusted() {
        assertTrue(LocalWritePermissionHardener.resolveTrustedWindowsPrincipals(
                new RejectingLookupService(), true).isEmpty());
    }

    /** A bare name designates the local account first: the account of the domain is another identity. */
    @Test
    void theRuntimeAccountOfADomainIsNotTheLocalAccountOfTheSameName() {
        KnownAccounts accounts = new KnownAccounts(Map.of(
                "bob", new NamedPrincipal("HOST\\bob"),
                "CORP\\bob", new NamedPrincipal("CORP\\bob")));

        UserPrincipal runtime = LocalWritePermissionHardener.resolveRuntimePrincipal(accounts, "bob", "CORP");

        assertEquals("CORP\\bob", runtime.getName());
        assertFalse(LocalWritePermissionHardener.isTrustedOwnerIdentity(
                accounts.lookupKnown("bob"), runtime, Set.of()), "the local homonym owns nothing MORPHEUS trusts");
        assertTrue(LocalWritePermissionHardener.isTrustedOwnerIdentity(
                accounts.lookupKnown("CORP\\bob"), runtime, Set.of()));
    }

    /** An SSH session of a local account may announce the workgroup, which qualifies no account. */
    @Test
    void aDomainThatQualifiesNoAccountLeavesTheBareName() {
        KnownAccounts accounts = new KnownAccounts(Map.of("bob", new NamedPrincipal("HOST\\bob")));

        assertEquals("HOST\\bob",
                LocalWritePermissionHardener.resolveRuntimePrincipal(accounts, "bob", "WORKGROUP").getName());
        assertEquals("HOST\\bob",
                LocalWritePermissionHardener.resolveRuntimePrincipal(accounts, "bob", "").getName());
    }

    @Test
    void anAccountThatNoNameDesignatesIsNotResolved() {
        KnownAccounts accounts = new KnownAccounts(Map.of("CORP\\", new NamedPrincipal("CORP")));

        assertNull(LocalWritePermissionHardener.resolveRuntimePrincipal(accounts, "bob", "CORP"));
        assertNull(LocalWritePermissionHardener.resolveRuntimePrincipal(accounts, "", "CORP"));
    }

    private static class NamedPrincipal implements UserPrincipal {
        private final String name;

        private NamedPrincipal(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }
    }

    private static final class NamedGroupPrincipal extends NamedPrincipal implements GroupPrincipal {
        private NamedGroupPrincipal(String name) {
            super(name);
        }
    }

    private static final class SuccessfulLookupService extends UserPrincipalLookupService {
        @Override
        public UserPrincipal lookupPrincipalByName(String name) {
            return new NamedPrincipal(name);
        }

        @Override
        public GroupPrincipal lookupPrincipalByGroupName(String group) {
            return new NamedGroupPrincipal(group);
        }
    }

    private static final class RejectingLookupService extends UserPrincipalLookupService {
        @Override
        public UserPrincipal lookupPrincipalByName(String name) throws IOException {
            throw new UserPrincipalNotFoundException(name);
        }

        @Override
        public GroupPrincipal lookupPrincipalByGroupName(String group) throws IOException {
            throw new UserPrincipalNotFoundException(group);
        }
    }

    private static final class KnownAccounts extends UserPrincipalLookupService {
        private final Map<String, UserPrincipal> byName;

        private KnownAccounts(Map<String, UserPrincipal> byName) {
            this.byName = byName;
        }

        private UserPrincipal lookupKnown(String name) {
            return byName.get(name);
        }

        @Override
        public UserPrincipal lookupPrincipalByName(String name) throws IOException {
            UserPrincipal known = byName.get(name);
            if (known == null) throw new UserPrincipalNotFoundException(name);
            return known;
        }

        @Override
        public GroupPrincipal lookupPrincipalByGroupName(String group) throws IOException {
            throw new UserPrincipalNotFoundException(group);
        }
    }
}
