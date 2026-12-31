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
 * Reads the main sources of {@code morpheus-mcp} and names every one that spells a tool name the module must not
 * declare.
 *
 * <p>{@code EXPLICITLY_NOT_EXPOSED} in the {@code mcp} column of the manifest is true of every server the module can
 * build only if no class of the module declares such a tool, wired or not. The tools the default wiring serves are
 * judged by {@link PublicSurfaceManifestCoversEveryServedToolTest}, which cannot see a tool declared behind a
 * constructor the wiring does not call. The intention here is "this name must not appear in this module", so the check
 * is textual: a tool name is a string, invisible to the bytecode.</p>
 */
final class McpModuleToolNames {

    static final String MODULE_SOURCES = "morpheus-mcp/src/main/java";

    private McpModuleToolNames() {
    }

    /** Refuses the names in the given sources, naming the source and the tool; no source at all is refused too. */
    static void assertNoneNamed(String family, List<String> toolNames, Map<String, String> sourcesByPath) {
        assertFalse(sourcesByPath.isEmpty(), "the scan read no source under " + MODULE_SOURCES);
        List<String> offenders = offenders(toolNames, sourcesByPath);
        assertTrue(offenders.isEmpty(),
                "the MCP module declares no " + family + " tool, wired or not: " + offenders);
    }

    static List<String> offenders(List<String> toolNames, Map<String, String> sourcesByPath) {
        List<String> offenders = new ArrayList<>();
        sourcesByPath.forEach((path, text) -> {
            for (String tool : toolNames) {
                if (text.contains(tool)) {
                    offenders.add(path + " names " + tool);
                }
            }
        });
        return offenders;
    }

    static Map<String, String> sourcesOfTheModule() {
        Path root = RepositoryRoot.locate();
        Map<String, String> found = new TreeMap<>();
        try (Stream<Path> tree = Files.walk(root.resolve(MODULE_SOURCES))) {
            for (Path file : tree.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                found.put(root.relativize(file).toString().replace('\\', '/'), Files.readString(file));
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return found;
    }
}
