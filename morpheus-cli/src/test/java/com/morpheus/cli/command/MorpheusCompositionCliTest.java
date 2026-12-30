package com.morpheus.cli.command;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.provider.SpecificationProvider;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.SourceScanPolicy;
import com.morpheus.cli.MorpheusMain;
import com.morpheus.cli.RepositoryRoot;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusCompositionCliTest {
    @TempDir
    Path tempDirectory;

    @Test
    void syncsTwoRealProvidersAndQueriesPersistedConflicts() {
        Path data = tempDirectory.resolve("composition-data");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, RepositoryRoot.fixture("openspec-basic"));

        Invocation sync = invokeWithData(
                data, "--json", "composition", "sync", "--project", projectId.toString(), "--revision", "m18-test");
        assertEquals(0, sync.exitCode(), sync.stderr());
        assertTrue(sync.stdout().contains("\"primaryProviderId\":\"openspec\""), sync.stdout());
        assertTrue(sync.stdout().contains("\"providerId\":\"structured-markdown\""), sync.stdout());
        assertTrue(sync.stdout().contains("auth-session/session-expiration"), sync.stdout());
        assertTrue(sync.stdout().contains("PRECEDENCE_RECORDED"), sync.stdout());

        Invocation status = invokeWithData(
                data, "--json", "composition", "status", "--project", projectId.toString());
        assertEquals(0, status.exitCode(), status.stderr());
        assertTrue(status.stdout().contains("\"providers\""), status.stdout());
        assertTrue(status.stdout().contains("\"conflicts\""), status.stdout());

        Invocation conflicts = invokeWithData(
                data, "--json", "composition", "conflicts", "--project", projectId.toString());
        assertEquals(0, conflicts.exitCode(), conflicts.stderr());
        assertTrue(conflicts.stdout().contains("\"logicalKey\":\"auth-session/session-expiration\""), conflicts.stdout());
        assertTrue(conflicts.stdout().contains("\"evidenceId\""), conflicts.stdout());
    }

    @Test
    void aCompositionIsFreshAndItsStateCountsTheSourcesOfEveryProviderUnderItsRevision() {
        Path data = tempDirectory.resolve("composition-freshness");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, RepositoryRoot.fixture("openspec-basic"));

        Invocation composed = invokeWithData(
                data, "composition", "sync", "--project", projectId.toString(), "--revision", "C");
        Invocation status = invokeWithData(data, "--json", "sync-status", "--project", projectId.toString());

        assertEquals(0, composed.exitCode(), composed.stderr());
        assertEquals(0, status.exitCode(), status.stderr());
        assertTrue(status.stdout().contains("\"state\":\"FRESH\""), status.stdout());
        assertTrue(status.stdout().contains("\"sourceRevision\":\"C\""), status.stdout());
        assertTrue(status.stdout().contains("\"lastSuccessfulMode\":\"FULL_REBUILD\""), status.stdout());
        assertTrue(status.stdout().contains("\"currentSourceCount\":11"),
                "ten OpenSpec sources and the Markdown one: " + status.stdout());
    }

    @Test
    void aCompositionWithAMalformedChangeIsRefusedAndKeepsTheActiveComposition() throws Exception {
        Path workspace = Files.createDirectories(tempDirectory.resolve("malformed"));
        copy(RepositoryRoot.fixture("openspec-basic"), workspace);
        Path data = tempDirectory.resolve("malformed-data");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, workspace);
        assertEquals(0, invokeWithData(data, "composition", "sync", "--project", projectId.toString()).exitCode());
        Invocation before = invokeWithData(data, "--json", "composition", "status", "--project", projectId.toString());

        Files.write(workspace.resolve("openspec/changes/add-remember-me/specs/auth-session/spec.md"),
                new byte[] {(byte) 0xC3, 0x28});
        Invocation refused = invokeWithData(data, "composition", "sync", "--project", projectId.toString());

        assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("nothing was published: provider openspec did not read "
                        + "REQUIREMENT_DELTAS=FAILED"),
                refused.stderr());
        assertEquals(before,
                invokeWithData(data, "--json", "composition", "status", "--project", projectId.toString()));
    }

    @Test
    void aProviderWhoseConfigurationIsBrokenDoesNotVanishFromTheComposition() throws Exception {
        Path workspace = Files.createDirectories(tempDirectory.resolve("broken-configuration"));
        copy(RepositoryRoot.fixture("openspec-basic"), workspace);
        Path data = tempDirectory.resolve("broken-configuration-data");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, workspace);
        assertEquals(0, invokeWithData(data, "composition", "sync", "--project", projectId.toString()).exitCode());
        Invocation before = invokeWithData(data, "--json", "composition", "status", "--project", projectId.toString());

        Files.writeString(workspace.resolve("openspec/config.yaml"), "context: no schema\n");
        Invocation refused = invokeWithData(data, "composition", "sync", "--project", projectId.toString());

        assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("openspec=INVALID")
                && refused.stderr().contains("OpenSpec config.yaml does not declare a schema"), refused.stderr());
        assertEquals(before,
                invokeWithData(data, "--json", "composition", "status", "--project", projectId.toString()));
    }

    @Test
    void openSpecLeavesTheCompositionOnlyOnceItsDirectoryIsRemoved() throws Exception {
        Path workspace = Files.createDirectories(tempDirectory.resolve("withdrawn"));
        copy(RepositoryRoot.fixture("openspec-basic"), workspace);
        Path data = tempDirectory.resolve("withdrawn-data");
        String projectId = ProjectSpecificationId.generate().toString();
        register(data, ProjectSpecificationId.parse(projectId), workspace);
        assertEquals(0, invokeWithData(data, "composition", "sync", "--project", projectId).exitCode());
        Invocation composition = invokeWithData(data, "--json", "composition", "status", "--project", projectId);
        Path config = workspace.resolve("openspec/config.yaml");

        Files.writeString(config, "schema: another-schema\n");
        Invocation unsupportedSchema = invokeWithData(data, "composition", "sync", "--project", projectId);
        Files.delete(config);
        Invocation withoutConfiguration = invokeWithData(data, "composition", "sync", "--project", projectId);

        assertEquals(CliExitCode.STATE_ERROR.code(), unsupportedSchema.exitCode(), unsupportedSchema.stderr());
        assertTrue(unsupportedSchema.stderr().contains("openspec=UNSUPPORTED")
                && unsupportedSchema.stderr().contains("OpenSpec schema 'another-schema' is not supported"),
                unsupportedSchema.stderr());
        assertEquals(CliExitCode.STATE_ERROR.code(), withoutConfiguration.exitCode(), withoutConfiguration.stderr());
        assertTrue(withoutConfiguration.stderr().contains("is still there: openspec (openspec)"),
                withoutConfiguration.stderr());
        assertEquals(composition, invokeWithData(data, "--json", "composition", "status", "--project", projectId));

        try (Stream<Path> sources = Files.walk(workspace.resolve("openspec"))) {
            for (Path source : sources.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(source);
            }
        }
        Invocation withdrawn = invokeWithData(data, "--json", "composition", "sync", "--project", projectId);

        assertEquals(0, withdrawn.exitCode(), withdrawn.stderr());
        assertTrue(withdrawn.stdout().contains("\"primaryProviderId\":\"structured-markdown\"")
                && !withdrawn.stdout().contains("\"providerId\":\"openspec\""), withdrawn.stdout());
    }

    private static void copy(Path source, Path target) throws IOException {
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path copied = target.resolve(source.relativize(file).toString());
                Files.createDirectories(copied.getParent());
                Files.copy(file, copied);
            }
        }
    }

    @Test
    void aCompositionWhoseSourcesCannotAllBeObservedIsRefusedWithTheReasonTheOperatorNeeds() throws Exception {
        Path workspace = Files.createDirectories(tempDirectory.resolve("unscannable"));
        Files.createDirectories(workspace.resolve("morpheus"));
        Files.copy(RepositoryRoot.fixture("openspec-basic").resolve("morpheus/specification.md"),
                workspace.resolve("morpheus/specification.md"));
        try (RandomAccessFile oversized =
                     new RandomAccessFile(workspace.resolve("morpheus/oversized.bin").toFile(), "rw")) {
            oversized.setLength(SourceScanPolicy.safeDefaults().maxFileBytes() + 1);
        }
        Path data = tempDirectory.resolve("unscannable-data");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, workspace);

        Invocation refused = invokeWithData(data, "composition", "sync", "--project", projectId.toString());
        Invocation status = invokeWithData(data, "--json", "sync-status", "--project", projectId.toString());

        assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("source scan is incomplete: ")
                && refused.stderr().contains("SCAN_LIMIT_EXCEEDED")
                && refused.stderr().contains("oversized.bin"), refused.stderr());
        assertTrue(status.stdout().contains("\"pendingFullRebuildReason\":\"SCAN_INCOMPLETE\""), status.stdout());
        assertEquals(CliExitCode.STATE_ERROR.code(),
                invokeWithData(data, "composition", "status", "--project", projectId.toString()).exitCode());
    }

    /** Only sync reads --revision; status and conflicts used to accept it and ignore it, exit code 0. */
    @Test
    void anOptionTheActionDoesNotReadIsRefusedBeforeTheProjectIsLookedUp() {
        Path data = tempDirectory.resolve("composition-options");
        String projectId = ProjectSpecificationId.generate().toString();

        for (String action : List.of("status", "conflicts")) {
            Invocation refused = invokeWithData(data, "composition", action, "--project", projectId, "--revision", "r1");
            assertEquals(2, refused.exitCode(), refused.stderr());
            assertTrue(refused.stderr().contains("unknown option: --revision"), refused.stderr());
        }
        Invocation misspelledAction = invokeWithData(
                data, "composition", "statsu", "--project", projectId, "--revision", "r1");
        assertEquals(2, misspelledAction.exitCode(), misspelledAction.stderr());
        assertTrue(misspelledAction.stderr().contains("unknown command: composition statsu"), misspelledAction.stderr());
        Invocation withoutIt = invokeWithData(data, "composition", "status", "--project", projectId);
        assertEquals(3, withoutIt.exitCode(), withoutIt.stderr());
        assertTrue(withoutIt.stderr().contains("project not found: " + projectId), withoutIt.stderr());
    }

    /**
     * A workspace that only the structured-markdown provider supports publishes under its registered root.
     *
     * <p>The markdown reader used to publish its specification file as the project root, so the registered
     * workspace root and the published one never matched and every such sync ended on a store collision.</p>
     */
    @Test
    void syncsAMarkdownOnlyWorkspaceUnderItsRegisteredRoot() throws Exception {
        Path workspace = tempDirectory.resolve("markdown-only");
        Path specification = workspace.resolve("morpheus/specification.md");
        Files.createDirectories(specification.getParent());
        Files.copy(RepositoryRoot.fixture("openspec-basic").resolve("morpheus/specification.md"), specification);
        Path data = tempDirectory.resolve("markdown-only-data");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, workspace);

        Invocation sync = invokeWithData(
                data, "--json", "composition", "sync", "--project", projectId.toString());

        assertEquals(0, sync.exitCode(), sync.stderr());
        assertTrue(sync.stdout().contains("\"primaryProviderId\":\"structured-markdown\""), sync.stdout());
        assertFalse(sync.stderr().contains("collision"), sync.stderr());
    }

    /** An empty --revision used to be read as no revision, so sync published a snapshot without one, exit code 0. */
    @Test
    void anEmptyRevisionIsRefusedAndPublishesNothingWhileTheOmittedOneStillSyncs() {
        Path data = tempDirectory.resolve("blank-revision-data");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, RepositoryRoot.fixture("openspec-basic"));
        Invocation before = invokeWithData(data, "--json", "composition", "status", "--project", projectId.toString());

        Invocation refused = invokeWithData(
                data, "--json", "composition", "sync", "--project", projectId.toString(), "--revision", "");
        Invocation after = invokeWithData(data, "--json", "composition", "status", "--project", projectId.toString());

        assertEquals(CliExitCode.USAGE.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("--revision requires a non-blank value"), refused.stderr());
        assertEquals(before, after, "a refused sync must leave the composition state untouched");
        Invocation omitted = invokeWithData(
                data, "--json", "composition", "sync", "--project", projectId.toString());
        assertEquals(0, omitted.exitCode(), omitted.stderr());
    }

    @Test
    void aProjectWhoseDirectoryIsGoneIsRefusedByNameAndKeepsItsComposition() throws Exception {
        Path workspace = Files.createDirectories(tempDirectory.resolve("composed/morpheus")).getParent();
        Files.copy(RepositoryRoot.fixture("openspec-basic").resolve("morpheus/specification.md"),
                workspace.resolve("morpheus/specification.md"));
        Path data = tempDirectory.resolve("gone-directory-data");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, workspace);
        assertEquals(0, invokeWithData(data, "composition", "sync", "--project", projectId.toString()).exitCode());
        Invocation before = invokeWithData(data, "--json", "composition", "status", "--project", projectId.toString());

        Files.move(workspace, tempDirectory.resolve("moved"));
        Invocation refused = invokeWithData(data, "composition", "sync", "--project", projectId.toString());

        assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("project workspace is no longer a directory: " + projectId),
                refused.stderr());
        assertTrue(refused.stderr().contains(SourceLocator.file(workspace.toAbsolutePath().normalize().toString()).value()),
                refused.stderr());
        assertEquals(before,
                invokeWithData(data, "--json", "composition", "status", "--project", projectId.toString()));
    }

    @Test
    void aProjectWhoseRootIsNotLocalIsRefusedByItsSchemeBeforeAnyProviderIsAsked() {
        Path data = tempDirectory.resolve("remote-root-data");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        register(data, projectId, new SourceLocator("git", "somewhere/specs"));
        List<Path> probed = new ArrayList<>();
        ByteArrayOutputStream written = new ByteArrayOutputStream();

        int exitCode;
        try (PrintStream stream = new PrintStream(written, true, StandardCharsets.UTF_8)) {
            exitCode = new MorpheusCompositionCli(OperationalRecorder.noop(), recordingCatalog(probed)).run(
                    new String[] {"--data-dir", data.toString(), "composition", "sync", "--project", projectId.toString()},
                    stream, stream, Map.of(), properties());
        }

        String text = written.toString(StandardCharsets.UTF_8);
        assertEquals(CliExitCode.STATE_ERROR.code(), exitCode, text);
        assertTrue(text.contains("project workspace is not a local directory: " + projectId
                + " is registered with the scheme git"), text);
        assertEquals(List.of(), probed);
    }

    /** The OpenSpec provider, which writes down each root it is asked about. */
    private static PublishableProviderCatalog recordingCatalog(List<Path> probed) {
        SpecificationProvider openSpec = new OpenSpecSpecificationProvider();
        SpecificationProvider recording = new SpecificationProvider() {
            @Override
            public ProviderId id() {
                return openSpec.id();
            }

            @Override
            public String version() {
                return openSpec.version();
            }

            @Override
            public boolean remote() {
                return openSpec.remote();
            }

            @Override
            public ProviderProbeResult probe(Path workspaceRoot) {
                probed.add(workspaceRoot);
                return openSpec.probe(workspaceRoot);
            }
        };
        return new PublishableProviderCatalog(List.of(new PublishableProvider(recording,
                new OpenSpecSpecificationContentReader(), OpenSpecSpecificationProvider.SOURCE_DIRECTORIES, 0)));
    }

    private void register(Path data, ProjectSpecificationId projectId, Path workspace) {
        register(data, projectId, SourceLocator.file(workspace.toAbsolutePath().normalize().toString()));
    }

    private void register(Path data, ProjectSpecificationId projectId, SourceLocator root) {
        CliLayout layout = CliLayout.resolve(
                Optional.of(data), Optional.empty(), Optional.empty(), Map.of(), properties());
        try (CliRuntime runtime = CliRuntime.recovering(layout.databasePath(), OperationalRecorder.noop())) {
            runtime.snapshots().putProject(new ProjectStoreEntry(projectId, root, new ProviderId("openspec")));
        }
    }

    private Invocation invokeWithData(Path data, String... command) {
        String[] args = new String[command.length + 2];
        args[0] = "--data-dir";
        args[1] = data.toString();
        System.arraycopy(command, 0, args, 2, command.length);
        return invoke(args);
    }

    private Invocation invoke(String... args) {
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8)) {
            int exitCode = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), args, out, err, Map.of(), properties());
            return new Invocation(
                    exitCode,
                    outBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"),
                    errBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"));
        }
    }

    private Properties properties() {
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name", "Windows"));
        properties.setProperty("user.home", tempDirectory.resolve("home").toString());
        return properties;
    }

    private record Invocation(int exitCode, String stdout, String stderr) {
    }
}
