package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A persistence rule that does not depend on the storage is decided once, by the type that carries the datum, and
 * asked by both stores; it is not written again in {@code store-memory} and in {@code store-sqlite} (AUD-QUA-33).
 *
 * <p>Intent: <em>no refusal message of at least 25 characters is a literal of a memory store and of its SQLite twin
 * unless only the storage can decide it.</em> It is a property of a name, not of a dependency: a message has no
 * hold on the bytecode, and a literal that is a compile-time constant is inlined by {@code javac}. The assertion is
 * therefore textual, on the string literals of the main sources of {@code com.morpheus.store.memory} and
 * {@code com.morpheus.store.sqlite.adapter}, comments and text blocks left out. The runtime package of the SQLite
 * store is not read: it holds no refusal of a write.</p>
 *
 * <p>Two declared lists name messages, not classes, so {@code ProductionClassListsArchitectureTest} does not govern
 * them. {@link #STORAGE_OWNED} is a table of facts: the refusals a store cannot hand to a type because the storage is
 * what knows, each with its category. {@link #AWAITING_A_MOVE} is a debt list: the refusals that depend on nothing
 * the storage knows and that both stores still write; it equals the measured set in both directions, and its size
 * equals {@link #AWAITING_A_MOVE_CEILING}, which only goes down. It is empty: every storage-independent refusal of the
 * stores of 18/12/2026 was moved to the type that carries its datum.</p>
 *
 * <p>Violation planted on 18/12/2026, then removed: the literal
 * {@code "policy scope exceeds a made-up budget: "} added to the {@code IllegalArgumentException} of a check of
 * {@code MemoryPolicyPackStore} and of {@code SqlitePolicyPackStore} made
 * {@link #everyMessageBothStoresWriteIsStorageOwnedOrAwaitingItsMove} fail, naming the message and both files.</p>
 */
class PersistenceInvariantOwnershipTest {

    /** What a store can only learn from the storage. */
    enum Ownership {
        MISSING_ROW,
        CONCURRENT_STATE,
        COLLISION,
        SEQUENCE_EXHAUSTION
    }

    private static final Path MEMORY_STORES = Path.of("morpheus-store-memory/src/main/java/com/morpheus/store/memory");
    private static final Path SQLITE_STORES =
            Path.of("morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter");
    private static final int MINIMUM_LENGTH = 25;
    private static final Pattern STRING_LITERAL = Pattern.compile("\"((?:[^\"\\\\\n]|\\\\.)*)\"");

    /** Refusals only the storage can decide, by the message both stores write, with the reason it is theirs. */
    static final Map<String, Ownership> STORAGE_OWNED = Map.ofEntries(
            // a row the write needs is absent
            Map.entry("policy activation does not exist: ", Ownership.MISSING_ROW),
            Map.entry("policy override does not exist: ", Ownership.MISSING_ROW),
            Map.entry("project is not a portfolio member: ", Ownership.MISSING_ROW),
            Map.entry("project not found for lifecycle mutation: ", Ownership.MISSING_ROW),
            Map.entry("project not found for specification version sequence: ", Ownership.MISSING_ROW),
            Map.entry("project not found for specification version: ", Ownership.MISSING_ROW),
            Map.entry("project not found for synchronization state: ", Ownership.MISSING_ROW),
            Map.entry("snapshot not found for composition state: ", Ownership.MISSING_ROW),
            Map.entry("snapshot not found for external reference: ", Ownership.MISSING_ROW),
            Map.entry("snapshot not found for traceability link: ", Ownership.MISSING_ROW),
            Map.entry("snapshot predecessor not found: ", Ownership.MISSING_ROW),
            Map.entry("specification version not found: ", Ownership.MISSING_ROW),
            Map.entry("specification version predecessor not found: ", Ownership.MISSING_ROW),
            Map.entry("snapshot has no specification version binding: ", Ownership.MISSING_ROW),
            // a stale revision or a state another writer changed
            Map.entry("stale saved view revision: expected ", Ownership.CONCURRENT_STATE),
            Map.entry("snapshot state changed: expected ", Ownership.CONCURRENT_STATE),
            Map.entry("active snapshot changed before activation", Ownership.CONCURRENT_STATE),
            Map.entry("active snapshot state is inconsistent for project ", Ownership.CONCURRENT_STATE),
            Map.entry("snapshot predecessor does not match expected active snapshot", Ownership.CONCURRENT_STATE),
            Map.entry("Expected lifecycle state ", Ownership.CONCURRENT_STATE),
            // an identity or a uniqueness the storage holds
            Map.entry("policy pack already exists: ", Ownership.COLLISION),
            Map.entry("saved view already exists: ", Ownership.COLLISION),
            Map.entry("project identity collision: ", Ownership.COLLISION),
            Map.entry("project root already registered by another identity: ", Ownership.COLLISION),
            Map.entry("snapshot identity collision: ", Ownership.COLLISION),
            Map.entry("entity version identity collision: ", Ownership.COLLISION),
            Map.entry("specification version identity collision: ", Ownership.COLLISION),
            Map.entry("external identity key already belongs to another MORPHEUS identity: ", Ownership.COLLISION),
            Map.entry("external reference identity collision in snapshot: ", Ownership.COLLISION),
            Map.entry("traceability link identity collision: ", Ownership.COLLISION),
            Map.entry("snapshot business content collision: ", Ownership.COLLISION),
            Map.entry("Idempotency key already belongs to a different command", Ownership.COLLISION),
            Map.entry("snapshot already bound to another specification version", Ownership.COLLISION),
            Map.entry("multiple CURRENT requirement versions for the same identity in one snapshot", Ownership.COLLISION),
            // a sequence the storage counts
            Map.entry("specification version sequence exhausted for project ", Ownership.SEQUENCE_EXHAUSTION));

    /** Storage-independent refusals both stores still write, by message. Only ever shorter. */
    static final Set<String> AWAITING_A_MOVE = Set.of();

    /** The size {@link #AWAITING_A_MOVE} is allowed. It is lowered with the list, never raised. */
    static final int AWAITING_A_MOVE_CEILING = 0;

    @Test
    void everyMessageBothStoresWriteIsStorageOwnedOrAwaitingItsMove() {
        Map<String, Set<String>> shared = sharedMessages(sources(MEMORY_STORES), sources(SQLITE_STORES));

        Set<String> unexplained = new TreeSet<>(shared.keySet());
        unexplained.removeAll(STORAGE_OWNED.keySet());
        unexplained.removeAll(AWAITING_A_MOVE);

        assertEquals(Set.of(), unexplained, () -> "a refusal both stores write is decided once by the type that carries "
                + "its datum, or declared in STORAGE_OWNED when only the storage can decide it: "
                + describe(unexplained, shared));
    }

    @Test
    void everyStorageOwnedRefusalIsStillWrittenByBothStores() {
        Map<String, Set<String>> shared = sharedMessages(sources(MEMORY_STORES), sources(SQLITE_STORES));

        Set<String> gone = new TreeSet<>(STORAGE_OWNED.keySet());
        gone.removeAll(shared.keySet());

        assertEquals(Set.of(), gone, "STORAGE_OWNED lists a message that both stores no longer write: remove it");
    }

    @Test
    void theRefusalsAwaitingTheirMoveAreExactlyThoseBothStoresStillWrite() {
        Map<String, Set<String>> shared = sharedMessages(sources(MEMORY_STORES), sources(SQLITE_STORES));

        Set<String> movedAlready = new TreeSet<>(AWAITING_A_MOVE);
        movedAlready.removeAll(shared.keySet());

        assertEquals(Set.of(), movedAlready, "AWAITING_A_MOVE lists a message that both stores no longer write: "
                + "remove it and lower AWAITING_A_MOVE_CEILING in the same change");
        assertEquals(Set.of(), intersection(AWAITING_A_MOVE, STORAGE_OWNED.keySet()),
                "a message is storage-owned or awaiting its move, not both");
    }

    @Test
    void theListOfRefusalsAwaitingTheirMoveEqualsItsCeiling() {
        assertEquals(AWAITING_A_MOVE_CEILING, AWAITING_A_MOVE.size(), "AWAITING_A_MOVE holds " + AWAITING_A_MOVE.size()
                + " messages for a ceiling of " + AWAITING_A_MOVE_CEILING + ": the list only shrinks, and its ceiling "
                + "follows it down in the same change");
    }

    @Test
    void aMessageCopiedIntoAMemoryStoreAndItsTwinIsRefusedByNamingBothFiles() {
        Map<String, String> memory = Map.of("MemoryAStore.java",
                "throw new IllegalArgumentException(\"policy scope exceeds a made-up budget: \" + limit);");
        Map<String, String> sqlite = Map.of("SqliteAStore.java",
                "throw new IllegalArgumentException(\"policy scope exceeds a made-up budget: \" + limit);");

        Map<String, Set<String>> shared = sharedMessages(memory, sqlite);

        assertEquals(Set.of("policy scope exceeds a made-up budget: "), shared.keySet());
        String description = describe(shared.keySet(), shared);
        assertTrue(description.contains("MemoryAStore.java") && description.contains("SqliteAStore.java"), description);
    }

    @Test
    void aLiteralWrittenByOneStoreOnlyOrShorterThanTheThresholdOrOutsideTheCodeIsNotShared() {
        Map<String, String> memory = Map.of("MemoryAStore.java", """
                // "a comment that is a long enough message"
                String text = \"""
                        "a text block line long enough here"
                        \""";
                throw new IllegalStateException("only the memory store says this message");
                throw new IllegalStateException("too short to count");
                throw new IllegalStateException("a message both stores write, long enough");
                """);
        Map<String, String> sqlite = Map.of("SqliteAStore.java", """
                // "a comment that is a long enough message"
                throw new IllegalStateException("too short to count");
                throw new IllegalStateException("a message both stores write, long enough");
                String other = "a text block line long enough here";
                """);

        assertEquals(Set.of("a message both stores write, long enough"), sharedMessages(memory, sqlite).keySet());
    }

    @Test
    void theCodeBetweenTwoLiteralsOfAConcatenationIsNotAMessage() {
        Map<String, String> store = Map.of("AStore.java",
                "return conflict(\"Expected revision \" + attempt.expectedRevision() + \" does not match \" + now);");

        assertEquals(Set.of(), sharedMessages(store, store).keySet(),
                "the pieces are 18 and 16 characters long, and the text between them is code");
    }

    /** The messages of {@code memory} that {@code sqlite} writes too, each with the files of both sides. */
    static Map<String, Set<String>> sharedMessages(Map<String, String> memory, Map<String, String> sqlite) {
        Map<String, Set<String>> memoryFiles = messages(memory);
        Map<String, Set<String>> sqliteFiles = messages(sqlite);
        Map<String, Set<String>> shared = new TreeMap<>();
        memoryFiles.forEach((message, files) -> {
            if (sqliteFiles.containsKey(message)) {
                Set<String> both = new TreeSet<>(files);
                both.addAll(sqliteFiles.get(message));
                shared.put(message, both);
            }
        });
        return shared;
    }

    private static Map<String, Set<String>> messages(Map<String, String> sources) {
        Map<String, Set<String>> byMessage = new TreeMap<>();
        sources.forEach((file, source) -> {
            Matcher literal = STRING_LITERAL.matcher(TestSourceText.codeAndStrings(source));
            while (literal.find()) {
                String message = literal.group(1);
                if (message.length() >= MINIMUM_LENGTH) {
                    byMessage.computeIfAbsent(message, ignored -> new TreeSet<>()).add(file);
                }
            }
        });
        return byMessage;
    }

    private static Map<String, String> sources(Path directory) {
        Path root = RepositoryRoot.locate().resolve(directory);
        try (Stream<Path> tree = Files.list(root)) {
            return tree.filter(path -> path.getFileName().toString().endsWith(".java")).sorted()
                    .collect(Collectors.toMap(path -> path.getFileName().toString(), PersistenceInvariantOwnershipTest::read,
                            (left, right) -> left, TreeMap::new));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static String describe(Set<String> messages, Map<String, Set<String>> shared) {
        return messages.stream()
                .map(message -> "\"" + message + "\" in " + shared.get(message))
                .collect(Collectors.joining("; "));
    }

    private static Set<String> intersection(Set<String> left, Set<String> right) {
        Set<String> common = new TreeSet<>(left);
        common.retainAll(right);
        return common;
    }
}
