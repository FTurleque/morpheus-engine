package com.morpheus.sdk.provider.host;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.SuppressedFailureFamily;
import com.morpheus.domain.provider.ProviderProbeResult;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.time.Duration;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Executes hash-pinned third-party provider probe code in a killable, environment-minimized child JVM.
 *
 * <p>This process boundary protects MORPHEUS from non-cooperative probe lifecycle failures and accidental environment
 * disclosure. It is deliberately not described as an OS security sandbox: an approved plugin still runs as the same
 * operating-system account and therefore must be treated as trusted code for filesystem and network access.</p>
 */
final class ProviderPluginProbeProcess {
    static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(45);
    static final String RESULT_FILE_NAME = "probe-result.properties";
    private static final String STAGING_PREFIX = "morpheus-provider-probe-";
    private static final Duration GRACEFUL_TERMINATION = Duration.ofMillis(500);
    private static final long TERMINATION_POLL_MILLIS = 10L;
    private static final Set<String> SAFE_ENVIRONMENT_KEYS = Set.of(
            "SYSTEMROOT",
            "WINDIR",
            "PATH",
            "PATHEXT",
            "COMSPEC",
            "TEMP",
            "TMP",
            "TMPDIR",
            "LANG",
            "LC_ALL",
            "LC_CTYPE");

    private final Duration timeout;
    private final OperationalRecorder recorder;
    private final Supplier<String> classPath;

    ProviderPluginProbeProcess(OperationalRecorder recorder) {
        this(DEFAULT_TIMEOUT, recorder);
    }

    ProviderPluginProbeProcess(Duration timeout, OperationalRecorder recorder) {
        this(timeout, recorder, () -> System.getProperty("java.class.path"));
    }

