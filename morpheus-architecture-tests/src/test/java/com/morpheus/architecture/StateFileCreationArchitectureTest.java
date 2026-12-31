package com.morpheus.architecture;

import com.morpheus.application.files.LocalWritePermissionHardener;
import com.tngtech.archunit.core.domain.AccessTarget;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.nio.channels.AsynchronousFileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The files and directories that hold the state and the journals of MORPHEUS have one creator,
 * {@link LocalWritePermissionHardener}.
 *
 * <p>A file created with the permissions the process gives any file is open to the other accounts until it is
 * restricted, and a descriptor obtained meanwhile reads what is written afterwards. The rules refuse the calls of the
 * JDK that create a file or a directory, or replace one by a copy, whether called or passed as a method reference.</p>
 *
 * <p>A channel creates a file when it is given {@code StandardOpenOption.CREATE}, and SQLite when it connects to a
 * missing one: the classes that do either are named, each with the reason why it leaves nothing open. The remote
 * packages and the store may not write through {@code Files.writeString} either; the package of the local API may,
 * where the file exists already and the call does not ask for its creation.</p>
 *
 * <p>Inside a named class the rules do not tell which file is opened, and they do not see one that SQLite creates by
 * itself, such as {@code -journal} or the target of {@code VACUUM INTO}: the tests of the store observe those.</p>
 */
class StateFileCreationArchitectureTest {
    private static final List<String> LOCAL_API = List.of("com.morpheus.api.local..");
    private static final List<String> STATE_AND_JOURNALS = List.of(
            "com.morpheus.store.sqlite..",
            "com.morpheus.application.operability..",
            "com.morpheus.api.remote..");
    private static final Set<String> CREATORS = Set.of("createFile", "createTempFile", "createTempDirectory",
            "createDirectory", "createDirectories", "copy", "newOutputStream", "newBufferedWriter", "newByteChannel",
            "write");
    private static final Set<String> STREAMS = Set.of(
            FileOutputStream.class.getName(), FileWriter.class.getName(), RandomAccessFile.class.getName());
    private static final Set<String> FILE_CREATORS = Set.of("createNewFile", "createTempFile", "mkdir", "mkdirs");
    private static final Set<String> PRINTERS = Set.of(PrintWriter.class.getName(), PrintStream.class.getName());
    private static final Set<String> CREATING_OPTIONS = Set.of("CREATE", "CREATE_NEW");

    /** The classes that let a channel create its file, which is a lock and stays empty. */
    private static final Map<String, String> LOCK_FILE_OPENERS = Map.of(
            "SqliteDatabaseLease", "the lock of the database",
            "SqliteServerMaintenance", "the lock of the server",
            "RemoteIdentityFileStore", "the lock of the identity file");

