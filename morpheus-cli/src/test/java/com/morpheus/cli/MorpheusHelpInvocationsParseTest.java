package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.command.DeclaredActionOptions;
import com.morpheus.cli.launch.ApiLaunchOptions;
import com.morpheus.cli.launch.McpLaunchOptions;
import com.morpheus.cli.launch.RemoteApiLaunchOptions;
import com.morpheus.domain.identity.DomainIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every invocation the built-in help documents is one the parser accepts.
 *
 * <p>{@code morpheus help} advertised {@code provider-plugins probe} without {@code --sha256}, an option the parser
 * requires unconditionally: an operator who copied the line got a usage error. The documentation of reference was
 * right; only the embedded help was wrong, and nothing compared it to the parser.</p>
 *
 * <p>The guard reads both embedded helps as printed ({@code morpheus help} and {@code morpheus reason help}), expands
 * every usage line into the invocations it documents -- optional groups dropped, <em>every</em> branch of a command
 * alternative ({@code get|versions}) and of a parenthesised group ({@code (--project ID | --portfolio ID)}) kept,
 * placeholders filled -- and runs each one. An optional {@code [--project ID]} is exercised both given and left out;
 * left out, the refusal to find a project around the current directory is answered by registering one there. A usage refusal (exit code 2) means the help documents an invocation the
 * parser refuses. Server launch lines are handed to their launch-option parser instead of being started. A placeholder
 * the guard cannot fill fails the test rather than skipping the line, so a new help line is covered the day it is
 * written.</p>
 *
 * <p>Exit code 2 is the parser's alone. Every invocation runs against its own empty store, so no line reads a state
 * another line wrote and the order of the help is irrelevant; a refusal about that empty state -- an entity that does
 * not exist, a policy pack that is not active in the scope, a server identity command run where no auth file exists
 * yet -- exits 3 or 4, never 2. Any usage refusal fails the guard, with no exemption list.</p>
 *
 * <p>A usage line and the options of its command are held equal both ways. Each bracketed option is added to the
 * documented invocation, alone or with the state it depends on, and must not be refused as usage; {@code [query
 * options]} stands for the bracketed options of the {@code query execute} line, and any other reference fails. Each
 * option the help writes, or a per-action table declares, that a line does not carry is added too, and the command
 * must refuse the option itself: any other answer means it was read. The global options, {@code [layout]} and the help
 * commands are not judged.</p>
 *
 * <p>What it does not prove. An exit code other than 2 counts as acceptance, so it cannot see a documented invocation
 * that a command refuses only after resolving state, when the store is empty: a command that looks an entity up before
 * validating its options fails with 3 or 4 whatever the options are, and hides what the parser would have said next.
 * An option that a command accepts, that no table declares and that the whole help never writes is not tried. Value
 * alternatives ({@code --role READ|WRITE|ADMIN}) are exercised on their first branch only, and any word that follows an
 * option is taken for its value, so a command alternative written after a boolean flag would be exercised on its first
 * branch too.</p>
 */
class MorpheusHelpInvocationsParseTest {
    private static final String PROBE_WITHOUT_PIN =
            "  morpheus [--json] provider-plugins probe --directory PATH --plugin ID --workspace PATH";
    private static final String PACK_READS_WITH_AN_OPTIONAL_ID =
            "  morpheus [--json] policy pack list|get|versions [--id ID]";

    @TempDir
    Path tempDir;

    private static final String OPTIONAL_PROJECT = "[--project ID]";
    private static final String NO_PROJECT_HERE = "no registered project has the current directory";
    /** What an usage line carries when its command must be told its project: it writes, or takes a portfolio. */
    private static final List<String> PROJECT_ALWAYS_GIVEN = List.of("--expected-revision", "--confirm", "--portfolio");

    private static final String IDENTITY = "[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[0-9a-f]{4}-[0-9a-f]{12}";

