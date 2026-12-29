package com.morpheus.application.operability;

import com.morpheus.application.files.LocalWritePermissionHardener;
import com.morpheus.application.files.LocalWritePermissionHardener.LocalWritePermissionException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * The operational log as a file of the logs directory: one JSON event per line, bounded in size and in number.
 *
 * <p>The product published a logs directory - in its layout, in the {@code paths} command, in its user pages - and
 * wrote nothing in it. This sink is what the directory is for. The current file never grows past its bound: the event
 * that would cross it starts a new file, and the previous ones are kept as {@code .1} (the most recent) to
 * {@code .N}, the oldest being deleted.</p>
 *
 * <p>The directory and each file are private to the account that runs the product. A file is private from the moment it
 * exists, at the opening and after each rotation. The files already there when the log is opened are restricted to that
 * account before anything is written, and the opening is refused when one of them cannot be: a file restored with wider
 * permissions is not a reason to refuse, since what it holds grants nothing. They are not restricted again at each
 * event.</p>
 *
 * <p>Nothing is held open between two events and the size is read from the file each time, so several MORPHEUS
 * processes of one account can append to the same log. An event that cannot be written is counted
 * ({@link #WRITE_FAILED}) and dropped: the log cannot report its own failure, and the product does not stop for it.</p>
 *
 * <p>Writers wait for each other on a {@link ReentrantLock}, never on a monitor: the remote server writes its access
 * journal on the virtual thread of each request, one that waits for a monitor keeps its carrier, and as many waiting
 * writers as there are processors would stop the whole server for as long as one write waits for the disk.</p>
 */
public final class RotatingOperationalLogFile implements OperationalEventSink {
    public static final String FILE_NAME = "morpheus-operational.jsonl";
    public static final String REFUSAL = "OPERATIONAL_LOG_FILE_UNUSABLE";
    public static final String WRITE_FAILED = "operational.log.write.failed";
    public static final long MAX_FILE_BYTES = 4L * 1024 * 1024;
    public static final int KEPT_GENERATIONS = 4;

    private final Path file;
    private final long maxFileBytes;
    private final int keptGenerations;
    private final OperationalMetrics metrics;
    private final StructuredOperationalEventSink format = new StructuredOperationalEventSink(System.err);
    private final LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
    private final ReentrantLock writing = new ReentrantLock();

    private RotatingOperationalLogFile(Path file, long maxFileBytes, int keptGenerations, OperationalMetrics metrics) {
        this.file = file;
        this.maxFileBytes = maxFileBytes;
        this.keptGenerations = keptGenerations;
        this.metrics = metrics;
    }

    /**
     * Opens the log of a directory with the product's bounds, creating the directory and the file when they are
     * missing.
     *
     * @throws OperationalLogFileException starting with {@link #REFUSAL} when the directory cannot be created, is not
     *         private to this account, or the file cannot be written
     */
    public static RotatingOperationalLogFile open(Path directory, OperationalMetrics metrics) {
        return open(directory, MAX_FILE_BYTES, KEPT_GENERATIONS, metrics);
    }

    static RotatingOperationalLogFile open(
            Path directory, long maxFileBytes, int keptGenerations, OperationalMetrics metrics) {
        Objects.requireNonNull(directory, "directory");
        Path file = directory.toAbsolutePath().normalize().resolve(FILE_NAME);
        try {
            return openFile(file, maxFileBytes, keptGenerations, metrics);
        } catch (IOException unusable) {
            throw new OperationalLogFileException(REFUSAL + ": the operational log cannot be written in "
                    + file.getParent() + " (" + unusable.getClass().getSimpleName() + "); name a directory this "
                    + "account alone can write with MORPHEUS_LOGS_DIR, or choose another "
                    + OperationalLogMode.ENVIRONMENT_VARIABLE, unusable);
        }
    }

    /**
     * Opens a bounded file of JSON events under another name, for a record that is not the operational log but is
     * kept the same way. The caller names its own refusal.
     *
     * @throws IOException when the directory cannot be created, is not private to this account, or the file cannot be
     *         written
     */
    public static RotatingOperationalLogFile openFile(
            Path file, long maxFileBytes, int keptGenerations, OperationalMetrics metrics) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(metrics, "metrics");
        if (maxFileBytes < 1 || keptGenerations < 1) {
            throw new IllegalArgumentException("a bounded log needs a positive size bound and generation count");
        }
        RotatingOperationalLogFile log = new RotatingOperationalLogFile(
                file.toAbsolutePath().normalize(), maxFileBytes, keptGenerations, metrics);
        try {
            log.hardener.hardenDirectory(log.file.getParent());
            log.restrictExistingFiles();
            log.hardener.createPrivateFileIfAbsent(log.file);
        } catch (LocalWritePermissionException notPrivate) {
            throw new IOException(notPrivate.getMessage(), notPrivate);
        }
        return log;
    }

    public Path file() {
        return file;
    }

    @Override
    public void emit(OperationalEvent event) {
        try {
            write(event);
        } catch (IOException lost) {
            metrics.increment(WRITE_FAILED);
        }
    }

    /** Appends one event, for a caller that must know whether it was written. */
    public void write(OperationalEvent event) throws IOException {
        byte[] line = (format.line(event) + "\n").getBytes(StandardCharsets.UTF_8);
        writing.lock();
        try {
            hardener.createPrivateFileIfAbsent(file);
            long size = Files.size(file);
            if (size > 0 && size + line.length > maxFileBytes) {
                rotate();
                hardener.createPrivateFileIfAbsent(file);
            }
            append(line);
        } catch (LocalWritePermissionException notPrivate) {
            throw new IOException(notPrivate.getMessage(), notPrivate);
        } finally {
            writing.unlock();
        }
    }

    /** From the newest to the oldest: a file another process rotates meanwhile is met again under its next name. */
    private void restrictExistingFiles() {
        restrictIfPresent(file);
        for (int number = 1; number <= keptGenerations; number++) {
            restrictIfPresent(generation(number));
        }
    }

    private void restrictIfPresent(Path existing) {
        restrictIfPresent(existing, hardener::hardenFile);
    }

    /**
     * Tried twice: a rotation by another process can move the file away between the moment it is found and its
     * restriction, then put another one under the same name.
     */
    static void restrictIfPresent(Path existing, Consumer<Path> restriction) {
        RuntimeException refusal = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            try {
                restriction.accept(existing);
                return;
            } catch (IllegalArgumentException | LocalWritePermissionException refused) {
                refusal = refused;
            }
        }
        throw refusal instanceof LocalWritePermissionException named ? named
                : new LocalWritePermissionException("A log file kept moving while it was being restricted", refusal);
    }

    /** Opened without {@code CREATE}: a file that disappeared since is an event lost, not a file open to others. */
    private void append(byte[] line) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
            ByteBuffer remaining = ByteBuffer.wrap(line);
            while (remaining.hasRemaining()) {
                channel.write(remaining);
            }
        }
    }

    private void rotate() throws IOException {
        Files.deleteIfExists(generation(keptGenerations));
        for (int number = keptGenerations - 1; number >= 1; number--) {
            Path older = generation(number);
            if (Files.exists(older, LinkOption.NOFOLLOW_LINKS)) {
                Files.move(older, generation(number + 1), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.move(file, generation(1), StandardCopyOption.REPLACE_EXISTING);
    }

    private Path generation(int number) {
        return file.resolveSibling(file.getFileName() + "." + number);
    }
}