    /** The classes that connect to a database file, which exists and is private or is only read. */
    private static final Map<String, String> DATABASE_CONNECTORS = Map.of(
            "SqliteDatabaseSecurity", "creates the database private before it connects",
            "SqlitePreMigrationCopy", "verifies the copy it created private",
            "SqliteServerMaintenance", "verifies a backup that exists");

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus.store.sqlite", "com.morpheus.application.operability",
                    "com.morpheus.api.remote", "com.morpheus.api.local");

    /**
     * Seen failing with a class planted in {@code com.morpheus.store.sqlite.runtime} that called
     * {@code Files.createTempFile} and passed {@code Files::createDirectories}: the rule names it for both.
     */
    @Test
    void noStateOrJournalFileIsCreatedOutsideTheHardener() {
        ruleOver(Stream.concat(STATE_AND_JOURNALS.stream(), LOCAL_API.stream()).toList(), CREATORS).check(classes);
    }

    @Test
    void noStateOrJournalFileIsWrittenByACallThatCreatesItWhenMissing() {
        ruleOver(STATE_AND_JOURNALS, Set.of("writeString")).check(classes);
    }

    @Test
    void onlyTheLockFilesAreCreatedByAChannel() {
        assertEquals(new TreeSet<>(LOCK_FILE_OPENERS.keySet()), namesOf(classes.stream()
                .filter(StateFileCreationArchitectureTest::readsACreatingOption)),
                "a channel that creates its file gives it the permissions of any file: only an empty lock may be one");
    }

    @Test
    void onlyTheNamedClassesConnectToADatabaseFile() {
        assertEquals(new TreeSet<>(DATABASE_CONNECTORS.keySet()), namesOf(classes.stream()
                .filter(StateFileCreationArchitectureTest::connectsToADatabase)),
                "SQLite creates a missing database with the permissions of any file: a connection starts from a file "
                        + "that exists");
    }

    /** A package that no longer creates anything through the hardener would satisfy the rules without proving them. */
    @Test
    void everyPackageUnderTheRuleHasAClassThatCreatesItsFilesThroughTheHardener() {
        for (String underTheRule : Stream.concat(STATE_AND_JOURNALS.stream(), LOCAL_API.stream()).toList()) {
            String root = underTheRule.substring(0, underTheRule.length() - 2);
            assertTrue(classes.stream()
                            .filter(type -> type.getPackageName().startsWith(root))
                            .flatMap(type -> type.getMethodCallsFromSelf().stream())
                            .anyMatch(call -> call.getTargetOwner().isEquivalentTo(LocalWritePermissionHardener.class)
                                    && call.getName().startsWith("createPrivateFile")),
                    () -> "no class of " + root + " creates a file through the hardener");
        }
    }

    @Test
    void theRuleSeesEveryFormThatCreatesAFile() {
        JavaClasses planted = new ClassFileImporter().importClasses(Planted.class);

        List<String> violations = classes().should(notCreateAFile(CREATORS)).evaluate(planted)
                .getFailureReport().getDetails();

        assertEquals(9, violations.size(), violations::toString);
        assertTrue(violations.stream().allMatch(line -> line.contains("Planted")), violations::toString);
        assertTrue(readsACreatingOption(planted.get(Planted.class)));
        assertTrue(connectsToADatabase(planted.get(Planted.class)));
    }

    private static boolean readsACreatingOption(JavaClass type) {
        return type.getFieldAccessesFromSelf().stream()
                .anyMatch(access -> access.getTargetOwner().isEquivalentTo(StandardOpenOption.class)
                        && CREATING_OPTIONS.contains(access.getName()));
    }

    private static boolean connectsToADatabase(JavaClass type) {
        return Stream.of(type.getMethodCallsFromSelf(), type.getMethodReferencesFromSelf())
                .flatMap(Set::stream)
                .anyMatch(access -> access.getTargetOwner().isEquivalentTo(DriverManager.class)
                        || access.getTargetOwner().isAssignableTo(DataSource.class)
                        || access.getTargetOwner().isAssignableTo(Driver.class));
    }

    private static Set<String> namesOf(Stream<JavaClass> types) {
        return types.map(type -> type.getName().substring(type.getPackageName().length() + 1).replaceAll("\\$.*", ""))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static boolean createsAFile(AccessTarget target, Set<String> creators) {
        return target.getOwner().isEquivalentTo(Files.class) && creators.contains(target.getName())
                || target.getOwner().isEquivalentTo(File.class) && FILE_CREATORS.contains(target.getName())
                || target.getOwner().isEquivalentTo(AsynchronousFileChannel.class) && target.getName().equals("open");
    }

    /** A printer creates a file when it is given a path or a file, and none when it wraps a stream. */
    private static boolean opensAFile(AccessTarget.CodeUnitAccessTarget constructor) {
        String type = constructor.getOwner().getName();
        return STREAMS.contains(type) || PRINTERS.contains(type)
                && (constructor.getRawParameterTypes().getFirst().isEquivalentTo(String.class)
                        || constructor.getRawParameterTypes().getFirst().isEquivalentTo(File.class));
    }

    private static ArchRule ruleOver(List<String> packages, Set<String> creators) {
        return classes()
                .that().resideInAnyPackage(packages.toArray(String[]::new))
                .should(notCreateAFile(creators))
                .because("a state or journal file is created private by LocalWritePermissionHardener: restricted after "
                        + "its creation, another account can already hold it open");
    }

    private static ArchCondition<JavaClass> notCreateAFile(Set<String> creators) {
        return new ArchCondition<>("not create a file or a directory with the permissions of any file") {
            @Override
            public void check(JavaClass type, ConditionEvents events) {
                Stream.of(type.getMethodCallsFromSelf(), type.getMethodReferencesFromSelf())
                        .flatMap(Set::stream)
                        .filter(access -> createsAFile(access.getTarget(), creators))
                        .forEach(access -> events.add(SimpleConditionEvent.violated(type, access.getDescription())));
                Stream.of(type.getConstructorCallsFromSelf(), type.getConstructorReferencesFromSelf())
                        .flatMap(Set::stream)
                        .filter(access -> opensAFile(access.getTarget()))
                        .forEach(access -> events.add(SimpleConditionEvent.violated(type, access.getDescription())));
            }
        };
    }

    /** Never run: the forms the condition must refuse. */
    private static final class Planted {
        private static Path call(Path directory) throws IOException {
            return Files.createTempFile(directory, "state", ".db");
        }

        private static Function<String, Object> reference() {
            return name -> {
                try (FileOutputStream stream = new FileOutputStream(name)) {
                    return stream;
                } catch (IOException failure) {
                    return failure;
                }
            };
        }

        private static void javaIo(File file, OutputStream stream) throws IOException {
            file.createNewFile();
            file.mkdirs();
            File.createTempFile("state", ".db", file);
            new PrintWriter(file).close();
            new PrintStream(file.getPath()).close();
            new PrintStream(stream).close();
        }

        private static void channelsAndConnection(Path file) throws IOException, SQLException {
            AsynchronousFileChannel.open(file, StandardOpenOption.CREATE).close();
            DriverManager.getConnection("jdbc:sqlite:" + file).close();
        }

        private static Creation methodReference() {
            return Files::createDirectories;
        }

        @FunctionalInterface
        private interface Creation {
            Path create(Path directory, java.nio.file.attribute.FileAttribute<?>... attributes) throws IOException;
        }
    }
}
