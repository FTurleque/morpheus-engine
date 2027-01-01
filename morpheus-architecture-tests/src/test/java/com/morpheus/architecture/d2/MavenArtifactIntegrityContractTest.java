package com.morpheus.architecture.d2;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.WorkflowText;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every artifact Maven resolves for the build is checked against its published checksum, and the build that signs the
 * provenance of a release does not reuse a repository another run filled.
 *
 * <p>The wrapper verifies the Maven distribution; the resolver then warns on a missing or wrong checksum and goes on.
 * {@code .mvn/maven.config} turns that warning into a failure for every invocation of the wrapper, a developer's and
 * the continuous integration's. A strict checksum is checked when an artifact is downloaded, not when a restored local
 * repository is read, so the release jobs resolve from the remote repository instead of restoring a cache. The rule
 * reads a configuration file and a {@code .yml}, where the text is the only hold.</p>
 *
 * <p>It was planted by deleting {@code .mvn/maven.config}, then by writing the option {@code --lax-checksums} in it:
 * both failed naming the file and {@code --strict-checksums}. Putting {@code cache: maven} back on the setup step of
 * each release job failed naming the job. All passed again once restored.</p>
 *
 * <p>The other workflows share one Maven archive per system. A key is written once, by the first job that ends, so a job
 * that resolves a part of the reactor would leave every later run to download the rest: only the job named for a system
 * saves the archive, and the others restore it read-only.</p>
 */
@CoherenceCheck
class MavenArtifactIntegrityContractTest {
    private static final String STRICT_CHECKSUMS = "--strict-checksums";
    private static final Pattern RUNS_MAVEN = Pattern.compile("mvnw|build-release|validate-m\\d+");
    private static final Pattern RESTORES_THE_LOCAL_REPOSITORY = Pattern.compile(
            "(?m)^\\s*cache:\\s*['\"]?maven['\"]?\\s*$|actions/cache(?:/restore)?@|~/\\.m2");

    /** The one job that saves the Maven archive of a system; macOS has none, its job hides the outcome of its build. */
    private static final List<ArchiveWriter> ARCHIVE_WRITERS = List.of(
            new ArchiveWriter("ubuntu-latest", "ci.yml", "verify"),
            new ArchiveWriter("windows-latest", "ci.yml", "verify"));
    private static final Pattern RESTORES_THE_SHARED_ARCHIVE = Pattern.compile("(?<![\\w-])[\"']?cache[\"']?\\s*:\\s*\\S");
    private static final Pattern RESTORES_IT_READ_ONLY = Pattern.compile("(?m)^\\s*cache-read-only:\\s*['\"]?true['\"]?\\s*$");
    private static final Pattern VERIFIES_THE_WHOLE_REACTOR = Pattern.compile(
            "mvnw(?:\\.cmd)?[^\\n]* clean verify\\b|validate-m(?:21|28)\\.(?:sh|ps1)");
    private static final Pattern RUNNER = Pattern.compile("(?:ubuntu|windows|macos)-[a-z0-9.]+");

    private record ArchiveWriter(String system, String workflow, String job) {
        String place() {
            return workflow + " / " + job;
        }
    }

    @Test
    void everyInvocationOfTheWrapperFailsOnAMissingOrWrongChecksum() throws IOException {
        Path config = RepositoryRoot.locate().resolve(".mvn/maven.config");

        assertTrue(Files.isRegularFile(config), ".mvn/maven.config must exist and carry " + STRICT_CHECKSUMS);
        List<String> options = Files.readAllLines(config).stream().map(String::strip).filter(line -> !line.isEmpty())
                .toList();
        assertTrue(options.contains(STRICT_CHECKSUMS),
                ".mvn/maven.config must carry " + STRICT_CHECKSUMS + " on a line of its own: " + options);
        assertFalse(options.stream().anyMatch(option -> option.equals("--lax-checksums") || option.equals("-c")),
                ".mvn/maven.config must not turn the checksum policy back to a warning: " + options);
    }

