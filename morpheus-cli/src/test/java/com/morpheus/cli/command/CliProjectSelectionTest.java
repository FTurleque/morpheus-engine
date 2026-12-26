package com.morpheus.cli.command;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which registered project a command works on when {@code --project} is absent: the only one whose local root is the
 * current directory or one of its ancestors, or none, never one of several.
 */
class CliProjectSelectionTest {
    private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");

    @TempDir
    Path tempDir;

    @Test
    void theRootAndADirectoryThreeLevelsUnderItSelectTheProject() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work/app"));
        Path nested = Files.createDirectories(root.resolve("a/b/c"));
        ProjectStoreEntry project = project(root);

        assertEquals(project.id(), select(root, project));
        assertEquals(project.id(), select(nested, project));
        assertEquals(project.id(), select(nested.resolve("../../x/.."), project));
    }

    @Test
    void anExplicitProjectIsUsedWithoutConsultingTheCurrentDirectory() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work/app"));
        ProjectSpecificationId other = ProjectSpecificationId.generate();
        CommandOptions options = CommandOptions.parse(
                List.of("--project", other.toString()), CommandOptions.Declared.values("project"));

        assertEquals(other, CliProjectSelection.of(options, directory(root)).among(List.of(project(root))));
        assertEquals(other, CliProjectSelection.of(options, new Properties()).among(List.of()));
    }

    @Test
    void aDirectoryOutsideEveryRootIsRefusedNamingTheDirectory() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work/app"));
        Path elsewhere = Files.createDirectories(tempDir.resolve("elsewhere"));

        CliFailure refused = assertThrows(CliFailure.class, () -> select(elsewhere, project(root)));

        assertEquals(CliExitCode.USAGE, refused.exitCode());
        assertEquals("--project is required: no registered project has the current directory " + elsewhere
                + " under its root", refused.getMessage());
    }

    @Test
    void aRootIsComparedByWholeNamesAndTheParentOfARootIsNotUnderIt() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work/app"));
        Path sibling = Files.createDirectories(tempDir.resolve("work/app-two"));

        assertNoCandidate(sibling, project(root));
        assertNoCandidate(root.getParent(), project(root));
    }

    @Test
    void nestedRootsAreRefusedNamingBothProjectsInTheOrderOfTheirIdentifiers() throws IOException {
        Path outer = Files.createDirectories(tempDir.resolve("work"));
        Path inner = Files.createDirectories(outer.resolve("app/module"));
        ProjectStoreEntry first = project(outer);
        ProjectStoreEntry second = project(outer.resolve("app"));

        CliFailure refused = assertThrows(CliFailure.class, () -> select(inner, second, first));

        assertEquals(CliExitCode.USAGE, refused.exitCode());
        assertEquals("--project is required: 2 registered projects have the current directory " + inner
                + " under their root: " + first.id() + ", " + second.id(), refused.getMessage());
    }

    @Test
    void twoProjectsOnOneRootAreRefusedNamingBoth() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work"));
        ProjectStoreEntry openspec = project(root);
        ProjectStoreEntry markdown = new ProjectStoreEntry(
                ProjectSpecificationId.generate(), openspec.rootLocator(), new ProviderId("structured-markdown"));

        CliFailure refused = assertThrows(CliFailure.class, () -> select(root, openspec, markdown));

        assertTrue(refused.getMessage().contains(openspec.id().toString()), refused.getMessage());
        assertTrue(refused.getMessage().contains(markdown.id().toString()), refused.getMessage());
    }

    @Test
    void aRootThatIsNotAnAbsoluteLocalPathIsNoCandidate() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work"));

        assertNoCandidate(root, project(new SourceLocator("git", root.toString())));
        assertNoCandidate(root, project(new SourceLocator("file", ".")));
        assertNoCandidate(root, project(new SourceLocator("file", "not\0a path")));
    }

    @Test
    void aRootThatNoLongerExistsLeavesTheOtherProjectsSelectable() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work"));
        ProjectStoreEntry deleted = project(tempDir.resolve("deleted"));
        ProjectStoreEntry kept = project(root);

        assertEquals(kept.id(), select(root, deleted, kept));
        assertNoCandidate(root, deleted);
    }

    @Test
    void aDirectoryReachedThroughALinkIsUnderTheRootItLeadsTo() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work/app"));
        Path inside = Files.createDirectories(root.resolve("inside"));
        Path elsewhere = Files.createDirectories(tempDir.resolve("elsewhere"));
        Path toRoot = link(tempDir.resolve("to-root"), root);
        Path outwards = link(root.resolve("outwards"), elsewhere);
        ProjectStoreEntry project = project(root);

        assertEquals(project.id(), select(toRoot.resolve("inside"), project));
        ProjectStoreEntry registeredThroughTheLink = project(toRoot);
        assertEquals(registeredThroughTheLink.id(), select(inside, registeredThroughTheLink));
        assertNoCandidate(outwards, project);
    }

    @Test
    void theCaseOfAPathFollowsThePlatform() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("Work"));
        Path otherCase = tempDir.resolve("work");
        ProjectStoreEntry project = project(root);

        if (WINDOWS) {
            assertEquals(project.id(), select(otherCase, project));
        } else {
            assertNoCandidate(otherCase, project);
        }
    }

    @Test
    void anUnknownCurrentDirectoryIsRefusedAsAMissingProjectBeforeAnyStoreIsRead() {
        CommandOptions none = CommandOptions.parse(List.of(), CommandOptions.Declared.values("project"));

        CliFailure refused = assertThrows(CliFailure.class, () -> CliProjectSelection.of(none, new Properties()));

        assertEquals(CliExitCode.USAGE, refused.exitCode());
        assertEquals("--project is required: the current directory is unknown", refused.getMessage());
    }

    @Test
    void theProjectsAreThoseOfTheStoreOfTheCommand() throws IOException {
        Path root = Files.createDirectories(tempDir.resolve("work"));
        ProjectStoreEntry project = project(root);
        CommandOptions none = CommandOptions.parse(List.of(), CommandOptions.Declared.values("project"));

        try (CliRuntime runtime = CliRuntime.open(tempDir.resolve("data/morpheus.db"), OperationalRecorder.noop())) {
            runtime.snapshots().putProject(project);

            assertEquals(project.id(), CliProjectSelection.of(none, directory(root)).in(runtime));
        }
    }

    private static void assertNoCandidate(Path directory, ProjectStoreEntry project) {
        CliFailure refused = assertThrows(CliFailure.class, () -> select(directory, project));
        assertTrue(refused.getMessage().contains("no registered project has the current directory"),
                refused.getMessage());
        assertFalse(refused.getMessage().contains(project.id().toString()), refused.getMessage());
    }

    private static ProjectSpecificationId select(Path directory, ProjectStoreEntry... projects) {
        CommandOptions none = CommandOptions.parse(List.of(), CommandOptions.Declared.values("project"));
        return CliProjectSelection.of(none, directory(directory)).among(List.of(projects));
    }

    private static Properties directory(Path directory) {
        Properties properties = new Properties();
        properties.setProperty("user.dir", directory.toString());
        return properties;
    }

    private static ProjectStoreEntry project(Path root) {
        return project(SourceLocator.file(root.toString()));
    }

    private static ProjectStoreEntry project(SourceLocator root) {
        return new ProjectStoreEntry(ProjectSpecificationId.generate(), root, new ProviderId("openspec"));
    }

    /** A junction on Windows, which any account may create; a symbolic link elsewhere. */
    private static Path link(Path link, Path target) throws IOException {
        if (!WINDOWS) {
            return Files.createSymbolicLink(link, target);
        }
        Path shell = Path.of(System.getenv("SystemRoot"), "System32", "cmd.exe");
        Process process = new ProcessBuilder(
                shell.toString(), "/d", "/c", "mklink", "/J", link.toString(), target.toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            assertEquals(0, process.waitFor(), "the junction was not created: " + link);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while creating " + link, interrupted);
        }
        return link;
    }
}
