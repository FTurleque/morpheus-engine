package com.morpheus.sdk.provider.host;

import com.morpheus.application.operability.OperationalRecorder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The worker stages its copy of the plugin in the temporary directory of MORPHEUS. On Linux the JVM reads no environment
 * variable for it, so the command is what carries it. The directory has a space in its name and ends with a separator, as
 * the one Windows gives does, and a real child JVM reads it back.
 */
@Isolated
class ProviderPluginProbeTemporaryDirectoryTest {
    @TempDir
    Path directory;

    @Test
    void theWorkerReceivesTheTemporaryDirectoryOfMorpheus() throws Exception {
        String temporaryDirectory = Files.createDirectory(directory.resolve("reserved for morpheus")) + File.separator;

        List<String> command = commandUnder(temporaryDirectory);

        List<String> options = command.subList(0, command.indexOf(ProviderPluginProbeWorker.class.getName()));
        assertTrue(options.contains("-Djava.io.tmpdir=" + temporaryDirectory), options.toString());
        String settings = settingsOfAChildUnder(options);
        assertTrue(settings.lines().anyMatch(line -> line.strip().equals("java.io.tmpdir = " + temporaryDirectory)),
                settings);
    }

    private List<String> commandUnder(String temporaryDirectory) {
        ProviderPluginCandidate candidate = new ProviderPluginCandidate(
                Path.of("plugin.jar"), Optional.empty(), ProviderPluginStatus.INVALID, List.of());
        String configured = System.getProperty("java.io.tmpdir");
        System.setProperty("java.io.tmpdir", temporaryDirectory);
        try {
            return new ProviderPluginProbeProcess(OperationalRecorder.noop())
                    .command(candidate, directory, "0".repeat(64), directory.resolve("result"));
        } finally {
            System.setProperty("java.io.tmpdir", configured);
        }
    }

    /** The output goes to a file: reading the stream of a child that hangs would wait without limit. */
    private String settingsOfAChildUnder(List<String> options) throws Exception {
        List<String> command = new ArrayList<>(options);
        command.addAll(List.of("-XshowSettings:properties", "-version"));
        Path written = directory.resolve("settings.txt");
        Process child = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(written.toFile())
                .start();
        try {
            assertTrue(child.waitFor(30, TimeUnit.SECONDS), "the child JVM must exit");
        } finally {
            child.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
        }
        return Files.readString(written);
    }
}
