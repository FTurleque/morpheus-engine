package com.morpheus.provider.openspec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The GIVEN, AND, WHEN and THEN steps of one OpenSpec scenario, read once for the current specification and the delta
 * readers: a GIVEN is a precondition, an AND follows the last section opened, and a WHEN or a THEN adds to the action or
 * to the expected outcome, joined by {@code AND}.
 *
 * @param preconditions   the steps before the action, in the order written
 * @param action          the WHEN steps and the AND steps that follow them, empty if there is none
 * @param expectedOutcome the THEN steps and the AND steps that follow them, empty if there is none
 */
record OpenSpecScenarioSteps(List<String> preconditions, String action, String expectedOutcome) {
    static final Pattern STEP = Pattern.compile(
            "^-\\s+\\*\\*(GIVEN|AND|WHEN|THEN)\\*\\*\\s(.+)$",
            Pattern.CASE_INSENSITIVE);

    OpenSpecScenarioSteps {
        preconditions = List.copyOf(preconditions);
    }

    /** The steps of the lines {@code firstLine} (inclusive) to {@code endExclusive} (exclusive), 0-based. */
    static OpenSpecScenarioSteps read(List<String> lines, int firstLine, int endExclusive) {
        List<String> preconditions = new ArrayList<>();
        StringBuilder action = new StringBuilder();
        StringBuilder expectedOutcome = new StringBuilder();
        for (int index = firstLine; index < endExclusive; index++) {
            Matcher step = STEP.matcher(lines.get(index).trim());
            if (!step.matches()) {
                continue;
            }
            String keyword = step.group(1).toUpperCase(Locale.ROOT);
            String text = step.group(2).trim();
            switch (keyword) {
                case "GIVEN" -> preconditions.add(text);
                case "AND" -> {
                    if (action.isEmpty()) {
                        preconditions.add(text);
                    } else if (expectedOutcome.isEmpty()) {
                        append(action, text);
                    } else {
                        append(expectedOutcome, text);
                    }
                }
                case "WHEN" -> append(action, text);
                case "THEN" -> append(expectedOutcome, text);
                default -> throw new IllegalStateException("Unexpected scenario keyword: " + keyword);
            }
        }
        return new OpenSpecScenarioSteps(preconditions, action.toString(), expectedOutcome.toString());
    }

    boolean statesAnActionAndAnOutcome() {
        return !action.isEmpty() && !expectedOutcome.isEmpty();
    }

    private static void append(StringBuilder target, String value) {
        if (!target.isEmpty()) {
            target.append(" AND ");
        }
        target.append(value);
    }
}