    ProviderPluginProbeProcess(Duration timeout, OperationalRecorder recorder, Supplier<String> classPath) {
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.classPath = Objects.requireNonNull(classPath, "classPath");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("provider plugin probe timeout must be positive");
        }
    }

    ProviderProbeResult probe(
            ProviderPluginCandidate candidate,
            Path workspaceRoot,
            String trustedSha256) {
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(workspaceRoot, "workspaceRoot");
        Objects.requireNonNull(trustedSha256, "trustedSha256");

        Path stagingDirectory = null;
        Process process = null;
        Map<Long, ProcessHandle> observed = new LinkedHashMap<>();
        try {
            stagingDirectory = createPrivateStagingDirectory();
            Path resultFile = stagingDirectory.resolve(RESULT_FILE_NAME);
            ProcessBuilder builder = new ProcessBuilder(command(candidate, workspaceRoot, trustedSha256, resultFile))
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD);
            sanitizeEnvironment(builder.environment());
            process = builder.start();

            boolean completed = waitForCompletion(process, observed);
            if (!completed) {
                throw new ProviderPluginProbeProcessException(
                        "provider plugin probe exceeded the " + timeout.toSeconds() + " second execution limit",
                        true);
            }
            if (process.exitValue() != 0) {
                throw new ProviderPluginProbeProcessException(
                        "isolated provider plugin probe exited with code " + process.exitValue(),
                        false);
            }
            if (!Files.isRegularFile(resultFile)) {
                throw new ProviderPluginProbeProcessException(
                        "isolated provider plugin probe produced no result",
                        false);
            }
            return ProviderProbeResultCodec.read(resultFile);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ProviderPluginProbeProcessException(
                    "isolated provider plugin probe was interrupted",
                    false,
                    interrupted);
        } catch (IOException failure) {
            throw new ProviderPluginProbeProcessException(
                    "cannot execute isolated provider plugin probe",
                    false,
                    failure);
        } finally {
            if (process != null) terminate(process, observed);
            deleteStagingDirectory(stagingDirectory);
        }
    }

    /**
     * Creates the private directory that carries the probe result back from the worker.
     *
     * <p>The previous design created a temporary file in the shared temporary directory and deleted it again,
     * which left a known, unoccupied pathname in a directory other local processes can write to. Owning a private
     * directory instead means the result pathname never exists as a substitutable entry outside MORPHEUS control.
     * The worker then creates the file itself with {@code CREATE_NEW}, so even inside this directory the pathname
     * cannot be pre-empted.
     */
    private Path createPrivateStagingDirectory() throws IOException {
        Path directory = switch (stagingAttributeView(FileSystems.getDefault().supportedFileAttributeViews())) {
            case POSIX -> Files.createTempDirectory(STAGING_PREFIX, ownerOnlyPermissions());
            case ACL -> Files.createTempDirectory(STAGING_PREFIX, ownerOnlyAcl());
        };
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("provider probe staging directory was replaced before use");
        }
        return directory;
    }

    /**
     * Chooses how the staging directory will be restricted, or refuses to probe at all.
     *
     * <p>Selection is separated from the running filesystem so both strategies stay verifiable on either platform.
     * A filesystem exposing neither view cannot give MORPHEUS a directory that is private at creation time, and
     * creating a world-reachable one instead would reintroduce exactly the exposure this staging design removes.
     */
    static StagingProtection stagingAttributeView(Set<String> views) throws IOException {
        if (views.contains("posix")) {
            return StagingProtection.POSIX;
        }
        if (views.contains("acl")) {
            return StagingProtection.ACL;
        }
        throw new IOException(
                "cannot create a private provider probe staging directory: this filesystem exposes neither POSIX "
                        + "permissions nor ACLs");
    }

    /** How the staging directory is restricted to the MORPHEUS account at creation time. */
    enum StagingProtection {
        POSIX,
        ACL
    }

    static FileAttribute<Set<PosixFilePermission>> ownerOnlyPermissions() {
        return PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
    }

    static FileAttribute<List<AclEntry>> ownerOnlyAcl() throws IOException {
        UserPrincipal owner = FileSystems.getDefault()
                .getUserPrincipalLookupService()
                .lookupPrincipalByName(System.getProperty("user.name"));
        List<AclEntry> acl = List.of(AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(owner)
                .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                .setFlags(AclEntryFlag.DIRECTORY_INHERIT, AclEntryFlag.FILE_INHERIT)
                .build());
        return new FileAttribute<>() {
            @Override
            public String name() {
                return "acl:acl";
            }

            @Override
            public List<AclEntry> value() {
                return acl;
            }
        };
    }

    /**
     * Deletes the staging directory once the probe has an outcome. That outcome stands whatever happens here; a
     * directory that cannot be deleted holds no secret material, stays in the temporary directory and is counted.
     */
    void deleteStagingDirectory(Path directory) {
        if (directory == null) {
            return;
        }
        try {
            Files.deleteIfExists(directory.resolve(RESULT_FILE_NAME));
            Files.deleteIfExists(directory);
        } catch (IOException residue) {
            recorder.suppressed(SuppressedFailureFamily.STAGED_ARTIFACT_CLEANUP, residue);
        }
    }

    /** Removes inherited credentials and JVM injection variables before the plugin worker is started. */
    static void sanitizeEnvironment(Map<String, String> environment) {
        Objects.requireNonNull(environment, "environment");
        Map<String, String> inherited = new LinkedHashMap<>(environment);
        environment.clear();
        for (Map.Entry<String, String> entry : inherited.entrySet()) {
            if (SAFE_ENVIRONMENT_KEYS.contains(entry.getKey().toUpperCase(Locale.ROOT))) {
                environment.put(entry.getKey(), entry.getValue());
            }
        }
    }

    private boolean waitForCompletion(Process process, Map<Long, ProcessHandle> observed) throws InterruptedException {
        ProcessHandle root = process.toHandle();
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            collectTree(root, observed);
            if (!process.isAlive()) {
                collectTree(root, observed);
                return true;
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                return !process.isAlive();
            }
            long waitMillis = Math.max(1L, Math.min(
                    TERMINATION_POLL_MILLIS,
                    TimeUnit.NANOSECONDS.toMillis(remaining)));
            if (process.waitFor(waitMillis, TimeUnit.MILLISECONDS)) {
                collectTree(root, observed);
                return true;
            }
        }
    }

    List<String> command(
            ProviderPluginCandidate candidate,
            Path workspaceRoot,
            String trustedSha256,
            Path resultFile) {
        String childClassPath = classPath.get();
        if (childClassPath == null || childClassPath.isBlank()) {
            throw new ProviderPluginProbeProcessException("current JVM classpath is unavailable", false);
        }
        // The worker stages its own copy of the JAR: a directory given to this JVM as a property reaches it only here.
        return List.of(
                javaExecutable().toString(),
                "-Djava.io.tmpdir=" + System.getProperty("java.io.tmpdir"),
                "-cp",
                childClassPath,
                ProviderPluginProbeWorker.class.getName(),
                candidate.jarPath().toString(),
                workspaceRoot.toAbsolutePath().normalize().toString(),
                trustedSha256,
                resultFile.toString());
    }

    private Path javaExecutable() {
        boolean windows = System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT)
                .contains("win");
        Path executable = Path.of(
                System.getProperty("java.home"),
                "bin",
                windows ? "java.exe" : "java")
                .toAbsolutePath()
                .normalize();
        if (!Files.isRegularFile(executable)) {
            throw new ProviderPluginProbeProcessException(
                    "Java executable is unavailable for isolated provider plugin probe",
                    false);
        }
        return executable;
    }

    /**
     * Terminates every descendant observed during execution, not only descendants still attached to the worker JVM.
     * Retaining handles while the worker is alive is important because a child can be re-parented as soon as the worker
     * exits successfully.
     */
    private void terminate(Process process, Map<Long, ProcessHandle> observed) {
        ProcessHandle root = process.toHandle();
        collectTree(root, observed);

        try {
            signalDescendants(root, observed, false);
            collectTree(root, observed);
            signalDescendants(root, observed, false);
            signal(root, false);

            if (awaitTreeExit(root, observed, GRACEFUL_TERMINATION, false)) {
                return;
            }

            collectTree(root, observed);
            signalDescendants(root, observed, true);
            signal(root, true);
            awaitTreeExit(root, observed, GRACEFUL_TERMINATION, true);
        } catch (InterruptedException interrupted) {
            collectTree(root, observed);
            signalDescendants(root, observed, true);
            signal(root, true);
            Thread.currentThread().interrupt();
        }
    }

    private boolean awaitTreeExit(
            ProcessHandle root,
            Map<Long, ProcessHandle> observed,
            Duration duration,
            boolean forcibly) throws InterruptedException {
        long deadline = System.nanoTime() + duration.toNanos();
        while (true) {
            collectTree(root, observed);
            signalDescendants(root, observed, forcibly);
            if (forcibly) {
                signal(root, true);
            }
            if (observed.values().stream().noneMatch(ProcessHandle::isAlive)) {
                return true;
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                return observed.values().stream().noneMatch(ProcessHandle::isAlive);
            }
            long sleepMillis = Math.max(1L, Math.min(
                    TERMINATION_POLL_MILLIS,
                    TimeUnit.NANOSECONDS.toMillis(remaining)));
            TimeUnit.MILLISECONDS.sleep(sleepMillis);
        }
    }

    /**
     * Retains every descendant of the live handles observed so far. A handle whose descendants cannot be listed is
     * counted and the others are still read; the handles already retained are still signalled. What is lost is
     * whatever that process started since the last observation.
     */
    void collectTree(ProcessHandle root, Map<Long, ProcessHandle> observed) {
        observed.putIfAbsent(root.pid(), root);
        for (ProcessHandle seed : List.copyOf(observed.values())) {
            if (!seed.isAlive()) continue;
            try {
                seed.descendants().forEach(handle -> observed.putIfAbsent(handle.pid(), handle));
            } catch (RuntimeException unlisted) {
                recorder.suppressed(SuppressedFailureFamily.PLUGIN_PROBE_PROCESS_TREE, unlisted);
            }
        }
    }

    private void signalDescendants(
            ProcessHandle root,
            Map<Long, ProcessHandle> observed,
            boolean forcibly) {
        for (ProcessHandle handle : List.copyOf(observed.values())) {
            if (handle.pid() == root.pid()) continue;
            signal(handle, forcibly);
        }
    }

    /**
     * Signals one live process. A signal that cannot be sent is counted and the rest of the observed tree is still
     * terminated; a later forced pass gets another opportunity, and counts again if it fails too.
     */
    void signal(ProcessHandle handle, boolean forcibly) {
        if (!handle.isAlive()) return;
        try {
            if (forcibly) {
                handle.destroyForcibly();
            } else {
                handle.destroy();
            }
        } catch (RuntimeException unsignalled) {
            recorder.suppressed(SuppressedFailureFamily.PLUGIN_PROBE_SHUTDOWN, unsignalled);
        }
    }
}
