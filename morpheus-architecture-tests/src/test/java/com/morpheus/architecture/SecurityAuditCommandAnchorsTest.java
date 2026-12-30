package com.morpheus.architecture;

import com.morpheus.architecture.MarkdownTables.Row;
import com.morpheus.architecture.MarkdownTables.Table;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every string that {@code .claude/commands/security-audit.md} expects of a file, or bans from it, is judged against
 * that file.
 *
 * <p>The command writes one string per table row: the file, whether the string is expected or banned, the string. A
 * file is a name, looked up among the main sources of the modules, or a path from the repository root. The file is
 * found before the string is read: a ban on a file that is gone would otherwise hold for ever. Every table of the
 * command has this shape and every audited section has a table, so neither a renamed column, nor a blank line in a
 * table, nor a table taken out of a section removes a string from the check in silence.</p>
 *
 * <p>Intent: a failure of the audit designates a real gap, never a string that followed an extraction - the target is
 * a Markdown page and literals, so text. A string found only in a comment counts as present.</p>
 *
 * <p>Planted violation, 30/12/2026: the row of {@code TOKEN_BYTES = 32} put back on
 * {@code MorpheusRemoteIdentityFile.java} failed {@link #everyStringTheCommandStatesIsTrueOfItsFile} naming the line,
 * the file and the string; reverted.</p>
 */
class SecurityAuditCommandAnchorsTest {
    private static final String COMMAND = ".claude/commands/security-audit.md";
    private static final List<String> HEADER = List.of("Fichier", "Attente", "Chaîne");
    private static final String EXPECTED = "attendue";
    private static final String BANNED = "interdite";
    private static final Pattern CODE_SPAN = Pattern.compile("`([^`]+)`");
    private static final Pattern SECTION = Pattern.compile("## (\\d{1,2})\\. ");
    private static final String MAIN_SOURCES = "/src/main/";

    private static final String CREDENTIALS = "morpheus-api/src/main/java/remote/Credentials.java";
    private static final String SERVER = "morpheus-api/src/main/java/remote/Server.java";
    /** The numbered sections whose strings the check judges; those that follow are read by hand. */
    private static final List<Integer> AUDITED_SECTIONS = List.of(1, 2, 3, 4, 5);
    private static final String TABLE = "| Fichier | Attente | Chaîne |\n|---|---|---|\n";
    private static final String EXPECTED_ROW = "| `Credentials.java` | attendue | `TOKEN_BYTES = 32` |\n";
    private static final String BANNED_ROW = "| `Server.java` | interdite | `Access-Control-Allow-Origin` |\n";
    private static final String CONFORMING = EXPECTED_ROW + BANNED_ROW;

    @TempDir
    private Path repository;

    @Test
    void everyStringTheCommandStatesIsTrueOfItsFile() throws IOException {
        requireTrueAnchors(RepositoryRoot.locate());
    }

    @Test
    void aStringThatFollowedAnExtractionIsRefusedWithItsLineItsFileAndTheString() throws IOException {
        plant(CONFORMING + "| `Server.java` | attendue | `TOKEN_BYTES = 32` |\n");

        assertEquals(List.of("line 9: Server.java does not contain `TOKEN_BYTES = 32`, which the command expects of it"),
                refusals());
    }

    @Test
    void aBannedStringThatAppearsIsRefusedWithItsLineItsFileAndTheString() throws IOException {
        plant(CONFORMING);
        write(SERVER, "headers.set(\"Access-Control-Allow-Origin\", \"*\");");

        assertEquals(List.of("line 8: Server.java contains `Access-Control-Allow-Origin`, which the command bans from it"),
                refusals());
    }

    @Test
    void aFileThatIsGoneIsRefusedForAnExpectedAndForABannedString() throws IOException {
        plant(CONFORMING + """
                | `Gone.java` | attendue | `PKCS12` |
                | `Gone.java` | interdite | `Access-Control-Allow-Origin` |
                | `morpheus-cli/pom.xml` | interdite | `morpheus-provider-reference` |
                """);

        assertEquals(List.of("line 9: Gone.java names no file", "line 10: Gone.java names no file",
                "line 11: morpheus-cli/pom.xml names no file"), refusals());
    }

    @Test
    void aNameTwoMainSourcesCarryIsRefusedWhileATestSourceOfThatNameIsNotRead() throws IOException {
        plant(CONFORMING);
        write("morpheus-api/src/test/java/remote/Server.java", "Access-Control-Allow-Origin");
        assertDoesNotThrow(() -> requireTrueAnchors(repository));

        String twin = "morpheus-cli/src/main/java/Server.java";
        write(twin, "class Server {}");
        assertEquals(List.of("line 8: Server.java names several files: [" + SERVER + ", " + twin + "]"), refusals());
    }

    @Test
    void aPathFromTheRootAndAStringThatHoldsAPipeAreRead() throws IOException {
        write("morpheus-cli/pom.xml", "<artifactId>morpheus-cli</artifactId>");
        plant(CONFORMING + """
                | `morpheus-cli/pom.xml` | interdite | `morpheus-provider-reference` |
                | `Server.java` | interdite | `token + "\\|"` |
                """);
        write(SERVER, "return token + \"|\" + role;");

        assertEquals(List.of("line 10: Server.java contains `token + \"|\"`, which the command bans from it"), refusals());
    }

    @Test
    void aRowOrATableOfAnotherShapeIsRefusedInsteadOfSkipped() throws IOException {
        plant(CONFORMING + """
                | Server.java | attendue | `HttpsServer` |
                | `Server.java` | souhaitée | `HttpsServer` |
                | `Server.java` | attendue |

                | Classe | Attente | Chaîne |
                |---|---|---|
                | `Server.java` | attendue | `HttpsServer` |
                """);

        String shape = " is not | `file` | attendue or interdite | `string` |";
        assertEquals(List.of("line 9:" + shape, "line 10:" + shape, "line 11:" + shape,
                "line 13: a table of the command has the columns " + HEADER), refusals());
    }

    @Test
    void aRowCutFromItsTableByABlankLineIsRefusedInsteadOfReadAsAHeader() throws IOException {
        plant(CONFORMING + "\n| `Server.java` | attendue | `TOKEN_BYTES = 32` |\n");

        assertEquals(List.of("line 10: a table of the command has the columns " + HEADER), refusals());
    }

    @Test
    void anAuditedSectionThatLostItsTableIsRefusedWhileTheOthersKeepTheirs() throws IOException {
        plant(CONFORMING);
        String command = Files.readString(repository.resolve(COMMAND));
        write(COMMAND, command.replace("## 3. Section\n\n" + TABLE + EXPECTED_ROW, "## 3. Section\n\n" + EXPECTED_ROW
                .replace("| ", "- ")));
        assertEquals(List.of("section 3 states no string in a table"), refusals());

        write(COMMAND, command.replace("## 3. Section\n\n" + TABLE + EXPECTED_ROW, "## 3. Section\n\n" + TABLE));
        assertEquals(List.of("section 3 states no string in a table"), refusals(), "a header without a row is empty");

        write(COMMAND, "`Credentials.java` doit contenir `TOKEN_BYTES = 32`.\n");
        assertEquals(AUDITED_SECTIONS.stream().map(section -> "section " + section + " states no string in a table")
                .toList(), refusals());
    }

    @Test
    void aCommandThatExpectsOrBansNothingFailsInsteadOfPassing() throws IOException {
        for (String row : List.of(EXPECTED_ROW, BANNED_ROW)) {
            plant(row, row);
            assertEquals(List.of(), refusals());
            AssertionError refusal = assertThrows(AssertionError.class, () -> requireTrueAnchors(repository));
            assertEquals(COMMAND + " must state at least one expected and one banned string in its tables: the check "
                    + "judges nothing", refusal.getMessage());
        }
    }

    private void plant(String rows) throws IOException {
        plant(rows, EXPECTED_ROW);
    }

    /** The command with {@code rows} in section 1, the first of them on line 7, {@code row} in the others, and the sources. */
    private void plant(String rows, String row) throws IOException {
        StringBuilder command = new StringBuilder("# Commande\n\n## 1. Section\n\n" + TABLE + rows + "\n");
        for (int section = 2; section <= AUDITED_SECTIONS.size(); section++) {
            command.append("## ").append(section).append(". Section\n\n").append(TABLE).append(row).append('\n');
        }
        write(COMMAND, command.toString());
        write(CREDENTIALS, "static final int TOKEN_BYTES = 32;");
        write(SERVER, "class Server {}");
    }

    private void write(String path, String content) throws IOException {
        Path file = repository.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private List<String> refusals() throws IOException {
        return refusals(repository, Files.readString(repository.resolve(COMMAND)));
    }

    private static void requireTrueAnchors(Path root) throws IOException {
        String command = Files.readString(root.resolve(COMMAND));
        List<String> refusals = refusals(root, command);
        if (!refusals.isEmpty()) {
            throw new AssertionError(COMMAND + " states what its files no longer hold, or lost a table; name the file that "
                    + "carries the string now, or restore the string if the protection is gone:\n  "
                    + String.join("\n  ", refusals));
        }
        if (!states(command, EXPECTED) || !states(command, BANNED)) {
            throw new AssertionError(COMMAND + " must state at least one expected and one banned string in its tables: "
                    + "the check judges nothing");
        }
    }

    private static boolean states(String command, String expectation) {
        return MarkdownTables.tables(command).stream().flatMap(table -> table.rows().stream())
                .anyMatch(row -> row.cells().get(1).equals(expectation));
    }

    private static List<String> refusals(Path root, String command) throws IOException {
        List<String> files = RepositoryTree.files(root).stream()
                .map(file -> root.relativize(file).toString().replace('\\', '/'))
                .toList();
        List<Table> tables = MarkdownTables.tables(command);
        List<String> refusals = new ArrayList<>();
        for (Table table : tables) {
            if (!table.header().equals(HEADER)) {
                refusals.add("line " + table.line() + ": a table of the command has the columns " + HEADER);
                continue;
            }
            for (Row row : table.rows()) {
                refusal(root, files, row).ifPresent(reason -> refusals.add("line " + row.line() + ": " + reason));
            }
        }
        for (int section : AUDITED_SECTIONS) {
            if (tables.stream().noneMatch(table -> table.header().equals(HEADER) && !table.rows().isEmpty()
                    && sectionOf(command, table) == section)) {
                refusals.add("section " + section + " states no string in a table");
            }
        }
        return refusals;
    }

    private static Optional<String> refusal(Path root, List<String> files, Row row) throws IOException {
        if (!isAnchor(row)) {
            return Optional.of("is not | `file` | attendue or interdite | `string` |");
        }
        String name = codeSpan(row.cells().get(0));
        String string = codeSpan(row.cells().get(2));
        List<String> named = files.stream().filter(file -> designates(name, file)).toList();
        if (named.size() != 1) {
            return Optional.of(name + (named.isEmpty() ? " names no file" : " names several files: " + named));
        }
        boolean present = Files.readString(root.resolve(named.getFirst())).contains(string);
        if (present && row.cells().get(1).equals(BANNED)) {
            return Optional.of(name + " contains `" + string + "`, which the command bans from it");
        }
        if (!present && row.cells().get(1).equals(EXPECTED)) {
            return Optional.of(name + " does not contain `" + string + "`, which the command expects of it");
        }
        return Optional.empty();
    }

    /** The number of the last {@code ## N.} heading above the table, zero when there is none. */
    private static int sectionOf(String command, Table table) {
        int section = 0;
        for (String line : command.lines().limit(table.line()).toList()) {
            if (line.startsWith("## ")) {
                Matcher heading = SECTION.matcher(line);
                section = heading.lookingAt() ? Integer.parseInt(heading.group(1)) : 0;
            }
        }
        return section;
    }

    private static boolean isAnchor(Row row) {
        return row.cells().size() == HEADER.size()
                && CODE_SPAN.matcher(row.cells().get(0)).matches()
                && List.of(EXPECTED, BANNED).contains(row.cells().get(1))
                && CODE_SPAN.matcher(row.cells().get(2)).matches();
    }

    private static String codeSpan(String cell) {
        Matcher span = CODE_SPAN.matcher(cell);
        assertTrue(span.matches(), () -> cell + " is not a code span");
        return span.group(1);
    }

    /** A path is a file of the repository; a bare name is looked up among the main sources only. */
    private static boolean designates(String name, String file) {
        return name.contains("/") ? file.equals(name) : file.contains(MAIN_SOURCES) && file.endsWith("/" + name);
    }
}