    private static final Pattern BRACKETED = Pattern.compile("\\[([^\\[\\]]*)\\]");
    private static final String QUERY_OPTIONS = "[query options]";
    private static final Set<String> GLOBAL_OPTIONS = Set.of("--json", "--data-dir", "--config-dir", "--db");
    /** An option accepted only with the state {@code ABANDONED} of another option of its line, and that option. */
    private static final Map<String, String> ACCEPTED_ONLY_WITH_ABANDONED = Map.of(
            "change-orchestration state --abandonment-reason", "--lifecycle",
            "change-orchestration transition-check --abandonment-reason", "--to",
            "change-orchestration transition-check --from-abandonment-reason", "--from",
            "lifecycle apply --abandonment-reason", "--to");
    /** A value the command accepts, where what the help writes after the option names a shape rather than a value. */
    private static final Map<String, String> EXAMPLE_VALUES = Map.of("--sort", "title:asc", "--fields", "title");
    /** No reasoning adapter is packaged: refusing an unknown one is the proof that the option is read. */
    private static final Map<String, String> VALUE_REFUSAL_THAT_PROVES_THE_OPTION =
            Map.of("--adapter", "unknown reasoning adapter: ");

    /** The analysis options whose value is read before the action refuses them. */
    private static final Map<String, String> ABSENT_VALUES = Map.of("--max-claims", "1", "--param", "k=v");

    private int runs;

    @Test
    void everyDocumentedInvocationIsAcceptedByItsParser() throws IOException {
        Usages usages = documentedUsages(help());
        assertTrue(usages.commandBlock() > 10, "the Commands: block of the core help yielded too few usages: " + usages);
        assertTrue(usages.invocations().size() > 60, "the help yielded too few invocations to be a guard: " + usages);
        assertTrue(usages.invocations().stream().anyMatch(line -> line.contains("provider-plugins probe")),
                "the provider-plugins probe usage line is no longer found: " + usages);
        assertTrue(usages.invocations().stream().anyMatch(line -> line.startsWith("morpheus reason analyze")),
                "the reason help is no longer read: " + usages);

        List<String> refused = new ArrayList<>();
        for (String usage : usages.invocations()) {
            refusal(usage).ifPresent(reason -> refused.add(usage + "\n      -> " + reason));
        }

        assertEquals(List.of(), refused, "the help documents invocations the parser refuses");
    }

    /**
     * The commands that take their project from the current directory are exactly those whose usage line says so, and
     * none of them writes against an expected revision, asks for a confirmation or takes a portfolio.
     */
    @Test
    void onlyTheLinesThatMakeTheProjectOptionalTakeItFromTheCurrentDirectory() throws IOException {
        List<String> documented = new ArrayList<>();
        List<String> resolving = new ArrayList<>();
        List<String> silent = new ArrayList<>();
        for (String line : documentedLines(help())) {
            if (!line.contains("--project ID")) {
                continue;
            }
            boolean mustBeGiven = PROJECT_ALWAYS_GIVEN.stream().anyMatch(line::contains);
            if (line.contains(OPTIONAL_PROJECT) && !mustBeGiven) {
                documented.add(line);
            }
            String without = invocations(line.replace(OPTIONAL_PROJECT, "")
                    .replaceAll("\\(--project ID \\| --portfolio ID\\)", "").replace(" --project ID", "")).getFirst();
            String refusal = run(arguments(without), tempDir).refusal().orElse("");
            if (refusal.contains(NO_PROJECT_HERE)) {
                resolving.add(line);
            } else if (!refusal.contains("--project") && !line.contains(OPTIONAL_PROJECT)) {
                silent.add(line + " -> " + refusal);
            }
        }

        assertFalse(documented.isEmpty(), "no usage line makes --project optional any more");
        assertEquals(documented, resolving);
        assertEquals(List.of(), silent, "a line that requires --project must refuse its absence by that name");
    }

