package com.morpheus.integration.minos;

import com.morpheus.application.operability.OperationalEventSink;
import com.morpheus.application.operability.OperationalMetrics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverResult;
import com.morpheus.domain.reference.ExternalReferenceTarget;
import com.morpheus.transport.mcp.McpPeerAdmission;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinosMcpExternalReferenceResolverTest {
    private static final String PROJECT = "morpheus-engine";
    private static final String SNAPSHOT = "minos-snapshot-42";
    private static final String KEY = "symbol:RequirementService";

    @Test
    void resolvesOnlyOneExactSymbolKeyPreservesCoordinatesAndExportsDeterministicFacts() {
        FakeGateway gateway = new FakeGateway(status(), List.of(
                symbol("symbol:RequirementServiceHelper", "helper-id"),
                symbol(KEY, "symbol-id")));
        MinosMcpExternalReferenceResolver resolver = new MinosMcpExternalReferenceResolver(() -> gateway, OperationalRecorder.noop());
        ExternalReferenceTarget requested = target(Optional.empty());

        ExternalReferenceResolverResult result = resolver.resolve(requested);

        assertEquals(ExternalReferenceResolverResult.Status.FOUND, result.status());
        var resolved = result.resolvedTarget().orElseThrow();
        assertEquals(requested, resolved.target());
        assertTrue(resolved.target().revision().isEmpty());
        assertEquals(KEY, resolved.target().externalId());
        assertEquals("symbol-id", resolved.attributes().get("minos.symbolId"));
        assertEquals(KEY, resolved.attributes().get("minos.symbolKey"));
        assertEquals("com.morpheus.RequirementService", resolved.attributes().get("minos.qualifiedName"));
        assertEquals(SNAPSHOT, resolved.attributes().get("minos.activeSnapshotId"));
        assertEquals("project-123", resolved.attributes().get("minos.projectId"));
    }

    @Test
    void lexicalButNonExactResultIsNotPromotedAndDuplicateExactKeysAreAmbiguous() {
        MinosMcpExternalReferenceResolver nonExact = new MinosMcpExternalReferenceResolver(
                () -> new FakeGateway(status(), List.of(symbol(KEY + "Helper", "helper"))), OperationalRecorder.noop());
        assertEquals(ExternalReferenceResolverResult.Status.NOT_FOUND,
                nonExact.resolve(target(Optional.empty())).status());

        MinosMcpExternalReferenceResolver ambiguous = new MinosMcpExternalReferenceResolver(
                () -> new FakeGateway(status(), List.of(symbol(KEY, "one"), symbol(KEY, "two"))), OperationalRecorder.noop());
        assertEquals(ExternalReferenceResolverResult.Status.AMBIGUOUS,
                ambiguous.resolve(target(Optional.empty())).status());
    }

    @Test
    void aFullPageWithoutTheExactSymbolIsUnavailableNeverNotFound() {
        MinosMcpExternalReferenceResolver resolver = new MinosMcpExternalReferenceResolver(
                () -> new FakeGateway(status(), List.of(symbol(KEY + "Helper", "helper")), true), OperationalRecorder.noop());

        ExternalReferenceResolverResult result = resolver.resolve(target(Optional.empty()));

        assertEquals(ExternalReferenceResolverResult.Status.UNAVAILABLE, result.status());
    }

    @Test
    void anExhaustiveSearchWithoutTheExactSymbolStaysNotFoundAndATruncatedOneStillFindsItsMatch() {
        MinosMcpExternalReferenceResolver exhaustive = new MinosMcpExternalReferenceResolver(
                () -> new FakeGateway(status(), List.of(symbol(KEY + "Helper", "helper")), false), OperationalRecorder.noop());
        MinosMcpExternalReferenceResolver truncatedButPresent = new MinosMcpExternalReferenceResolver(
                () -> new FakeGateway(status(), List.of(symbol(KEY, "id")), true), OperationalRecorder.noop());

        assertEquals(ExternalReferenceResolverResult.Status.NOT_FOUND,
                exhaustive.resolve(target(Optional.empty())).status());
        assertEquals(ExternalReferenceResolverResult.Status.FOUND,
                truncatedButPresent.resolve(target(Optional.empty())).status());
    }

    @Test
    void matchingRevisionIsPreservedAndMismatchOrUnsupportedTypeAreExplicit() {
        MinosMcpExternalReferenceResolver resolver = new MinosMcpExternalReferenceResolver(
                () -> new FakeGateway(status(), List.of(symbol(KEY, "id"))), OperationalRecorder.noop());

        ExternalReferenceTarget matching = target(Optional.of(SNAPSHOT));
        ExternalReferenceResolverResult found = resolver.resolve(matching);
        assertEquals(ExternalReferenceResolverResult.Status.FOUND, found.status());
        assertEquals(matching, found.resolvedTarget().orElseThrow().target());

        assertEquals(ExternalReferenceResolverResult.Status.REVISION_MISMATCH,
                resolver.resolve(target(Optional.of("old-snapshot"))).status());

        ExternalReferenceTarget unsupported = new ExternalReferenceTarget(
                "MINOS", Optional.of(PROJECT), "TEST", "test:one", Optional.empty());
        assertEquals(ExternalReferenceResolverResult.Status.UNSUPPORTED, resolver.resolve(unsupported).status());
    }

    @Test
    void unavailableGatewayNeverEscapesAsMorpheusFailure() {
        MinosMcpExternalReferenceResolver resolver = new MinosMcpExternalReferenceResolver(
                () -> { throw new MinosIntegrationException("offline"); }, OperationalRecorder.noop());

        ExternalReferenceResolverResult result = resolver.resolve(target(Optional.empty()));

        assertEquals(ExternalReferenceResolverResult.Status.UNAVAILABLE, result.status());
        assertTrue(result.resolvedTarget().isEmpty());
    }

    @Test
    void aSaturatedPeerIsUnavailableBeforeItsJarIsCopiedAndAFreedPlaceServesAgain() {
        McpPeerAdmission admission = new McpPeerAdmission(1);
        MinosIntegrationSettings settings = new MinosIntegrationSettings(
                Optional.of(Path.of("minos-missing.jar")),
                Path.of(System.getProperty("java.home"), "bin", "java").toAbsolutePath().toString(),
                Optional.empty(), Duration.ofSeconds(20), Optional.of("0".repeat(64)), Optional.empty());
        OperationalMetrics metrics = new OperationalMetrics();
        MinosMcpExternalReferenceResolver resolver = new MinosMcpExternalReferenceResolver(
                () -> new MinosMcpCodeGateway(settings, new OperationalRecorder(OperationalEventSink.noop(), metrics),
                        admission), new OperationalRecorder(OperationalEventSink.noop(), metrics));

        try (McpPeerAdmission.Permit taken = admission.admit(MinosMcpCodeGateway.PEER)) {
            ExternalReferenceResolverResult saturated = resolver.resolve(target(Optional.empty()));

            assertEquals(ExternalReferenceResolverResult.Status.UNAVAILABLE, saturated.status());
            assertEquals(1, admission.openSessions(), "the refused resolution took no place");
        }
        ExternalReferenceResolverResult afterwards = resolver.resolve(target(Optional.empty()));

        assertEquals(ExternalReferenceResolverResult.Status.UNAVAILABLE, afterwards.status(),
                "the JAR of this configuration does not exist: the place came back and the failure is its own");
        assertEquals(0, admission.openSessions());
    }

    private ExternalReferenceTarget target(Optional<String> revision) {
        return new ExternalReferenceTarget("MINOS", Optional.of(PROJECT), "SYMBOL", KEY, revision);
    }

    private MinosCodeGateway.IndexStatus status() {
        return new MinosCodeGateway.IndexStatus(
                "project-123", PROJECT, "READY", SNAPSHOT, "scip-java", "1.7.0");
    }

    private MinosCodeGateway.Symbol symbol(String key, String id) {
        return new MinosCodeGateway.Symbol(
                id,
                key,
                "project-123",
                "module-main",
                "src/main/java/RequirementService.java",
                "CLASS",
                "RequirementService",
                "com.morpheus.RequirementService",
                "class RequirementService",
                "java",
                "RESOLVED",
                new MinosCodeGateway.Origin("scip-java", "1.7.0", "run-99"));
    }

    private static final class FakeGateway implements MinosCodeGateway {
        private final IndexStatus status;
        private final List<Symbol> symbols;
        private final boolean possiblyTruncated;

        private FakeGateway(IndexStatus status, List<Symbol> symbols) {
            this(status, symbols, false);
        }

        private FakeGateway(IndexStatus status, List<Symbol> symbols, boolean possiblyTruncated) {
            this.status = status;
            this.symbols = List.copyOf(symbols);
            this.possiblyTruncated = possiblyTruncated;
        }

        @Override
        public IndexStatus indexStatus(String project) {
            return status;
        }

        @Override
        public SymbolSearch findSymbols(String project, String query, int limit) {
            return new SymbolSearch(symbols, possiblyTruncated);
        }

        @Override
        public void close() {
        }
    }
}
