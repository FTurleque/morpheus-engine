package com.morpheus.api.remote;

import com.morpheus.api.ApiTestProviders;
import com.morpheus.api.AllowedWorkspaceRoots;
import com.morpheus.application.context.DisabledTechnicalContextProvider;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityObservation;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalIntegrationStatus;
import com.morpheus.application.reference.ExternalIntegrationStatusProvider;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/**
 * A remote server in a process of its own, so that the system properties of {@code jdk.httpserver} are the ones the
 * test gives it: that module reads them once, when its first server starts, and a test JVM that has already started
 * one cannot be given others.
 *
 * <p>Arguments: the working directory, the key store, the authentication file and the maximum concurrent requests.
 * The line {@code PORT <n>} on the standard output says the server listens.</p>
 */
public final class PreAuthenticationBoundsChildServer {
    private PreAuthenticationBoundsChildServer() {
    }

    public static void main(String[] arguments) throws Exception {
        Path directory = Path.of(arguments[0]);
        Path keyStore = Path.of(arguments[1]);
        Path auth = Path.of(arguments[2]);
        int maxConcurrentRequests = Integer.parseInt(arguments[3]);
        ExternalIntegrationStatusProvider minos = () ->
                new ExternalIntegrationStatus("MINOS", "DISABLED", false, "child", Map.of());
        try (MorpheusRemoteHttpServer server = MorpheusRemoteHttpServer.start(
                directory.resolve("morpheus.db"),
                directory.resolve("backups"),
                directory.resolve("provider-plugins"),
                AllowedWorkspaceRoots.of(List.of(Files.createDirectories(directory.resolve("allowed")))),
                "127.0.0.1",
                0,
                auth,
                keyStore,
                RemoteHttpTestSupport.KEYSTORE_PASSWORD.toCharArray(),
                maxConcurrentRequests,
                new ExternalReferenceResolverRegistry(List.of()),
                minos,
                new DisabledTechnicalContextProvider("NEXUS", "child"),
                project -> ChangeWriteCapabilityObservation.denied("child"),
                ApiTestProviders.catalog(),
                OperationalRuntime.of(OperationalLogMode.OFF))) {
            System.out.println("PORT " + server.port());
            System.out.flush();
            new CountDownLatch(1).await();
        }
    }
}
