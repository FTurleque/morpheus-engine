package com.morpheus.cli;

import com.morpheus.cli.command.CliExitCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The option {@code --tools} from the command line to the frames, over the standard streams of a real process. */
class MorpheusMcpToolProfileStdioIntegrationTest {
    private static final Duration ANSWER = Duration.ofSeconds(30);
    private static final Pattern TOOL_NAME = Pattern.compile("\"name\":\"([a-z_]+)\"");

    @TempDir
    Path tempDirectory;

    @Test
    void theLaunchOptionDecidesTheCatalogueAndNoOptionServesTheCompleteOne() throws Exception {
        List<String> byDefault = tools(catalogue());
        List<String> all = tools(catalogue("--tools", "all"));
        List<String> core = tools(catalogue("--tools", "core"));

        assertEquals(all, byDefault);
        assertTrue(all.containsAll(core), "the short catalogue must be part of the complete one: " + core);
        assertTrue(all.contains("create_policy_pack"), all::toString);
        assertTrue(core.contains("find_requirements"), core::toString);
        assertFalse(core.contains("create_policy_pack"), core::toString);
    }

    @Test
    void anUnknownProfileEndsTheProcessWithAUsageErrorAndAnEmptyProtocolStream() throws Exception {
        Path database = tempDirectory.resolve("refused").resolve("morpheus.db");
        try (McpStdioSession session = McpStdioSession.start(database, "--tools", "tout")) {
            assertEquals(List.of(), session.remainingOutput());
            assertEquals(CliExitCode.USAGE.code(), session.process().exitValue(), session.stderr());
            assertTrue(session.stderr().contains("--tools must be one of [core, all]: tout"), session.stderr());
        }
        assertFalse(Files.exists(database.getParent()), "a refused launch must create nothing");
    }

    /** A client configured when the catalogue still held the tool: the call is refused by name and the session goes on. */
    @Test
    void aClientThatStillCallsTheRetiredUpdateToolIsToldItIsUnknownAndKeepsItsSession() throws Exception {
        for (String profile : List.of("core", "all")) {
            try (McpStdioSession session = McpStdioSession.start(tempDirectory.resolve("retired.db"), "--tools", profile)) {
                List<String> served = tools(listed(session));
                assertFalse(served.contains("check_product_update"), served::toString);
                assertTrue(served.contains("get_product_info"), served::toString);

                String refused = called(session, 3, "check_product_update");
                assertTrue(refused.contains("\"id\":3") && refused.contains("\"error\":{"), refused);
                assertTrue(refused.contains("Tool not found: check_product_update"), refused);

                String answered = called(session, 4, "get_product_info");
                assertTrue(answered.contains("\"id\":4") && answered.contains("\"isError\":false"), answered);
                assertTrue(answered.contains("MORPHEUS"), answered);
            }
        }
    }

    /** The {@code tools/list} frame of one session; its size is printed, so a dated measure can be read in the log. */
    private String catalogue(String... launchOptions) throws Exception {
        try (McpStdioSession session = McpStdioSession.start(tempDirectory.resolve("profile.db"), launchOptions)) {
            String frame = listed(session);
            System.out.println("[tools/list] options=" + List.of(launchOptions) + " tools=" + tools(frame).size()
                    + " bytes=" + frame.getBytes(StandardCharsets.UTF_8).length);
            return frame;
        }
    }

    private static String listed(McpStdioSession session) throws Exception {
        session.send("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-11-25\",\"capabilities\":{},\"clientInfo\":{\"name\":\"profile-test\",\"version\":\"1\"}}}");
        session.readLine(ANSWER);
        session.send("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\",\"params\":{}}");
        session.send("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}");
        return session.readLine(ANSWER);
    }

    private static String called(McpStdioSession session, int id, String tool) throws Exception {
        session.send("{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"tools/call\",\"params\":{\"name\":\"" + tool
                + "\",\"arguments\":{}}}");
        return session.readLine(ANSWER);
    }

    private static List<String> tools(String frame) {
        return TOOL_NAME.matcher(frame).results().map((MatchResult match) -> match.group(1)).toList();
    }
}
