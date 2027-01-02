package com.morpheus.architecture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The text of a GitHub Actions workflow, cut along its top-level keys and its jobs, for the contracts that read
 * {@code .github/workflows} as text.
 *
 * <p>No YAML parser is a dependency of the suite, and the workflows of this repository are indented by two spaces:
 * a top-level key starts in column zero, a job key in column two, a job's own keys in column four. A job section the
 * cut cannot find is reported by an empty result, which the caller refuses rather than reads as "no job".</p>
 */
public final class WorkflowText {

    private static final Pattern JOB_KEY = Pattern.compile("^ {2}([A-Za-z0-9_-]+):[ \\t]*(?:#.*)?$");

    private WorkflowText() {
    }

    /** The workflow without its comments, in {@code \n} line ends: a mention in a comment configures nothing. */
    public static String executableText(String workflow) {
        return workflow.lines().filter(line -> !line.stripLeading().startsWith("#"))
                .map(line -> line.replaceFirst("(?<!\\s)\\s\\s*+#.*$", ""))
                .collect(Collectors.joining("\n", "", "\n"));
    }

    /** The lines of the top-level {@code concurrency:} block, key included, or an empty string when there is none. */
    public static String concurrencyBlock(String workflow) {
        List<String> lines = lines(workflow);
        StringBuilder block = new StringBuilder();
        boolean inside = false;
        for (String line : lines) {
            if (!inside) {
                inside = line.startsWith("concurrency:");
            } else if (!line.isEmpty() && !Character.isWhitespace(line.charAt(0))) {
                break;
            }
            if (inside) {
                block.append(line).append('\n');
            }
        }
        return block.toString();
    }

    /** The jobs of the {@code jobs:} section by key, each with its lines from the key to the next job. */
    public static Map<String, String> jobs(String workflow) {
        Map<String, StringBuilder> bodies = new LinkedHashMap<>();
        boolean inJobs = false;
        StringBuilder current = null;
        for (String line : lines(workflow)) {
            if (!inJobs) {
                inJobs = line.startsWith("jobs:") && line.substring(5).isBlank();
                continue;
            }
            if (!line.isEmpty() && !Character.isWhitespace(line.charAt(0)) && line.charAt(0) != '#') {
                break;
            }
            Matcher key = JOB_KEY.matcher(line);
            if (key.matches()) {
                current = new StringBuilder();
                bodies.put(key.group(1), current);
            }
            if (current != null) {
                current.append(line).append('\n');
            }
        }
        Map<String, String> jobs = new LinkedHashMap<>();
        bodies.forEach((name, body) -> jobs.put(name, body.toString()));
        return jobs;
    }

    /** True when the job declares {@code timeout-minutes} at its own level, not inside one of its steps. */
    public static boolean declaresItsOwnTimeLimit(String job) {
        return job.lines().anyMatch(line -> line.matches("^ {4}timeout-minutes:\\s*\\S.*"));
    }

    /** True when the job only calls a reusable workflow, where GitHub Actions accepts no {@code timeout-minutes}. */
    public static boolean callsAReusableWorkflow(String job) {
        return job.lines().anyMatch(line -> line.matches("^ {4}uses:\\s*\\S.*"));
    }

    private static List<String> lines(String workflow) {
        return new ArrayList<>(workflow.replace("\r\n", "\n").lines().toList());
    }
}
