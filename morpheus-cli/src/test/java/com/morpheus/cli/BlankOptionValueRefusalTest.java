package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.launch.ApiLaunchOptions;
import com.morpheus.cli.launch.McpLaunchOptions;
import com.morpheus.cli.launch.RemoteApiLaunchOptions;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.RequirementId;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every option of every CLI parser, given an empty or blank value, is refused with exit code 2 and named.
 *
 * <p>The table is the inventory of the adapter's value-taking options outside the policy, portfolio and query
 * commands, whose options reach the shared parser unchanged (covered by {@code CommandOptionsTest}). Each invocation
 * runs in its own case directory, which holds its data directory and any file an option points to; a refused
 * invocation must leave that directory absent, i.e. write nothing at all.</p>
 *
 * <p>The blanks cover both halves of {@link OptionValue}'s definition: the em space U+2003 is blank for
 * {@link String#isBlank()} but survives {@link String#trim()}, the control character U+0001 is emptied by
 * {@code trim()} but is not white space for {@code isBlank()}. A copy of either half alone lets one of them
 * through, and so does testing the two halves on the whole string: a control character next to an em space is
 * blank for neither whole-string test, though each of its characters is blank for one of them.</p>
 */
class BlankOptionValueRefusalTest {
    private static final List<String> BLANKS = List.of("", " \t ", "\u2003", "\u0001",
            "\u0001\u2003", "\u2003\u0001", "\u0001\u2003\u0001");
    private static final String B = "{blank}";
    private static final String DATA = "{data}";
    private static final String ROOT = "{root}";
    private static final String P = ProjectSpecificationId.generate().toString();
    private static final String C = ChangeId.generate().toString();
    private static final String R = RequirementId.generate().toString();

    @TempDir
    Path tempDirectory;

    private final AtomicInteger cases = new AtomicInteger();

    @TestFactory
    Stream<DynamicTest> aBlankValueIsRefusedNamingItsOptionBeforeAnythingIsWritten() {
        return GeneratedCases.nonEmpty("aBlankValueIsRefusedNamingItsOptionBeforeAnythingIsWritten",
                invocations().stream().flatMap(invocation -> BLANKS.stream().map(blank -> DynamicTest.dynamicTest(
                String.join(" ", invocation.template()).replace(B, shown(blank)),
                () -> {
                    Path root = tempDirectory.resolve("case-" + cases.incrementAndGet());
                    Result result = run(expand(invocation.template(), root, blank));

                    assertEquals(CliExitCode.USAGE.code(), result.exitCode(), result.err());
                    assertTrue(result.err().contains(invocation.option() + " requires a non-blank value"),
                            result.err());
                    assertFalse(Files.exists(root), "a refused invocation must write nothing: " + root);
                }))));
    }

    /** {@code projects add} opens the store before it checks its options; the refusal must still register nothing. */
    @Test
    void aRefusedProjectRegistrationRegistersNothingWhileTheOmittedWorkspaceIsStillRequired() {
        Path data = tempDirectory.resolve("projects-add");

        Result refused = run("--data-dir", data.toString(), "projects", "add", "--workspace", "");
        Result omitted = run("--data-dir", data.toString(), "projects", "add");
        Result listed = run("--data-dir", data.toString(), "projects", "list");

        assertEquals(CliExitCode.USAGE.code(), refused.exitCode(), refused.err());
        assertTrue(refused.err().contains("--workspace requires a non-blank value"), refused.err());
        assertEquals(CliExitCode.USAGE.code(), omitted.exitCode(), omitted.err());
        assertTrue(omitted.err().contains("--workspace is required"), omitted.err());
        assertEquals(CliExitCode.SUCCESS.code(), listed.exitCode(), listed.err());
        assertTrue(listed.out().contains("No projects registered."), listed.out());
    }

    /**
     * A non-blank layout is still accepted by every copy of the layout parsing: each command gets past it and stops at
     * its own first usage check, without writing anything.
     */
    @TestFactory
    Stream<DynamicTest> aNonBlankLayoutIsStillAcceptedByEveryParser() {
        Map<List<String>, String> commands = new java.util.LinkedHashMap<>();
        commands.put(List.of("acceptance-criteria"), "acceptance-criteria requires action: list");
        commands.put(List.of("constraints", "evaluate"), "--project is required");
        commands.put(List.of("composition"), "composition requires action");
        commands.put(List.of("lifecycle"), "lifecycle requires action: apply");
        commands.put(List.of("change-orchestration"), "change-orchestration requires action");
        commands.put(List.of("augmented-context"), "augmented-context requires subject");
        commands.put(List.of("external-references"), "external-references requires subcommand");
        return GeneratedCases.nonEmpty("aNonBlankLayoutIsStillAcceptedByEveryParser",
                commands.entrySet().stream().map(command -> DynamicTest.dynamicTest(
                String.join(" ", command.getKey()),
                () -> {
                    Path root = tempDirectory.resolve("case-" + cases.incrementAndGet());
                    List<String> args = new ArrayList<>(List.of(
                            "--data-dir", root.resolve("data").toString(),
                            "--config-dir", root.resolve("config").toString(),
                            "--db", root.resolve("data/morpheus.db").toString()));
                    args.addAll(command.getKey());

                    Result result = run(args.toArray(String[]::new));

                    assertEquals(CliExitCode.USAGE.code(), result.exitCode(), result.err());
                    assertTrue(result.err().contains(command.getValue()), result.err());
                    assertFalse(Files.exists(root), "a usage error must write nothing: " + root);
                })));
    }

    /** Non-blank reasoning options still reach the analysis. */
    @Test
    void nonBlankReasoningOptionsAreStillAccepted() {
        Result result = run("reason", "analyze", "--question", "q", "--param", "k=v", "--max-claims", "3");

        assertEquals(CliExitCode.SUCCESS.code(), result.exitCode(), result.err());
    }

    /** An omitted required option is still reported as required, not as blank. */
    @Test
    void anOmittedExternalReferencesProjectIsStillRequired() {
        Result result = run("--data-dir", tempDirectory.resolve("external").toString(), "external-references", "list");

        assertEquals(CliExitCode.USAGE.code(), result.exitCode(), result.err());
        assertTrue(result.err().contains("--project is required"), result.err());
    }

    /** The {@code --x=v} spelling still accepts a non-blank value in the launchers that take it. */
    @Test
    void theLaunchersStillAcceptANonBlankValueInTheEqualsSpelling() {
        Path data = tempDirectory.resolve("launcher-data");

        McpLaunchOptions mcp = McpLaunchOptions.parse(
                new String[]{"mcp", "--stdio", "--data-dir=" + data}, Map.of(), properties());
        IllegalArgumentException remote = assertThrows(IllegalArgumentException.class,
                () -> RemoteApiLaunchOptions.parse(
                        new String[]{"api", "--remote", "--host=127.0.0.1"}, Map.of(), properties()));

        assertEquals(data.toAbsolutePath().normalize(), mcp.layout().dataDirectory());
        assertTrue(remote.getMessage().contains("--tls-keystore"),
                "the remote launcher must get past --host= to its keystore check: " + remote.getMessage());
    }

    /**
     * A launcher is parsed before any server starts: a blank value is refused there, not resolved as the working
     * directory.
     */
    @TestFactory
    Stream<DynamicTest> aLauncherRefusesABlankValueNamingItsOption() {
        List<Launcher> launchers = new ArrayList<>();
        for (String option : List.of("--host", "--port", "--data-dir", "--config-dir", "--db")) {
            launchers.add(new Launcher(option, args -> ApiLaunchOptions.parse(args, Map.of(), properties()), "api"));
        }
        for (String option : List.of("--data-dir", "--config-dir", "--db", "--tools")) {
            launchers.add(new Launcher(option, args -> McpLaunchOptions.parse(args, Map.of(), properties()),
                    "mcp", "--stdio"));
        }
        for (String option : List.of("--host", "--port", "--data-dir", "--config-dir", "--db", "--auth-file",
                "--tls-keystore", "--provider-plugin-dir", "--workspace-root", "--max-concurrent")) {
            launchers.add(new Launcher(option, args -> RemoteApiLaunchOptions.parse(args, Map.of(), properties()),
                    "api", "--remote"));
        }
        return GeneratedCases.nonEmpty("aLauncherRefusesABlankValueNamingItsOption",
                launchers.stream().flatMap(launcher -> BLANKS.stream().flatMap(blank -> Stream.of(
                launcherTest(launcher, launcher.option() + " " + shown(blank), launcher.option(), blank),
                launcherTest(launcher, launcher.option() + "=" + shown(blank), launcher.option() + "=" + blank)))));
    }

    /**
     * An em space, alone or next to a control character, given as the project of {@code external-references} is
     * refused naming the option, before the store is opened. It used to pass the blank check, keep its em space through
     * {@code trim()} and fail further on as {@code Invalid UUID string}, after the database had been created -- the
     * message CLI-7 was written against.
     */
    @Test
    void anExternalReferencesProjectMadeOfAUnicodeSpaceIsRefusedNamingTheOptionNotAsAnInvalidUuid() {
        for (List<String> command : List.of(
                List.of("external-references", "list", "--project", "\u2003"),
                List.of("external-references", "resolve", "--project", "\u2003", "--reference", R),
                List.of("external-references", "list", "--project", "\u0001\u2003"),
                List.of("external-references", "resolve", "--project", "\u2003\u0001", "--reference", R))) {
            Path root = tempDirectory.resolve("case-" + cases.incrementAndGet());
            List<String> args = new ArrayList<>(List.of("--data-dir", root.resolve("data").toString()));
            args.addAll(command);

            Result result = run(args.toArray(String[]::new));

            assertEquals(CliExitCode.USAGE.code(), result.exitCode(), result.err());
            assertTrue(result.err().contains("--project requires a non-blank value"), result.err());
            assertFalse(result.err().contains("Invalid UUID string"), result.err());
            assertFalse(Files.exists(root), "a refused invocation must write nothing: " + root);
        }
    }

    /**
     * Where a required option is read by a method that also tested the blank, an omitted option is still reported as
     * required and a blank one as blank: the two questions keep two messages.
     */
    @Test
    void anOmittedServerOptionIsStillRequiredWhileABlankOneIsNamedAsBlank() {
        Path omittedRoot = tempDirectory.resolve("server-omitted");
        Path blankRoot = tempDirectory.resolve("server-blank");

        Result omitted = run("--data-dir", omittedRoot.toString(), "server", "identity", "create", "--role", "READ");
        Result blank = run("--data-dir", blankRoot.toString(), "server", "identity", "create",
                "--role", "READ", "--principal", "\u2003");

        assertEquals(CliExitCode.USAGE.code(), omitted.exitCode(), omitted.err());
        assertTrue(omitted.err().contains("--principal is required"), omitted.err());
        assertFalse(omitted.err().contains("non-blank"), omitted.err());
        assertEquals(CliExitCode.USAGE.code(), blank.exitCode(), blank.err());
        assertTrue(blank.err().contains("--principal requires a non-blank value"), blank.err());
        assertFalse(blank.err().contains("is required"), blank.err());
        assertFalse(Files.exists(omittedRoot), "a refused invocation must write nothing: " + omittedRoot);
        assertFalse(Files.exists(blankRoot), "a refused invocation must write nothing: " + blankRoot);
    }

    /** A non-blank host is still trimmed: the refusal moved to {@link OptionValue}, the value returned did not. */
    @Test
    void theLaunchersStillTrimANonBlankHost() {
        ApiLaunchOptions local = ApiLaunchOptions.parse(
                new String[]{"api", "--host", " 127.0.0.1 ", "--data-dir", tempDirectory.resolve("h").toString()},
                Map.of(), properties());
        RemoteApiLaunchOptions remote = RemoteApiLaunchOptions.parse(
                new String[]{"api", "--remote", "--host= 127.0.0.1 ",
                        "--data-dir", tempDirectory.resolve("r").toString(),
                        "--tls-keystore", tempDirectory.resolve("server.p12").toString(),
                        "--workspace-root", tempDirectory.toString()},
                Map.of("MORPHEUS_SERVER_TLS_PASSWORD", "test-password"), properties());

        assertEquals("127.0.0.1", local.host());
        assertEquals("127.0.0.1", remote.host());
    }

    /** A blank rendered readably in a test name: a control character would not survive a report. */
    private static String shown(String blank) {
        StringBuilder shown = new StringBuilder("'");
        blank.codePoints().forEach(point -> shown.append(point == ' ' || point > ' ' && point < 0x7F
                ? Character.toString(point) : String.format("\\u%04X", point)));
        return shown.append('\'').toString();
    }

    private DynamicTest launcherTest(Launcher launcher, String spelling, String... option) {
        List<String> args = new ArrayList<>(List.of(launcher.command()));
        args.addAll(List.of(option));
        return DynamicTest.dynamicTest(String.join(" ", launcher.command()) + " " + spelling, () -> {
            IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                    () -> launcher.parser().accept(args.toArray(String[]::new)));
            assertTrue(refused.getMessage().startsWith(launcher.option() + " requires a non-blank value"),
                    refused.getMessage());
        });
    }

    private static List<Invocation> invocations() {
        List<Invocation> invocations = new ArrayList<>();
        // CommandOptions, and GlobalArgs for the three layout options.
        add(invocations, "--data-dir", "--data-dir", B, "paths");
        add(invocations, "--config-dir", "--data-dir", DATA, "--config-dir", B, "paths");
        add(invocations, "--db", "--data-dir", DATA, "--db", B, "paths");
        add(invocations, "--project", "--data-dir", DATA, "sync", "--project", B);
        add(invocations, "--revision", "--data-dir", DATA, "sync", "--project", P, "--revision", B);
        add(invocations, "--max-age-minutes", "--data-dir", DATA, "sync-status", "--project", P,
                "--max-age-minutes", B);
        add(invocations, "--query", "--data-dir", DATA, "requirements", "find", "--project", P, "--query", B);
        add(invocations, "--offset", "--data-dir", DATA, "requirements", "find", "--project", P, "--offset", B);
        add(invocations, "--project", "--data-dir", DATA, "changes", "list", "--project", B);
        add(invocations, "--change", "--data-dir", DATA, "constraints", "list", "--project", P, "--change", B);
        add(invocations, "--limit", "--data-dir", DATA, "decisions", "list", "--project", P, "--change", C,
                "--limit", B);
        add(invocations, "--requirement", "--data-dir", DATA, "trace-requirement", "--project", P,
                "--requirement", B);
        add(invocations, "--depth", "--data-dir", DATA, "change-context", "--project", P, "--change", C,
                "--depth", B);
        add(invocations, "--project", "--data-dir", DATA, "quality", "--project", B);
        // MorpheusCompositionCli.Options.
        add(invocations, "--project", "--data-dir", DATA, "composition", "status", "--project", B);
        add(invocations, "--revision", "--data-dir", DATA, "composition", "sync", "--project", P, "--revision", B);
        layout(invocations, "composition", "status", "--project", P);
        // MorpheusExternalIntegrationCli.Options, checked before the store is opened.
        add(invocations, "--project", "--data-dir", DATA, "external-references", "list", "--project", B);
        add(invocations, "--owner", "--data-dir", DATA, "external-references", "list", "--project", P, "--owner", B);
        add(invocations, "--reference", "--data-dir", DATA, "external-references", "resolve", "--project", P,
                "--reference", B);
        layout(invocations, "external-references", "list", "--project", P);
        // MorpheusAcceptanceCriteriaCli.Options.
        for (String option : List.of("--project", "--change", "--requirement", "--offset", "--limit")) {
            add(invocations, option, "--data-dir", DATA, "acceptance-criteria", "list", option, B);
        }
        layout(invocations, "acceptance-criteria", "list", "--project", P);
        // MorpheusConstraintSemanticsCli.Options.
        for (String option : List.of("--project", "--change", "--target", "--offset", "--limit")) {
            add(invocations, option, "--data-dir", DATA, "constraints", "evaluate", option, B);
        }
        layout(invocations, "constraints", "evaluate", "--project", P, "--change", C, "--target", "PROPOSED");
        // MorpheusControlledLifecycleCli.Options: a write, refused before the store is opened.
        for (String option : List.of("--project", "--change", "--expected-revision", "--to", "--idempotency-key",
                "--actor", "--abandonment-reason")) {
            add(invocations, option, "--data-dir", DATA, "lifecycle", "apply", "--confirm", option, B);
        }
        layout(invocations, "lifecycle", "apply", "--project", P, "--change", C);
        // MorpheusJarvisOrchestrationCli.Options.
        for (String option : List.of("--project", "--change", "--lifecycle", "--abandonment-reason")) {
            add(invocations, option, "--data-dir", DATA, "change-orchestration", "state", option, B);
        }
        for (String option : List.of("--from", "--to", "--from-abandonment-reason")) {
            add(invocations, option, "--data-dir", DATA, "change-orchestration", "transition-check", option, B);
        }
        layout(invocations, "change-orchestration", "state", "--project", P, "--change", C);
        // MorpheusAugmentedContextCli.ContextOptions.
        for (String option : List.of("--project", "--requirement", "--nexus-project", "--budget", "--source",
                "--constraint")) {
            add(invocations, option, "--data-dir", DATA, "augmented-context", "requirement", option, B);
        }
        add(invocations, "--change", "--data-dir", DATA, "augmented-context", "change", "--change", B);
        layout(invocations, "augmented-context", "requirement", "--project", P, "--requirement", R);
        // MorpheusReasoningCli.
        for (String option : List.of("--question", "--evidence", "--adapter", "--param", "--max-claims")) {
            add(invocations, option, "--data-dir", DATA, "reason", "analyze", option, B);
        }
        layout(invocations, "reason", "adapters");
        // MorpheusProductCli.
        add(invocations, "--manifest", "--data-dir", DATA, "update-check", "--manifest", B);
        layout(invocations, "version");
        // MorpheusProviderPluginCli.
        add(invocations, "--directory", "--data-dir", DATA, "provider-plugins", "discover", "--directory", B);
        for (String option : List.of("--plugin", "--workspace", "--sha256")) {
            add(invocations, option, "--data-dir", DATA, "provider-plugins", "probe",
                    "--directory", ROOT + "/plugins", option, B);
        }
        layout(invocations, "provider-plugins", "discover", "--directory", ROOT + "/plugins");
        // MorpheusServerCli.options, and its own layout parsing in both spellings.
        String authFile = ROOT + "/remote-auth.txt";
        for (String option : List.of("--principal", "--role", "--auth-file", "--expires-at")) {
            add(invocations, option, "--data-dir", DATA, "server", "identity", "create", option, B);
        }
        add(invocations, "--auth-file", "--data-dir", DATA, "server", "identity", "list", "--auth-file", B);
        add(invocations, "--principal", "--data-dir", DATA, "server", "identity", "revoke", "--principal", B);
        add(invocations, "--expires-at", "--data-dir", DATA, "server", "identity", "rotate",
                "--principal", "alice", "--auth-file", authFile, "--expires-at", B);
        add(invocations, "--role", "--data-dir", DATA, "server", "identity", "role", "--principal", "alice",
                "--auth-file", authFile, "--role", B);
        add(invocations, "--principal", "--data-dir", DATA, "server", "identity", "migrate-legacy",
                "--expires-at", "2099-01-01T00:00:00Z", "--auth-file", authFile, "--principal", B);
        add(invocations, "--output-dir", "--data-dir", DATA, "server", "backup", "create", "--output-dir", B);
        add(invocations, "--file", "--data-dir", DATA, "server", "backup", "verify", "--file", B);
        add(invocations, "--file", "--data-dir", DATA, "server", "restore", "--confirm", "--file", B);
        layout(invocations, "server", "identity", "list", "--auth-file", authFile);
        add(invocations, "--data-dir", "--data-dir=" + B, "server", "identity", "list", "--auth-file", authFile);
        add(invocations, "--config-dir", "--data-dir", DATA, "--config-dir=" + B, "server", "identity", "list");
        add(invocations, "--db", "--data-dir", DATA, "--db=" + B, "server", "backup", "create");
        return invocations;
    }

    private static void add(List<Invocation> invocations, String option, String... template) {
        invocations.add(new Invocation(option, List.of(template)));
    }

    private static void layout(List<Invocation> invocations, String... command) {
        List<String> withData = new ArrayList<>(List.of("--data-dir", B));
        withData.addAll(List.of(command));
        invocations.add(new Invocation("--data-dir", withData));
        for (String option : List.of("--config-dir", "--db")) {
            List<String> template = new ArrayList<>(List.of("--data-dir", DATA, option, B));
            template.addAll(List.of(command));
            invocations.add(new Invocation(option, template));
        }
    }

    private static String[] expand(List<String> template, Path root, String blank) {
        return template.stream()
                .map(token -> token.replace(B, blank)
                        .replace(DATA, root.resolve("data").toString())
                        .replace(ROOT, root.toString()))
                .toArray(String[]::new);
    }

    private Result run(String... args) {
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8)) {
            int exitCode = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), args, out, err, Map.of(), properties());
            return new Result(exitCode, outBytes.toString(StandardCharsets.UTF_8),
                    errBytes.toString(StandardCharsets.UTF_8));
        }
    }

    private Properties properties() {
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name", "Windows"));
        properties.setProperty("user.home", tempDirectory.resolve("home").toString());
        return properties;
    }

    private record Invocation(String option, List<String> template) {
    }

    private record Launcher(String option, Consumer<String[]> parser, String... command) {
    }

    private record Result(int exitCode, String out, String err) {
    }
}
