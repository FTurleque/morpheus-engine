package com.morpheus.integration.minos;

import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.security.ServerLocationDisclosure;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The answers one version of a peer gave about the neutral project, as versioned files: a sheet that says which peer
 * answered, its {@code tools/list}, and for each required tool the arguments sent and the text returned.
 */
record PeerRecording(SortedMap<String, String> files) {
    static final String SHEET = "peer.properties";
    static final String TOOLS_LIST = "tools-list.json";
    static final String ROOT_MARKER = "<neutral-project>";

    static final String PEER_NAME = "peer.name";
    static final String PEER_VERSION = "peer.version";
    static final String PEER_COMMIT = "peer.commit";
    static final String PEER_COMMIT_SOURCE = "peer.commit.source";
    static final String PEER_JAR_SHA256 = "peer.jar.sha256";
    static final String RECORDED_ON = "recorded.on";
    static final String NEUTRAL_PROJECT_SHA256 = "neutral-project.sha256";
    static final String ROOT_REPLACED_BY = "neutral-project.root.replaced-by";
    static final String ROOT_REPLACEMENTS = "neutral-project.root.replacements";

    private static final Map<String, Pattern> SHEET_VALUES = new TreeMap<>(Map.of(
            PEER_NAME, Pattern.compile("\\S+"),
            PEER_VERSION, Pattern.compile("\\S+"),
            PEER_COMMIT, Pattern.compile("[0-9a-f]{40}"),
            PEER_COMMIT_SOURCE, Pattern.compile("manifest|deduced"),
            PEER_JAR_SHA256, Pattern.compile("[0-9a-f]{64}"),
            RECORDED_ON, Pattern.compile("\\d{4}-\\d{2}-\\d{2}"),
            NEUTRAL_PROJECT_SHA256, Pattern.compile("[0-9a-f]{64}"),
            ROOT_REPLACED_BY, Pattern.compile(Pattern.quote(ROOT_MARKER)),
            ROOT_REPLACEMENTS, Pattern.compile("\\d+")));

    /** A POSIX root the shared predicate does not see when another delimiter than a space or a quote precedes it. */
    private static final Pattern POSIX_ROOT = Pattern.compile(
            "(?<![A-Za-z0-9_.-])/(?:home|users|root|mnt|media|tmp|var|opt|etc|usr|srv|private|volumes)(?:/|$)",
            Pattern.CASE_INSENSITIVE);

    /** A path that starts at the neutral project and climbs out of it. */
    private static final Pattern OUT_OF_THE_ROOT = Pattern.compile(Pattern.quote(ROOT_MARKER) + "[^\\s\"]*/\\.\\.(?:/|$)");

    /** What the shared predicate takes for a location and is none: a web address, a slash between two words. */
    private static final Pattern NOT_A_LOCATION = Pattern.compile("\\bhttps?://| / ", Pattern.CASE_INSENSITIVE);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    PeerRecording {
        files = Collections.unmodifiableSortedMap(new TreeMap<>(files));
    }

    static PeerRecording read(Path directory) throws IOException {
        SortedMap<String, String> files = new TreeMap<>();
        try (Stream<Path> entries = Files.list(directory)) {
            for (Path file : entries.toList()) {
                files.put(file.getFileName().toString(), Files.readString(file));
            }
        }
        return new PeerRecording(files);
    }

    void write(Path directory) throws IOException {
        Files.createDirectories(directory);
        for (Map.Entry<String, String> file : files.entrySet()) {
            Files.writeString(directory.resolve(file.getKey()), file.getValue());
        }
    }

    static String requestOf(String tool) {
        return tool + ".request.json";
    }

    static String responseOf(String tool) {
        return tool + ".response.json";
    }

    PeerRecording with(String file, String text) {
        SortedMap<String, String> changed = new TreeMap<>(files);
        changed.put(file, text);
        return new PeerRecording(changed);
    }

    PeerRecording without(String file) {
        SortedMap<String, String> changed = new TreeMap<>(files);
        changed.remove(file);
        return new PeerRecording(changed);
    }

    /** What makes this recording unfit as evidence, each problem naming its file or its tool; empty when it is fit. */
    List<String> problems(String peer, Map<String, List<ReadField>> readFields) {
        List<String> problems = new ArrayList<>();
        sheetProblems(peer, problems);
        toolProblems(peer, readFields, problems);
        files.forEach((name, text) -> {
            if (namesALocation(name, text)) {
                problems.add(name + ": names a location of the machine it was recorded on");
            }
        });
        return List.copyOf(problems);
    }

    private void sheetProblems(String peer, List<String> problems) {
        String text = files.get(SHEET);
        if (text == null) {
            problems.add(SHEET + ": is missing");
            return;
        }
        Properties sheet = properties(text);
        SHEET_VALUES.forEach((key, form) -> {
            String value = sheet.getProperty(key, "").trim();
            if (value.isEmpty()) {
                problems.add(SHEET + ": " + key + " is missing");
            } else if (!form.matcher(value).matches()) {
                problems.add(SHEET + ": " + key + " is malformed");
            }
        });
        if (!peer.equals(sheet.getProperty(PEER_NAME, peer))) {
            problems.add(SHEET + ": " + PEER_NAME + " is not " + peer);
        }
    }

