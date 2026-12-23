package com.morpheus.store.sqlite.runtime;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Orders, inside one process, the connections that find a database to prepare: its journal to create, its schema to
 * migrate.
 *
 * <p>SQLite only offers these connections its busy timeout, which bounds how long another transaction may last. The
 * first opening of a database lasts as long as every migration takes to reach the disk, so on a slow disk the
 * connections opened at the same moment gave up on work that was progressing normally. Here one connection prepares
 * the database, and the others wait for its turn to end before they read the outcome.</p>
 *
 * <p>Connections that only read what is already prepared pass together. The gate orders the threads of this process
 * and no other: between two processes the busy timeout remains the only wait.</p>
 */
final class SqliteInitializationGate {
    static final Duration DEFAULT_WAIT = Duration.ofSeconds(60);

    private final ReentrantReadWriteLock turns = new ReentrantReadWriteLock(true);
    private final Duration wait;

    SqliteInitializationGate() {
        this(DEFAULT_WAIT);
    }

    SqliteInitializationGate(Duration wait) {
        this.wait = Objects.requireNonNull(wait, "wait");
    }

    /** Waits until no connection is preparing the database; several verifications run together. */
    Turn toVerify() throws SQLException {
        return enter(turns.readLock());
    }

    /** Waits until no other connection is preparing or verifying the database. */
    Turn toPrepare() throws SQLException {
        return enter(turns.writeLock());
    }

    /**
     * A free gate is entered whatever the interruption state of the thread, which had nothing to wait for; the timed
     * attempt alone would refuse an interrupted thread before looking at the gate.
     */
    private Turn enter(Lock lock) throws SQLException {
        try {
            if (!lock.tryLock() && !lock.tryLock(wait.toNanos(), TimeUnit.NANOSECONDS)) {
                throw refused("is still being prepared by another operation after " + wait.toMillis() + " ms", null);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw refused("was being prepared by another operation when this one was interrupted", interrupted);
        }
        return lock::unlock;
    }

    /** Carries the code of a busy database, so that the refusal is classified as the contention it is. */
    private static SQLException refused(String reason, InterruptedException cause) {
        return new SQLException("SQLite database " + reason, null, SqliteFailureClassifier.SQLITE_BUSY, cause);
    }

    /** The passage of one thread through the gate, ended by the thread that obtained it. */
    @FunctionalInterface
    interface Turn extends AutoCloseable {
        @Override
        void close();
    }
}
