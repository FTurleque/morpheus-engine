package com.morpheus.architecture.d2;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.RepositoryTree;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A Maven plugin that a workflow or a validator runs by its coordinates has its version decided by the root POM.
 *
 * <p>The update bot reads POMs and {@code uses:} references, never a command line, so a version written only in a
 * workflow is never proposed for update. A call {@code group:artifact[:version]:goal} in {@code .github/workflows} or
 * {@code scripts} is judged against the plugin declarations of the root POM -- {@code <pluginManagement>},
 * {@code <build>} and profiles -- whose version, read through its property, a call that writes one must equal. The
 * rule reads {@code .yml}, {@code .sh} and {@code .ps1} files, where the text is the only hold.</p>
 *
 * <p>The rule was planted on the tree that held the scanner version only in {@code ci.yml}: it failed naming
 * {@code .github/workflows/ci.yml} and the call. Setting the version of the {@code dependency-check-maven} call of
 * {@code scripts/validate-d2.sh} to {@code 12.0.0} failed it naming that script, the call and the version of the POM.
 * Both passed again once restored.</p>
 */
@CoherenceCheck
class WorkflowMavenPluginVersionContractTest {
    private static final String DEFAULT_PLUGIN_GROUP = "org.apache.maven.plugins";

    private static final Pattern PLUGIN_CALL = Pattern.compile(
            "(?<![\\w.:/-])(?<group>[A-Za-z][\\w-]*(?:\\.[A-Za-z][\\w-]*)+):(?<artifact>[A-Za-z][\\w.-]*)"
                    + "(?::(?<version>\\d[\\w.-]*))?:(?<goal>[A-Za-z][A-Za-z-]*)(?![\\w:./-])");
    private static final Pattern PROPERTY_REFERENCE = Pattern.compile("\\$\\{([^}]+)}");
    private static final Pattern PLUGIN_DECLARATION = Pattern.compile("<plugin>(.*?)</plugin>", Pattern.DOTALL);
    private static final Pattern PROPERTY_DECLARATION = Pattern.compile("<([\\w.-]+)>([^<>]*)</\\1>");

    @Test
    void everyPluginAWorkflowOrAValidatorRunsHasItsVersionDecidedByTheRootPom() throws IOException {
        Path root = RepositoryRoot.locate();
        String pom = withoutComments(Files.readString(root.resolve("pom.xml")));
        Map<String, Set<String>> declared = declaredPluginVersions(pom, properties(pom));

        List<Call> calls = calls(root);
        List<String> refused = refusals(calls, declared);

        assertFalse(calls.isEmpty(), "no Maven plugin call was found in .github/workflows or scripts: the rule "
                + "would pass on nothing");
        assertTrue(refused.isEmpty(), () -> "a plugin run by a workflow or a validator must be declared with a "
                + "version in the root POM, and a version written in the call must equal it: " + refused
                + " (judged: " + calls + ", declared: " + declared + ")");
    }

    @Test
    void theRuleRefusesAPluginTheRootPomDoesNotDeclareAndAVersionThatDiffers() {
        String pom = """
                <project>
                  <properties><scanner.version>5.5.0</scanner.version></properties>
                  <build><pluginManagement><plugins>
                    <plugin>
                      <groupId>org.example</groupId><artifactId>scanner-maven-plugin</artifactId>
                      <version>${scanner.version}</version>
                    </plugin>
                  </plugins></pluginManagement></build>
                </project>
                """;
        Map<String, Set<String>> declared = declaredPluginVersions(pom, properties(pom));
        List<Call> calls = new ArrayList<>();
        calls.addAll(calls("ci.yml", "run: ./mvnw org.example:scanner-maven-plugin:scan"));
        calls.addAll(calls("ci.yml", "run: ./mvnw org.example:scanner-maven-plugin:5.5.0:scan"));
        calls.addAll(calls("ci.yml", "run: ./mvnw org.example:scanner-maven-plugin:5.4.0:scan"));
        calls.addAll(calls("ci.yml", "run: ./mvnw org.example:other-maven-plugin:1.0.0:run"));

        assertEquals(List.of(
                        "ci.yml: org.example:scanner-maven-plugin:5.4.0:scan writes a version the root POM does not "
                                + "declare (POM: [5.5.0])",
                        "ci.yml: org.example:other-maven-plugin:1.0.0:run is not declared with a version in the root "
                                + "POM"),
                refusals(calls, declared));
    }

