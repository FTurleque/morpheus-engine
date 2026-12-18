package com.morpheus.mcp;

import com.morpheus.architecture.RepositoryRoot;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reads the main sources of {@code morpheus-mcp} and names every one that spells the name of a provider-plugin tool.
 *
 * <p>The manifest says {@code EXPLICITLY_NOT_EXPOSED} in the {@code mcp} column of {@code provider.plugins.discover}
 * and {@code provider.plugins.probe}; that cell is true of every server the module can build only if no class of the
 * module declares such a tool, wired or not. The tools the default wiring serves are judged by
 * {@link PublicSurfaceManifestCoversEveryServedToolTest}, which cannot see a tool declared behind a constructor the
 * wiring does not call. The intention here is "this name must not appear in this module", so the check is textual: a
 * tool name is a string, invisible to the bytecode.</p>
 */
public final class ProviderPluginToolDeclarations {

    static final String MODULE_SOURCES = "morpheus-mcp/src/main/java";
    static final List<String> TOOL_NAMES = List.of("discover_provider_plugins", "probe_provider_plugin");

    private ProviderPluginToolDeclarations() {
    }

    /** Refuses a provider-plugin tool name in the main sources of the MCP module, naming the source and the tool. */
    public static void assertNoneDeclared() {
        Path root = RepositoryRoot.locate();
        Map<String, String> sources = sourcesOfTheModule(root);
        assertFalse(sources.isEmpty(), "the scan read no source under " + MODULE_SOURCES);
        List<String> offenders = offenders(sources);
        assertTrue(offenders.isEmpty(),
                "the MCP module declares no provider-plugin tool, wired or not: " + offenders);
    }

    static List<String> offenders(Map<String, String> sourcesByPath) {
        List<String> offenders = new ArrayList<>();
        sourcesByPath.forEach((path, text) -> {
            for (String tool : TOOL_NAMES) {
                if (text.contains(tool)) {
                    offenders.add(path + " names " + tool);
                }
            }
        });
        return offenders;
    }

    static Map<String, String> sourcesOfTheModule(Path root) {
        Path sources = root.resolve(MODULE_SOURCES);
        Map<String, String> found = new TreeMap<>();
        try (Stream<Path> tree = Files.walk(sources)) {
            for (Path file : tree.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                found.put(root.relativize(file).toString().replace('\\', '/'), Files.readString(file));
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return found;
    }
}
