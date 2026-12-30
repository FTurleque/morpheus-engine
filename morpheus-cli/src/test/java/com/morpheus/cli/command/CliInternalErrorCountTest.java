package com.morpheus.cli.command;

import com.morpheus.application.history.PublishedHistoryException;
import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.identity.IdentityContinuityException;
import com.morpheus.application.operability.OperationalEvent;
import com.morpheus.application.operability.OperationalEventCode;
import com.morpheus.application.operability.OperationalEventLevel;
import com.morpheus.application.operability.OperationalMetrics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.StructuredOperationalEventSink;
import com.morpheus.application.policy.PolicyConflictException;
import com.morpheus.application.snapshot.SnapshotValidationException;
import com.morpheus.application.store.EntityNotFoundException;
import com.morpheus.application.store.EntityStateException;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.sync.SyncStateConflictException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A command that ends in a failure none of its refusals classifies answers the internal error code and counts the
 * failure on the recorder of the process; a refusal of any other code leaves the counter where it was.
 */
class CliInternalErrorCountTest {
    private static final String COUNTER = "failure.suppressed.cli-internal-error";

    @TempDir
    Path data;

    @Test
    void anUnforeseenFailureAnswersTheInternalCodeAndMovesTheCounterWhenNoSinkListens() {
        OperationalMetrics metrics = new OperationalMetrics();
        OperationalRecorder recorder = new OperationalRecorder(events -> { }, metrics);

        Outcome outcome = run(recorder, new NullPointerException("cannot read " + data));

        assertEquals(CliExitCode.INTERNAL_ERROR.code(), outcome.exitCode());
        assertEquals("MORPHEUS error [10]: cannot read " + data + System.lineSeparator(), outcome.err());
        assertEquals(1L, metrics.snapshot().counters().get(COUNTER));
    }

    @Test
    void theJournalOnTheErrorStreamCarriesTheFamilyAndTheTypeAndNeverTheMessage() {
        ByteArrayOutputStream journal = new ByteArrayOutputStream();
        OperationalRecorder recorder = new OperationalRecorder(
                new StructuredOperationalEventSink(new PrintStream(journal, true, StandardCharsets.UTF_8)),
                new OperationalMetrics());

        Outcome outcome = run(recorder, new NullPointerException("secret location " + data));

        String event = journal.toString(StandardCharsets.UTF_8);
        assertTrue(event.contains("\"code\":\"FAILURE_SUPPRESSED\""), event);
        assertTrue(event.contains("\"family\":\"cli-internal-error\""), event);
        assertTrue(event.contains("\"failureType\":\"NullPointerException\""), event);
        assertFalse(event.contains("secret location"), event);
        assertEquals(CliExitCode.INTERNAL_ERROR.code(), outcome.exitCode());
    }

    @Test
    void theEventIsOfTheErrorLevel() {
        List<OperationalEvent> events = new ArrayList<>();

        run(new OperationalRecorder(events::add, new OperationalMetrics()), new ArithmeticException());

        assertEquals(1, events.size());
        assertEquals(OperationalEventCode.FAILURE_SUPPRESSED, events.get(0).code());
        assertEquals(OperationalEventLevel.ERROR, events.get(0).level());
        assertEquals(Map.of("family", "cli-internal-error", "failureType", "ArithmeticException"),
                events.get(0).attributes());
    }

    @Test
    void aRefusalOfAnotherCodeIsNotCounted() {
        OperationalMetrics metrics = new OperationalMetrics();
        List<OperationalEvent> events = new ArrayList<>();
        OperationalRecorder recorder = new OperationalRecorder(events::add, metrics);

        assertEquals(CliExitCode.STATE_ERROR.code(),
                run(recorder, new IllegalStateException("project has no ACTIVE snapshot: p")).exitCode());
        assertEquals(CliExitCode.STATE_ERROR.code(),
                run(recorder, new KnowledgeStoreException("store is unreadable")).exitCode());
        assertEquals(CliExitCode.USAGE.code(), run(recorder, new IllegalArgumentException("bad option")).exitCode());
        assertEquals(CliExitCode.NOT_FOUND.code(), run(recorder, new EntityNotFoundException("no such project")).exitCode());
        assertEquals(CliExitCode.STATE_ERROR.code(),
                run(recorder, new EntityStateException("project is not a member")).exitCode());

        assertNull(metrics.snapshot().counters().get(COUNTER));
        assertEquals(List.of(), events);
    }

