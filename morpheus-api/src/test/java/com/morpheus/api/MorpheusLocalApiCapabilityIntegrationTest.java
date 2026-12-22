package com.morpheus.api;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.context.DisabledTechnicalContextProvider;
import com.morpheus.application.files.LocalWritePermissionHardener;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalIntegrationStatus;
import com.morpheus.application.reference.ExternalIntegrationStatusProvider;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The local server answers the account that holds its capability file, and no other process that reaches the port. */
class MorpheusLocalApiCapabilityIntegrationTest {
    private static final String CAPABILITY_FILE_NAME = MorpheusHttpServer.LOCAL_CAPABILITY_FILE_NAME;

    @TempDir
    Path tempDirectory;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void aRequestWithoutTheCapabilityChangesNothing() throws Exception {
        Path capabilityFile = tempDirectory.resolve("data").resolve(CAPABILITY_FILE_NAME);
        String registration = "{\"workspace\":" + jsonString(RepositoryRoot.fixture("openspec-basic").toString()) + "}";

        try (MorpheusHttpServer server = start(capabilityFile)) {
            HttpResponse<String> refused = send(server, "POST", "/projects", registration, null);
            assertEquals(401, refused.statusCode(), refused.body());
            assertTrue(refused.body().contains("\"code\":\"LOCAL_CAPABILITY_REQUIRED\""), refused.body());
            assertEquals("no-store", refused.headers().firstValue("Cache-Control").orElse(null));
            assertEquals("nosniff", refused.headers().firstValue("X-Content-Type-Options").orElse(null));

            assertEquals(401, send(server, "POST", "/projects", registration, "not-the-capability").statusCode());
            assertEquals(401, send(server, "GET", "/version", null, null).statusCode());
            assertEquals(401, send(server, "GET", "/metrics", null, null).statusCode());
            assertEquals(401, send(server, "GET", "/projects/00000000-0000-7000-8000-000000000000", null, null)
                    .statusCode());

            HttpResponse<String> created = send(server, "POST", "/projects", registration, token(capabilityFile));
            assertEquals(201, created.statusCode(),
                    "the refused requests registered nothing: the first accepted registration creates the project: "
                            + created.body());
        }
    }

    @Test
    void aRequestWithTheCapabilityIsServed() throws Exception {
        Path capabilityFile = tempDirectory.resolve("data").resolve(CAPABILITY_FILE_NAME);

        try (MorpheusHttpServer server = start(capabilityFile)) {
            String capability = token(capabilityFile);
            HttpResponse<String> version = send(server, "GET", "/version", null, capability);
            assertEquals(200, version.statusCode(), version.body());
            assertTrue(version.body().contains("\"version\""), version.body());
            assertEquals(200, send(server, "GET", "/metrics", null, capability).statusCode());
        }
    }

    @Test
    void theCapabilityFileIsPrivateAndRenewedAtEveryStart() throws Exception {
        Path capabilityFile = tempDirectory.resolve("data").resolve(CAPABILITY_FILE_NAME);

        String first;
        try (MorpheusHttpServer server = start(capabilityFile)) {
            first = token(capabilityFile);
            assertTrue(first.length() >= 43, "the capability is 32 random bytes, encoded");
            assertReadableByTheOwnerAlone(capabilityFile);
            new LocalWritePermissionHardener().requireWriteProtectedFile(capabilityFile);
        }
        assertFalse(Files.exists(capabilityFile), "a stopped server leaves no capability behind");

        try (MorpheusHttpServer server = start(capabilityFile)) {
            String second = token(capabilityFile);
            assertNotEquals(first, second, "the capability changes at every start");
            assertReadableByTheOwnerAlone(capabilityFile);
            assertEquals(401, send(server, "GET", "/version", null, first).statusCode(),
                    "the capability of a previous process opens nothing");
            assertEquals(200, send(server, "GET", "/version", null, second).statusCode());
        }
    }

    @Test
    void stoppingAServerLeavesTheCapabilityOfTheOneThatReplacedItsFile() throws Exception {
        Path capabilityFile = tempDirectory.resolve("data").resolve(CAPABILITY_FILE_NAME);

        MorpheusHttpServer first = start(capabilityFile);
        try (MorpheusHttpServer second = start(capabilityFile)) {
            String current = token(capabilityFile);
            first.close();

            assertTrue(Files.exists(capabilityFile), "the file holds the capability of the server still running");
            assertEquals(current, token(capabilityFile));
            assertEquals(200, send(second, "GET", "/version", null, current).statusCode());
        } finally {
            first.close();
        }
        assertFalse(Files.exists(capabilityFile), "the last server retires its own capability");
    }