    private void toolProblems(String peer, Map<String, List<ReadField>> readFields, List<String> problems) {
        List<String> listed = parsed(TOOLS_LIST, problems).path("tools").valueStream()
                .map(tool -> tool.path("name").asString("")).toList();
        new TreeMap<>(readFields).forEach((tool, fields) -> {
            String subject = peer + " " + tool;
            if (!listed.contains(tool)) {
                problems.add(subject + ": is absent from " + TOOLS_LIST);
            }
            if (!files.containsKey(requestOf(tool)) || !files.containsKey(responseOf(tool))) {
                problems.add(subject + ": has no recorded answer");
                return;
            }
            parsed(requestOf(tool), problems);
            JsonNode answer = parsed(responseOf(tool), problems);
            fields.forEach(field -> field.check(answer, problem -> problems.add(subject + ": " + problem)));
        });
    }

    private JsonNode parsed(String file, List<String> problems) {
        String text = files.get(file);
        if (text == null) {
            problems.add(file + ": is missing");
            return JSON.missingNode();
        }
        try {
            return JSON.readTree(text);
        } catch (RuntimeException notJson) {
            problems.add(file + ": is not JSON");
            return JSON.missingNode();
        }
    }

    static Properties properties(String text) {
        Properties properties = new Properties();
        try {
            properties.load(new StringReader(text));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return properties;
    }

    /** Whether a decoded value of the file names a location: an escaped path is only visible once it is decoded. */
    static boolean namesALocation(String file, String text) {
        if (file.endsWith(".properties")) {
            return properties(text).values().stream().anyMatch(value -> namesALocation((String) value));
        }
        try {
            return anyText(JSON.readTree(text), PeerRecording::namesALocation);
        } catch (RuntimeException notJson) {
            return namesALocation(text);
        }
    }

    private static boolean namesALocation(String value) {
        String candidate = NOT_A_LOCATION.matcher(value.replace(ROOT_MARKER, "neutral-project")).replaceAll(" ");
        return ServerLocationDisclosure.namesAServerLocation(candidate) || POSIX_ROOT.matcher(candidate).find()
                || OUT_OF_THE_ROOT.matcher(value).find();
    }

    static boolean anyText(JsonNode node, Predicate<String> test) {
        if (node.isString()) {
            return test.test(node.stringValue());
        }
        if (node.isObject() && node.propertyNames().stream().anyMatch(test)) {
            return true;
        }
        return node.valueStream().anyMatch(child -> anyText(child, test));
    }

    /** The digest of a project as it lies: relative paths and texts, whatever the line endings of the checkout. */
    static String treeDigest(Path root) throws IOException {
        return treeDigest(root, UnaryOperator.identity());
    }

    /**
     * The digest of the project the versioned tree stands for. That tree carries a {@code .txt} suffix and keeps its
     * classes under {@code main} and {@code test}, so that no control of the repository takes it for a module or for
     * production sources. Only that tree is read this way: a copy left in its layout has another digest.
     */
    static String versionedTreeDigest(Path root) throws IOException {
        return treeDigest(root, path -> path.replaceFirst("\\.txt$", "").replaceFirst("^(main|test)/", "src/$1/java/"));
    }

    private static String treeDigest(Path root, UnaryOperator<String> projectPath) throws IOException {
        List<Path> sources;
        try (Stream<Path> tree = Files.walk(root)) {
            sources = tree.filter(Files::isRegularFile).toList();
        }
        SortedMap<String, String> texts = new TreeMap<>();
        for (Path source : sources) {
            String path = projectPath.apply(root.relativize(source).toString().replace('\\', '/'));
            String text = new String(Files.readAllBytes(source), StandardCharsets.UTF_8).replace("\r\n", "\n");
            if (texts.put(path, text) != null) {
                throw new IllegalStateException("two files of the tree stand for " + path);
            }
        }
        StringBuilder tree = new StringBuilder();
        texts.forEach((path, text) -> tree.append(path).append('\0').append(text).append('\0'));
        return TextDigest.sha256(tree.toString());
    }

    /**
     * A field the gateway reads in a tool's answer, {@code []} standing for every element of a list. Read as absent, it
     * would become {@code null} or zero without a failure.
     */
    record ReadField(String path, Kind kind) {
        enum Kind {
            TEXT(JsonNode::isString),
            INTEGER(JsonNode::isIntegralNumber),
            NUMBER(JsonNode::isNumber),
            BOOLEAN(JsonNode::isBoolean),
            OBJECT(JsonNode::isObject),
            /** A list the recording must fill: an empty one would prove nothing of its elements. */
            FILLED_LIST(node -> node.isArray() && !node.isEmpty()),
            LIST(JsonNode::isArray);

            private final Predicate<JsonNode> test;

            Kind(Predicate<JsonNode> test) {
                this.test = test;
            }
        }

        static ReadField text(String path) {
            return new ReadField(path, Kind.TEXT);
        }

        void check(JsonNode answer, Consumer<String> problems) {
            check(List.of(answer), new ArrayList<>(Arrays.asList(path.split("\\."))), problems);
        }

        private void check(List<JsonNode> parents, List<String> steps, Consumer<String> problems) {
            String step = steps.removeFirst();
            boolean everyElement = step.endsWith("[]");
            String name = everyElement ? step.substring(0, step.length() - 2) : step;
            List<JsonNode> found = parents.stream().map(parent -> name.isEmpty() ? parent : parent.path(name)).toList();
            if (everyElement) {
                found = found.stream().flatMap(JsonNode::valueStream).toList();
            }
            if (found.isEmpty() || found.stream().anyMatch(JsonNode::isMissingNode)) {
                problems.accept("field " + path + " is absent");
            } else if (!steps.isEmpty()) {
                check(found, steps, problems);
            } else if (!found.stream().allMatch(kind.test)) {
                problems.accept("field " + path + " is not " + kind);
            }
        }
    }
}
