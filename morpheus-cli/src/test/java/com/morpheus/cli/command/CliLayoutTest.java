package com.morpheus.cli.command;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The Windows installer writes both variables so that a terminal opens the database of the chosen directories. */
class CliLayoutTest {

    @TempDir
    Path directory;

    @Test
    void theDataAndConfigurationVariablesDecideWhatATerminalOpens() {
        Path data = directory.resolve("donnees");
        Path config = directory.resolve("config");

        CliLayout layout = resolve(Map.of("MORPHEUS_DATA_DIR", data.toString(), "MORPHEUS_CONFIG_DIR", config.toString()));

        assertEquals(new CliLayout(data, config, data.resolve("logs"), data.resolve("backups"), data.resolve("morpheus.db")), layout);
    }

    @Test
    void theDataVariableAloneHoldsTheConfigurationToo() {
        Path data = directory.resolve("donnees");

        CliLayout layout = resolve(Map.of("MORPHEUS_DATA_DIR", data.toString(), "MORPHEUS_CONFIG_DIR", " "));

        assertEquals(data.resolve("config"), layout.configDirectory());
        assertEquals(data.resolve("morpheus.db"), layout.databasePath());
    }

    @Test
    void theDatabaseVariableWinsOverTheDataVariable() {
        Path database = directory.resolve("other.db");

        CliLayout layout = resolve(Map.of(
                "MORPHEUS_DATA_DIR", directory.resolve("donnees").toString(), "MORPHEUS_DB", database.toString()));

        assertEquals(database, layout.databasePath());
    }

    private CliLayout resolve(Map<String, String> environment) {
        Properties properties = new Properties();
        properties.setProperty("user.home", directory.resolve("home").toString());
        properties.setProperty("os.name", "Windows 11");
        return CliLayout.resolve(Optional.empty(), Optional.empty(), Optional.empty(), environment, properties);
    }
}
