package com.morpheus.cli.command;

import com.morpheus.application.foundation.FailureText;
import com.morpheus.application.history.PublishedHistoryException;
import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.identity.IdentityContinuityException;
import com.morpheus.application.ingestion.BoundedDiagnostics;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.SuppressedFailureFamily;
import com.morpheus.application.policy.PolicyConflictException;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.snapshot.SnapshotValidationException;
import com.morpheus.application.store.EntityNotFoundException;
import com.morpheus.application.store.EntityStateException;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.sync.SyncStateConflictException;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.function.Function;

/**
 * The frame of the commands that answer {@code MORPHEUS error [code]: message}: the global options and the layout are
 * read, the command runs, and a refusal becomes its exit code and its error line, in text or in JSON.
 *
 * <p>A {@link CliFailure} answers its own code; an {@link EntityNotFoundException} is not found and an
 * {@link EntityStateException} a state error; any other {@link IllegalArgumentException} is a usage error; a
 * {@link KnowledgeStoreException}, an {@link IllegalStateException} or a refusal the application names a state error;
 * any other runtime failure an
 * internal error, which is counted on the recorder of the process under {@code cli-internal-error}. The line names the
 * failure's message, or its type when it has none. An
 * {@link IncompleteProjectReadException} is a state error whose line is followed by the error diagnostics of the
 * provider, which carry what the message does not: the reason of a refusal and the values it read.</p>
 */
public final class CliCommandRun {
    private static final CanonicalJsonSerializer JSON = new CanonicalJsonSerializer();
    private static final String KEY_SNAPSHOT_ID = "snapshotId=";

    private final boolean json;
    private final CliLayout layout;
    private final Properties properties;
    private final PrintStream out;

    private CliCommandRun(boolean json, CliLayout layout, Properties properties, PrintStream out) {
        this.json = json;
        this.layout = layout;
        this.properties = properties;
        this.out = out;
    }

    /** What a command does once its words and the layout are known. */
    @FunctionalInterface
    public interface Command {
        int run(List<String> tokens, CliCommandRun run);
    }

