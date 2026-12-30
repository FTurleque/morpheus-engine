package com.morpheus.architecture;

import com.morpheus.application.query.NamedChangePage;
import com.morpheus.application.store.RegisteredProjects;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaAccess.Predicates.target;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Whether a project exists, and what a transport says when it does not, is decided by {@link RegisteredProjects}.
 *
 * <p>Intent of the first rule: <em>no transport looks a project up by its identifier in the store.</em> It is a rule on
 * the compiled access, so a mention in a text is not concerned, a private helper of any name is seen, and a method
 * reference counts as a call. Broken before acceptance, 30/12/2026: {@code runtime.snapshots().findProject(projectId)},
 * then {@code runtime.snapshots()::findProject}, written in {@code MorpheusSyncStatusMcpTools} failed it, and it named the
 * class.</p>
 *
 * <p>Intent of the second rule: <em>no transport takes the page of a named change without saying whether the change
 * exists.</em> The page of an absent change is empty, as that of a change that owns nothing. Broken the same way, by a
 * call and by a reference to {@code pageWhateverTheStanding} written in {@code MorpheusAcceptanceCriteriaMcpTools}.</p>
 */
class ProjectExistenceHasOneResolverArchitectureTest {
    private static final String[] TRANSPORTS = {"com.morpheus.cli..", "com.morpheus.api..", "com.morpheus.mcp.."};
    private static final String LOOKUP = "findProject";
    private static final String UNCHECKED_PAGE = "pageWhateverTheStanding";

    /** A call or a method reference, on the port or on a store that implements it. */
    private static final DescribedPredicate<JavaAccess<?>> LOOKUP_IN_A_STORE = target(name(LOOKUP))
            .and(target(owner(assignableTo(SpecificationKnowledgeStore.class))));

    private final JavaClasses production = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    @Test
    void noTransportLooksAProjectUpByItsIdentifier() {
        for (String transport : TRANSPORTS) {
            assertFalse(production.that(resideInAnyPackage(transport)).isEmpty(), "no class was examined in " + transport);
        }
        classes()
                .that().areAssignableTo(RegisteredProjects.class)
                .should().accessTargetWhere(LOOKUP_IN_A_STORE)
                .because("the rule below bans the call this class makes: it would ban nothing once the port renames it")
                .check(production);
        noClasses()
                .that().resideInAnyPackage(TRANSPORTS)
                .should().accessTargetWhere(LOOKUP_IN_A_STORE)
                .because("RegisteredProjects, which the runtime of the transport exposes, looks a project up and words the "
                        + "refusal once for the three surfaces")
                .check(production);
    }

    @Test
    void noTransportTakesThePageOfAChangeItDidNotCheck() {
        classes()
                .that().areAssignableTo(NamedChangePage.class)
                .should().accessTargetWhere(target(name(UNCHECKED_PAGE)))
                .because("the rule below bans the method this class declares: it would ban nothing once it is renamed")
                .check(production);
        noClasses()
                .that().resideInAnyPackage(TRANSPORTS)
                .should().accessTargetWhere(target(name(UNCHECKED_PAGE))
                        .and(target(owner(assignableTo(NamedChangePage.class)))))
                .because("NamedChangePage.requirePage refuses an absent change; the raw page reads as a change that owns "
                        + "nothing")
                .check(production);
    }
}
