package com.morpheus.sdk.provider.host;

import com.morpheus.application.foundation.FailureText;
import com.morpheus.sdk.provider.ProviderPluginMetadata;
import com.morpheus.sdk.provider.ProviderSdk;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Properties;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Explicit, metadata-only discovery of provider plugin JARs.
 *
 * <p>This class never creates a ClassLoader or ServiceLoader. Discovery refuses a symbolic plugin directory and
 * symbolic JARs, and revalidates the candidate file identity immediately before and after metadata inspection so a
 * concurrent replacement is rejected instead of being silently accepted. A linked <em>ancestor</em> of the plugin
 * directory is an ordinary deployment and is followed: discovery scans the directory's real path and declares it
 * with {@code PLUGIN_DIRECTORY_PATH_RESOLVED} whenever it differs from the configured one, so a local operator
 * sees which tree was read. The two pathnames never cross the remote boundary; the {@code pathResolved} detail
 * does, so a remote operator learns that a resolution happened, never towards what. Executable activation has the stronger boundary: it requires a SHA-256 pin and
 * loads only an owner-hardened verified staging copy.</p>
 */
public final class ProviderPluginDiscovery {
    static final int MAX_PLUGIN_JARS = 256;
    static final long MAX_PLUGIN_JAR_BYTES = 64L * 1024L * 1024L;
    static final int MAX_PLUGIN_JAR_ENTRIES = 10_000;
    static final long MAX_METADATA_BYTES = 16L * 1024L;

    private final ProviderPluginCompatibility compatibility = new ProviderPluginCompatibility();
    private final InspectionObserver inspectionObserver;

    public ProviderPluginDiscovery() {
        this(InspectionObserver.NONE);
    }

    ProviderPluginDiscovery(InspectionObserver inspectionObserver) {
        this.inspectionObserver = Objects.requireNonNull(inspectionObserver, "inspectionObserver");
    }

    public ProviderPluginDiscoveryResult discover(Path pluginDirectory) {
        Path directory = pluginDirectory.toAbsolutePath().normalize();
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return new ProviderPluginDiscoveryResult(
                    directory,
                    List.of(),
                    List.of(ProviderPluginDiagnostic.info(
                            "PLUGIN_DIRECTORY_NOT_FOUND",
                            "Provider plugin directory does not exist; no optional plugins were discovered",
                            Map.of("directory", directory.toString()))));
        }
        if (Files.isSymbolicLink(directory) || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return new ProviderPluginDiscoveryResult(
                    directory,
                    List.of(),
                    List.of(ProviderPluginDiagnostic.error(
                            "PLUGIN_PATH_NOT_DIRECTORY",
                            "Provider plugin path must be a non-symbolic directory",
                            Map.of("directory", directory.toString()))));
        }

        List<ProviderPluginDiagnostic> diagnostics = new ArrayList<>();
        Path enumerated;
        BoundedJarSelection selection;
        try {
            enumerated = directory.toRealPath();
            if (!enumerated.equals(directory)) {
                diagnostics.add(ProviderPluginDiagnostic.info(
                        "PLUGIN_DIRECTORY_PATH_RESOLVED",
                        "Provider plugin directory was reached through a linked ancestor and its real path was"
                                + " scanned; both paths are in the details where they are available",
                        Map.of(
                                "directory", directory.toString(),
                                "resolvedDirectory", enumerated.toString(),
                                "pathResolved", "true")));
            }
            selection = selectJars(enumerated);
        } catch (IOException failure) {
            return new ProviderPluginDiscoveryResult(
                    directory,
                    List.of(),
                    List.of(ProviderPluginDiagnostic.error(
                            "PLUGIN_DIRECTORY_READ_FAILED",
                            "Cannot inspect provider plugin directory",
                            Map.of(
                                    "directory", directory.toString(),
                                    "reason", FailureText.of(failure),
                                    "reasonType", failureType(failure)))));
        }

        if (selection.totalJars() > MAX_PLUGIN_JARS) {
            diagnostics.add(ProviderPluginDiagnostic.warning(
                    "PLUGIN_SCAN_LIMIT_REACHED",
                    "Provider plugin scan was truncated at the configured JAR limit",
                    Map.of("limit", Integer.toString(MAX_PLUGIN_JARS))));
        }

