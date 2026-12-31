package com.morpheus.architecture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps every installer and distribution archive an active page of {@code docs/user/} names at the version the root
 * POM declares: a name a reader goes and downloads must exist.
 *
 * <p>The check is textual because Markdown offers no other hold, and it reads file names only. A version written in
 * prose may be a fact about a past release and stays as written; a name whose version is a placeholder
 * ({@code <version>}, {@code *}) states no version and cannot go stale.</p>
 *
 * <p>The upgrade guides and the release notes are dated records, exempt by their file name and never by a marker in
 * the page, so that a page cannot exempt itself.</p>
 */
class UserGuideInstallerNamesTest {
    private static final Pattern ASSET_NAME = Pattern.compile(
            "(?i)\\bmorpheus-([^\\s`/\\\\<>*]+?)-(?:windows-x64-setup\\.exe|windows-x64\\.zip|linux-x64\\.tar\\.gz)");
    private static final String RELEASE_NOTES_DIRECTORY = "release-notes";
    private static final String EMPTY_SCAN = "no active page of docs/user/ names an installer or a distribution "
            + "archive; the check must not pass on an empty set";

    @Test
    void everyInstallerNameOfAnActiveUserPageCarriesTheRootPomVersion() throws IOException {
        requireCurrentInstallerNames(RepositoryRoot.locate());
    }

    @Test
    void everyExemptionByNameStillDesignatesAPage() throws IOException {
        Path root = RepositoryRoot.locate();
        List<Path> pages = UserDocumentationSpeaksOfTheInstalledProductTest.activePages(root);

        assertTrue(pages.stream().anyMatch(UserGuideInstallerNamesTest::isUpgradeGuide),
                "no upgrade guide is left under docs/user/; remove the exemption");
        assertTrue(pages.stream().anyMatch(UserGuideInstallerNamesTest::isReleaseNote),
                "no release note is left under docs/user/release-notes/; remove the exemption");
    }

    @Test
    void aGuideAtTheRootPomVersionIsAccepted(@TempDir Path root) throws IOException {
        declareVersion(root, "2.3.4");
        write(root, "docs/user/QUICKSTART.md", """
                MORPHEUS-2.3.4-windows-x64-setup.exe
                sha256sum -c morpheus-2.3.4-linux-x64.tar.gz.sha256
                Jusqu'à 1.0.0, l'absence valait `false`.
                """);

        assertDoesNotThrow(() -> requireCurrentInstallerNames(root));
    }

    @Test
    void aGuideLeftAtAPastVersionIsRefusedWithItsPageLineAndVersion(@TempDir Path root) throws IOException {
        declareVersion(root, "2.3.4");
        write(root, "docs/user/INSTALLATION.md", "morpheus-2.3.4-windows-x64.zip\n");
        write(root, "docs/user/QUICKSTART.md", """
                # Démarrage

                MORPHEUS-1.0.0-windows-x64-setup.exe
                Après extraction de `morpheus-1.1.0-windows-x64.zip`, ou de `morpheus-2.3.4-SNAPSHOT-linux-x64.tar.gz` :
                """);

        AssertionError refusal = assertThrows(AssertionError.class, () -> requireCurrentInstallerNames(root));

        assertTrue(refusal.getMessage().contains("docs/user/QUICKSTART.md:3 names 1.0.0"), refusal::getMessage);
        assertTrue(refusal.getMessage().contains("docs/user/QUICKSTART.md:4 names 1.1.0"), refusal::getMessage);
        assertTrue(refusal.getMessage().contains("docs/user/QUICKSTART.md:4 names 2.3.4-SNAPSHOT"),
                refusal::getMessage);
        assertTrue(refusal.getMessage().contains("the root POM declares 2.3.4"), refusal::getMessage);
        assertFalse(refusal.getMessage().contains("INSTALLATION.md"), refusal::getMessage);
    }

    @Test
    void anUpgradeGuideAndAReleaseNoteKeepTheNamesOfTheirRelease(@TempDir Path root) throws IOException {
        declareVersion(root, "2.3.4");
        write(root, "docs/user/INSTALLATION.md", "morpheus-2.3.4-windows-x64.zip\n");
        write(root, "docs/user/UPGRADE_1_1.md", "morpheus-1.1.0-windows-x64.zip\n");
        write(root, "docs/user/release-notes/RELEASE_NOTES_1.9.0.md", "MORPHEUS-1.9.0-windows-x64-setup.exe\n");

        assertDoesNotThrow(() -> requireCurrentInstallerNames(root));

        write(root, "docs/user/RELEASE_NOTES_1.9.0.md", "MORPHEUS-1.9.0-windows-x64-setup.exe\n");
        AssertionError refusal = assertThrows(AssertionError.class, () -> requireCurrentInstallerNames(root));
        assertTrue(refusal.getMessage().contains("docs/user/RELEASE_NOTES_1.9.0.md:1 names 1.9.0"),
                refusal::getMessage);
    }

    @Test
    void pagesThatNameNoVersionedInstallerAreRefusedAsAnEmptyScan(@TempDir Path root) throws IOException {
        declareVersion(root, "2.3.4");
        write(root, "docs/user/UPGRADE_1_1.md", "morpheus-1.1.0-windows-x64.zip\n");
        write(root, "docs/user/INSTALLATION.md", """
                gh attestation verify .\\MORPHEUS-<version>-windows-x64-setup.exe
                Get-Item morpheus-*-windows-x64.zip
                """);

        AssertionError refusal = assertThrows(AssertionError.class, () -> requireCurrentInstallerNames(root));

        assertTrue(refusal.getMessage().startsWith(EMPTY_SCAN), refusal::getMessage);
    }

    private static void requireCurrentInstallerNames(Path root) throws IOException {
        String current = ReleasedSchemaLevelsDeclarationTest.productVersion(root);
        List<String> stale = new ArrayList<>();
        int read = 0;
        for (Path page : undatedPages(root)) {
            List<String> lines = Files.readAllLines(page);
            for (int index = 0; index < lines.size(); index++) {
                Matcher name = ASSET_NAME.matcher(lines.get(index));
                while (name.find()) {
                    read++;
                    if (!name.group(1).equals(current)) {
                        stale.add(UserDocumentationSpeaksOfTheInstalledProductTest.relative(root, page) + ":"
                                + (index + 1) + " names " + name.group(1) + " (" + name.group() + ")");
                    }
                }
            }
        }
        assertTrue(read > 0, EMPTY_SCAN);
        assertTrue(stale.isEmpty(), () -> "the root POM declares " + current + "; bring these names to it:\n"
                + String.join("\n", stale));
    }

    static List<Path> undatedPages(Path root) throws IOException {
        return UserDocumentationSpeaksOfTheInstalledProductTest.activePages(root).stream()
                .filter(page -> !isUpgradeGuide(page) && !isReleaseNote(page))
                .toList();
    }

    private static boolean isUpgradeGuide(Path page) {
        return UpgradeGuideCoherenceTest.GUIDE_NAME.matcher(page.getFileName().toString()).matches();
    }

    private static boolean isReleaseNote(Path page) {
        return page.getParent().endsWith(RELEASE_NOTES_DIRECTORY)
                && ReleasedSchemaLevelsDeclarationTest.NOTES_NAME.matcher(page.getFileName().toString()).matches();
    }

    private static void declareVersion(Path root, String version) throws IOException {
        write(root, "pom.xml", """
                <project>
                    <artifactId>morpheus-engine</artifactId>
                    <version>%s</version>
                </project>
                """.formatted(version));
    }

    private static void write(Path root, String path, String content) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
