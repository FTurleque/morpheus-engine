package com.morpheus.architecture;

import com.morpheus.application.quality.AcceptanceQualityService;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.DecisionReferenceQualityService;
import com.morpheus.application.quality.QualityFinding;
import com.morpheus.application.quality.QualityFindingCode;
import com.morpheus.application.quality.QualityReport;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.RequirementQualityService;
import com.morpheus.application.quality.TaskQualityService;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.store.memory.MemoryExternalReferenceStore;
import com.morpheus.store.memory.MemorySnapshotBusinessContentStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.memory.MemoryTraceabilityStore;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Computing the quality report of a snapshot reads the traceability store a number of times that depends neither on
 * how many requirements, tasks, decisions and changes the snapshot holds nor on how many links, and what it reports
 * is what the links of the snapshot establish.
 *
 * <p>The report read the links of each requirement twice, those of the change of each task, of each design decision
 * and of each change once, and those of every root for the references it points to: 2R + T + D + C + roots reads. It
 * now reads the traceability five times: the requirements linked, the {@code AFFECTS} links of the changes for the
 * tasks and again for the completeness of the changes, the {@code DECIDED_BY} links, and the links that reach an
 * external reference. The reads are counted at the port, every method that reads, through a proxy, never by a timer.</p>
 *
 * <p>Planted violation, run once and reverted: restoring the {@code outgoing} and {@code incoming} reads of each
 * requirement in {@code RequirementQualityService} made {@link #aLargerSnapshotCostsTheSameTraceabilityReads} fail
 * with {@code 9 times {identitiesWithAnyLink=1, incoming=2, linksBetweenKinds=4, outgoing=2}} for eight of each
 * subject against {@code 37 times {identitiesWithAnyLink=1, incoming=16, linksBetweenKinds=4, outgoing=16}} for
 * sixty-four.</p>
 */
class QualityReportTraceabilityCostTest {
    private static final int SMALL = 8;
    private static final int LARGE = 64;

    @Test
    void aLargerSnapshotCostsTheSameTraceabilityReads() {
        Measured small = measure(SMALL);
        Measured large = measure(LARGE);

        assertEquals(small.reads().total(), large.reads().total(),
                "a snapshot of " + SMALL + " of each subject read the traceability " + small.reads()
                        + ", one of " + LARGE + " read it " + large.reads());
        assertTrue(small.reads().total() > 0, "the report reads the traceability of its snapshot");
    }

    @Test
    void theFindingsAreThoseTheLinksOfTheSnapshotEstablish() {
        for (int size : new int[] {SMALL, LARGE}) {
            Measured measured = measure(size);
            QualityReport report = measured.report();
            QualityReportPopulation population = measured.population();

            assertEquals(population.orphanRequirements(), subjects(report, QualityFindingCode.ORPHAN_REQUIREMENT),
                    "orphan requirements of a snapshot of " + size);
            assertEquals(population.uncoveredTasks(),
                    subjects(report, QualityFindingCode.IMPLEMENTATION_TASK_WITHOUT_REQUIREMENT),
                    "tasks without a current requirement of a snapshot of " + size);
            assertEquals(population.changesWithoutCurrentRequirement(),
                    subjects(report, QualityFindingCode.CHANGE_WITHOUT_CURRENT_REQUIREMENT),
                    "changes without a current requirement of a snapshot of " + size);
            assertEquals(population.untracedDecisions(),
                    subjects(report, QualityFindingCode.DESIGN_DECISION_WITHOUT_TRACE),
                    "decisions without a trace of a snapshot of " + size);
            assertEquals(population.brokenReferences(), subjects(report, QualityFindingCode.EXTERNAL_REFERENCE_BROKEN),
                    "references reached from a root of a snapshot of " + size);
            assertEquals(population.requirements().size() - population.orphanRequirements().size(),
                    report.metrics().linkedRequirements());
            assertEquals(population.tasks().size() - population.uncoveredTasks().size(),
                    report.metrics().coveredTasks());
            assertEquals(population.brokenReferences().size(), report.metrics().totalExternalReferences());
        }
    }

    private static Set<DomainIdentity> subjects(QualityReport report, QualityFindingCode code) {
        return report.findings().stream()
                .filter(finding -> finding.code() == code)
                .map(QualityFinding::subject)
                .map(TraceabilityEntityRef::identity)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private record Measured(Reads reads, QualityReport report, QualityReportPopulation population) {
    }

    private static Measured measure(int size) {
        QualityReportPopulation population = QualityReportPopulation.of(size);
        MemorySpecificationKnowledgeStore core = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore content = new MemorySnapshotBusinessContentStore(core, core);
        MemoryTraceabilityStore memoryTraceability = new MemoryTraceabilityStore(core);
        MemoryExternalReferenceStore references = new MemoryExternalReferenceStore(core);
        population.seed(core, core, content, memoryTraceability);

        Reads reads = new Reads();
        TraceabilityStore traceability = counting(memoryTraceability, reads);
        QualityReportService service = new QualityReportService(
                core,
                new RequirementQualityService(core, core, traceability),
                new TaskQualityService(core, content, core, traceability),
                new AcceptanceQualityService(core, content),
                new ChangeCompletenessService(core, content, core, traceability),
                new DecisionReferenceQualityService(core, content, core, traceability, references));
        QualityReport report = service.assessSnapshot(population.snapshotId());
        return new Measured(reads, report, population);
    }

    /** Every read of the port, by method; the two writes are the only methods that are not counted. */
    private static final class Reads {
        private final Map<String, AtomicInteger> byMethod = new TreeMap<>();

        void count(String method) {
            byMethod.computeIfAbsent(method, ignored -> new AtomicInteger()).incrementAndGet();
        }

        int total() {
            return byMethod.values().stream().mapToInt(AtomicInteger::get).sum();
        }

        @Override
        public String toString() {
            return total() + " times " + byMethod;
        }
    }

    private static TraceabilityStore counting(TraceabilityStore delegate, Reads reads) {
        return (TraceabilityStore) Proxy.newProxyInstance(
                TraceabilityStore.class.getClassLoader(),
                new Class<?>[] {TraceabilityStore.class},
                (proxy, method, arguments) -> {
                    if (!method.getName().startsWith("put")) {
                        reads.count(method.getName());
                    }
                    try {
                        return method.invoke(delegate, arguments);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }
}
