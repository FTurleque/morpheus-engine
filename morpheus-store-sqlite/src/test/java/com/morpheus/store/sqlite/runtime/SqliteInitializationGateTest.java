package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.operability.OperationalEventCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteInitializationGateTest {
    private final SqliteInitializationGate gate = new SqliteInitializationGate(Duration.ofMillis(20));

    @Test
    void aWaitThatOutlastsItsBoundIsRefusedAsABusyDatabase() throws Exception {
        try (SqliteInitializationGate.Turn preparing = gate.toPrepare()) {
            SQLException refusal = refusalOnAnotherThread(gate::toVerify);

            assertEquals("SQLite database is still being prepared by another operation after 20 ms",
                    refusal.getMessage());
            assertEquals(Optional.of(OperationalEventCode.DATABASE_LOCKED),
                    new SqliteFailureClassifier().classify(refusal));
        }
    }

    @Test
    void aVerificationPassesBesideAnotherAndKeepsAPreparationOut() throws Exception {
        try (SqliteInitializationGate.Turn verifying = gate.toVerify()) {
            onAnotherThread(() -> {
                gate.toVerify().close();
                return null;
            });
            assertEquals(SqliteFailureClassifier.SQLITE_BUSY,
                    refusalOnAnotherThread(gate::toPrepare).getErrorCode());
        }
    }

    @Test
    void anInterruptedWaitIsRefusedAndLeavesTheThreadInterrupted() throws Exception {
        try (SqliteInitializationGate.Turn preparing = gate.toPrepare()) {
            boolean stillInterrupted = onAnotherThread(() -> {
                Thread.currentThread().interrupt();
                SQLException refusal = assertThrows(SQLException.class, gate::toVerify);
                assertInstanceOf(InterruptedException.class, refusal.getCause());
                return Thread.interrupted();
            });
            assertTrue(stillInterrupted);
        }
    }

    @Test
    void anInterruptedThreadPassesAGateNobodyHolds() throws Exception {
        boolean stillInterrupted = onAnotherThread(() -> {
            Thread.currentThread().interrupt();
            gate.toVerify().close();
            gate.toPrepare().close();
            return Thread.interrupted();
        });
        assertTrue(stillInterrupted);
    }

    @Test
    void aDatabaseNobodyHoldsHasNoGate(@TempDir Path temp) {
        IllegalStateException refusal = assertThrows(IllegalStateException.class,
                () -> SqliteDatabaseLease.initializationGate(temp.resolve("closed.db")));
        assertEquals("SQLite database is prepared only under its shared lease", refusal.getMessage());
    }

    private static SQLException refusalOnAnotherThread(Callable<?> passage) {
        ExecutionException failure = assertThrows(ExecutionException.class, () -> onAnotherThread(passage));
        return assertInstanceOf(SQLException.class, failure.getCause());
    }

    private static <T> T onAnotherThread(Callable<T> work) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            return executor.submit(work).get();
        }
    }
}