    @Test
    void theRuleIgnoresTimestampsActionReferencesAndUrls() {
        List<Call> calls = new ArrayList<>();
        calls.addAll(calls("a.ps1", "$stamp = Get-Date -Format 'yyyy-MM-ddTHH:mm:ss:fff'"));
        calls.addAll(calls("a.yml", "uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1"));
        calls.addAll(calls("a.sh", "curl https://repo.maven.apache.org/maven2/org/owasp:x:1.0:y"));
        calls.addAll(calls("a.sh", "jdbc:sqlite:target/x.db"));

        assertTrue(calls.isEmpty(), () -> "not a Maven plugin call: " + calls);
    }

    private static List<String> refusals(List<Call> calls, Map<String, Set<String>> declared) {
        List<String> refused = new ArrayList<>();
        for (Call call : calls) {
            Set<String> versions = declared.get(call.group() + ":" + call.artifact());
            if (versions == null || versions.isEmpty()) {
                refused.add(call.file() + ": " + call + " is not declared with a version in the root POM");
            } else if (call.version() != null && !versions.contains(call.version())) {
                refused.add(call.file() + ": " + call + " writes a version the root POM does not declare (POM: "
                        + versions + ")");
            }
        }
        return refused;
    }

    private static List<Call> calls(Path root) throws IOException {
        List<Call> calls = new ArrayList<>();
        for (Path file : RepositoryTree.files(root)) {
            String relative = root.relativize(file).toString().replace('\\', '/');
            boolean workflow = relative.startsWith(".github/workflows/") && relative.endsWith(".yml");
            boolean validator = relative.startsWith("scripts/") && (relative.endsWith(".sh") || relative.endsWith(".ps1"));
            if (workflow || validator) {
                calls.addAll(calls(relative, Files.readString(file)));
            }
        }
        return calls;
    }

    private static List<Call> calls(String file, String text) {
        List<Call> calls = new ArrayList<>();
        for (String line : text.split("\\R")) {
            if (line.stripLeading().startsWith("uses:") || line.stripLeading().startsWith("- uses:")) {
                continue;
            }
            Matcher call = PLUGIN_CALL.matcher(line);
            while (call.find()) {
                calls.add(new Call(file, call.group("group"), call.group("artifact"), call.group("version"),
                        call.group("goal")));
            }
        }
        return calls;
    }

    private static Map<String, Set<String>> declaredPluginVersions(String pom, Map<String, String> properties) {
        Map<String, Set<String>> declared = new TreeMap<>();
        Matcher plugin = PLUGIN_DECLARATION.matcher(pom);
        while (plugin.find()) {
            String body = plugin.group(1);
            String artifact = child(body, "artifactId");
            String version = child(body, "version");
            if (artifact == null || version == null) {
                continue;
            }
            String group = child(body, "groupId");
            declared.computeIfAbsent((group == null ? DEFAULT_PLUGIN_GROUP : group) + ":" + artifact,
                    key -> new TreeSet<>()).add(resolved(version, properties));
        }
        return declared;
    }

    private static String child(String body, String name) {
        Matcher element = Pattern.compile("<" + name + ">([^<>]+)</" + name + ">").matcher(withoutNested(body));
        return element.find() ? element.group(1).trim() : null;
    }

    /** The body of a {@code <plugin>} without its nested elements, so a dependency's version is not the plugin's. */
    private static String withoutNested(String body) {
        return body.replaceAll("(?s)<(dependencies|executions|configuration)>.*?</\\1>", "");
    }

    private static Map<String, String> properties(String pom) {
        Map<String, String> properties = new TreeMap<>();
        Matcher block = Pattern.compile("(?s)<properties>(.*?)</properties>").matcher(pom);
        while (block.find()) {
            Matcher property = PROPERTY_DECLARATION.matcher(block.group(1));
            while (property.find()) {
                properties.put(property.group(1), property.group(2).trim());
            }
        }
        return properties;
    }

    private static String resolved(String value, Map<String, String> properties) {
        Matcher reference = PROPERTY_REFERENCE.matcher(value);
        StringBuilder resolved = new StringBuilder();
        while (reference.find()) {
            reference.appendReplacement(resolved, Matcher.quoteReplacement(
                    properties.getOrDefault(reference.group(1), reference.group())));
        }
        reference.appendTail(resolved);
        return resolved.toString();
    }

    private static String withoutComments(String xml) {
        return xml.replaceAll("(?s)<!--.*?-->", "");
    }

    private record Call(String file, String group, String artifact, String version, String goal) {
        @Override
        public String toString() {
            return group + ":" + artifact + (version == null ? "" : ":" + version) + ":" + goal;
        }
    }
}