    /** One run per resolving usage line: from under the root, the answer is the one {@code --project} obtains. */
    @Test
    void aProjectTakenFromTheDirectoryGivesTheAnswerOfTheExplicitOne() throws IOException {
        Path workspace = workspace("compared");
        Path nested = Files.createDirectories(workspace.resolve("a/b/c"));
        List<String> store = List.of("--data-dir", tempDir.resolve("compared-data").toString());
        String project = register(store, workspace);

        Run synced = run(with(store, "sync", "--force"), nested);
        assertEquals(CliExitCode.SUCCESS.code(), synced.exitCode(), synced.err());
        assertTrue(synced.out().contains(project), synced.out());

        int succeeded = 0;
        for (String line : documentedLines(help())) {
            if (!line.contains(OPTIONAL_PROJECT) || line.contains("--portfolio") || line.startsWith("morpheus sync ")) {
                continue;
            }
            List<String> args = new ArrayList<>(with(store, "--json"));
            args.addAll(arguments(invocations(line.replace(OPTIONAL_PROJECT, "")).getFirst()));
            args = aboutTheWorkspace(args, store, workspace);
            Run resolved = run(args, nested);
            Run explicit = run(with(args, "--project", project), tempDir);

            assertEquals(comparable(explicit), comparable(resolved), line);
            assertNotEquals(CliExitCode.USAGE.code(), resolved.exitCode(), line + " -> " + resolved.err());
            succeeded += resolved.exitCode() == CliExitCode.SUCCESS.code() ? 1 : 0;
        }
        assertTrue(succeeded >= 5, "too few commands answered to compare anything: " + succeeded);
    }

    @Test
    void theGuardRefusesTheProbeLineWithoutItsTrustedPin() throws IOException {
        List<String> usages = invocations(PROBE_WITHOUT_PIN.trim());

        assertEquals(List.of("morpheus provider-plugins probe --directory PATH --plugin ID --workspace PATH"), usages);
        assertTrue(refusal(usages.getFirst()).orElseThrow().contains("probe requires --sha256 HEX"),
                "the guard must see the refusal the help used to hide");
    }

    @Test
    void theGuardRefusesAPackReadDocumentedWithAnOptionalId() throws IOException {
        List<String> usages = invocations(PACK_READS_WITH_AN_OPTIONAL_ID.trim());

        assertEquals(List.of("morpheus policy pack list", "morpheus policy pack get", "morpheus policy pack versions"),
                usages);
        assertEquals(Optional.empty(), refusal(usages.get(0)));
        assertTrue(refusal(usages.get(1)).orElseThrow().contains("--id is required"),
                "a later branch of a command alternative must be exercised, not only the first");
    }

    @Test
    void noCommandAcceptsAnOptionItsUsageLineDoesNotCarry() throws IOException {
        assertEquals(List.of(), undocumentedOptions(help()), "options accepted and absent from the usage line");
    }

    @Test
    void everyBracketedOptionOfTheHelpIsAccepted() throws IOException {
        assertEquals(List.of(), refusedOptionalOptions(help()), "bracketed options the command refuses");
    }

    @Test
    void theGuardNamesTheOptionsAUsageLineLeavesOut() throws IOException {
        String line = "morpheus [--json] policy audit --id ID";

        assertEquals(List.of(line + " -> --limit is accepted and not on the line",
                line + " -> --offset is accepted and not on the line"), undocumentedOptions("  " + line + "\n"));
    }

    @Test
    void theGuardRefusesAHelpItReadsNoOptionFrom() {
        AssertionError failure = assertThrows(AssertionError.class, () -> undocumentedOptions(""));

        assertTrue(failure.getMessage().contains("no option was tried"), failure.getMessage());
    }

