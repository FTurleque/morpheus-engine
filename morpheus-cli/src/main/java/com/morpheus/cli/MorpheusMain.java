package com.morpheus.cli;

import com.morpheus.api.AllowedWorkspaceRoots;
import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.api.remote.MorpheusRemoteHttpServer;
import com.morpheus.application.operability.LocalOperationalRuntime;
import com.morpheus.application.operability.OperationalLogFileException;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.cli.command.CliCommandRun;
import com.morpheus.cli.command.CliErrorLine;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.command.CliLayout;
import com.morpheus.cli.command.MorpheusAcceptanceCriteriaCli;
import com.morpheus.cli.command.MorpheusAugmentedContextCli;
import com.morpheus.cli.command.MorpheusChangeCli;
import com.morpheus.cli.command.MorpheusCompositionCli;
import com.morpheus.cli.command.MorpheusConstraintSemanticsCli;
import com.morpheus.cli.command.MorpheusControlledLifecycleCli;
import com.morpheus.cli.command.MorpheusExternalIntegrationCli;
import com.morpheus.cli.command.MorpheusJarvisOrchestrationCli;
import com.morpheus.cli.command.MorpheusPathsCli;
import com.morpheus.cli.command.MorpheusPolicyCli;
import com.morpheus.cli.command.MorpheusPortfolioCli;
import com.morpheus.cli.command.MorpheusProductCli;
import com.morpheus.cli.command.MorpheusProjectCli;
import com.morpheus.cli.command.MorpheusProviderPluginCli;
import com.morpheus.cli.command.MorpheusQualityCli;
import com.morpheus.cli.command.MorpheusQueryCli;
import com.morpheus.cli.command.MorpheusRequirementCli;
import com.morpheus.cli.command.MorpheusServerCli;
import com.morpheus.cli.command.MorpheusSyncStatusCli;
import com.morpheus.cli.launch.ApiLaunchOptions;
import com.morpheus.cli.launch.CliProjectWriteCapabilityResolver;
import com.morpheus.cli.launch.PackagedProviders;
import com.morpheus.cli.launch.McpLaunchOptions;
import com.morpheus.cli.launch.RemoteApiLaunchOptions;
import com.morpheus.cli.launch.RemoteServerPreAuthenticationBounds;
import com.morpheus.integration.minos.MinosIntegrationRuntime;
import com.morpheus.integration.nexus.NexusIntegrationRuntime;
import com.morpheus.mcp.server.MorpheusMcpServer;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/** Official native MORPHEUS launcher for CLI, MCP STDIO and local/remote HTTP API modes. */
public final class MorpheusMain {
    private MorpheusMain() {
    }

    // These System.err references wire the real process stderr into the launcher's own
    // PrintStream-taking methods; a logging framework has no place in the OS entry point.
    @SuppressWarnings("java:S106")
    public static void main(String[] args) {
        refusedOperationalLogMode(System.getenv()).ifPresent(refusal -> {
            System.exit(CliErrorLine.refuse(args, System.err, CliExitCode.USAGE, refusal));
        });
        OperationalRuntime runtime = processRuntime();
        refusedOperationalLogFile(args, System.getenv(), System.getProperties(), runtime::writeLogFileIn)
                .ifPresent(refusal -> {
                    System.exit(CliErrorLine.refuse(args, System.err, CliExitCode.IO_ERROR, refusal));
                });
        int exitCode;
        if (RemoteApiLaunchOptions.isRemoteApiCommand(args)) {
            exitCode = runRemoteApi(runtime, args, System.err, System.getenv(), System.getProperties());
        } else if (ApiLaunchOptions.isApiCommand(args)) {
            exitCode = runApi(runtime, args, System.err, System.getenv(), System.getProperties());
        } else if (McpLaunchOptions.isMcpCommand(args)) {
            exitCode = runMcp(runtime, args, System.err, System.getenv(), System.getProperties());
        } else {
            PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
            PrintStream err = new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8);
            exitCode = run(runtime, args, out, err, System.getenv(), System.getProperties());
        }
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    /**
     * The operational runtime of this process, taken once and handed on by constructor. It is the one the logging
     * binding and every class that is not yet handed a recorder write to, so what the process serves is complete.
     */
    static OperationalRuntime processRuntime() {
        return LocalOperationalRuntime.process();
    }

