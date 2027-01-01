package com.morpheus.architecture;

import com.morpheus.application.query.dsl.PortfolioQueryScope;
import com.morpheus.application.query.dsl.ProjectQueryScope;
import com.morpheus.application.query.dsl.QueryDslParser;
import com.morpheus.application.query.dsl.QueryScope;
import com.morpheus.application.query.dsl.QueryValidationException;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps every query example of an active page of {@code docs/user/} acceptable to the product: a reader who copies one
 * must not be answered by a refusal.
 *
 * <p>The judge is {@link QueryDslParser#parse}, the parser CLI, MCP and HTTP share, so the check holds no list of fields
 * and no grammar of its own. It reads what a page offers to copy: in a fenced code block, a command line that carries
 * {@code --entity}, {@code --filter}, {@code --sort} or {@code --fields}, and a JSON object that carries a member of one of
 * these names, the arguments of an MCP call or the {@code query} of an HTTP body. Prose is not read.</p>
 *
 * <p>A PowerShell block is read with the quoting and the continuation of PowerShell, any other block with those
 * of a POSIX shell. A continuation the shell of the block does not know therefore leaves an option without its entity,
 * and is refused as the shell would break it.</p>
 */
class UserGuideQueryExamplesTest {
    private static final String QUERY_GUIDE = "docs/user/QUERY_VIEWS_REPORTING.md";
    private static final String EMPTY_SCAN = "no active page of docs/user/ gives a query example; "
            + "the check must not pass on an empty set";
    private static final String ENTITY = "entity";
    private static final String COPIED_EXAMPLES = "a code block holds examples to copy: write a real entity, "
            + "or give the syntax in prose";
    private static final String QUERY_PART = "(?:entity|filter|sort|fields)";
    private static final Set<String> QUERY_PARTS = Set.of(ENTITY, "filter", "sort", "fields");
    private static final Set<String> PAGE_PARTS = Set.of("offset", "limit");
    private static final Set<String> POWERSHELL = Set.of("powershell", "pwsh", "ps1");
    private static final Pattern FENCE = Pattern.compile("[\\s>]*+(`{3,}+|~{3,}+)\\s*+([^\\s`]*+)[^`]*+");
    private static final Pattern QUERY_OPTION =
            Pattern.compile("--(entity|filter|sort|fields|offset|limit)(=.*)?", Pattern.DOTALL);
    private static final Pattern WRITTEN_QUERY_OPTION = Pattern.compile("(?<!\\S)\\[?--" + QUERY_PART + "(?=[\\s=]|$)");
    private static final Pattern REDIRECTION = Pattern.compile("\\d*>");
    private static final Pattern JSON_OPENING = Pattern.compile("\\{\\s*[\\\\`]?\"");
    private static final Pattern JSON_QUERY_MEMBER = Pattern.compile("\"" + QUERY_PART + "[\\\\`]?\"+\\s*:");

    private final QueryDslParser parser = new QueryDslParser();
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void everyQueryExampleOfAnActiveUserPageIsAcceptedByTheProductParser() throws IOException {
        List<Example> read = requireAcceptedExamples(RepositoryRoot.locate());

        assertTrue(read.stream().anyMatch(example -> example.page().equals(QUERY_GUIDE)),
                QUERY_GUIDE + " gives no query example the check can read");
    }

    @Test
    void aFilterOnAFieldTheEntityDoesNotCarryIsRefusedWithItsPageLineAndDiagnostic(@TempDir Path root)
            throws IOException {
        write(root, "docs/user/VALID.md", """
                ```bash
                morpheus query execute --project <projectId> --entity requirement --filter 'title contains "session"'
                ```
                """);
        write(root, "docs/user/QUERIES.md", """
                # Requêtes

                ```bash
                morpheus query execute \\
                  --project <projectId> \\
                  --entity requirement \\
                  --filter 'status eq CURRENT'
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("docs/user/QUERIES.md:4: QUERY_FIELD_UNKNOWN at $.filter.field: unknown field: status"),
                refusal);
        assertFalse(refusal.contains("VALID.md"), refusal);
    }

    @Test
    void aProjectedFieldTheEntityDoesNotCarryIsRefusedWithItsName(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```bash
                morpheus query execute --project <projectId> --entity requirement --fields id,title,status
                morpheus query execute --project <projectId> --entity requirement --fields id,title
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("docs/user/QUERIES.md:2: QUERY_FIELD_UNKNOWN at $.projection[2]: unknown field: status"),
                refusal);
        assertFalse(refusal.contains("QUERIES.md:3"), refusal);
    }

    @Test
    void everyRefusedExampleAndEveryDiagnosticAreGivenAtOnce(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```bash
                morpheus views create --name "Vue" --project <projectId> --entity requirement --sort rank:asc --fields status
                morpheus export query --format json --project <projectId> --entity unknown-thing
                morpheus query execute --project <projectId> --entity portfolio_membership
                morpheus query execute --portfolio <portfolioId> --entity portfolio_membership --filter 'status eq ACTIVE'
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("QUERIES.md:2: QUERY_FIELD_UNKNOWN at $.projection[0]: unknown field: status; "
                + "QUERY_FIELD_UNKNOWN at $.sort[0].field: unknown field: rank"), refusal);
        assertTrue(refusal.contains("QUERIES.md:3: unknown query entity: unknown-thing; " + COPIED_EXAMPLES), refusal);
        assertTrue(refusal.contains("QUERIES.md:4: QUERY_SCOPE_INVALID"), refusal);
        assertFalse(refusal.contains("QUERIES.md:5"), refusal);
    }

    @Test
    void aFilterWrittenWithoutItsEntityIsRefusedAndTheEntityIsAskedFor(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```text
                --entity requirement --filter 'title exists'
                --filter 'title exists'
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("docs/user/QUERIES.md:3: gives filter without its entity; "
                + "write the entity the example queries"), refusal);
        assertFalse(refusal.contains("QUERIES.md:2"), refusal);
    }

    @Test
    void anUpgradeGuideAndAReleaseNoteKeepTheExamplesOfTheirRelease(@TempDir Path root) throws IOException {
        String withdrawnField = """
                ```bash
                morpheus query execute --project <projectId> --entity requirement --filter 'status eq CURRENT'
                ```
                """;
        write(root, "docs/user/release-notes/RELEASE_NOTES_1.9.0.md", withdrawnField);
        write(root, "docs/user/UPGRADE_1_1.md", withdrawnField);
        write(root, "docs/user/QUERIES.md", withdrawnField.replace("status eq CURRENT", "title exists"));

        assertEquals(List.of("docs/user/QUERIES.md:2"), places(requireAcceptedExamples(root)));
    }

    @Test
    void pagesThatGiveNoQueryExampleAreRefusedAsAnEmptyScan(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                `--entity` est obligatoire ; `morpheus query execute --entity requirement` en prose n'est pas lu.

                ```bash
                morpheus views list --project <projectId>
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.startsWith(EMPTY_SCAN), refusal);
    }

    @Test
    void aCommandIsReadAsTheShellOfItsBlockReadsIt(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                1. Sous Linux :

                   ```bash
                   # l'apostrophe d'un commentaire n'ouvre rien \\
                   morpheus --json query execute --portfolio <portfolioId> \\
                     --entity requirement \\
                     --filter "title contains \\"session expirée\\"" | jq '.rows' # l'autre
                   ```

                > ~~~powershell
                > & "C:\\Program Files\\MORPHEUS\\morpheus.exe" query execute --project <projectId> `
                >   --entity requirement `
                >   --filter "title contains `"l'accès`"" --sort title:asc
                > morpheus query execute --project <projectId> --entity task --filter 'title contains "l''accès"'
                > ~~~
                """.replace("\n", "\r\n"));

        List<Example> read = requireAcceptedExamples(root);

        assertEquals(List.of("docs/user/QUERIES.md:5", "docs/user/QUERIES.md:11", "docs/user/QUERIES.md:14"),
                places(read));
        assertEquals(Map.of(ENTITY, "requirement", "filter", "title contains \"session expirée\""),
                read.getFirst().parts());
        assertEquals(Map.of(ENTITY, "requirement", "filter", "title contains \"l'accès\"", "sort", "title:asc"),
                read.get(1).parts());
        assertEquals(Map.of(ENTITY, "task", "filter", "title contains \"l'accès\""), read.getLast().parts());
    }

    @Test
    void aCommandItsShellWouldBreakIsRefused(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```powershell
                morpheus query execute --project <projectId> --entity requirement \\
                  --filter 'title exists'
                ```
                ```bash
                morpheus query execute --project <projectId> --entity requirement --filter 'title exists
                morpheus query execute --project <projectId> --entity requirement --filter --limit 5
                morpheus query execute --project <projectId> --entity requirement --filter='title exists'
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("QUERIES.md:3: gives filter without its entity"), refusal);
        assertTrue(refusal.contains("QUERIES.md:6: leaves a quote open"), refusal);
        assertTrue(refusal.contains("QUERIES.md:7: gives --filter no value"), refusal);
        assertTrue(refusal.contains("QUERIES.md:8: gives --filter no value"), refusal);
    }

    @Test
    void aQueryOptionGivenTwiceOrAValueCutByASpaceIsRefusedAsTheCommandLineRefusesIt(@TempDir Path root)
            throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```bash
                morpheus query execute --project <projectId> --entity requirement --filter 'title exists' --filter 'key exists'
                morpheus query execute --project <projectId> --entity requirement --fields id, title
                morpheus query execute --project <projectId> --entity requirement --sort title:asc, id:asc
                morpheus export query --format csv --project <projectId> --entity requirement --fields id,title > rows.csv
                morpheus query execute --project <projectId> --entity requirement --filter 'title exists' 2> err.log
                morpheus query execute --project <projectId> --entity requirement --fields id,title 2>&1 --sort title:asc
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("QUERIES.md:2: gives --filter twice"), refusal);
        assertTrue(refusal.contains("QUERIES.md:3: writes title after the value of --fields"), refusal);
        assertTrue(refusal.contains("QUERIES.md:4: writes id:asc after the value of --sort"), refusal);
        assertFalse(refusal.contains("QUERIES.md:5"), refusal);
        assertFalse(refusal.contains("QUERIES.md:6"), refusal);
        assertFalse(refusal.contains("QUERIES.md:7"), refusal);
    }

    @Test
    void anAnswerPastedInAGuideIsNoExampleWhileARequestThatMisnamesItsEntityIs(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```json
                {"query": {"scope": {"kind": "PROJECT", "id": "<projectId>"}, "entityType": "REQUIREMENT",
                           "filter": {"kind": "PREDICATE", "field": "title", "operator": "EXISTS"},
                           "sort": [{"field": "title", "direction": "ASC"}], "projection": ["id"]},
                 "columns": ["id"], "items": [], "totalMatches": 0, "hasMore": false}
                ```
                ```json
                {"scopeKind": "PROJECT", "entityType": "requirement", "filter": "title exists"}
                ```
                """);

        String refusal = refusal(root);

        assertFalse(refusal.contains("QUERIES.md:2"), refusal);
        assertTrue(refusal.contains("QUERIES.md:8: gives filter without its entity"), refusal);
    }

    @Test
    void thePageAnExampleAsksForIsJudgedToo(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```bash
                morpheus query execute --project <projectId> --entity requirement --limit 1000
                morpheus query execute --project <projectId> --entity requirement --offset -1
                morpheus query execute --project <projectId> --entity requirement --limit many
                morpheus query execute --project <projectId> --entity requirement --offset 500 --limit 500
                ```
                ```json
                {"scopeKind": "PROJECT", "scopeId": "<projectId>", "entity": "requirement", "limit": 1000}
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("QUERIES.md:2: limit must be between 1 and 500"), refusal);
        assertTrue(refusal.contains("QUERIES.md:3: offset must be greater than or equal to zero"), refusal);
        assertTrue(refusal.contains("QUERIES.md:4: gives limit the value many, which is no integer"), refusal);
        assertFalse(refusal.contains("QUERIES.md:5"), refusal);
        assertTrue(refusal.contains("QUERIES.md:8: limit must be between 1 and 500"), refusal);
    }

    @Test
    void aSyntaxWrittenInACodeBlockIsSentBackToProse(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```text
                morpheus query execute --project ID --entity TYPE
                morpheus query execute (--project ID | --portfolio ID) --entity TYPE [--filter DSL]
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("QUERIES.md:2: unknown query entity: TYPE; " + COPIED_EXAMPLES), refusal);
        assertTrue(refusal.contains("QUERIES.md:3: writes the syntax of a command; " + COPIED_EXAMPLES), refusal);
    }

    @Test
    void everyNameOfPowerShellGivesABlockItsQuoting(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```pwsh
                morpheus query execute --project <projectId> `
                  --entity requirement
                ```
                ```ps1
                morpheus query execute --project <projectId> --entity `
                  requirement
                ```
                """);

        assertEquals(List.of("docs/user/QUERIES.md:2", "docs/user/QUERIES.md:6"), places(requireAcceptedExamples(root)));
    }

    @Test
    void theArgumentsOfAnMcpCallAndAnHttpBodyAreJudgedLikeACommand(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```json
                {"name": "execute_query",
                 "arguments": {"scopeKind": "PROJECT", "scopeId": "<projectId>", "entity": "requirement",
                               "filter": "title contains \\"session\\"", "sort": null}}
                ```
                ```bash
                curl http://127.0.0.1:8765/api/v1/queries/execute -d '{
                  "scopeKind": "PROJECT", "scopeId": "<projectId>",
                  "query": {"entity": "requirement", "filter": "status eq CURRENT"}}'
                ```
                ```json
                {"scopeKind": "PROJECT", "scopeId": "<projectId>", "query": {"entity": "portfolio_membership"}}
                ```
                ```json
                {"scopeKind": "PORTFOLIO", "scopeId": "<portfolioId>", "query": {"entity": "portfolio_membership"}}
                ```
                """);

        String refusal = refusal(root);

        assertFalse(refusal.contains("QUERIES.md:2"), refusal);
        assertTrue(refusal.contains("QUERIES.md:7: QUERY_FIELD_UNKNOWN at $.filter.field: unknown field: status"), refusal);
        assertTrue(refusal.contains("QUERIES.md:12: QUERY_SCOPE_INVALID"), refusal);
        assertFalse(refusal.contains("QUERIES.md:15"), refusal);
    }

    @Test
    void aQueryWrittenInTheShapeOfTheOtherTransportIsRefused(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```http
                POST /api/v1/queries/execute

                {"scopeKind": "PROJECT", "scopeId": "<projectId>", "entity": "requirement"}
                ```
                ```json
                {"name": "execute_query", "arguments": {"scopeKind": "PROJECT", "query": {"entity": "requirement"}}}
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("QUERIES.md:4: writes the query flat in an HTTP body"), refusal);
        assertTrue(refusal.contains("QUERIES.md:7: nests the query in the arguments of an MCP call"), refusal);
    }

    @Test
    void aJsonQueryTheProductCouldNotReadIsRefused(@TempDir Path root) throws IOException {
        write(root, "docs/user/QUERIES.md", """
                ```json
                {"entity": "requirement", "limit": <n>}
                ```
                ```bash
                curl http://127.0.0.1:8765/api/v1/queries/execute -d "{\\"query\\": {\\"entity\\": \\"requirement\\"}}"
                ```
                ```json
                {"entity": "requirement", "fields": ["id", "title"]}
                ```
                """);

        String refusal = refusal(root);

        assertTrue(refusal.contains("QUERIES.md:2: is not JSON as written"), refusal);
        assertTrue(refusal.contains("QUERIES.md:5: is not JSON as written"), refusal);
        assertTrue(refusal.contains("QUERIES.md:8: gives fields something else than a text"), refusal);
    }

    private String refusal(Path root) {
        return assertThrows(AssertionError.class, () -> requireAcceptedExamples(root)).getMessage();
    }

    private List<Example> requireAcceptedExamples(Path root) throws IOException {
        List<Example> examples = new ArrayList<>();
        for (Path page : UserGuideInstallerNamesTest.undatedPages(root)) {
            String name = UserDocumentationSpeaksOfTheInstalledProductTest.relative(root, page);
            for (Block block : blocks(Files.readAllLines(page))) {
                examples.addAll(commandExamples(name, block));
                examples.addAll(jsonExamples(name, block));
            }
        }
        assertFalse(examples.isEmpty(), EMPTY_SCAN);
        List<String> refused = examples.stream()
                .flatMap(example -> refusalOf(example).map(reason -> example.place() + ": " + reason).stream())
                .toList();
        assertTrue(refused.isEmpty(), () -> "the product refuses these query examples; correct them:\n"
                + String.join("\n", refused));
        return examples;
    }

    private Optional<String> refusalOf(Example example) {
        if (example.unreadable().isPresent()) {
            return example.unreadable();
        }
        Map<String, String> parts = example.parts();
        if (!parts.containsKey(ENTITY)) {
            return Optional.of("gives " + String.join(", ", parts.keySet())
                    + " without its entity; write the entity the example queries");
        }
        try {
            parser.parse(example.scope(), parts.get(ENTITY), parts.get("filter"), parts.get("sort"), parts.get("fields"),
                    integer(parts, "offset", 0), integer(parts, "limit", 100));
            return Optional.empty();
        } catch (QueryValidationException refusal) {
            return Optional.of(refusal.diagnostics().stream()
                    .map(diagnostic -> diagnostic.code() + " at " + diagnostic.path() + ": " + diagnostic.message())
                    .collect(Collectors.joining("; ")));
        } catch (IllegalArgumentException refusal) {
            return Optional.of(refusal.getMessage().startsWith("unknown query entity")
                    ? refusal.getMessage() + "; " + COPIED_EXAMPLES : refusal.getMessage());
        }
    }

    private static int integer(Map<String, String> parts, String part, int absent) {
        String value = parts.getOrDefault(part, String.valueOf(absent));
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException("gives " + part + " the value " + value + ", which is no integer", failure);
        }
    }

    private static List<Block> blocks(List<String> page) {
        List<Block> blocks = new ArrayList<>();
        String fence = null;
        Block open = null;
        for (int index = 0; index < page.size(); index++) {
            String line = page.get(index);
            Matcher mark = FENCE.matcher(line);
            boolean marked = mark.matches();
            if (open == null) {
                if (marked) {
                    fence = mark.group(1);
                    open = new Block(index + 2, POWERSHELL.contains(mark.group(2).toLowerCase(Locale.ROOT)), new ArrayList<>());
                    blocks.add(open);
                }
            } else if (marked && mark.group(1).startsWith(fence) && mark.group(2).isEmpty()) {
                open = null;
            } else {
                open.lines().add(line.replaceFirst("^[\\s>]+", ""));
            }
        }
        return blocks;
    }

    private static List<Example> commandExamples(String page, Block block) {
        List<Example> examples = new ArrayList<>();
        char escape = block.powershell() ? '`' : '\\';
        for (int index = 0; index < block.lines().size(); index++) {
            int line = block.firstLine() + index;
            StringBuilder command = new StringBuilder(block.lines().get(index));
            while (command.indexOf("#") != 0 && !command.isEmpty() && command.charAt(command.length() - 1) == escape
                    && index + 1 < block.lines().size()) {
                command.setLength(command.length() - 1);
                command.append(block.lines().get(++index));
            }
            if (command.indexOf("#") == 0 || !WRITTEN_QUERY_OPTION.matcher(command).find()) {
                continue;
            }
            ShellLine read = ShellLine.read(command.toString(), escape);
            if (read.quoteLeftOpen()) {
                examples.add(Example.unreadable(page, line, "leaves a quote open"));
                continue;
            }
            for (List<String> words : read.commands()) {
                commandExample(page, line, words).ifPresent(examples::add);
            }
        }
        return examples;
    }

    private static Optional<Example> commandExample(String page, int line, List<String> words) {
        if (words.stream().noneMatch(word -> WRITTEN_QUERY_OPTION.matcher(word).find())) {
            return Optional.empty();
        }
        if (words.stream().anyMatch(word -> word.startsWith("[--"))) {
            return Optional.of(Example.unreadable(page, line, "writes the syntax of a command; " + COPIED_EXAMPLES));
        }
        Map<String, String> parts = new TreeMap<>();
        for (int index = 0; index < words.size(); index++) {
            Matcher option = QUERY_OPTION.matcher(words.get(index));
            if (!option.matches()) {
                continue;
            }
            String name = "--" + option.group(1);
            if (option.group(2) != null || index + 1 == words.size() || words.get(index + 1).startsWith("--")) {
                return Optional.of(Example.unreadable(page, line,
                        "gives " + name + " no value; the value is the next argument"));
            }
            if (parts.put(option.group(1), words.get(index + 1)) != null) {
                return Optional.of(Example.unreadable(page, line, "gives " + name + " twice"));
            }
            if (index + 2 < words.size() && !words.get(index + 2).startsWith("--")
                    && !REDIRECTION.matcher(words.get(index + 2)).lookingAt()) {
                return Optional.of(Example.unreadable(page, line, "writes " + words.get(index + 2) + " after the value of "
                        + name + "; quote a value that holds spaces"));
            }
        }
        return Optional.of(new Example(page, line, words.contains("--project"), parts, Optional.empty()));
    }

    private List<Example> jsonExamples(String page, Block block) {
        List<Example> examples = new ArrayList<>();
        String text = String.join("\n", block.lines());
        Matcher opening = JSON_OPENING.matcher(text);
        int from = 0;
        while (opening.find(from)) {
            int start = opening.start();
            int line = block.firstLine() + (int) text.substring(0, start).chars().filter(c -> c == '\n').count();
            try (JsonParser reader = json.createParser(text.substring(start))) {
                queriesOf(reader.readValueAsTree(), "", false, new JsonPlace(page, line, block.http()), examples);
                from = start + (int) reader.currentLocation().getCharOffset();
            } catch (JacksonException failure) {
                if (JSON_QUERY_MEMBER.matcher(text).find(start)) {
                    examples.add(Example.unreadable(page, line, "is not JSON as written: quote every placeholder, and hold "
                            + "the body of a command in single quotes"));
                }
                return examples;
            }
        }
        return examples;
    }

    /**
     * An MCP call writes the query beside its scope; an HTTP body nests it in {@code query}, beside its scope. An answer of the
     * product describes its query under {@code entityType}, and no text expression: it is no example.
     */
    private static void queriesOf(JsonNode node, String name, boolean ofAProject, JsonPlace place, List<Example> found) {
        boolean project = node.path("scopeKind").asString("").equalsIgnoreCase("project") || ofAProject;
        if (node.has("entityType") && QUERY_PARTS.stream().noneMatch(part -> node.path(part).isString())) {
            return;
        }
        if (node.isObject() && QUERY_PARTS.stream().anyMatch(node::has)) {
            found.add(jsonExample(node, name, project, place));
            return;
        }
        JsonPlace inside = name.equals("arguments") ? new JsonPlace(place.page(), place.line(), false) : place;
        node.forEachEntry((member, value) -> queriesOf(value, name.equals("arguments") && member.equals("query")
                ? "arguments.query" : member, project, inside, found));
    }

    private static Example jsonExample(JsonNode query, String name, boolean ofAProject, JsonPlace place) {
        if (name.equals("arguments.query")) {
            return Example.unreadable(place.page(), place.line(),
                    "nests the query in the arguments of an MCP call; write its members beside scopeKind");
        }
        if (place.http() && !name.equals("query") && !name.equals("arguments")) {
            return Example.unreadable(place.page(), place.line(),
                    "writes the query flat in an HTTP body; nest its members in query, beside scopeKind");
        }
        Map<String, String> parts = new TreeMap<>();
        for (Map.Entry<String, JsonNode> member : query.properties()) {
            boolean text = QUERY_PARTS.contains(member.getKey());
            if (member.getValue().isNull() || !text && !PAGE_PARTS.contains(member.getKey())) {
                continue;
            }
            if (text && !member.getValue().isString()) {
                return Example.unreadable(place.page(), place.line(), "gives " + member.getKey() + " something else than a text");
            }
            parts.put(member.getKey(), member.getValue().asString());
        }
        return new Example(place.page(), place.line(), ofAProject, parts, Optional.empty());
    }

    private static List<String> places(List<Example> examples) {
        return examples.stream().map(Example::place).toList();
    }

    private static void write(Path root, String path, String content) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    /** The lines between two fences, without the indentation or the quote marks of the list or quote that holds them. */
    private record Block(int firstLine, boolean powershell, List<String> lines) {
        private boolean http() {
            return lines.stream().anyMatch(line -> line.contains("/api/v1/"));
        }
    }

    private record JsonPlace(String page, int line, boolean http) {
    }

    /** The query parts one example writes, or why it cannot be read as a command. */
    private record Example(String page, int line, boolean ofAProject, Map<String, String> parts,
                           Optional<String> unreadable) {
        private static Example unreadable(String page, int line, String reason) {
            return new Example(page, line, false, Map.of(), Optional.of(reason));
        }

        private String place() {
            return page + ":" + line;
        }

        /** An update of a saved view writes no scope: the portfolio scope admits every entity. */
        private QueryScope scope() {
            return ofAProject ? new ProjectQueryScope(ProjectSpecificationId.generate())
                    : new PortfolioQueryScope(PortfolioId.generate());
        }
    }

    /** The commands of one line, split into arguments; {@code |}, {@code ;} and {@code &} separate two commands. */
    private static final class ShellLine {
        private final List<List<String>> commands = new ArrayList<>(List.of(new ArrayList<>()));
        private final String line;
        private final char escape;
        private int position;
        private boolean quoteLeftOpen;

        private ShellLine(String line, char escape) {
            this.line = line;
            this.escape = escape;
        }

        private static ShellLine read(String line, char escape) {
            ShellLine read = new ShellLine(line, escape);
            while (read.position < line.length() && line.charAt(read.position) != '#') {
                char current = line.charAt(read.position);
                if ("|;&".indexOf(current) >= 0) {
                    read.commands.add(new ArrayList<>());
                    read.position++;
                } else if (Character.isWhitespace(current)) {
                    read.position++;
                } else {
                    read.commands.getLast().add(read.word());
                }
            }
            return read;
        }

        private List<List<String>> commands() {
            return commands;
        }

        private boolean quoteLeftOpen() {
            return quoteLeftOpen;
        }

        private String word() {
            StringBuilder word = new StringBuilder();
            while (position < line.length()) {
                char current = line.charAt(position);
                boolean joinedToARedirection = current == '&' && !word.isEmpty() && word.charAt(word.length() - 1) == '>';
                if (Character.isWhitespace(current) || "|;&".indexOf(current) >= 0 && !joinedToARedirection) {
                    break;
                }
                position++;
                if (current == '\'' || current == '"') {
                    quoted(current, word);
                } else {
                    word.append(current == escape && position < line.length() ? line.charAt(position++) : current);
                }
            }
            return word.toString();
        }

        private void quoted(char quote, StringBuilder word) {
            while (position < line.length()) {
                char current = line.charAt(position++);
                char next = position < line.length() ? line.charAt(position) : 0;
                boolean escaped = current == escape && quote == '"' && (next == '"' || next == escape);
                boolean doubled = current == quote && escape == '`' && next == quote;
                if (escaped || doubled) {
                    word.append(next);
                    position++;
                } else if (current == quote) {
                    return;
                } else {
                    word.append(current);
                }
            }
            quoteLeftOpen = true;
        }
    }
}