    @Test
    void theGuardRefusesABracketedOptionTheCommandDoesNotKnow() throws IOException {
        String planted = "morpheus [--json] projects list [--page N]";
        String valid = "morpheus [--json] requirements find [--offset N]";

        List<String> refused = refusedOptionalOptions("  " + planted + "\n  " + valid + "\n");

        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.getFirst().startsWith(planted + " -> --page is refused: "), refused.getFirst());
        assertTrue(refused.getFirst().contains("unknown option: --page"), refused.getFirst());
    }

    @Test
    void theGuardRefusesAHelpItReadsNoBracketedOptionFrom() {
        AssertionError failure = assertThrows(AssertionError.class,
                () -> refusedOptionalOptions("  morpheus [--json] projects list\n"));

        assertTrue(failure.getMessage().contains("no bracketed option was tried"), failure.getMessage());
    }

    /** A per-action table the guard does not read would leave its options out of the vocabulary. */
    @Test
    void everyPerActionTableOfTheAdaptersFeedsTheVocabulary() throws IOException {
        Path commands = RepositoryRoot.locate().resolve("morpheus-cli/src/main/java/com/morpheus/cli/command");
        Pattern declaration = Pattern.compile("static final [^=;(]*?\\b(\\w*ACTION_OPTIONS)\\s*=");
        Set<String> declared = new TreeSet<>();
        try (Stream<Path> sources = Files.list(commands)) {
            for (Path source : sources.toList()) {
                String name = source.getFileName().toString().replace(".java", "");
                declaration.matcher(Files.readString(source)).results()
                        .forEach(table -> declared.add(name + "." + table.group(1)));
            }
        }

        assertFalse(declared.isEmpty(), "no per-action table found under " + commands);
        assertEquals(declared, DeclaredActionOptions.actionTables());
    }

    @Test
    void theGuardRefusesAReferenceTheHelpDoesNotDescribe() {
        String help = "  morpheus [--json] views archive --id ID --expected-revision N [view options]\n";

        AssertionError failure = assertThrows(AssertionError.class, () -> refusedOptionalOptions(help));

        assertTrue(failure.getMessage().contains("[view options]"), failure.getMessage());
    }

    @Test
    void theReasonOfAnAbandonmentIsTriedWithTheStateThatAcceptsIt() {
        assertEquals("morpheus change-orchestration state --change ID --lifecycle ABANDONED --abandonment-reason REASON",
                withOption("morpheus change-orchestration state --change ID", "--abandonment-reason REASON"));
        assertEquals("morpheus lifecycle apply --to ABANDONED --abandonment-reason REASON",
                withOption("morpheus lifecycle apply --to STATE", "--abandonment-reason REASON"));
    }

    @Test
    void theQueryOptionsReferenceStandsForTheOptionsOfTheQueryLine() {
        // The closing delimiter sets the margin: both invocations keep the two spaces of the help text.
        List<String> lines = resolvedLines("""
                  morpheus query execute --entity TYPE [--filter DSL] [--limit N]
                  morpheus views create --name NAME [query options]
                """);

        assertEquals("morpheus views create --name NAME [--filter DSL] [--limit N]", lines.get(1));
    }

    @Test
    void anInvocationExpandsEveryCommandAlternativeAndKeepsTheFirstValue() {
        assertEquals(List.of("morpheus policy override list --project ID", "morpheus policy override list --portfolio ID"),
                invocations("morpheus [--json] policy override list (--project ID | --portfolio ID)"));
        assertEquals(List.of("morpheus views get --id ID", "morpheus views versions --id ID",
                        "morpheus views execute --id ID"),
                invocations("morpheus [--json] views get|versions|execute --id ID"));
        assertEquals(List.of("morpheus server identity create --principal NAME --role READ"),
                invocations("morpheus [layout] server identity create --principal NAME --role READ|WRITE|ADMIN"
                        + " [--expires-at ISO-8601] [--auth-file FILE]"));
        assertEquals(List.of("morpheus api --remote --host HOST"),
                invocations("morpheus [layout] api --remote --host HOST [--workspace-root PATH [--x Y] ...]"));
    }

    @Test
    void aBlankLineInsideTheCommandsBlockDoesNotEndIt() {
        Usages usages = documentedUsages("Commands:\n  version\n\n  paths\n\nEnvironment overrides:\n  MORPHEUS_DB\n");

        assertEquals(List.of("morpheus version", "morpheus paths"), usages.invocations());
        assertEquals(2, usages.commandBlock());
    }

    /**
     * Tries on every documented command each option the help writes, or a per-action table declares, that its usage
     * line does not carry. Only a refusal of the option itself clears it: any other answer, a usage refusal about its
     * value included, means the command read it.
     */
    private List<String> undocumentedOptions(String help) throws IOException {
        Set<String> vocabulary = new TreeSet<>(options(help));
        vocabulary.addAll(DeclaredActionOptions.all());
        vocabulary.removeAll(GLOBAL_OPTIONS);
        List<String> found = new ArrayList<>();
        int tried = 0;
        for (String line : resolvedLines(help)) {
            Set<String> written = options(line);
            for (String invocation : judged(line)) {
                for (String option : vocabulary) {
                    if (written.contains(option) || isAnotherLineOfTheSameCommand(invocation, option)) {
                        continue;
                    }
                    tried++;
                    // A flag refused after its parsing is only seen without the value that precedes that refusal.
                    String withValue = invocation + " " + option + " " + ABSENT_VALUES.getOrDefault(option, "value");
                    if (!isRefused(withValue, option) && !isRefused(invocation + " " + option, option)) {
                        found.add(line + " -> " + option + " is accepted and not on the line");
                    }
                }
            }
        }
        assertTrue(tried > 0, "no option was tried: the guard judged nothing");
        return found.stream().distinct().toList();
    }

    /** Tries on every documented command each option its usage line writes between brackets. */
    private List<String> refusedOptionalOptions(String help) throws IOException {
        List<String> refused = new ArrayList<>();
        int tried = 0;
        for (String line : resolvedLines(help)) {
            for (String invocation : judged(line)) {
                for (String written : bracketed(line)) {
                    tried++;
                    String option = written.split(" ")[0];
                    refusal(withOption(invocation, written))
                            .filter(reason -> !VALUE_REFUSAL_THAT_PROVES_THE_OPTION.containsKey(option)
                                    || !reason.contains(VALUE_REFUSAL_THAT_PROVES_THE_OPTION.get(option)))
                            .ifPresent(reason -> refused.add(line + " -> " + option + " is refused: " + reason));
                }
            }
        }
        assertTrue(tried > 0, "no bracketed option was tried: the guard judged nothing");
        return refused.stream().distinct().toList();
    }

    /** The invocations of a line that the two option guards judge: the help commands are not. */
    private static List<String> judged(String line) {
        return invocations(line.replace(OPTIONAL_PROJECT, "")).stream()
                .filter(invocation -> !invocation.startsWith("morpheus help") && !invocation.equals("morpheus reason help"))
                .toList();
    }

    /** {@code api --remote} has its own usage line: the flag selects it rather than being an option of {@code api}. */
    private static boolean isAnotherLineOfTheSameCommand(String invocation, String option) {
        return option.equals("--remote") && invocation.startsWith("morpheus api");
    }

    /** Whether the answer is a usage refusal of the option itself, rather than of its value or of anything else. */
    private boolean isRefused(String invocation, String option) throws IOException {
        String name = Pattern.quote(option) + "(?![a-z-])";
        Pattern refusalOfTheOption = Pattern.compile("unknown option: " + name
                + "|" + name + " is not (valid for |accepted by )"
                + "|does not accept (" + name + "|command options|analysis options)"
                + "|unknown (API launcher|MCP launcher|remote API) arguments: \\[.*" + name
                + "|discover accepts only ");
        return refusal(invocation).filter(message -> refusalOfTheOption.matcher(message).find()).isPresent();
    }

    /** The bracketed option, added to the invocation with the option of the same line it depends on. */
    private static String withOption(String invocation, String written) {
        String[] words = written.split(" ");
        List<String> tokens = new ArrayList<>(List.of(invocation.split(" ")));
        ACCEPTED_ONLY_WITH_ABANDONED.forEach((dependent, companion) -> {
            String command = dependent.substring(0, dependent.lastIndexOf(' '));
            if (dependent.endsWith(" " + words[0]) && invocation.startsWith("morpheus " + command + " ")) {
                int at = tokens.indexOf(companion);
                if (at >= 0) {
                    tokens.set(at + 1, "ABANDONED");
                } else {
                    tokens.addAll(List.of(companion, "ABANDONED"));
                }
            }
        });
        tokens.add(words[0]);
        if (words.length > 1) {
            tokens.add(EXAMPLE_VALUES.getOrDefault(words[0], words[1].split("\\|")[0]));
        }
        return String.join(" ", tokens);
    }

    /** Every option written between brackets, one per alternative, as {@code --name} or {@code --name VALUE}. */
    private static List<String> bracketed(String line) {
        List<String> written = new ArrayList<>();
        Matcher group = BRACKETED.matcher(line);
        while (group.find()) {
            String content = group.group(1);
            if (content.equals("layout") || content.equals("COMMAND ...")) {
                continue;
            }
            assertTrue(content.startsWith("--"), "the help refers to options it does not describe: [" + content + "]");
            for (String alternative : content.split(" \\| ")) {
                if (!GLOBAL_OPTIONS.contains(alternative.split(" ")[0])) {
                    written.add(alternative.replace(" ...", ""));
                }
            }
        }
        return written;
    }

    /** The usage lines, {@code [query options]} replaced by the bracketed options of the {@code query execute} line. */
    private static List<String> resolvedLines(String help) {
        List<String> lines = documentedLines(help);
        String queryOptions = lines.stream()
                .filter(line -> line.contains(" query execute "))
                .flatMap(line -> BRACKETED.matcher(line).results())
                .map(MatchResult::group)
                .filter(group -> !group.equals("[--json]"))
                .collect(Collectors.joining(" "));
        return queryOptions.isEmpty() ? lines
                : lines.stream().map(line -> line.replace(QUERY_OPTIONS, queryOptions)).toList();
    }

    private static Set<String> options(String text) {
        return Pattern.compile("--[a-z][a-z0-9-]*").matcher(text).results()
                .map(MatchResult::group)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static List<String> with(List<String> first, String... others) {
        List<String> args = new ArrayList<>(first);
        args.addAll(List.of(others));
        return args;
    }

    private String register(List<String> store, Path workspace) {
        Run added = run(with(store, "projects", "add", "--workspace", workspace.toString()), tempDir);
        assertEquals(CliExitCode.SUCCESS.code(), added.exitCode(), added.err());
        return firstIdentity(added.out());
    }

    /**
     * The same invocation about a change and a requirement the workspace holds, so that the command goes past the
     * refusal of an absent one.
     */
    private List<String> aboutTheWorkspace(List<String> invocation, List<String> store, Path workspace) {
        List<String> args = new ArrayList<>(invocation);
        for (Map.Entry<String, List<String>> held : Map.of("--change", List.of("changes", "list"),
                "--requirement", List.of("requirements", "find")).entrySet()) {
            int option = args.indexOf(held.getKey());
            if (option >= 0) {
                run(with(store, "sync"), workspace);
                Run listed = run(with(with(store, "--json"), held.getValue().toArray(String[]::new)), workspace);
                Matcher id = Pattern.compile("\"(?:id|changeId|requirementId)\"\\s*:\\s*\"(" + IDENTITY + ")\"").matcher(listed.out());
                assertTrue(id.find(), listed.toString());
                args.set(option + 1, id.group(1));
            }
        }
        return args;
    }

    private static String firstIdentity(String text) {
        Matcher identity = Pattern.compile(IDENTITY).matcher(text);
        assertTrue(identity.find(), text);
        return identity.group();
    }

    /** The age of a snapshot grows between two runs. */
    private static Run comparable(Run run) {
        return new Run(run.exitCode(), run.out().replaceAll("(?i)(\"[a-z]*(age|at)[a-z]*\"\\s*:\\s*)[^,}]+", "$1x"), run.err());
    }

    private Path workspace(String name) throws IOException {
        Path source = RepositoryRoot.fixture("openspec-basic");
        Path target = tempDir.resolve(name);
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.toList()) {
                Files.copy(file, target.resolve(source.relativize(file).toString()));
            }
        }
        return target;
    }

    private Optional<String> refusal(String usage) throws IOException {
        List<String> args = arguments(usage);
        String command = args.getFirst();
        if (command.equals("mcp") || command.equals("api")) {
            return launchRefusal(args);
        }
        // Each invocation gets its own empty store: none reads a state another one wrote, so the order of the help
        // lines cannot change a verdict.
        List<String> invocation = new ArrayList<>(List.of("--data-dir", tempDir.resolve("data-" + ++runs).toString()));
        invocation.addAll(args);
        Run run = run(invocation, tempDir);
        if (run.refusal().filter(message -> message.contains(NO_PROJECT_HERE)).isPresent()) {
            Path workspace = workspace("workspace-" + runs);
            List<String> store = invocation.subList(0, 2);
            register(store, workspace);
            run = run(aboutTheWorkspace(invocation, store, workspace), workspace);
        }
        return run.refusal();
    }

    private Run run(List<String> args, Path currentDirectory) {
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        Properties properties = properties();
        properties.setProperty("user.dir", currentDirectory.toString());
        int exitCode;
        try (PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8)) {
            exitCode = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), args.toArray(String[]::new), out, err,
                    Map.of("MORPHEUS_DATA_DIR", tempDir.resolve("default-data").toString()), properties);
        }
        return new Run(exitCode, outBytes.toString(StandardCharsets.UTF_8), errBytes.toString(StandardCharsets.UTF_8).trim());
    }

    private Optional<String> launchRefusal(List<String> args) {
        String[] argv = args.toArray(String[]::new);
        Map<String, String> environment = Map.of("MORPHEUS_SERVER_TLS_PASSWORD", "changeit");
        try {
            if (RemoteApiLaunchOptions.isRemoteApiCommand(argv)) {
                RemoteApiLaunchOptions.parse(argv, environment, properties());
            } else if (ApiLaunchOptions.isApiCommand(argv)) {
                ApiLaunchOptions.parse(argv, environment, properties());
            } else {
                assertTrue(McpLaunchOptions.isMcpCommand(argv), String.join(" ", args));
                McpLaunchOptions.parse(argv, environment, properties());
            }
            return Optional.empty();
        } catch (IllegalArgumentException failure) {
            return Optional.of(String.valueOf(failure.getMessage()));
        }
    }

    private List<String> arguments(String usage) throws IOException {
        List<String> tokens = List.of(usage.split(" "));
        List<String> args = new ArrayList<>();
        String option = "";
        for (String token : tokens.subList(1, tokens.size())) {
            args.add(isPlaceholder(token) ? value(option, token) : token);
            option = token.startsWith("--") ? token : "";
        }
        return args;
    }

    private static boolean isPlaceholder(String token) {
        return !token.startsWith("--") && token.equals(token.toUpperCase(Locale.ROOT))
                && token.chars().anyMatch(Character::isLetter);
    }

    private String value(String option, String placeholder) throws IOException {
        switch (option) {
            case "--entity":
                return "change";
            case "--start-type":
                return "PROJECT";
            case "--source-type", "--target-type":
                return "REQUIREMENT";
            case "--state":
                return "FRESH";
            case "--rules":
                return "new|No findings|QUALITY_THRESHOLD|BLOCKER|FINDINGS|LTE|0";
            case "--filter":
                return "title contains \"security\"";
            case "--evidence":
                if (placeholder.equals("ID")) {
                    break;
                }
                return "e1|OBSERVATION|subject|statement";
            case "--repository", "--source-locator":
                return "git:value";
            case "--source":
                return "FILE";
            case "--abandonment-reason", "--from-abandonment-reason":
                return "OBSOLETE";
            case "--tls-keystore", "--file":
                return Files.writeString(tempDir.resolve("file-" + option.substring(2)), "x").toString();
            case "--auth-file":
                return tempDir.resolve("auth-file").toString();
            default:
                break;
        }
        return switch (placeholder) {
            case "ID" -> DomainIdentity.generate().toString();
            case "PATH" -> Files.createDirectories(tempDir.resolve("dir" + option)).toString();
            case "N", "PORT" -> option.equals("--port") ? "8765" : "1";
            case "HOST" -> "127.0.0.1";
            case "NAME", "TEXT", "KEY", "ID_OR_NAME", "REV" -> "value";
            case "BOTH" -> "BOTH";
            case "ABANDONED" -> "ABANDONED";
            case "STATE" -> "PROPOSED";
            case "HEX" -> "0".repeat(64);
            case "READ" -> "READ";
            case "DISABLE" -> "DISABLE";
            case "ISO-8601" -> "2099-01-01T00:00:00Z";
            case "URI_OR_PATH" -> Files.writeString(tempDir.resolve("stable.properties"), String.join("\n",
                    "version=99.0.0", "channel=stable", "artifactUri=https://example.invalid/morpheus-99.0.0.zip",
                    "sha256=" + "c".repeat(64), "")).toString();
            default -> throw new AssertionError("the help names a placeholder this guard cannot fill: "
                    + option + " " + placeholder);
        };
    }

    /**
     * The core help lists its commands without the {@code morpheus} prefix under {@code Commands:}; the block ends at
     * the next section header, never at a blank line, so that grouping the commands cannot make them vanish.
     */
    static Usages documentedUsages(String help) {
        List<String> invocations = new ArrayList<>();
        int commandBlock = 0;
        for (UsageLine line : usageLines(help)) {
            List<String> expanded = invocations(line.text());
            invocations.addAll(expanded);
            commandBlock += line.inCommandBlock() ? expanded.size() : 0;
        }
        return new Usages(List.copyOf(invocations), commandBlock);
    }

    private static List<String> documentedLines(String help) {
        return usageLines(help).stream().map(UsageLine::text).toList();
    }

    private static List<UsageLine> usageLines(String help) {
        List<UsageLine> lines = new ArrayList<>();
        boolean commands = false;
        for (String raw : help.replace("\r\n", "\n").split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (!raw.startsWith(" ") && line.endsWith(":")) {
                commands = line.equals("Commands:");
                continue;
            }
            if (line.startsWith("morpheus ") && !line.contains("<command>")) {
                lines.add(new UsageLine(line, false));
            } else if (commands) {
                lines.add(new UsageLine("morpheus " + line, true));
            }
        }
        return List.copyOf(lines);
    }

    /** Optional groups dropped, except {@code [--project ID]} which is kept and dropped; every branch of a parenthesised group or of a command word kept; a value keeps its first. */
    static List<String> invocations(String line) {
        StringBuilder kept = new StringBuilder();
        int depth = 0;
        for (char character : line.replace(OPTIONAL_PROJECT, "(--project ID | )").toCharArray()) {
            if (character == '[') {
                depth++;
            } else if (character == ']') {
                depth--;
            } else if (depth == 0) {
                kept.append(character);
            }
        }
        return expandGroups(kept.toString().trim().replaceAll("\\s+", " "));
    }

    private static List<String> expandGroups(String text) {
        int open = text.indexOf('(');
        if (open < 0) {
            return expandWords(List.of(text.split(" ")), 0, "");
        }
        int close = text.indexOf(')', open);
        List<String> expanded = new ArrayList<>();
        for (String branch : text.substring(open + 1, close).split("\\|")) {
            String joined = (text.substring(0, open) + branch.trim() + text.substring(close + 1)).trim();
            expanded.addAll(expandGroups(joined.replaceAll("\\s+", " ")));
        }
        return expanded;
    }

    private static List<String> expandWords(List<String> tokens, int index, String prefix) {
        if (index == tokens.size()) {
            return List.of(prefix);
        }
        String token = tokens.get(index);
        boolean value = index > 0 && tokens.get(index - 1).startsWith("--");
        List<String> branches = value ? List.of(token.split("\\|")[0]) : List.of(token.split("\\|"));
        List<String> expanded = new ArrayList<>();
        for (String branch : branches) {
            expanded.addAll(expandWords(tokens, index + 1, prefix.isEmpty() ? branch : prefix + " " + branch));
        }
        return expanded;
    }

    private String help() {
        return printed("help") + printed("reason", "help");
    }

    private String printed(String... args) {
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8)) {
            assertEquals(CliExitCode.SUCCESS.code(), MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), args, out, err, Map.of(), properties()));
        }
        return outBytes.toString(StandardCharsets.UTF_8);
    }

    private Properties properties() {
        Properties properties = new Properties();
        properties.setProperty("user.home", tempDir.resolve("home").toString());
        properties.setProperty("os.name", "Linux");
        return properties;
    }

    private record UsageLine(String text, boolean inCommandBlock) {
    }

    private record Run(int exitCode, String out, String err) {
        Optional<String> refusal() {
            return exitCode == CliExitCode.USAGE.code() ? Optional.of(err) : Optional.empty();
        }
    }

    record Usages(List<String> invocations, int commandBlock) {
    }
}
