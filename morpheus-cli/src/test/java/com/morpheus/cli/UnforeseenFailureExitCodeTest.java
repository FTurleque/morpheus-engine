package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.cli.command.CliExitCode;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * A failure no command foresees answers the internal error code and is counted, whichever family the command belongs
 * to.
 *
 * <p>The failure is injected through the system properties every family receives: reading the home directory, which
 * the layout of the data directory resolves before anything else, raises a runtime failure that no refusal of any
 * family names. Thirteen families once answered such a failure with the state error code, which the published table
 * keeps for an incompatible state.</p>
 *
 * <p>{@code product-info}, {@code provider-plugins} and {@code reason} take no properties and no environment, so
 * they offer no such point; their final {@code catch} is held by the classification test of {@code CliCommandRun} and
 * by the textual rule that refuses an exit code written in a final {@code catch (RuntimeException)}.</p>
 */
class UnforeseenFailureExitCodeTest {
    private static final String DEFECT = "injected defect";
    private static final String COUNTER = "failure.suppressed.cli-internal-error";

    private final AtomicInteger cases = new AtomicInteger();

    @TempDir
    Path temp;

    private static Map<String, List<String>> families() {
        Map<String, List<String>> families = new LinkedHashMap<>();
        families.put("MorpheusAcceptanceCriteriaCli", List.of("acceptance-criteria", "list"));
        families.put("MorpheusAugmentedContextCli", List.of("nexus-status"));
        families.put("MorpheusCompositionCli", List.of("composition", "status"));
        families.put("MorpheusConstraintSemanticsCli", List.of("constraints", "evaluate"));
        families.put("MorpheusControlledLifecycleCli", List.of("lifecycle", "apply"));
        families.put("MorpheusExternalIntegrationCli", List.of("minos-status"));
        families.put("MorpheusJarvisOrchestrationCli", List.of("change-orchestration", "state"));
        families.put("MorpheusPolicyCli", List.of("policy", "pack", "list"));
        families.put("MorpheusPortfolioCli", List.of("portfolio", "list"));
        families.put("MorpheusQueryCli", List.of("query", "execute"));
        families.put("MorpheusServerCli", List.of("server", "identity", "list"));
        families.put("MorpheusChangeCli", List.of("changes", "list"));
        families.put("MorpheusPathsCli", List.of("paths"));
        families.put("MorpheusProjectCli", List.of("projects", "list"));
        families.put("MorpheusQualityCli", List.of("quality"));
        families.put("MorpheusRequirementCli", List.of("requirements", "find"));
        families.put("MorpheusSyncStatusCli", List.of("sync-status"));
        families.put("MorpheusCli", List.of("help"));
        return families;
    }

    @TestFactory
    Stream<DynamicTest> everyFamilyAnswersAnUnforeseenFailureWithTheInternalCodeAndCountsIt() {
        List<DynamicTest> tests = new ArrayList<>();
        families().forEach((family, words) -> {
            tests.add(DynamicTest.dynamicTest(family + " / text", () -> assertInternalError(family, words, false)));
            tests.add(DynamicTest.dynamicTest(family + " / json", () -> assertInternalError(family, words, true)));
        });
        return GeneratedCases.nonEmpty("everyFamilyAnswersAnUnforeseenFailureWithTheInternalCodeAndCountsIt",
                tests.stream());
    }

    private void assertInternalError(String family, List<String> words, boolean json) {
        List<String> args = new ArrayList<>();
        if (json) {
            args.add("--json");
        }
        args.add("--data-dir");
        args.add(temp.resolve("case-" + cases.incrementAndGet()).toString());
        args.addAll(words);
        OperationalRuntime runtime = OperationalRuntime.of(OperationalLogMode.OFF);
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int exit;
        try (PrintStream out = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            exit = MorpheusMain.run(runtime, args.toArray(String[]::new), out, err, Map.of(), new FailingHome());
        }
        String line = errors.toString(StandardCharsets.UTF_8).strip();

        assertEquals(CliExitCode.INTERNAL_ERROR.code(), exit, family + ": " + line);
        assertEquals(json
                        ? "{\"exitCode\":10,\"code\":\"INTERNAL_ERROR\",\"message\":\"" + DEFECT + "\"}"
                        : "MORPHEUS error [10]: " + DEFECT,
                line, family);
        assertEquals(1L, runtime.recorder().metrics().snapshot().counters().get(COUNTER), family);
    }

    @TestFactory
    Stream<DynamicTest> aRefusalOfAnotherCodeIsNotCountedOnAnyFamilyThatTakesOptions() {
        List<DynamicTest> tests = new ArrayList<>();
        families().forEach((family, words) -> {
            if (!"MorpheusCli".equals(family)) {
                tests.add(DynamicTest.dynamicTest(family, () -> assertUsageRefusalIsNotCounted(family, words)));
            }
        });
        return GeneratedCases.nonEmpty("aRefusalOfAnotherCodeIsNotCountedOnAnyFamilyThatTakesOptions", tests.stream());
    }

    private void assertUsageRefusalIsNotCounted(String family, List<String> words) {
        List<String> args = new ArrayList<>(List.of("--data-dir", temp.resolve("usage-" + cases.incrementAndGet()).toString()));
        args.addAll(words);
        args.add("--bogus");
        OperationalRuntime runtime = OperationalRuntime.of(OperationalLogMode.OFF);
        int exit;
        try (PrintStream out = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8)) {
            exit = MorpheusMain.run(runtime, args.toArray(String[]::new), out, err, Map.of(), homeProperties());
        }

        assertEquals(CliExitCode.USAGE.code(), exit, family);
        assertNull(runtime.recorder().metrics().snapshot().counters().get(COUNTER), family);
    }

    private Properties homeProperties() {
        Properties properties = new Properties();
        properties.setProperty("os.name", "Linux");
        properties.setProperty("user.home", temp.resolve("home").toString());
        return properties;
    }

    /** System properties whose home directory cannot be read: the failure a layout resolution does not foresee. */
    private static final class FailingHome extends Properties {
        private static final long serialVersionUID = 1L;

        @Override
        public String getProperty(String key) {
            if ("user.home".equals(key)) {
                throw new ArithmeticException(DEFECT);
            }
            return super.getProperty(key);
        }

        @Override
        public String getProperty(String key, String defaultValue) {
            String value = getProperty(key);
            return value == null ? defaultValue : value;
        }
    }
}
