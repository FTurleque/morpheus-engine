package com.morpheus.cli.command;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CliErrorLineTest {

    @Test
    void aFailureIsWordedByItsMessage() {
        assertEquals("MORPHEUS error [2]: --project is required" + System.lineSeparator(), written(err -> CliErrorLine.refuse(
                new String[0], err, CliExitCode.USAGE, new IllegalArgumentException("--project is required"))));
    }

    @Test
    void aFailureWithoutAMessageIsWordedByItsTypeName() {
        assertEquals("MORPHEUS error [4]: IllegalStateException" + System.lineSeparator(), written(err -> CliErrorLine.refuse(
                new String[0], err, CliExitCode.STATE_ERROR, new IllegalStateException())));
    }

    @Test
    void aFailureWithABlankMessageIsWordedByItsTypeName() {
        assertEquals("MORPHEUS error [2]: IllegalArgumentException" + System.lineSeparator(), written(err -> CliErrorLine.refuse(
                new String[0], err, CliExitCode.USAGE, new IllegalArgumentException(" \t"))));
    }

    @Test
    void theTextLineCarriesTheExitCodeAndTheMessage() {
        assertEquals("MORPHEUS error [2]: --project is required" + System.lineSeparator(),
                written(err -> CliErrorLine.write(err, false, CliExitCode.USAGE, "--project is required")));
    }

    @Test
    void theJsonLineCarriesTheExitCodeItsNameAndTheMessage() {
        assertEquals("{\"exitCode\":3,\"code\":\"NOT_FOUND\",\"message\":\"project not found\"}" + System.lineSeparator(),
                written(err -> CliErrorLine.write(err, true, CliExitCode.NOT_FOUND, "project not found")));
    }

    @Test
    void aRefusalIsTheTextLineUnlessTheInvocationAsksForJson() {
        int[] code = new int[1];

        String text = written(err -> code[0] = CliErrorLine.refuse(
                new String[] {"server", "restore"}, err, CliExitCode.STATE_ERROR, new IllegalStateException("busy")));
        String json = written(err -> CliErrorLine.refuse(
                new String[] {"--json", "server", "restore"}, err, CliExitCode.STATE_ERROR, new IllegalStateException()));

        assertEquals("MORPHEUS error [4]: busy" + System.lineSeparator(), text);
        assertEquals(CliExitCode.STATE_ERROR.code(), code[0]);
        assertEquals("{\"exitCode\":4,\"code\":\"STATE_ERROR\",\"message\":\"IllegalStateException\"}"
                + System.lineSeparator(), json);
    }

    @Test
    void aLauncherRefusalPutsItsContextBeforeTheTextOfTheFailure() {
        assertEquals("MORPHEUS error [10]: API startup failed: address in use" + System.lineSeparator(),
                written(err -> CliErrorLine.refuse(new String[0], err, CliExitCode.INTERNAL_ERROR, "API startup failed: ",
                        new IllegalStateException("address in use"))));
        assertEquals("MORPHEUS error [10]: MCP startup failed: NullPointerException" + System.lineSeparator(),
                written(err -> CliErrorLine.refuse(new String[0], err, CliExitCode.INTERNAL_ERROR, "MCP startup failed: ",
                        new NullPointerException())));
    }

    @Test
    void aCommandRefusalWithoutAMessageIsWordedByItsTypeName(@org.junit.jupiter.api.io.TempDir java.nio.file.Path data) {
        int[] code = new int[1];

        String line = written(err -> code[0] = CliCommandRun.run(
                new String[] {"--data-dir", data.toString(), "anything"},
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                err,
                java.util.Map.of(),
                new java.util.Properties(),
                com.morpheus.application.operability.OperationalRecorder.noop(),
                (tokens, run) -> {
                    throw CliFailure.usage(null);
                }));

        assertEquals("MORPHEUS error [2]: CliFailure" + System.lineSeparator(), line);
        assertEquals(CliExitCode.USAGE.code(), code[0]);
    }

    @Test
    void aRefusedReadIsFollowedByOneLinePerDiagnosticInText() {
        var diagnostics = com.morpheus.application.ingestion.BoundedDiagnostics.local(java.util.List.of(
                com.morpheus.domain.diagnostic.Diagnostic.error(
                        com.morpheus.domain.diagnostic.DiagnosticCode.UNSUPPORTED_PROVIDER_SCHEMA,
                        "refused",
                        java.util.Map.of("schema", "detailed-uml", "reason", "no-declared-parent"))));

        assertEquals("MORPHEUS error [4]: incomplete" + System.lineSeparator()
                        + "diagnostic=ERROR UNSUPPORTED_PROVIDER_SCHEMA - {reason=no-declared-parent, schema=detailed-uml} "
                        + "refused" + System.lineSeparator(),
                written(err -> CliErrorLine.write(err, false, CliExitCode.STATE_ERROR, "incomplete", diagnostics)));
    }

    @Test
    void aRefusedReadIsOneJsonObjectThatCarriesItsDiagnostics() {
        var diagnostics = com.morpheus.application.ingestion.BoundedDiagnostics.local(java.util.List.of(
                com.morpheus.domain.diagnostic.Diagnostic.error(
                        com.morpheus.domain.diagnostic.DiagnosticCode.UNSUPPORTED_PROVIDER_SCHEMA,
                        "refused",
                        java.util.Map.of("schema", "detailed-uml"))));

        String json = written(err -> CliErrorLine.write(err, true, CliExitCode.STATE_ERROR, "incomplete", diagnostics));

        assertEquals(1, json.lines().count(), json);
        assertTrue(json.startsWith("{\"exitCode\":4,\"code\":\"STATE_ERROR\",\"message\":\"incomplete\",\"diagnostics\":{"),
                json);
        assertTrue(json.contains("\"code\":\"UNSUPPORTED_PROVIDER_SCHEMA\""), json);
        assertTrue(json.contains("\"schema\":\"detailed-uml\""), json);
        assertTrue(json.contains("\"truncated\":false,\"truncationReason\":null"), json);
    }

    @Test
    void aRefusedReadWithoutAnyDiagnosticIsTheErrorLineAlone() {
        var none = com.morpheus.application.ingestion.BoundedDiagnostics.local(java.util.List.of());

        assertEquals("MORPHEUS error [4]: incomplete" + System.lineSeparator(),
                written(err -> CliErrorLine.write(err, false, CliExitCode.STATE_ERROR, "incomplete", none)));
        assertEquals("{\"exitCode\":4,\"code\":\"STATE_ERROR\",\"message\":\"incomplete\",\"diagnostics\":"
                        + "{\"items\":[],\"truncated\":false,\"truncationReason\":null}}" + System.lineSeparator(),
                written(err -> CliErrorLine.write(err, true, CliExitCode.STATE_ERROR, "incomplete", none)));
    }

    private static String written(java.util.function.Consumer<PrintStream> writer) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream err = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            writer.accept(err);
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
