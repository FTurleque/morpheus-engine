package com.morpheus.cli.command;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The options the per-action tables of the adapters declare, readable by the guard of the help. */
public final class DeclaredActionOptions {
    private static final Map<String, Map<String, Set<String>>> ACTION_TABLES = Map.of(
            "MorpheusPolicyCli.ACTION_OPTIONS", MorpheusPolicyCli.ACTION_OPTIONS,
            "MorpheusPortfolioCli.ACTION_OPTIONS", MorpheusPortfolioCli.ACTION_OPTIONS,
            "MorpheusQueryCli.VIEW_ACTION_OPTIONS", MorpheusQueryCli.VIEW_ACTION_OPTIONS,
            "MorpheusQueryCli.EXPORT_ACTION_OPTIONS", MorpheusQueryCli.EXPORT_ACTION_OPTIONS);

    private DeclaredActionOptions() {
    }

    /** The tables read, each as {@code Class.FIELD}. */
    public static Set<String> actionTables() {
        return new TreeSet<>(ACTION_TABLES.keySet());
    }

    /** Written as on a command line, {@code --name}. */
    public static Set<String> all() {
        Set<String> options = new TreeSet<>();
        ACTION_TABLES.values().stream()
                .map(Map::values)
                .flatMap(Collection::stream)
                .flatMap(Set::stream)
                .forEach(name -> options.add("--" + name));
        MorpheusQueryCli.EXECUTE_OPTIONS.forEach(name -> options.add("--" + name));
        return options;
    }
}
