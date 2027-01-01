package com.morpheus.architecture.m20;

import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.RepositoryTree;
import com.morpheus.cli.command.CliLayout;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductReleaseContractTest {

    @Test
    void currentProductVersionIsTheSameAcrossTheReactor() throws IOException {
        Path root = RepositoryRoot.locate();
        List<Path> poms = RepositoryTree.files(root).stream()
                .filter(path -> path.getFileName().toString().equals("pom.xml"))
                .toList();

        assertEquals(19, poms.size(), "Unexpected Maven reactor POM count");
        for (Path pomPath : poms) {
            String pom = Files.readString(pomPath);
            assertTrue(pom.contains("<version>1.2.6</version>"),
                    () -> "MORPHEUS 1.2.6 version missing from " + root.relativize(pomPath));
            assertFalse(pom.contains("<version>1.2.5</version>"),
                    () -> "Published MORPHEUS 1.2.5 version remains active in " + root.relativize(pomPath));
            assertFalse(pom.contains("<version>1.2.4</version>"),
                    () -> "Published MORPHEUS 1.2.4 version remains active in " + root.relativize(pomPath));
            assertFalse(pom.contains("<version>1.2.1</version>"),
                    () -> "Published MORPHEUS 1.2.1 version remains active in " + root.relativize(pomPath));
            assertFalse(pom.contains("<version>1.2.0</version>"),
                    () -> "Published MORPHEUS 1.2.0 version remains active in " + root.relativize(pomPath));
            assertFalse(pom.contains("<version>1.1.0</version>"),
                    () -> "Stale MORPHEUS 1.1.0 version remains in " + root.relativize(pomPath));
            assertFalse(pom.contains("<version>1.0.0</version>"),
                    () -> "Stale MORPHEUS 1.0.0 version remains active in " + root.relativize(pomPath));
            assertFalse(pom.contains("<version>0.1.0-SNAPSHOT</version>"),
                    () -> "Snapshot version remains in " + root.relativize(pomPath));
        }
    }

    @Test
    void windowsProductionLayoutSeparatesProgramFromPersistentState() {
        Path root = RepositoryRoot.locate().resolve("target/m20-layout-test").toAbsolutePath().normalize();
        Properties windows = properties("Windows 10", root.resolve("home"));
        Path localAppData = root.resolve("LocalAppData");

        CliLayout layout = CliLayout.resolve(
                Optional.empty(), Optional.empty(), Optional.empty(),
                Map.of("LOCALAPPDATA", localAppData.toString()), windows);

        Path persistentRoot = localAppData.resolve("MORPHEUS").toAbsolutePath().normalize();
        assertEquals(persistentRoot.resolve("data"), layout.dataDirectory());
        assertEquals(persistentRoot.resolve("config"), layout.configDirectory());
        assertEquals(persistentRoot.resolve("logs"), layout.logsDirectory());
        assertEquals(persistentRoot.resolve("backups"), layout.backupsDirectory());
        assertEquals(persistentRoot.resolve("data/morpheus.db"), layout.databasePath());

        Path programRoot = localAppData.resolve("Programs/MORPHEUS").toAbsolutePath().normalize();
        assertFalse(layout.dataDirectory().startsWith(programRoot));
    }

    @Test
    void linuxProductionLayoutUsesXdgDataConfigAndStateRoots() {
        Path root = RepositoryRoot.locate().resolve("target/m20-xdg-test").toAbsolutePath().normalize();
        Properties linux = properties("Linux", root.resolve("home"));
        Path data = root.resolve("data");
        Path config = root.resolve("config");
        Path state = root.resolve("state");

        CliLayout layout = CliLayout.resolve(
                Optional.empty(), Optional.empty(), Optional.empty(),
                Map.of(
                        "XDG_DATA_HOME", data.toString(),
                        "XDG_CONFIG_HOME", config.toString(),
                        "XDG_STATE_HOME", state.toString()),
                linux);

        assertEquals(data.resolve("morpheus").toAbsolutePath().normalize(), layout.dataDirectory());
        assertEquals(config.resolve("morpheus").toAbsolutePath().normalize(), layout.configDirectory());
        assertEquals(state.resolve("morpheus/logs").toAbsolutePath().normalize(), layout.logsDirectory());
        assertEquals(state.resolve("morpheus/backups").toAbsolutePath().normalize(), layout.backupsDirectory());
    }

    @Test
    void releaseScriptsEnforcePerUserInstallExactTagChecksumsAndVerifiedToolBootstrap() throws IOException {
        Path root = RepositoryRoot.locate();
        String installer = Files.readString(root.resolve("distribution/windows/MORPHEUS.iss"));
        String windowsRelease = Files.readString(root.resolve("distribution/build-release.ps1"));
        String linuxRelease = Files.readString(root.resolve("distribution/build-release.sh"));
        String installerBuilder = Files.readString(root.resolve("distribution/build-installer.ps1"));
        String bootstrap = Files.readString(root.resolve("distribution/ensure-inno-setup.ps1"));
        String windowsPortable = Files.readString(root.resolve("distribution/build-portable.ps1"));
        String linuxPortable = Files.readString(root.resolve("distribution/build-portable.sh"));
        String cliPom = Files.readString(root.resolve("morpheus-cli/pom.xml"));

        assertTrue(installer.contains("DefaultDirName={localappdata}\\Programs\\MORPHEUS"));
        assertTrue(installer.contains("PrivilegesRequired=lowest"));
        assertTrue(installer.contains("Name: \"addtopath\""));
        assertTrue(installer.replaceAll("\\s+", " ").contains(
                        "Position := Pos(Uppercase(SearchEntry), Uppercase(SearchValue)); if Position = 0 then exit; while Position > 0 do"),
                "an uninstall must not rewrite a user PATH that does not name MORPHEUS");
        // The program payload is activated by PrepareToInstall's transactional engine, not a direct
        // DestDir: "{app}" copy in [Files] -- Inno's automatic per-file uninstall tracking has nothing to
        // remove without an explicit [UninstallDelete]. It names each entry of the program: the only copy of a
        // state can lie beside them.
        assertTrue(installer.contains("[UninstallDelete]"));
        assertFalse(Pattern.compile("(?im)^\\s*Type:\\s*filesandordirs;\\s*Name:\\s*\"\\{app}[\\\\*]*\"").matcher(installer).find(),
                "the uninstaller must not delete the program directory whole: it can hold the only copy of a state");
        assertFalse(Pattern.compile("(?im)^\\s*Type:[^\\r\\n]*\\*(?<!unins000\\.\\*)\"").matcher(installer).find(),
                "a wildcard deletes entries that the program did not place");
        // The whole list: one more line, such as {app}\data, would delete a state.
        assertEquals(List.of(
                        "files; Name: \"{app}\\morpheus.exe\"",
                        "files; Name: \"{app}\\LICENSE\"",
                        "files; Name: \"{app}\\THIRD-PARTY-NOTICES\"",
                        "filesandordirs; Name: \"{app}\\app\"",
                        "filesandordirs; Name: \"{app}\\runtime\"",
                        "filesandordirs; Name: \"{app}\\integration\"",
                        "files; Name: \"{app}\\.morpheus-install.json\"",
                        "files; Name: \"{app}\\.install-journal.json\"",
                        "files; Name: \"{app}\\.install-journal.json.new\"",
                        "filesandordirs; Name: \"{app}\\.install-staging\"",
                        "files; Name: \"{app}\\.install-rollback\\morpheus.exe\"",
                        "files; Name: \"{app}\\.install-rollback\\LICENSE\"",
                        "files; Name: \"{app}\\.install-rollback\\THIRD-PARTY-NOTICES\"",
                        "files; Name: \"{app}\\.install-rollback\\unins000.*\"",
                        "filesandordirs; Name: \"{app}\\.install-rollback\\app\"",
                        "filesandordirs; Name: \"{app}\\.install-rollback\\runtime\"",
                        "filesandordirs; Name: \"{app}\\.install-rollback\\integration\"",
                        "dirifempty; Name: \"{app}\\.install-rollback\"",
                        "dirifempty; Name: \"{app}\""),
                Pattern.compile("(?im)^[ \\t]*+Type:[ \\t]*+((?:[^\\r\\n]*?[^ \\t\\r\\n])??)[ \\t]*+\\r?$")
                        .matcher(installer).results()
                        .map(line -> line.group(1)).toList(),
                "the uninstaller removes the program and nothing else");
        String engine = Files.readString(root.resolve("distribution/windows/update-installation.ps1"));
        Matcher reserved = Pattern.compile("\\$ReservedNames = @\\(([^)]*)\\)").matcher(engine);
        assertTrue(reserved.find(), "the engine declares its reserved names");
        List<String> reservedNames = Pattern.compile("'([^']+)'").matcher(reserved.group(1)).results().map(name -> name.group(1)).toList();
        assertFalse(reservedNames.isEmpty(), "the engine declares its reserved names");
        for (String name : reservedNames) {
            assertTrue(installer.contains("Name: \"{app}\\" + name + "\""), "the uninstaller leaves a name of the engine: " + name);
        }
        assertTrue(installerBuilder.contains("Assert-PayloadMatchesUninstaller -ImageRoot $appImage"),
                "the build compares the payload to the list of the uninstaller");
        assertTrue(installerBuilder.contains("-InstallRoot $ImageRoot -CheckPersistentState"),
                "the build refuses a payload that carries a state");
        assertFalse(installer.contains("DestDir: \"{app}\"; Flags: ignoreversion recursesubdirs createallsubdirs"));
        assertTrue(installer.contains("function PrepareToInstall"));

        assertTrue(windowsRelease.contains("Release build requires a clean Git workspace"));
        assertTrue(windowsRelease.contains("points to $tagSha, but HEAD is $head"));
        assertTrue(windowsRelease.contains("Get-FileHash"));
        assertTrue(windowsRelease.contains("uninstallPreservesPersistentState = $true"));

        assertTrue(linuxRelease.contains("Release build requires a clean Git workspace"));
        assertTrue(linuxRelease.contains("points to $TAG_SHA, but HEAD is $HEAD_SHA"));
        assertTrue(linuxRelease.contains("sha256sum -c"));
        assertTrue(linuxRelease.contains("userJdkRequired"));

        assertTrue(installerBuilder.contains("ensure-inno-setup.ps1"));
        assertFalse(installerBuilder.contains("if ($LASTEXITCODE -ne 0 -or $resolved.Count -eq 0)"),
                "the bootstrap throws on failure and may start no native command: its exit code is undefined in a fresh session");
        assertTrue(bootstrap.contains("$innoVersion = '7.0.2'"));
        assertTrue(bootstrap.contains("$assetName = \"innosetup-$innoVersion-x64.exe\""));
        assertTrue(bootstrap.contains("releases/download/is-7_0_2/$assetName"));
        assertTrue(bootstrap.contains(
                "$expectedInstallerSha256 = '5ad54ca3def786f8f4212552e54cc6d8d61329e2d24a1cfee0571d42c2684ff1'"));
        assertTrue(bootstrap.contains("Get-FileHash -LiteralPath $installer -Algorithm SHA256"));
        assertTrue(bootstrap.contains("Get-AuthenticodeSignature"));
        assertTrue(bootstrap.contains("Pyrsys B\\.V\\."));
        assertTrue(bootstrap.contains("/PORTABLE=1"));
        assertTrue(bootstrap.contains("/CURRENTUSER"));

        assertTrue(cliPom.contains("<artifactId>slf4j-api</artifactId>"));
        assertFalse(cliPom.contains("slf4j-nop"),
                "the product ships one logging binding, its own: a second provider on the class path makes "
                        + "SLF4J pick one of the two, and what the embedded libraries log is lost again");
        assertTrue(windowsPortable.contains("--enable-native-access=ALL-UNNAMED"));
        assertTrue(linuxPortable.contains("--enable-native-access=ALL-UNNAMED"));
    }

    private Properties properties(String osName, Path home) {
        Properties properties = new Properties();
        properties.setProperty("os.name", osName);
        properties.setProperty("user.home", home.toString());
        return properties;
    }
}
