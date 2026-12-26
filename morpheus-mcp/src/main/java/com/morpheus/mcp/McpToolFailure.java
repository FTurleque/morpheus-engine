package com.morpheus.mcp;

import com.morpheus.application.foundation.FailureText;
import com.morpheus.application.ingestion.BoundedDiagnostics;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.security.ServerLocationDisclosure;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * The one way a MORPHEUS MCP handler turns a refusal into a tool result (ADR-0102).
 *
 * <p>Eleven tool classes carried a byte-identical copy of {@code safeMessage} and built the error result in
 * two interchangeable shapes. Nothing arbitrated between them because the copies did not differ -- but eleven
 * copies of a thing that must not differ is exactly how the argument readers next to them diverged.</p>
 *
 * <p>A refusal reaches here in one of two forms, and both end in {@link #refusal(String)}, the only place in the
 * module that sets {@code isError(true)}: an exception the handler caught ({@link #result}), or a refusal the
 * service <em>returned</em> as a value whose body is already the structured answer. The second form is not an
 * exception in disguise: {@code apply_change_lifecycle_transition} answers a stale revision, a missing capability
 * or a missing confirmation with a result state, and the body keeps that state and its reason.</p>
 */
final class McpToolFailure {
    private McpToolFailure() {
    }

    static McpSchema.CallToolResult result(RuntimeException failure) {
        return refusal(FailureText.of(failure));
    }

    /** A workspace the provider could not read whole: the errors it reported follow, without a path of the server. */
    static McpSchema.CallToolResult incompleteRead(IncompleteProjectReadException refused) {
        return refusal(ServerLocationDisclosure.relayableText(refused) + "\ndiagnostics: "
                + McpCatalogTool.json(BoundedDiagnostics.remote(refused.providerErrors())));
    }

    /** {@code body} is passed through unchanged: a structured refusal must not lose a field on its way to the agent. */
    static McpSchema.CallToolResult refusal(String body) {
        return McpSchema.CallToolResult.builder()
                .addTextContent(body)
                .isError(true)
                .build();
    }
}