    @Test
    void aServerThatCannotPublishItsCapabilityDoesNotStart() throws Exception {
        Path notADirectory = tempDirectory.resolve("occupied");
        Files.writeString(notADirectory, "a file where the data directory should be", StandardCharsets.UTF_8);
        Path capabilityFile = notADirectory.resolve(CAPABILITY_FILE_NAME);

        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> start(capabilityFile));
        assertEquals("local API capability file cannot be written with owner-only permissions", refused.getMessage());
    }

    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void aServerRefusedForItsDataDirectoryLeavesNoCapabilityFileBehind() throws Exception {
        Path shared = Files.createDirectory(tempDirectory.resolve("shared"));
        Path capabilityFile = Files.writeString(shared.resolve(CAPABILITY_FILE_NAME), "left by a killed server");
        Files.setPosixFilePermissions(shared, PosixFilePermissions.fromString("rwxrwxr-x"));

        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> start(capabilityFile));

        assertEquals("local API capability file cannot be written with owner-only permissions", refused.getMessage());
        assertFalse(Files.exists(capabilityFile), "a server that does not start leaves no capability behind");
    }

    @Test
    void theProbesAnswerWithoutTheCapability() throws Exception {
        Path capabilityFile = tempDirectory.resolve("data").resolve(CAPABILITY_FILE_NAME);

        try (MorpheusHttpServer server = start(capabilityFile)) {
            assertEquals(200, send(server, "GET", "/health", null, null).statusCode());
            int readiness = send(server, "GET", "/readiness", null, null).statusCode();
            assertTrue(readiness == 200 || readiness == 503, "readiness answers, whatever its verdict: " + readiness);
            assertEquals(401, send(server, "POST", "/health", "{}", null).statusCode(),
                    "only a read of a probe is open");
            assertEquals(401, send(server, "GET", "/health/../projects", null, null).statusCode());
            assertEquals(401, send(server, "GET", "/%68ealth/x", null, null).statusCode());
        }
    }

    private MorpheusHttpServer start(Path capabilityFile) {
        Path database = tempDirectory.resolve("morpheus.db");
        ExternalIntegrationStatusProvider minos = () -> new ExternalIntegrationStatus(
                "MINOS", "DISABLED", false, "test", Map.of());
        return MorpheusHttpServer.startForLocalClients(
                database,
                "127.0.0.1",
                0,
                new ExternalReferenceResolverRegistry(List.of()),
                minos,
                new DisabledTechnicalContextProvider("NEXUS", "test"),
                projectId -> com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityObservation.denied(
                        "writes are not under test"),
                ApiTestProviders.catalog(),
                capabilityFile,
                OperationalRuntime.of(OperationalLogMode.OFF));
    }

    private HttpResponse<String> send(
            MorpheusHttpServer server, String method, String path, String body, String capability) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(
                "http://" + server.host() + ":" + server.port() + "/api/v1" + path));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (capability != null) {
            request.header(MorpheusHttpServer.LOCAL_CAPABILITY_HEADER, capability);
        }
        request.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String token(Path capabilityFile) throws IOException {
        return Files.readString(capabilityFile, StandardCharsets.UTF_8);
    }

    private static String jsonString(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static void assertReadableByTheOwnerAlone(Path file) throws IOException {
        var posix = Files.getFileAttributeView(
                file, java.nio.file.attribute.PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posix != null) {
            assertEquals(
                    Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    posix.readAttributes().permissions());
            return;
        }
        AclFileAttributeView acl = Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        assertTrue(acl != null, "the file system exposes neither POSIX permissions nor an ACL");
        for (AclEntry entry : acl.getAcl()) {
            String principal = entry.principal().getName().toLowerCase(Locale.ROOT);
            boolean broad = principal.endsWith("\\users") || principal.endsWith("\\everyone")
                    || principal.equals("everyone") || principal.endsWith("authenticated users");
            assertFalse(broad && entry.type() == AclEntryType.ALLOW
                            && entry.permissions().contains(AclEntryPermission.READ_DATA),
                    "a broad principal can read the capability: " + entry);
        }
    }
}