    /**
     * The refusal of an operational log mode that is none of the accepted ones, if the environment carries one. Read
     * here, before any other class of the product: the operational runtime chooses its sink in a static initializer,
     * where a refusal would surface as an initialization error of whichever class used it first.
     */
    static Optional<String> refusedOperationalLogMode(Map<String, String> environment) {
        try {
            OperationalLogMode.parse(environment.get(OperationalLogMode.ENVIRONMENT_VARIABLE));
            return Optional.empty();
        } catch (IllegalArgumentException refused) {
            return Optional.of(refused.getMessage());
        }
    }

    /**
     * Names the directory of the operational log file when the mode writes one, and returns the refusal if the file
     * cannot be written there. The directory is the one the {@code paths} command prints for the same arguments: the
     * environment, or the {@code logs} directory beside a data directory given on the command line.
     */
    static Optional<String> refusedOperationalLogFile(
            String[] args, Map<String, String> environment, Properties properties, Consumer<Path> logFileIn) {
        if (OperationalLogMode.parse(environment.get(OperationalLogMode.ENVIRONMENT_VARIABLE))
                != OperationalLogMode.FILE) {
            return Optional.empty();
        }
        Path logsDirectory = CliLayout.resolve(
                        dataDirectoryOption(args), Optional.empty(), Optional.empty(), environment, properties)
                .logsDirectory();
        try {
            logFileIn.accept(logsDirectory);
            return Optional.empty();
        } catch (OperationalLogFileException refused) {
            return Optional.of(refused.getMessage());
        }
    }

