package com.morpheus.architecture.d2;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A dependency held on a release line on purpose still receives the patches of that line, and the line is one that
 * still publishes them.
 *
 * <p>The root POM keeps Reactor on the line the MCP SDK is qualified on. It stayed on the first release of that line
 * for nineteen months: the update bot could only propose the next line, which the POM says to refuse, so Reactor was
 * refused whole, patches included. The bot is told to ignore changes of line for that one artifact, and this holds the
 * instruction and its reason together -- one without the other is the defect.</p>
 *
 * <p>The line itself is declared here by {@link #MAINTAINED_REACTOR_LINE}, read against the line the POM comment
 * names: a line this test does not declare maintained fails the build, so a line that stops receiving open-source
 * fixes is a decision taken with the property and this constant, never a state the POM drifts into. The refusal was
 * planted by holding the root POM on {@code 2024.0.18}, whose {@code reactor-core} 3.7.19 is inside the ranges of
 * CVE-2026-47863 and CVE-2026-47857 and has no open-source fix: {@code theLineThePomHoldsStillReceivesOpenSourceFixes}
 * failed naming {@code 2024.0} and {@code reactor-bom.version}, then passed once the POM named the declared line.</p>
 *
 * <p>The MCP SDK version is tied to that line by {@link #QUALIFIED_REACTOR_LINE_BY_MCP_SDK}: an SDK release is built on
 * a Reactor line of its own, the BOM import of the root POM overrides the line the SDK declares, and nothing else
 * reads {@code mcp-sdk.version}, so a bump of the SDK alone would run on a line nobody qualified. Two violations were
 * planted: the entry of {@code 2.1.0} renamed {@code 2.2.0}, which leaves the version of the POM without an entry,
 * failed naming {@code 2.1.0}, the declared entries and the line held; and the line of that entry set to
 * {@code 2024.0} failed naming {@code 2.1.0}, {@code 2024.0} and {@code 2025.0}. Both passed again once restored.</p>
 */
@CoherenceCheck
class DependencyLineCurrencyTest {
    private static final String REACTOR_LINE_COMMENT = "Keep the transport on that compatible train.";
    private static final String MAINTAINED_REACTOR_LINE = "2025.0";
    private static final Pattern REACTOR_LINE_NAMED_BY_COMMENT = Pattern.compile(
            "<!--(?:(?!-->).)*?Reactor (\\d+\\.\\d+)\\.x(?:(?!-->).)*?" + Pattern.quote(REACTOR_LINE_COMMENT)
                    + "\\s*-->", Pattern.DOTALL);
    private static final Map<String, String> QUALIFIED_REACTOR_LINE_BY_MCP_SDK = new TreeMap<>(Map.of("2.1.0", "2025.0"));
    private static final Pattern MCP_SDK_VERSION = Pattern.compile("<mcp-sdk\\.version>([^<]+)</mcp-sdk\\.version>");
    private static final Pattern REACTOR_VERSION =
            Pattern.compile("<reactor-bom\\.version>(\\d+)\\.(\\d+)\\.(\\d+)</reactor-bom\\.version>");
    private static final Pattern REACTOR_IGNORE = Pattern.compile(
            "- dependency-name: \"?io\\.projectreactor:reactor-bom\"?\\s*\\R\\s*update-types:\\s*\\[([^\\]]*)]");

    @Test
    void reactorIsOnAPatchedReleaseOfTheLineThePomHolds() throws IOException {
        String pom = Files.readString(RepositoryRoot.locate().resolve("pom.xml"));
        Matcher version = REACTOR_VERSION.matcher(pom);
        assertTrue(version.find(), "the root POM must pin reactor-bom.version as a three-part release");
        assertTrue(pom.contains(REACTOR_LINE_COMMENT),
                "the root POM must keep the comment that says why Reactor is held on a line");

        assertEquals(namedLine(pom), version.group(1) + "." + version.group(2),
                "reactor-bom.version must belong to the Reactor line the comment beside the import names");
        assertTrue(Integer.parseInt(version.group(3)) > 0,
                "Reactor must not sit on the first release of its line while that line publishes patches");
    }

    @Test
    void theLineThePomHoldsStillReceivesOpenSourceFixes() throws IOException {
        String line = namedLine(Files.readString(RepositoryRoot.locate().resolve("pom.xml")));

        assertEquals(MAINTAINED_REACTOR_LINE, line,
                "the root POM holds Reactor on the " + line + ".x line, which this test does not declare as one "
                        + "that still receives open-source fixes (declared: " + MAINTAINED_REACTOR_LINE + ".x): "
                        + "decide the line with reactor-bom.version and MAINTAINED_REACTOR_LINE in the same change");
    }

    @Test
    void theMcpSdkVersionIsQualifiedOnTheReactorLineThePomHolds() throws IOException {
        String pom = Files.readString(RepositoryRoot.locate().resolve("pom.xml"));
        Matcher sdk = MCP_SDK_VERSION.matcher(pom);
        assertTrue(sdk.find(), "the root POM must declare mcp-sdk.version: nothing ties the SDK to a Reactor line "
                + "without it");
        Matcher reactor = REACTOR_VERSION.matcher(pom);
        assertTrue(reactor.find(), "the root POM must pin reactor-bom.version as a three-part release");
        String sdkVersion = sdk.group(1).trim();
        String heldLine = reactor.group(1) + "." + reactor.group(2);

        String qualifiedLine = QUALIFIED_REACTOR_LINE_BY_MCP_SDK.get(sdkVersion);
        assertNotNull(qualifiedLine, "mcp-sdk.version " + sdkVersion + " is not declared in "
                + "QUALIFIED_REACTOR_LINE_BY_MCP_SDK (declared: " + QUALIFIED_REACTOR_LINE_BY_MCP_SDK + "): "
                + "qualify it on the Reactor " + heldLine + ".x line that reactor-bom.version holds with the "
                + "real-process transport tests, then declare it here in the same change");
        assertEquals(heldLine, qualifiedLine, "mcp-sdk.version " + sdkVersion + " is declared qualified on the "
                + "Reactor " + qualifiedLine + ".x line, but reactor-bom.version holds the " + heldLine + ".x line");
    }

    @Test
    void theUpdateBotProposesThePatchesOfTheHeldLineAndNothingElse() throws IOException {
        Path root = RepositoryRoot.locate();
        boolean lineIsHeld = Files.readString(root.resolve("pom.xml")).contains(REACTOR_LINE_COMMENT);
        Matcher ignore = REACTOR_IGNORE.matcher(Files.readString(root.resolve(".github/dependabot.yml")));

        if (!lineIsHeld) {
            assertFalse(ignore.find(), "the root POM no longer holds Reactor on a line: remove the ignore entry for "
                    + "io.projectreactor:reactor-bom from .github/dependabot.yml, or the bot never proposes a new line");
            return;
        }
        assertTrue(ignore.find(), "the root POM holds Reactor on a line and .github/dependabot.yml has no ignore "
                + "entry for io.projectreactor:reactor-bom: the bot would propose a change of line, and refusing it "
                + "refuses the patches too");
        String updateTypes = ignore.group(1);
        assertTrue(updateTypes.contains("version-update:semver-major")
                        && updateTypes.contains("version-update:semver-minor"),
                "the ignore entry must cover major and minor updates of the Reactor BOM: " + updateTypes);
        assertFalse(updateTypes.contains("version-update:semver-patch"),
                "the ignore entry must leave the patches of the line open: " + updateTypes);
    }

    private static String namedLine(String pom) {
        Matcher comment = REACTOR_LINE_NAMED_BY_COMMENT.matcher(pom);
        assertTrue(comment.find(), "the comment beside the reactor-bom import must name the Reactor line it holds, as "
                + "'Reactor <year>.<minor>.x', before the sentence '" + REACTOR_LINE_COMMENT + "'");
        return comment.group(1);
    }
}