    @Test
    void noJobOfTheReleaseWorkflowThatRunsMavenRestoresARepositoryAnotherRunFilled() throws IOException {
        String workflow = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/release.yml"));
        int jobsStart = workflow.indexOf("\njobs:");
        assertTrue(jobsStart > 0, "release.yml must declare its jobs");

        Map<String, String> jobs = jobs(workflow, jobsStart);
        List<String> mavenJobs = new ArrayList<>();
        List<String> offences = new ArrayList<>();
        jobs.forEach((name, body) -> {
            if (!RUNS_MAVEN.matcher(body).find()) {
                return;
            }
            mavenJobs.add(name);
            if (RESTORES_THE_LOCAL_REPOSITORY.matcher(body).find()) {
                offences.add(name);
            }
        });

        assertFalse(mavenJobs.isEmpty(), "no job of release.yml runs Maven: the rule would pass on nothing");
        assertTrue(offences.isEmpty(), () -> "a job of release.yml that runs Maven must resolve every artifact from "
                + "the remote repository, not from a cache another run filled (cache: maven, actions/cache, ~/.m2): "
                + offences);
    }

    /**
     * Intent: the shared Maven archive of a system is saved by the one job that resolves the whole reactor, so a job that
     * resolves less cannot fix its content for every later run. Textual, because the target is a workflow file.
     */
    @Test
    void onlyTheNamedJobOfASystemSavesTheSharedMavenArchive() throws IOException {
        assertEquals(List.of(), archiveViolations(workflows(), ARCHIVE_WRITERS));
    }

    @Test
    void aJobThatBecomesAWriterOrASecondWriterOfASystemIsRefusedByName() throws IOException {
        Map<String, String> workflows = workflows();
        String readOnly = "          cache-read-only: true\n";
        String writer = "ci.yml / verify";
        for (String file : List.of("codeql.yml", "security.yml", "nightly.yml")) {
            WorkflowText.jobs(workflows.get(file)).forEach((name, job) -> {
                if (job.contains(readOnly)) {
                    assertArchiveRefused(file + " / " + name, workflows, file,
                            workflows.get(file).replace(job, job.replace(readOnly, "")));
                    assertArchiveRefused(file + " / " + name, workflows, file,
                            workflows.get(file).replace(job, job.replace("cache-read-only: true", "cache-read-only: false")));
                }
            });
        }
        String ci = workflows.get("ci.yml");
        String verify = WorkflowText.jobs(ci).get("verify");
        assertArchiveRefused(writer + " is named writer for ubuntu-latest and restores it read-only", workflows, "ci.yml",
                ci.replace(verify, verify.replace("          cache: maven\n", "          cache: maven\n" + readOnly)));
        assertArchiveRefused(writer + " must verify the whole reactor", workflows, "ci.yml", ci.replace(verify,
                verify.replaceAll("validate-m2[18]\\.(?:sh|ps1)", "validate-m22.sh").replace("clean verify", "compile")));
        assertArchiveRefused(writer + " can hide a failed build", workflows, "ci.yml",
                ci.replace(verify, verify.replace("    steps:\n", "    continue-on-error: true\n    steps:\n")));
        assertArchiveRefused(writer + " runs on macos-latest", workflows, "ci.yml",
                ci.replace(verify, verify.replace("[ubuntu-latest, windows-latest]",
                        "[ubuntu-latest, windows-latest, macos-latest]")));
        assertArchiveRefused("nightly.yml / pit-mutation saves the local repository through actions/cache", workflows,
                "nightly.yml", workflows.get("nightly.yml").replace("      - name: Mutate the profile's declared scope\n",
                        "      - uses: actions/cache/save@" + "a".repeat(40) + "\n        with:\n          path: ~/.m2\n"
                                + "      - name: Mutate the profile's declared scope\n"));

        List<ArchiveWriter> twoWriters = new ArrayList<>(ARCHIVE_WRITERS);
        twoWriters.add(new ArchiveWriter("ubuntu-latest", "ci.yml", "sonar"));
        assertTrue(archiveViolations(workflows, twoWriters).contains(
                        "ubuntu-latest has several writers of the shared Maven archive: [ci.yml / verify, ci.yml / sonar]"),
                () -> archiveViolations(workflows, twoWriters).toString());
        List<ArchiveWriter> goneWriter = List.of(new ArchiveWriter("ubuntu-latest", "ci.yml", "gone"));
        assertTrue(archiveViolations(workflows, goneWriter).contains(
                        "ci.yml / gone is named writer for ubuntu-latest and restores no archive there"),
                () -> archiveViolations(workflows, goneWriter).toString());
    }