    /** The value of the first {@code --data-dir}; a value no command would accept is left for that command to refuse. */
    private static Optional<Path> dataDirectoryOption(String[] args) {
        for (int index = 0; index + 1 < args.length; index++) {
            if ("--data-dir".equals(args[index])) {
                try {
                    return Optional.of(Path.of(args[index + 1]));
                } catch (InvalidPathException notAPath) {
                    return Optional.empty();
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Serves the arguments with the first capability class of the table that claims them, in the order of the table,
     * or with {@link MorpheusCli} when none does. MINOS and NEXUS are resolved by the two classes that use them, and
     * only when one of them serves the arguments.
     */
    public static int run(
            OperationalRuntime runtime,
            String[] args,
            PrintStream out,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        Objects.requireNonNull(runtime, "runtime");
        Optional<String> undeclared = CliCommandPaths.refusalOf(args);
        if (undeclared.isPresent()) {
            return CliCommandRun.refuseUndeclared(args, err, undeclared.get());
        }
        List<CliCapability> capabilities = List.of(
                new CliCapability(MorpheusProviderPluginCli::handles,
                        () -> new MorpheusProviderPluginCli(runtime.recorder()).run(args, out, err)),
                new CliCapability(MorpheusProductCli::handles,
                        () -> new MorpheusProductCli(runtime.recorder()).run(args, out, err)),
                new CliCapability(MorpheusServerCli::handles,
                        () -> new MorpheusServerCli(runtime.recorder()).run(args, out, err, environment, properties)),
                new CliCapability(MorpheusPolicyCli::handles,
                        () -> new MorpheusPolicyCli(runtime.recorder()).run(args, out, err, environment, properties)),
                new CliCapability(MorpheusQueryCli::handles,
                        () -> new MorpheusQueryCli(runtime.recorder()).run(args, out, err, environment, properties)),
                new CliCapability(MorpheusPortfolioCli::handles,
                        () -> new MorpheusPortfolioCli(runtime.recorder()).run(args, out, err, environment, properties)),
                new CliCapability(MorpheusCompositionCli::handles,
                        () -> new MorpheusCompositionCli(runtime.recorder(), PackagedProviders.catalog())
                                .run(args, out, err, environment, properties)),
                new CliCapability(MorpheusControlledLifecycleCli::handles,
                        () -> new MorpheusControlledLifecycleCli(runtime.recorder(), PackagedProviders.catalog())
                                .run(args, out, err, environment, properties)),
                new CliCapability(MorpheusConstraintSemanticsCli::handles,
                        () -> new MorpheusConstraintSemanticsCli(runtime.recorder())
                                .run(args, out, err, environment, properties)),
                new CliCapability(MorpheusAcceptanceCriteriaCli::handles,
                        () -> new MorpheusAcceptanceCriteriaCli(runtime.recorder())
                                .run(args, out, err, environment, properties)),
                new CliCapability(MorpheusJarvisOrchestrationCli::handles,
                        () -> new MorpheusJarvisOrchestrationCli(runtime.recorder())
                                .run(args, out, err, environment, properties)),
                new CliCapability(MorpheusAugmentedContextCli::handles, () -> {
                    NexusIntegrationRuntime nexus =
                            NexusIntegrationRuntime.resolve(environment, properties, runtime.recorder());
                    return new MorpheusAugmentedContextCli(runtime.recorder(), nexus, nexus)
                            .run(args, out, err, environment, properties);
                }),
                new CliCapability(MorpheusExternalIntegrationCli::handles, () -> {
                    MinosIntegrationRuntime minos =
                            MinosIntegrationRuntime.resolve(environment, properties, runtime.recorder());
                    return new MorpheusExternalIntegrationCli(runtime.recorder(), minos.resolverRegistry(), minos)
                            .run(args, out, err, environment, properties);
                }),
                new CliCapability(MorpheusQualityCli::handles,
                        () -> new MorpheusQualityCli(runtime.recorder()).run(args, out, err, environment, properties)),
                new CliCapability(MorpheusPathsCli::handles,
                        () -> new MorpheusPathsCli(runtime.recorder()).run(args, out, err, environment, properties)),
                new CliCapability(MorpheusSyncStatusCli::handles,
                        () -> new MorpheusSyncStatusCli(runtime.recorder())
                                .run(args, out, err, environment, properties)),
                new CliCapability(MorpheusChangeCli::handles,
                        () -> new MorpheusChangeCli(runtime.recorder(), PackagedProviders.catalog()).run(args, out, err, environment, properties)),
                new CliCapability(MorpheusRequirementCli::handles,
                        () -> new MorpheusRequirementCli(runtime.recorder())
                                .run(args, out, err, environment, properties)),
                new CliCapability(MorpheusProjectCli::handles,
                        () -> new MorpheusProjectCli(runtime.recorder(), PackagedProviders.catalog()).run(args, out, err, environment, properties)));
        IntSupplier claimant = () -> new MorpheusCli(runtime).run(args, out, err, environment, properties);
        for (CliCapability capability : capabilities) {
            if (capability.claims().test(args)) {
                claimant = capability.runner();
                break;
            }
        }
        return claimant.getAsInt();
    }

    static int runMcp(
            OperationalRuntime runtime,
            String[] args,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        try {
            McpLaunchOptions options = McpLaunchOptions.parse(args, environment, properties);
            MinosIntegrationRuntime minos = MinosIntegrationRuntime.resolve(environment, properties, runtime.recorder());
            NexusIntegrationRuntime nexus = NexusIntegrationRuntime.resolve(environment, properties, runtime.recorder());
            return MorpheusMcpServer.run(
                    options.layout().databasePath(),
                    minos.resolverRegistry(),
                    nexus,
                    new CliProjectWriteCapabilityResolver(options.layout().databasePath(), PackagedProviders.catalog()),
                    runtime.recorder(),
                    PackagedProviders.catalog(),
                    options.toolProfile());
        } catch (IllegalArgumentException failure) {
            return CliErrorLine.refuse(args, err, CliExitCode.USAGE, failure);
        } catch (RuntimeException failure) {
            return CliErrorLine.refuse(
                    args, err, CliExitCode.INTERNAL_ERROR, "MCP startup failed: ", failure);
        }
    }

    static int runApi(
            OperationalRuntime runtime,
            String[] args,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        try {
            ApiLaunchOptions options = ApiLaunchOptions.parse(args, environment, properties);
            MinosIntegrationRuntime minos = MinosIntegrationRuntime.resolve(environment, properties, runtime.recorder());
            NexusIntegrationRuntime nexus = NexusIntegrationRuntime.resolve(environment, properties, runtime.recorder());
            try (MorpheusHttpServer server = MorpheusHttpServer.startForLocalClients(
                    options.layout().databasePath(),
                    options.host(),
                    options.port(),
                    minos.resolverRegistry(),
                    minos,
                    nexus,
                    new CliProjectWriteCapabilityResolver(options.layout().databasePath(), PackagedProviders.catalog()),
                    PackagedProviders.catalog(),
                    options.layout().dataDirectory().resolve(MorpheusHttpServer.LOCAL_CAPABILITY_FILE_NAME),
                    runtime)) {
                err.println("MORPHEUS API listening on " + server.baseUri());
                return waitUntilInterrupted();
            }
        } catch (IllegalArgumentException failure) {
            return CliErrorLine.refuse(args, err, CliExitCode.USAGE, failure);
        } catch (RuntimeException failure) {
            return CliErrorLine.refuse(
                    args, err, CliExitCode.INTERNAL_ERROR, "API startup failed: ", failure);
        }
    }

    static int runRemoteApi(
            OperationalRuntime runtime,
            String[] args,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        try {
            RemoteApiLaunchOptions options = RemoteApiLaunchOptions.parse(args, environment, properties);
            RemoteServerPreAuthenticationBounds.putInPlace(properties, options.maxConcurrentRequests());
            MinosIntegrationRuntime minos = MinosIntegrationRuntime.resolve(environment, properties, runtime.recorder());
            NexusIntegrationRuntime nexus = NexusIntegrationRuntime.resolve(environment, properties, runtime.recorder());
            try (MorpheusRemoteHttpServer server = startRemoteServer(options, minos, nexus, runtime)) {
                err.println("MORPHEUS remote HTTPS API listening on " + server.baseUri());
                return waitUntilInterrupted();
            }
        } catch (IllegalArgumentException failure) {
            return CliErrorLine.refuse(args, err, CliExitCode.USAGE, failure);
        } catch (RuntimeException failure) {
            return CliErrorLine.refuse(
                    args, err, CliExitCode.INTERNAL_ERROR, "remote API startup failed: ", failure);
        }
    }

    /**
     * Starts the remote server and wipes the password buffer the moment it is no longer needed.
     *
     * <p>The buffer exists only across this call: by the time {@code start} returns, the keystore has been read
     * and the {@link javax.net.ssl.SSLContext} holds the key material. Keeping the buffer alongside the running
     * server would have made its lifetime the server's lifetime for no benefit at all.</p>
     */
    private static MorpheusRemoteHttpServer startRemoteServer(
            RemoteApiLaunchOptions options,
            MinosIntegrationRuntime minos,
            NexusIntegrationRuntime nexus,
            OperationalRuntime runtime) {
        char[] keyStorePassword = options.tlsPassword().resolve();
        try {
            return MorpheusRemoteHttpServer.start(
                    options.layout().databasePath(),
                    options.layout().backupsDirectory(),
                    options.providerPluginDirectory(),
                    AllowedWorkspaceRoots.of(options.allowedWorkspaceRoots()),
                    options.host(),
                    options.port(),
                    options.authFile(),
                    options.tlsKeyStore(),
                    keyStorePassword,
                    options.maxConcurrentRequests(),
                    minos.resolverRegistry(),
                    minos,
                    nexus,
                    new CliProjectWriteCapabilityResolver(options.layout().databasePath(), PackagedProviders.catalog()),
                    PackagedProviders.catalog(),
                    runtime);
        } finally {
            Arrays.fill(keyStorePassword, '\0');
        }
    }

    /**
     * A capability class of the dispatch of {@link #run}: whether it claims the arguments, and the run it serves them
     * with. The first one in the order of the table that claims the arguments serves them.
     */
    private record CliCapability(Predicate<String[]> claims, IntSupplier runner) {
    }

    private static int waitUntilInterrupted() {
        try {
            Thread.currentThread().join();
            return CliExitCode.SUCCESS.code();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return CliExitCode.SUCCESS.code();
        }
    }
}
