package com.morpheus.architecture.d2;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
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
 */
@CoherenceCheck
class MavenArtifactIntegrityContractTest {
    private static final String STRICT_CHECKSUMS = "--strict-checksums";
    private static final Pattern RUNS_MAVEN = Pattern.compile("mvnw|build-release|validate-m\\d+");
    private static final Pattern RESTORES_THE_LOCAL_REPOSITORY = Pattern.compile(
            "(?m)^\\s*cache:\\s*['\"]?maven['\"]?\\s*$|actions/cache(?:/restore)?@|~/\\.m2");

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
