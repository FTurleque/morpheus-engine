package com.morpheus.cli.command;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Shared {@code --json}/{@code --data-dir}/{@code --config-dir}/{@code --db} global-flag parsing.
 *
 * <p>Every CLI adapter recognizes the same four global flags ahead of its own command-specific
 * arguments; this is the single implementation they all delegate to. A layout option given twice is refused
 * ({@link OptionOccurrence}); a repeated {@code --json} changes nothing and is accepted.</p>
 *
 * <p>It is also where a request for the help of a command is recognised: {@code sync --help} is read as
 * {@code help sync} by {@link #command} and by {@link #parse} alike, so no command ever sees the option.</p>
 */
public final class GlobalArgs {
    private static final String HELP = "help";
    private static final String HELP_OPTION = "--help";
    private static final String SHORT_HELP_OPTION = "-h";
    /** The reasoning family answers this form itself, with the grammar of its evidence. */
    private static final List<String> HELP_SERVED_BY_ITS_COMMAND = List.of("reason", HELP_OPTION);

    private GlobalArgs() {
    }

    /**
     * The token that selects a command: the first that is neither a global option nor the value of one, or {@code ""}
     * if there is none. It refuses nothing; {@link #parse} does, once the command is chosen.
     */
    static String command(String[] args) {
        List<String> tokens = commandTokens(args);
        return tokens.isEmpty() ? "" : tokens.getFirst();
    }

    /** Whether the arguments ask for the help, whole or of one command. */
    public static boolean askForHelp(String[] args) {
        return HELP.equals(command(args));
    }

    /**
     * Every token that is neither a global option nor the value of one, in order, refusing nothing; a request for the
     * help of a command is {@code help} and the words of that command.
     */
    static List<String> commandTokens(String[] args) {
        List<String> tokens = new ArrayList<>();
        int index = 0;
        while (index < args.length) {
            String token = args[index];
            index++;
            boolean isValueFlag = isValueFlag(token);
            if (isValueFlag) {
                index++;
            }
            if (!"--json".equals(token) && !isValueFlag) {
                tokens.add(token);
            }
        }
        return helpRequestRead(tokens);
    }

    /**
     * {@code help} and the words before the first option when {@code --help} or {@code -h} follows them, the tokens
     * otherwise. The other options are dropped unread. A {@code -h} right after an option is the value of that option;
     * {@code --help} never is a value, because the parser of the options refuses one that starts with two dashes.
     */
    private static List<String> helpRequestRead(List<String> tokens) {
        List<String> given = tokens.stream().filter(token -> !isLayoutOptionWithAttachedValue(token)).toList();
        List<String> words = given.stream().takeWhile(token -> !token.startsWith("-")).toList();
        if (words.isEmpty() || words.getFirst().equals(HELP) || given.equals(HELP_SERVED_BY_ITS_COMMAND)
                || !helpFollows(given, words.size())) {
            return List.copyOf(tokens);
        }
        List<String> request = new ArrayList<>(List.of(HELP));
        request.addAll(words);
        return List.copyOf(request);
    }

    private static boolean helpFollows(List<String> tokens, int words) {
        for (int index = words; index < tokens.size(); index++) {
            String token = tokens.get(index);
            if (token.equals(HELP_OPTION)
                    || token.equals(SHORT_HELP_OPTION) && !tokens.get(index - 1).startsWith("--")) {
                return true;
            }
        }
        return false;
    }

    /** A layout option written {@code --db=PATH}, the spelling of the launchers and of {@code server}. */
    public static boolean isLayoutOptionWithAttachedValue(String token) {
        return token.startsWith("--data-dir=") || token.startsWith("--config-dir=") || token.startsWith("--db=");
    }

    public static Parsed parse(String[] args) {
        boolean json = false;
        Optional<Path> data = Optional.empty();
        Optional<Path> config = Optional.empty();
        Optional<Path> database = Optional.empty();
        Set<String> given = new HashSet<>();
        List<String> remaining = new ArrayList<>();
        int index = 0;
        while (index < args.length) {
            String token = args[index];
            index++;
            switch (token) {
                case "--json" -> json = true;
                case "--data-dir" -> {
                    data = layoutOption(given, args, index, token);
                    index++;
                }
                case "--config-dir" -> {
                    config = layoutOption(given, args, index, token);
                    index++;
                }
                case "--db" -> {
                    database = layoutOption(given, args, index, token);
                    index++;
                }
                default -> remaining.add(token);
            }
        }
        return new Parsed(json, data, config, database, helpRequestRead(remaining));
    }

    private static Optional<Path> layoutOption(Set<String> given, String[] args, int index, String option) {
        OptionOccurrence.once(given, option);
        return Optional.of(OptionValue.path(option, requireValue(args, index, option)));
    }

    private static boolean isValueFlag(String token) {
        return "--data-dir".equals(token) || "--config-dir".equals(token) || "--db".equals(token);
    }

    private static String requireValue(String[] args, int index, String option) {
        if (index >= args.length || args[index].startsWith("--")) {
            throw new IllegalArgumentException(option + " requires a value");
        }
        return args[index];
    }

    public record Parsed(
            boolean json,
            Optional<Path> dataDirectory,
            Optional<Path> configDirectory,
            Optional<Path> databasePath,
            List<String> remaining) {
    }
}
