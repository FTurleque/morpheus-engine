package com.morpheus.architecture;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.SuppressedFailureFamily;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A family of suppressed failures the product announces is one it emits, and one the operator can read about.
 *
 * <p>The operability page tells the operator what each counter means. A family no production class records is a
 * counter that never moves, a family without a row is a counter nobody can interpret, and a row without a family, or
 * with the counter of another one, describes a behaviour the product does not have.</p>
 *
 * <p>The emitter is read in the bytecode: an enum constant is not inlined, so each use of it is an access to its
 * field, and the method that reads it must also call the recorder. A family that is only compared, or named in a
 * {@code switch}, is not emitted. Two things stay out of reach: a method that records one family and merely mentions
 * another counts for both, and nothing proves that the product reaches the call at run time. The page is read as
 * text, the only hold on a Markdown table.</p>
 */
class SuppressedFailureFamilyEmitterArchitectureTest {
    private static final String PAGE = "docs/developer/OPERABILITY.md";
    private static final String TABLE_HEADER = "| Famille | Compteur |";
    private static final Set<String> RECORDING_METHODS = Set.of("suppressed", "suppressing");

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    @Test
    void everyDeclaredFamilyIsRecordedByAProductionClassOtherThanItsDeclaration() {
        JavaClass declaration = PRODUCTION.get(SuppressedFailureFamily.class);
        Set<String> withoutEmitter = new TreeSet<>();
        for (SuppressedFailureFamily family : declaredFamilies()) {
            boolean recorded = declaration.getField(family.name()).getAccessesToSelf().stream()
                    .filter(access -> !access.getOriginOwner().equals(declaration))
                    .anyMatch(access -> callsTheRecorder(access.getOrigin()));
            if (!recorded) {
                withoutEmitter.add(family.name());
            }
        }

        assertEquals(Set.of(), withoutEmitter, "no production method hands these families to OperationalRecorder "
                + RECORDING_METHODS.stream().sorted().toList() + ", so their counters never move: record the failure "
                + "they describe, or remove the family and its row in " + PAGE);
    }

    @Test
    void everyDeclaredFamilyHasExactlyOneRowInTheOperabilityPage() throws IOException {
        List<Row> rows = describedFamilies();
        Set<String> notDescribedOnce = new TreeSet<>();
        for (SuppressedFailureFamily family : declaredFamilies()) {
            if (rows.stream().filter(row -> row.key().equals(family.key())).count() != 1) {
                notDescribedOnce.add(family.key());
            }
        }

        assertEquals(Set.of(), notDescribedOnce, "each family has one row, and only one, in the table of " + PAGE
                + " that says what a non-zero counter means");
    }

    @Test
    void everyRowOfTheOperabilityPageNamesADeclaredFamily() throws IOException {
        Set<String> withoutFamily = new TreeSet<>();
        describedFamilies().forEach(row -> withoutFamily.add(row.key()));
        for (SuppressedFailureFamily family : declaredFamilies()) {
            withoutFamily.remove(family.key());
        }

        assertEquals(Set.of(), withoutFamily, PAGE + " describes families the product does not declare: the operator "
                + "would wait for counters that do not exist");
    }

    @Test
    void everyRowOfTheOperabilityPageGivesTheCounterOfItsFamily() throws IOException {
        List<Row> rows = describedFamilies();
        Map<String, String> wrongCounters = new TreeMap<>();
        for (SuppressedFailureFamily family : declaredFamilies()) {
            rows.stream()
                    .filter(row -> row.key().equals(family.key()) && !row.counter().equals(family.counter()))
                    .forEach(row -> wrongCounters.put(row.key(), row.counter()));
        }

        assertEquals(Map.of(), wrongCounters, PAGE + " gives these families a counter that is not theirs: the "
                + "operator would look for a name the metrics never serve");
    }

    private static boolean callsTheRecorder(JavaCodeUnit origin) {
        return origin.getMethodCallsFromSelf().stream()
                .anyMatch(call -> call.getTargetOwner().isEquivalentTo(OperationalRecorder.class)
                        && RECORDING_METHODS.contains(call.getName()));
    }

    private static List<SuppressedFailureFamily> declaredFamilies() {
        List<SuppressedFailureFamily> families = List.of(SuppressedFailureFamily.values());
        assertFalse(families.isEmpty(), "no family is declared, so nothing is compared");
        return families;
    }

    /** The rows of the table of families, in the order of the page. */
    private static List<Row> describedFamilies() throws IOException {
        List<String> lines = Files.readAllLines(RepositoryRoot.locate().resolve(Path.of(PAGE)));
        List<Integer> headers = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            if (lines.get(index).startsWith(TABLE_HEADER)) {
                headers.add(index);
            }
        }
        assertEquals(1, headers.size(), PAGE + " must hold one table that starts with '" + TABLE_HEADER + "'");

        int firstRow = headers.getFirst() + 2;
        List<Row> rows = lines.subList(firstRow, lines.size()).stream()
                .takeWhile(line -> line.startsWith("|"))
                .map(Row::read)
                .toList();
        assertFalse(rows.isEmpty(), "the table of families in " + PAGE + " has no row");
        return rows;
    }

    /** What a row says of its family, before the prose for the operator. */
    private record Row(String key, String counter) {
        static Row read(String line) {
            String[] cells = line.replace("`", "").split("\\|", -1);
            return new Row(cells[1].strip(), cells[2].strip());
        }
    }
}