    private static List<String> archiveViolations(Map<String, String> workflows, List<ArchiveWriter> writers) {
        List<String> violations = new ArrayList<>();
        Map<String, List<String>> places = new TreeMap<>();
        writers.forEach(writer -> places.computeIfAbsent(writer.system(), system -> new ArrayList<>()).add(writer.place()));
        places.forEach((system, named) -> {
            if (named.size() > 1) {
                violations.add(system + " has several writers of the shared Maven archive: " + named);
            }
        });

        Map<String, String> restoring = new TreeMap<>();
        workflows.forEach((file, text) -> WorkflowText.jobs(text).forEach((name, job) -> {
            for (String step : job.split("\n      - ")) {
                if (step.contains("uses: actions/setup-java@") && RESTORES_THE_SHARED_ARCHIVE.matcher(step).find()) {
                    restoring.put(file + " / " + name, job);
                    if (writers.stream().noneMatch(writer -> writer.place().equals(file + " / " + name))
                            && !RESTORES_IT_READ_ONLY.matcher(step).find()) {
                        violations.add(file + " / " + name + " can save the shared Maven archive: only " + writers
                                + " may, any other job declares cache-read-only: true");
                    }
                }
                if (step.contains("uses: actions/cache") && !step.contains("uses: actions/cache/restore@")
                        && step.contains(".m2")) {
                    violations.add(file + " / " + name + " saves the local repository through actions/cache");
                }
            }
        }));
        assertFalse(restoring.isEmpty(), "no job restores the shared Maven archive: the rule would pass on nothing");

        for (ArchiveWriter writer : writers) {
            String job = restoring.getOrDefault(writer.place(), "");
            TreeSet<String> systems = new TreeSet<>();
            RUNNER.matcher(job).results().forEach(runner -> systems.add(runner.group()));
            String named = writer.place() + " is named writer for " + writer.system();
            if (!systems.contains(writer.system())) {
                violations.add(named + " and restores no archive there");
                continue;
            }
            if (RESTORES_IT_READ_ONLY.matcher(job).find()) {
                violations.add(named + " and restores it read-only");
            }
            if (!VERIFIES_THE_WHOLE_REACTOR.matcher(job).find()) {
                violations.add(writer.place() + " must verify the whole reactor to save the archive");
            }
            if (job.contains("continue-on-error")) {
                violations.add(writer.place() + " can hide a failed build and save an incomplete archive");
            }
            systems.stream().filter(system -> writers.stream().noneMatch(other -> other.place().equals(writer.place())
                            && other.system().equals(system)))
                    .forEach(system -> violations.add(writer.place() + " runs on " + system + ", for which it is not named"));
        }
        return violations;
    }

    private static void assertArchiveRefused(String named, Map<String, String> workflows, String file, String planted) {
        assertNotEquals(workflows.get(file), planted, () -> "the violation was not planted: " + named);
        Map<String, String> changed = new TreeMap<>(workflows);
        changed.put(file, planted);
        List<String> violations = archiveViolations(changed, ARCHIVE_WRITERS);
        assertTrue(violations.stream().anyMatch(violation -> violation.startsWith(named)),
                () -> "the workflows must be refused for '" + named + "', and gave " + violations);
    }

    private static Map<String, String> workflows() throws IOException {
        Map<String, String> workflows = new TreeMap<>();
        try (Stream<Path> files = Files.list(RepositoryRoot.locate().resolve(".github/workflows"))) {
            for (Path file : files.sorted().toList()) {
                workflows.put(file.getFileName().toString(), WorkflowText.executableText(Files.readString(file)));
            }
        }
        return workflows;
    }

    private static Map<String, String> jobs(String workflow, int jobsStart) {
        Matcher header = Pattern.compile("(?m)^  ([a-z][a-z0-9-]*):\\s*$").matcher(workflow);
        header.region(jobsStart, workflow.length());
        List<String> names = new ArrayList<>();
        List<Integer> headerStarts = new ArrayList<>();
        List<Integer> bodyStarts = new ArrayList<>();
        while (header.find()) {
            names.add(header.group(1));
            headerStarts.add(header.start());
            bodyStarts.add(header.end());
        }
        Map<String, String> jobs = new LinkedHashMap<>();
        for (int index = 0; index < names.size(); index++) {
            int end = index + 1 < names.size() ? headerStarts.get(index + 1) : workflow.length();
            jobs.put(names.get(index), workflow.substring(bodyStarts.get(index), end));
        }
        return jobs;
    }
}
