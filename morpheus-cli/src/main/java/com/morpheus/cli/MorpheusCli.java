package com.morpheus.cli;

import com.morpheus.application.operability.LocalOperationalRuntime;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.product.ProductMetadata;
import com.morpheus.application.query.dsl.QueryBudgets;
import com.morpheus.cli.command.CliCommandRun;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.command.CliFailure;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The default branch of the CLI dispatch: {@code help}, and {@code version} for an invocation that reaches it
 * directly. Its own entry point serves every command {@link MorpheusMain#run} serves.
 */
public final class MorpheusCli {
    private static final String PROGRAM = "morpheus ";
    private static final String HEADER = """
            MORPHEUS — Specification & Intent Intelligence Engine

            Usage:
              morpheus [--json] [--data-dir PATH] [--config-dir PATH] [--db PATH] <command>

            Commands:
            """;
    private static final String COMMANDS = """
              help [COMMAND ...]
              version
              paths
              projects list
              projects add --workspace PATH
              sync [--project ID] [--revision REV] [--force] [--replace-composition]
              sync-status [--project ID] [--max-age-minutes N]
              requirements find [--project ID] [--query TEXT] [--offset N] [--limit N]
              requirements history [--project ID] --requirement ID [--offset N] [--limit N]
              changes list [--project ID] [--archived] [--offset N] [--limit N]
              changes get [--project ID] --change ID
              constraints list [--project ID] --change ID [--offset N] [--limit N]
              decisions list [--project ID] --change ID [--offset N] [--limit N]
              tasks list [--project ID] --change ID [--offset N] [--limit N]
              trace-requirement [--project ID] --requirement ID [--depth N]
              change-context [--project ID] --change ID [--depth N]
              analyze-change [--project ID] --change ID [--depth N]
              quality [--project ID]
            """;
    private static final String FAMILIES_AND_MODES = """

                Multi-provider composition:
                  morpheus [--json] composition sync --project ID [--revision REV]
                  morpheus [--json] composition status [--project ID]
                  morpheus [--json] composition conflicts [--project ID]
                  Composition preserves all provider observations and exposes precedence/conflicts explicitly.

                Acceptance criteria / verification:
                  morpheus [--json] acceptance-criteria list [--project ID] [--change ID | --requirement ID] [--offset N] [--limit N]
                  Criteria are explicit snapshot facts; scenarios and tests are never converted into criteria implicitly.

                Constraint semantics / policy:
                  morpheus [--json] constraints evaluate [--project ID] --change ID --target STATE [--offset N] [--limit N]
                  Constraint text and severity never imply blocking; UNKNOWN remains distinct from BLOCKED.

                Query DSL / saved views / reporting:
                  morpheus [--json] query execute (--project ID | --portfolio ID) --entity TYPE [--filter DSL] [--sort field:asc,...] [--fields a,b] [--offset N] [--limit N]
                  morpheus [--json] views create --name NAME (--project ID | --portfolio ID) --entity TYPE [query options]
                  morpheus [--json] views list (--project ID | --portfolio ID)
                  morpheus [--json] views get|versions|execute --id ID
                  morpheus [--json] views update --id ID --expected-revision N --name NAME --entity TYPE [query options]
                  morpheus [--json] views archive --id ID --expected-revision N
                  morpheus export query --format json|csv|markdown (--project ID | --portfolio ID) --entity TYPE [--filter DSL] [--sort field:asc,...] [--fields a,b]
                  morpheus export view --format json|csv|markdown --id ID
                  An export is always complete (at most %d rows): it takes no --offset or --limit, and export view ignores the stored page.
                  Filter DSL examples: title contains "security" ; and(title contains login,providerId in [openspec,structured-markdown])

                Portfolio intelligence:
                  morpheus [--json] portfolio create --name NAME
                  morpheus [--json] portfolio add-project --portfolio ID --project ID --name NAME [--workspace PATH] [--repository SCHEME:VALUE] [--providers a,b]
                  morpheus [--json] portfolio missing --portfolio ID --project ID
                  morpheus [--json] portfolio freshness --portfolio ID --project ID --state FRESH|STALE|MISSING|UNKNOWN [--revision REV] [--explanation TEXT]
                  morpheus [--json] portfolio add-reference --portfolio ID --source-project ID --source-type TYPE --source-id ID --target-project ID --target-type TYPE --target-id ID --relation NAME --provider NAME [--source-locator SCHEME:VALUE] [--evidence ID]
                  morpheus [--json] portfolio list [--offset N] [--limit N]
                  morpheus [--json] portfolio overview --portfolio ID
                  morpheus [--json] portfolio members --portfolio ID [--offset N] [--limit N]
                  morpheus [--json] portfolio conflicts --portfolio ID
                  morpheus [--json] portfolio references --portfolio ID [--project ID] [--offset N] [--limit N]
                  morpheus [--json] portfolio traverse --portfolio ID --start-project ID --start-type TYPE --start-id ID [--direction BOTH] [--depth N] [--nodes N] [--links N]
                  Project identity remains distinct from workspace, repository and provider observations.

                Assisted reasoning (read-only):
                  morpheus [--json] reason adapters
                  morpheus [--json] reason analyze --question TEXT [--evidence SPEC] [--adapter ID] [--param k=v] [--max-claims N]
                  morpheus reason help
                  The evidence grammar is in the text of reason help; reasoning never mutates specification truth.

                Policy packs / governance automation:
                  morpheus [--json] policy pack create --name NAME --rules RULES --actor NAME --reason TEXT
                  morpheus [--json] policy pack list
                  morpheus [--json] policy pack get|versions --id ID
                  morpheus [--json] policy pack update --id ID --expected-revision N --name NAME --rules RULES --actor NAME --reason TEXT
                  morpheus [--json] policy activate --id ID --version ID (--project ID | --portfolio ID) --expected-revision N --actor NAME --reason TEXT
                  morpheus [--json] policy deactivate --id ID (--project ID | --portfolio ID) --expected-revision N --actor NAME --reason TEXT
                  morpheus [--json] policy activations (--project ID | --portfolio ID)
                  morpheus [--json] policy override put --id ID --rule ID --mode DISABLE|FORCE_WARN|FORCE_BLOCK (--project ID | --portfolio ID) --expected-revision N --actor NAME --reason TEXT
                  morpheus [--json] policy override remove --id ID --rule ID (--project ID | --portfolio ID) --expected-revision N --actor NAME --reason TEXT
                  morpheus [--json] policy override list (--project ID | --portfolio ID)
                  morpheus [--json] policy evaluate (--project ID | --portfolio ID) [--id ID]
                  morpheus [--json] policy dry-run --id ID --version ID (--project ID | --portfolio ID)
                  morpheus [--json] policy audit --id ID [--offset N] [--limit N]
                  Rule grammar: id-or-new|description|KIND|SEVERITY|fields ; multiple rules separated by ';;'.
                  Policy evaluation and dry-run are read-only; lifecycle mutations remain a distinct controlled operation.

                Controlled lifecycle mutations (write, opt-in):
                  morpheus [--json] lifecycle apply --project ID --change ID --expected-revision N --to STATE --idempotency-key KEY --actor NAME --confirm [--abandonment-reason REASON]
                  Evaluation remains read-only; WRITE_CHANGE capability, confirmation and CAS are mandatory for mutation.

                JARVIS / orchestration contract (read-only):
                  morpheus [--json] change-orchestration state [--project ID] --change ID [--lifecycle STATE] [--abandonment-reason REASON]
                  morpheus [--json] change-orchestration transition-check [--project ID] --change ID --from STATE --to STATE [--from-abandonment-reason REASON] [--abandonment-reason REASON] [--allow-backward] [--allow-completed-reopen]
                  MORPHEUS exposes lifecycle facts and decisions; JARVIS remains responsible for orchestration.

                MINOS / external references:
                  morpheus [--json] minos-status
                  morpheus [--json] external-references list [--project ID] --owner ID
                  morpheus [--json] external-references resolve [--project ID] --reference ID
                  MINOS is optional; configure MORPHEUS_MINOS_JAR to enable live resolution.

                NEXUS / augmented context:
                  morpheus [--json] nexus-status
                  morpheus [--json] augmented-context requirement [--project ID] --requirement ID --nexus-project ID_OR_NAME [--budget N] [--source TYPE] [--constraint k=v] [--explain]
                  morpheus [--json] augmented-context change [--project ID] --change ID --nexus-project ID_OR_NAME [--budget N] [--source TYPE] [--constraint k=v] [--explain]
                  NEXUS is optional; configure MORPHEUS_NEXUS_JAR to enable live technical context.

                Provider plugins (explicit only):
                  morpheus [--json] provider-plugins discover --directory PATH
                  morpheus [--json] provider-plugins probe --directory PATH --plugin ID --workspace PATH --sha256 HEX
                  Discovery reads JAR metadata only; probe performs explicit compatible-plugin activation.

                Product integrity:
                  morpheus [--json] version
                  morpheus [--json] product-info
                  morpheus [--json] update-check --manifest URI_OR_PATH
                  Update discovery is explicit and read-only: no startup network call, download, or automatic install.

                MCP:
                  morpheus [--data-dir PATH] [--config-dir PATH] [--db PATH] mcp --stdio [--tools core|all]
                  STDIO mode reserves stdout for the MCP protocol; --json is not valid in MCP mode.
                  Without --tools, every tool is served; core leaves out portfolios, queries and exports, saved views,
                  policy packs and their evaluation, reasoning and applying a transition.

                API local:
                  morpheus [--data-dir PATH] [--config-dir PATH] [--db PATH] api [--host HOST] [--port PORT]
                  Local mode is loopback-only. Defaults: host=127.0.0.1 port=8765; API base path=/api/v1.

                Team / remote server (opt-in):
                  morpheus [layout] api --remote --host HOST --port PORT --tls-keystore FILE --workspace-root PATH [--workspace-root PATH ...] [--auth-file FILE] [--max-concurrent N] [--provider-plugin-dir PATH]
                  Remote mode is HTTPS-only and requires MORPHEUS_SERVER_TLS_PASSWORD, at least one active ADMIN identity and at least one server-owned workspace root.
                  morpheus [layout] server identity create --principal NAME --role READ|WRITE|ADMIN [--expires-at ISO-8601] [--auth-file FILE]
                  morpheus [layout] server identity rotate --principal NAME [--expires-at ISO-8601|never] [--auth-file FILE]
                  morpheus [layout] server identity role --principal NAME --role READ|WRITE|ADMIN [--auth-file FILE]
                  morpheus [layout] server identity revoke --principal NAME [--auth-file FILE]
                  morpheus [layout] server identity list [--auth-file FILE]
                  Rotation preserves the current expiry when --expires-at is omitted; --expires-at never makes the credential permanent.
                  morpheus [layout] server identity migrate-legacy --expires-at ISO-8601 [--principal NAME] [--dry-run] [--auth-file FILE]
                  migrate-legacy gives non-expiring identities an explicit expiry without rotating any token; it refuses to leave no ADMIN active after the deadline.
                  morpheus [layout] server backup create [--output-dir PATH]
                  morpheus [layout] server backup verify --file PATH
                  morpheus [layout] server restore --file PATH --confirm
                  Restore is offline-only; stop the remote server first. Tokens are printed once and only SHA-256 hashes are persisted.
                """;
    private static final String ENVIRONMENT_AND_EXIT_CODES = """

            Environment overrides:
              MORPHEUS_DATA_DIR
              MORPHEUS_CONFIG_DIR
              MORPHEUS_DB

            Exit codes:
              0 success
              2 usage / invalid arguments
              3 requested project/entity/snapshot not found
              4 persisted state or synchronization error
              5 I/O error
             10 unexpected internal error
            """;

    private final OperationalRuntime runtime;

    MorpheusCli(OperationalRuntime runtime) {
        this.runtime = Objects.requireNonNull(runtime, "runtime");
    }

    public static void main(String[] args) {
        PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        PrintStream err = new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8);
        int exit = MorpheusMain.run(LocalOperationalRuntime.process(), args, out, err, System.getenv(),
                System.getProperties());
        if (exit != 0) {
            System.exit(exit);
        }
    }

    int run(
            String[] args,
            PrintStream out,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        return CliCommandRun.run(args, out, err, environment, properties, runtime.recorder(), (tokens, run) -> {
            if (tokens.isEmpty()) {
                printHelp(run);
                return CliExitCode.SUCCESS.code();
            }
            return dispatch(tokens, run);
        });
    }

    private int dispatch(List<String> tokens, CliCommandRun run) {
        String command = tokens.getFirst();
        return switch (command) {
            case "help" -> {
                List<String> words = tokens.stream().skip(1).takeWhile(token -> !token.startsWith("-")).toList();
                if (words.isEmpty()) {
                    printHelp(run);
                } else {
                    printHelpOf(words, run);
                }
                yield CliExitCode.SUCCESS.code();
            }
            case "--help", "-h" -> {
                printHelp(run);
                yield CliExitCode.SUCCESS.code();
            }
            case "version", "--version" -> {
                run.print(new VersionView(version()), "MORPHEUS " + version());
                yield CliExitCode.SUCCESS.code();
            }
            default -> throw CliFailure.usage("unknown command: " + command);
        };
    }

    private String version() {
        return ProductMetadata.version();
    }

    private static void printHelp(CliCommandRun run) {
        Stream.of((HEADER + COMMANDS).lines(), familiesAndModes(), ENVIRONMENT_AND_EXIT_CODES.lines())
                .flatMap(lines -> lines)
                .forEach(run::printLine);
    }

    /** The usage lines, as the whole help prints them, of the commands whose path begins with {@code words}. */
    private static void printHelpOf(List<String> words, CliCommandRun run) {
        if (!CliCommandPaths.beginADeclaredPath(words)) {
            throw CliFailure.usage("unknown command: " + String.join(" ", words));
        }
        Stream.concat(COMMANDS.lines(), familiesAndModes().filter(line -> line.strip().startsWith(PROGRAM)))
                .filter(line -> pathBeginsWith(line, words))
                .forEach(run::printLine);
    }

    private static Stream<String> familiesAndModes() {
        return FAMILIES_AND_MODES.formatted(QueryBudgets.MAX_EXPORT_ROWS).lines();
    }

    /** Compares word by word; a word of the line that offers several ({@code get|versions}) is each of them. */
    private static boolean pathBeginsWith(String usageLine, List<String> words) {
        String usage = usageLine.strip();
        while (usage.startsWith(PROGRAM) || usage.startsWith("[")) {
            usage = usage.startsWith("[") ? usage.substring(usage.indexOf(']') + 1).strip()
                    : usage.substring(PROGRAM.length()).strip();
        }
        List<String> path = List.of(usage.split(" "));
        return path.size() >= words.size() && IntStream.range(0, words.size())
                .allMatch(index -> List.of(path.get(index).split("\\|")).contains(words.get(index)));
    }

    private record VersionView(String version) {}
}
