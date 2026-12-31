package com.morpheus.architecture;

import com.morpheus.application.provider.RegisteredWorkspace;
import com.morpheus.application.provider.RegisteredWorkspaceUnavailableException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.tngtech.archunit.core.domain.JavaAccess.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Which directory a registered project is read from, and what is refused when there is none, is decided by
 * {@link RegisteredWorkspace}.
 *
 * <p>Intent of the first rule: <em>no transport reads the registered root of a project, but the classes named here with
 * their reason.</em> It is a rule on the compiled access, so a mention in a text is not concerned, a private helper of
 * any name is seen, and a method reference counts as a call. Broken before acceptance, 30/12/2026:
 * {@code project.rootLocator()}, then {@code Optional.of(project).map(ProjectStoreEntry::rootLocator)}, written in
 * {@code MorpheusProjectSyncApiService} failed it, and it named the class.</p>
 *
 * <p>Intent of the second rule: <em>only the CLI takes the registered root from the refusal,</em> its caller being the only
 * one who owns the machine. Broken the same way, by a call and by a reference to {@code registeredRoot} written in
 * {@code McpProjectWorkspace}. An entry of the list for a class that does not read the root,
 * {@code MorpheusChangeCli}, failed the test on the entries that same day.</p>
 *
 * <p>Intent of the third rule: <em>one class of the HTTP adapter asks for the directory of a project,</em> the one that
 * applies the allowed roots of a remote server to it. Broken the same way, by a call and by a reference to {@code
 * directoryOf} written in {@code MorpheusProjectSyncApiService}.</p>
 */
class RegisteredWorkspaceHasOneResolverArchitectureTest {
    private static final String CLI = "com.morpheus.cli";
    private static final String API = "com.morpheus.api";
    private static final String MCP = "com.morpheus.mcp";

    /** The transports that read the root for something else than the directory a project is read from. */
    private static final Map<String, String> OTHER_READERS_OF_THE_ROOT = Map.of(
            CLI + ".command.CliProjectSelection", "compares each root with the current directory to select a project",
            CLI + ".command.MorpheusProjectCli", "displays the root each project was registered with",
            MCP + ".MorpheusProjectMcpTools", "displays the root each project was registered with",
            API + ".MorpheusProjectRegistryApiService", "displays the last name of the root, never its path");

    /** A call or a method reference. */
    private static final DescribedPredicate<JavaAccess<?>> THE_REGISTERED_ROOT = target(name("rootLocator"))
            .and(target(owner(assignableTo(ProjectStoreEntry.class))));

    private static final DescribedPredicate<JavaAccess<?>> THE_ROOT_OF_THE_REFUSAL = target(name("registeredRoot"))
            .and(target(owner(assignableTo(RegisteredWorkspaceUnavailableException.class))));

    private static final DescribedPredicate<JavaAccess<?>> THE_DIRECTORY_OF_A_PROJECT = target(name("directoryOf"))
            .and(target(owner(assignableTo(RegisteredWorkspace.class))));

    private static final DescribedPredicate<JavaClass> NOT_NAMED = DescribedPredicate.describe(
            "are not named in OTHER_READERS_OF_THE_ROOT",
            candidate -> !OTHER_READERS_OF_THE_ROOT.containsKey(candidate.getFullName()));

    private final JavaClasses production = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    @Test
    void aTransportThatIsNotNamedDoesNotReadTheRegisteredRootOfAProject() {
        for (String transport : new String[] {CLI, API, MCP}) {
            assertFalse(production.that(resideInAnyPackage(transport + "..")).isEmpty(),
                    "no class was examined in " + transport);
        }
        classes()
                .that().areAssignableTo(RegisteredWorkspace.class)
                .should().accessTargetWhere(THE_REGISTERED_ROOT)
                .because("the rule below bans the call this class makes: it would ban nothing once the entry renames it")
                .check(production);
        noClasses()
                .that().resideInAnyPackage(CLI + "..", API + "..", MCP + "..")
                .and(NOT_NAMED)
                .should().accessTargetWhere(THE_REGISTERED_ROOT)
                .because("RegisteredWorkspace.directoryOf gives the directory of a project and words its refusal once for "
                        + "the three surfaces; a class that reads the root for another purpose is named in "
                        + "OTHER_READERS_OF_THE_ROOT with its reason")
                .check(production);
    }

    @Test
    void everyNamedTransportStillReadsTheRegisteredRootOfAProject() {
        assertFalse(OTHER_READERS_OF_THE_ROOT.isEmpty());
        OTHER_READERS_OF_THE_ROOT.keySet().forEach(named -> classes()
                .that().haveFullyQualifiedName(named)
                .should().accessTargetWhere(THE_REGISTERED_ROOT)
                .because("an entry of OTHER_READERS_OF_THE_ROOT that no longer reads the root is removed from it")
                .check(production));
    }

    @Test
    void onlyTheClassThatAppliesTheAllowedRootsAsksForTheDirectoryInTheHttpAdapter() {
        String owner = API + ".ApiProjectWorkspace";
        classes()
                .that().haveFullyQualifiedName(owner)
                .should().accessTargetWhere(THE_DIRECTORY_OF_A_PROJECT)
                .because("the rule below bans the call this class makes: it would ban nothing once it is renamed")
                .check(production);
        noClasses()
                .that().resideInAPackage(API + "..")
                .and().doNotHaveFullyQualifiedName(owner)
                .should().accessTargetWhere(THE_DIRECTORY_OF_A_PROJECT)
                .because("ApiProjectWorkspace.of applies the allowed roots of a remote server to the directory; a service "
                        + "that asks the application for it itself would read outside them")
                .check(production);
    }

    @Test
    void onlyTheCliTakesTheRegisteredRootFromTheRefusal() {
        classes()
                .that().haveFullyQualifiedName(CLI + ".command.ProjectWorkspace")
                .should().accessTargetWhere(THE_ROOT_OF_THE_REFUSAL)
                .because("the rule below bans the call this class makes: it would ban nothing once it is renamed")
                .check(production);
        noClasses()
                .that().resideInAnyPackage(API + "..", MCP + "..")
                .should().accessTargetWhere(THE_ROOT_OF_THE_REFUSAL)
                .because("a caller of HTTP or MCP gave an identifier: the answer names the project, never a path of the "
                        + "server")
                .check(production);
    }
}