    public static int run(
            String[] args,
            PrintStream out,
            PrintStream err,
            Map<String, String> environment,
            Properties properties,
            OperationalRecorder recorder,
            Command command) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(err, "err");
        Objects.requireNonNull(recorder, "recorder");
        boolean jsonOutput = false;
        try {
            GlobalArgs.Parsed global = GlobalArgs.parse(args);
            jsonOutput = global.json();
            CliLayout layout = CliLayout.resolve(
                    global.dataDirectory(), global.configDirectory(), global.databasePath(), environment, properties);
            return command.run(global.remaining(), new CliCommandRun(jsonOutput, layout, properties, out));
        } catch (RuntimeException failure) {
            return refuse(err, jsonOutput, recorder, failure);
        }
    }

    /**
     * Answers a failure no refusal of a command classified, with the code of its class: the one a {@link CliFailure}
     * carries, not found, usage, state, or the internal error, which is counted on {@code recorder}. The invocation is
     * read raw for {@code --json}, as a refusal often comes before the arguments are parsed.
     */
    public static int refuse(String[] args, PrintStream err, OperationalRecorder recorder, RuntimeException failure) {
        Objects.requireNonNull(args, "args");
        return refuse(err, Arrays.asList(args).contains("--json"), recorder, failure);
    }

    /**
     * Answers a failure with the internal error code and counts it on {@code recorder} first, so that a failure of the
     * recorder cannot hide the line: it is added to the failure as a suppressed one.
     */
    public static int internalError(
            String[] args, PrintStream err, OperationalRecorder recorder, RuntimeException failure) {
        Objects.requireNonNull(args, "args");
        return internalError(err, Arrays.asList(args).contains("--json"), recorder, failure);
    }

    private static int refuse(PrintStream err, boolean json, OperationalRecorder recorder, RuntimeException failure) {
        Objects.requireNonNull(err, "err");
        Objects.requireNonNull(recorder, "recorder");
        Objects.requireNonNull(failure, "failure");
        if (failure instanceof CliFailure cli) {
            CliErrorLine.write(err, json, cli.exitCode(), FailureText.of(cli));
            return cli.exitCode().code();
        }
        if (failure instanceof EntityNotFoundException) {
            CliErrorLine.write(err, json, CliExitCode.NOT_FOUND, FailureText.of(failure));
            return CliExitCode.NOT_FOUND.code();
        }
        if (failure instanceof EntityStateException) {
            CliErrorLine.write(err, json, CliExitCode.STATE_ERROR, FailureText.of(failure));
            return CliExitCode.STATE_ERROR.code();
        }
        if (failure instanceof IllegalArgumentException) {
            CliErrorLine.write(err, json, CliExitCode.USAGE, FailureText.of(failure));
            return CliExitCode.USAGE.code();
        }
        if (failure instanceof IncompleteProjectReadException incomplete) {
            CliErrorLine.write(err, json, CliExitCode.STATE_ERROR, FailureText.of(incomplete),
                    BoundedDiagnostics.local(incomplete.providerErrors()));
            return CliExitCode.STATE_ERROR.code();
        }
        if (failure instanceof KnowledgeStoreException
                || failure instanceof IllegalStateException
                || isNamedApplicationRefusal(failure)) {
            CliErrorLine.write(err, json, CliExitCode.STATE_ERROR, FailureText.of(failure));
            return CliExitCode.STATE_ERROR.code();
        }
        return internalError(err, json, recorder, failure);
    }

    /** The refusals of the application that are neither an {@link IllegalStateException} nor a store failure. */
    private static boolean isNamedApplicationRefusal(RuntimeException failure) {
        return failure instanceof PolicyConflictException
                || failure instanceof SyncStateConflictException
                || failure instanceof PublishedHistoryException
                || failure instanceof IdentityCollisionException
                || failure instanceof IdentityContinuityException
                || failure instanceof SnapshotValidationException;
    }

    private static int internalError(
            PrintStream err, boolean json, OperationalRecorder recorder, RuntimeException failure) {
        try {
            recorder.suppressed(SuppressedFailureFamily.CLI_INTERNAL_ERROR, failure);
        } catch (RuntimeException recording) {
            failure.addSuppressed(recording);
        }
        CliErrorLine.write(err, json, CliExitCode.INTERNAL_ERROR, FailureText.of(failure));
        return CliExitCode.INTERNAL_ERROR.code();
    }

    /** Answers an invocation whose command path is not declared, the way every unknown command is answered. */
    public static int refuseUndeclared(String[] args, PrintStream err, String message) {
        CliErrorLine.write(err, Arrays.asList(args).contains("--json"), CliExitCode.USAGE, message);
        return CliExitCode.USAGE.code();
    }

    public boolean json() {
        return json;
    }

    CliLayout layout() {
        return layout;
    }

    /** The project a command works on: the one of {@code --project}, or the one around the current directory. */
    CliProjectSelection project(CommandOptions options) {
        return CliProjectSelection.of(options, properties);
    }

    public Path databasePath() {
        return layout.databasePath();
    }

    /** {@code value} in canonical JSON, or {@code human} as text. */
    public void print(Object value, String human) {
        out.println(json ? JSON.toJson(value) : human);
    }

    public void printJson(Object value) {
        out.println(JSON.toJson(value));
    }

    public void printLine(String line) {
        out.println(line);
    }

    /** A page in canonical JSON, or its snapshot line and one line per item as text. */
    public <T> void printPage(String snapshotId, int totalMatches, boolean hasMore, List<T> items, Object page,
                              Function<T, String> human) {
        printPage(pageLine(snapshotId, totalMatches, hasMore), items, page, human);
    }

    /** The line that opens a page as text: the snapshot, how many items match, and whether more follow. */
    static String pageLine(String snapshotId, int totalMatches, boolean hasMore) {
        return KEY_SNAPSHOT_ID + snapshotId + " total=" + totalMatches + " hasMore=" + hasMore;
    }

    /** A page in canonical JSON, or {@code firstLine} and one line per item as text. */
    <T> void printPage(String firstLine, List<T> items, Object page, Function<T, String> human) {
        if (json) {
            out.println(JSON.toJson(page));
            return;
        }
        out.println(firstLine);
        items.forEach(item -> out.println(human.apply(item)));
    }
}
