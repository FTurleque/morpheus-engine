package com.morpheus.provider.openspec;

import org.junit.jupiter.api.condition.OS;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The links one test creates. {@link #close()} removes each link itself, every one of them even when one resists, before the temporary directories are cleaned:
 * a recursive deletion that walked through a junction would delete what its target holds.
 */
final class TestLinks implements AutoCloseable {
    private final List<Path> links = new ArrayList<>();

    /** A symbolic link, or a junction on a Windows account without the symbolic-link privilege. */
    void link(Path link, Path target) throws Exception {
        try {
            symbolicLink(link, target);
        } catch (UnsupportedOperationException | IOException | SecurityException unavailable) {
            if (!OS.WINDOWS.isCurrentOs()) throw unavailable;
            junction(link, target);
        }
    }

    void symbolicLink(Path link, Path target) throws IOException {
        Files.createSymbolicLink(link, target);
        links.add(link);
    }

    /** A Windows junction, which needs no privilege and which {@link Files#isSymbolicLink} does not report. A test that
     * asks for one declares {@code @EnabledOnOs(OS.WINDOWS)}. */
    void junction(Path link, Path target) throws Exception {
        assertTrue(OS.WINDOWS.isCurrentOs(), "junctions exist on Windows only");
        // Asked by name, the variable is found whatever its case: a build started from Git Bash carries SYSTEMROOT.
        String systemRoot = System.getenv("SystemRoot");
        assertNotNull(systemRoot, "the SystemRoot variable is missing: no junction can be created");
        Path shell = Path.of(systemRoot, "System32", "cmd.exe");
        Process junction = new ProcessBuilder(
                shell.toString(), "/d", "/c", "mklink", "/J", link.toString(), target.toString())
                .redirectErrorStream(true).start();
        String output = new String(junction.getInputStream().readAllBytes());
        assertEquals(0, junction.waitFor(), "mklink /J failed: " + output);
        links.add(link);
    }

    @Override
    public void close() throws IOException {
        IOException first = null;
        for (Path link : links) {
            try {
                Files.delete(link);
            } catch (IOException kept) {
                if (first == null) {
                    first = kept;
                } else {
                    first.addSuppressed(kept);
                }
            }
        }
        links.clear();
        if (first != null) {
            throw first;
        }
    }
}