    @Test
    void aRefusalTheApplicationNamesIsAStateErrorAndIsNotCounted() {
        OperationalMetrics metrics = new OperationalMetrics();
        OperationalRecorder recorder = new OperationalRecorder(events -> { }, metrics);
        List<RuntimeException> refusals = List.of(
                new PolicyConflictException("stale policy pack revision: expected 1 but current is 2"),
                new SyncStateConflictException("project", 1L, 2L),
                new PublishedHistoryException("published history is unreadable"),
                new IdentityCollisionException("identity collision"),
                new IdentityContinuityException("identity continuity"),
                new SnapshotValidationException("snapshot is invalid", new IllegalStateException("cause")));

        for (RuntimeException refusal : refusals) {
            Outcome outcome = run(recorder, refusal);

            assertEquals(CliExitCode.STATE_ERROR.code(), outcome.exitCode(), refusal.getClass().getSimpleName());
            assertTrue(outcome.err().startsWith("MORPHEUS error [4]: "), outcome.err());
        }
        assertNull(metrics.snapshot().counters().get(COUNTER));
    }

    /** A refusal of state this frame does not name is answered by its family. */
    @Test
    void aRefusalTheFrameDoesNotKnowIsAStateErrorByItsFamilyAndIsNotCounted() {
        final class RefusalNoTransportKnows extends IllegalStateException {
            RefusalNoTransportKnows() {
                super("a refusal added to the application");
            }
        }
        OperationalMetrics metrics = new OperationalMetrics();

        Outcome outcome = run(new OperationalRecorder(events -> { }, metrics), new RefusalNoTransportKnows());

        assertEquals(CliExitCode.STATE_ERROR.code(), outcome.exitCode());
        assertEquals("MORPHEUS error [4]: a refusal added to the application" + System.lineSeparator(), outcome.err());
        assertNull(metrics.snapshot().counters().get(COUNTER));
    }

    @Test
    void anUnforeseenFailureIsTheJsonObjectOfTheInternalCodeUnderJson() {
        OperationalMetrics metrics = new OperationalMetrics();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int exitCode = CliCommandRun.refuse(new String[] {"--json", "portfolio", "list"},
                new PrintStream(err, true, StandardCharsets.UTF_8),
                new OperationalRecorder(events -> { }, metrics),
                new NullPointerException("defect"));

        assertEquals(CliExitCode.INTERNAL_ERROR.code(), exitCode);
        assertEquals("{\"exitCode\":10,\"code\":\"INTERNAL_ERROR\",\"message\":\"defect\"}" + System.lineSeparator(),
                err.toString(StandardCharsets.UTF_8));
        assertEquals(1L, metrics.snapshot().counters().get(COUNTER));
    }

    @Test
    void aRecorderThatFailsDoesNotHideTheLineAndTheFailureKeepsItAsSuppressed() {
        OperationalRecorder broken = new OperationalRecorder(events -> {
            throw new IllegalStateException("sink is closed");
        }, new OperationalMetrics());
        NullPointerException defect = new NullPointerException("defect");
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int exitCode = CliCommandRun.internalError(new String[0],
                new PrintStream(err, true, StandardCharsets.UTF_8), broken, defect);

        assertEquals(CliExitCode.INTERNAL_ERROR.code(), exitCode);
        assertEquals("MORPHEUS error [10]: defect" + System.lineSeparator(), err.toString(StandardCharsets.UTF_8));
        assertEquals(1, defect.getSuppressed().length);
        assertEquals("sink is closed", defect.getSuppressed()[0].getMessage());
    }

    private Outcome run(OperationalRecorder recorder, RuntimeException failure) {
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exitCode = CliCommandRun.run(
                new String[] {"--data-dir", data.toString(), "anything"},
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8),
                Map.of(),
                new Properties(),
                recorder,
                (tokens, run) -> {
                    throw failure;
                });
        return new Outcome(exitCode, err.toString(StandardCharsets.UTF_8));
    }

    private record Outcome(int exitCode, String err) {}
}