        List<ProviderPluginCandidate> candidates = selection.jars().stream().map(this::inspect).toList();
        return new ProviderPluginDiscoveryResult(enumerated, candidates, diagnostics);
    }

    private BoundedJarSelection selectJars(Path directory) throws IOException {
        Comparator<Path> order = Comparator.comparing(path -> path.getFileName().toString());
        PriorityQueue<Path> selected = new PriorityQueue<>(MAX_PLUGIN_JARS, order.reversed());
        long total = 0;
        try (var entries = Files.list(directory)) {
            var iterator = entries.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                        || Files.isSymbolicLink(path)
                        || !isJar(path)) {
                    continue;
                }
                total++;
                if (selected.size() < MAX_PLUGIN_JARS) {
                    selected.add(path);
                } else if (order.compare(path, selected.peek()) < 0) {
                    selected.poll();
                    selected.add(path);
                }
            }
        }
        List<Path> jars = selected.stream().sorted(order).toList();
        return new BoundedJarSelection(jars, total);
    }

    private ProviderPluginCandidate inspect(Path jarPath) {
        Path jar = jarPath.toAbsolutePath().normalize();
        try {
            BasicFileAttributes selected = requireRegularCandidate(jar);
            long size = selected.size();
            if (size > MAX_PLUGIN_JAR_BYTES) {
                return invalid(jar, "PLUGIN_JAR_TOO_LARGE", "Provider plugin JAR exceeds the scan size limit", Map.of(
                        "sizeBytes", Long.toString(size),
                        "limitBytes", Long.toString(MAX_PLUGIN_JAR_BYTES)));
            }

            inspectionObserver.beforeMetadataRead(jar);
            BasicFileAttributes beforeRead = requireRegularCandidate(jar);
            if (!sameIdentity(selected, beforeRead)) {
                return changedDuringScan(jar);
            }

            byte[] metadataBytes = readMetadata(jar);
            BasicFileAttributes afterRead = requireRegularCandidate(jar);
            if (!sameIdentity(beforeRead, afterRead)) {
                return changedDuringScan(jar);
            }
            if (metadataBytes == null) {
                return invalid(
                        jar,
                        "PLUGIN_METADATA_MISSING",
                        "Provider plugin JAR does not contain " + ProviderSdk.METADATA_PATH,
                        Map.of());
            }
            if (metadataBytes.length > MAX_METADATA_BYTES) {
                return invalid(
                        jar,
                        "PLUGIN_METADATA_TOO_LARGE",
                        "Provider plugin metadata exceeds the configured size limit",
                        Map.of("limitBytes", Long.toString(MAX_METADATA_BYTES)));
            }

            Properties properties = new Properties();
            try (var reader = new java.io.StringReader(new String(metadataBytes, StandardCharsets.UTF_8))) {
                properties.load(reader);
            }
            ProviderPluginMetadata metadata = ProviderPluginMetadata.from(properties);
            ProviderPluginCompatibility.Result result = compatibility.evaluate(metadata);
            return new ProviderPluginCandidate(
                    jar,
                    java.util.Optional.of(metadata),
                    result.compatible() ? ProviderPluginStatus.COMPATIBLE : ProviderPluginStatus.INCOMPATIBLE,
                    result.diagnostics());
        } catch (IOException | IllegalArgumentException failure) {
            return invalid(
                    jar,
                    "PLUGIN_METADATA_INVALID",
                    "Provider plugin JAR metadata cannot be read or validated",
                    Map.of("reason", FailureText.of(failure), "reasonType", failureType(failure)));
        }
    }

    private BasicFileAttributes requireRegularCandidate(Path jar) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(
                jar, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || Files.isSymbolicLink(jar)) {
            throw new IOException("provider plugin candidate is not a regular non-symbolic file");
        }
        return attributes;
    }

    private boolean sameIdentity(BasicFileAttributes left, BasicFileAttributes right) {
        if (!left.isRegularFile() || !right.isRegularFile()) return false;
        if (left.size() != right.size()
                || !left.lastModifiedTime().equals(right.lastModifiedTime())
                || !left.creationTime().equals(right.creationTime())) {
            return false;
        }
        Object leftKey = left.fileKey();
        Object rightKey = right.fileKey();
        if (leftKey == null && rightKey == null) return true;
        return Objects.equals(leftKey, rightKey);
    }

    private byte[] readMetadata(Path jar) throws IOException {
        try (JarFile jarFile = new JarFile(jar.toFile(), false)) {
            if (jarFile.size() > MAX_PLUGIN_JAR_ENTRIES) {
                throw new IOException("provider plugin JAR exceeds "
                        + MAX_PLUGIN_JAR_ENTRIES + " entries");
            }
            JarEntry entry = jarFile.getJarEntry(ProviderSdk.METADATA_PATH);
            if (entry == null || entry.isDirectory()) {
                return null;
            }
            long declaredSize = entry.getSize();
            if (declaredSize > MAX_METADATA_BYTES) {
                return new byte[(int) MAX_METADATA_BYTES + 1];
            }
            try (var input = jarFile.getInputStream(entry)) {
                return input.readNBytes((int) MAX_METADATA_BYTES + 1);
            }
        }
    }

    private boolean isJar(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar");
    }

    private ProviderPluginCandidate changedDuringScan(Path jar) {
        return invalid(
                jar,
                "PLUGIN_JAR_CHANGED_DURING_SCAN",
                "Provider plugin JAR changed identity or metadata during discovery",
                Map.of());
    }

    private ProviderPluginCandidate invalid(Path jar, String code, String message, Map<String, String> details) {
        return new ProviderPluginCandidate(
                jar,
                java.util.Optional.empty(),
                ProviderPluginStatus.INVALID,
                List.of(ProviderPluginDiagnostic.error(code, message, details)));
    }

    /**
     * Names the failure without locating it.
     *
     * <p>A filesystem exception's message is often the pathname itself — {@link java.nio.file.AccessDeniedException}
     * reports nothing else — so {@code reason} cannot cross the remote boundary. The exception type survives that
     * boundary and still tells a remote administrator whether the directory was unreadable, missing or malformed.</p>
     */
    private static String failureType(Exception failure) {
        return failure.getClass().getSimpleName();
    }

    @FunctionalInterface
    interface InspectionObserver {
        InspectionObserver NONE = jar -> { };

        void beforeMetadataRead(Path jar) throws IOException;
    }

    private record BoundedJarSelection(List<Path> jars, long totalJars) {
        private BoundedJarSelection {
            jars = List.copyOf(jars);
        }
    }
}
