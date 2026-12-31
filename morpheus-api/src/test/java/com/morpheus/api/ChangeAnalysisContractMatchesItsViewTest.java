package com.morpheus.api;

import com.morpheus.application.analysis.ChangeAnalysisSummary;
import com.morpheus.application.analysis.compact.CompactChangeAnalysisView;
import com.morpheus.application.query.compact.CompactQueryTypes;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The closed schemas of the change analysis name the members the shared view writes, all of them and in its order, and
 * admit {@code null} where the view may hold no value and nowhere else.
 */
class ChangeAnalysisContractMatchesItsViewTest {
    private static final Map<String, Class<? extends Record>> VIEWS = Map.ofEntries(
            Map.entry("ChangeAnalysis", CompactChangeAnalysisView.class),
            Map.entry("AnalysisMetadata", CompactQueryTypes.QueryMetadata.class),
            Map.entry("AnalysisBaseline", CompactQueryTypes.SnapshotMetadata.class),
            Map.entry("AnalyzedChange", CompactQueryTypes.ChangeView.class),
            Map.entry("ChangeAnalysisSummary", ChangeAnalysisSummary.class),
            Map.entry("AnalysisProvenance", CompactQueryTypes.ProvenanceView.class),
            Map.entry("RequirementImpact", CompactChangeAnalysisView.RequirementImpactView.class),
            Map.entry("CurrentRequirement", CompactQueryTypes.RequirementView.class),
            Map.entry("AnalyzedScenario", CompactChangeAnalysisView.ScenarioView.class),
            Map.entry("AnalyzedConstraint", CompactQueryTypes.ConstraintView.class),
            Map.entry("AnalyzedDesignDecision", CompactQueryTypes.DesignDecisionView.class),
            Map.entry("AnalyzedImplementationTask", CompactQueryTypes.ImplementationTaskView.class),
            Map.entry("DependencyImpact", CompactChangeAnalysisView.DependencyImpactView.class),
            Map.entry("TracePathStep", CompactChangeAnalysisView.PathStepView.class),
            Map.entry("TraceNode", CompactQueryTypes.TraceNodeView.class),
            Map.entry("TraceLink", CompactQueryTypes.TraceLinkView.class),
            Map.entry("AnalysisWarning", CompactChangeAnalysisView.AnalysisWarningView.class));

    private static final Pattern PROPERTY = Pattern.compile("^ {8}([A-Za-z]+):");

    @Test
    void everySchemaIsClosedAndNamesTheMembersOfItsView() throws IOException {
        for (Map.Entry<String, Class<? extends Record>> view : VIEWS.entrySet()) {
            List<String> schema = schema(view.getKey());
            List<String> members = Arrays.stream(view.getValue().getRecordComponents())
                    .map(RecordComponent::getName).toList();

            assertTrue(schema.contains("      additionalProperties: false"), view.getKey());
            assertTrue(schema.contains("      required: [" + String.join(", ", members) + "]"),
                    view.getKey() + " must require " + members);
            assertEquals(members, List.copyOf(properties(schema).keySet()), view.getKey());
        }
    }

    @Test
    void aPropertyAdmitsNullExactlyWhereTheViewMayHoldNoValue() throws IOException {
        for (Map.Entry<String, Class<? extends Record>> view : VIEWS.entrySet()) {
            Map<String, String> properties = properties(schema(view.getKey()));
            for (RecordComponent member : view.getValue().getRecordComponents()) {
                assertEquals(member.getType() == Optional.class, properties.get(member.getName()).contains("'null'"),
                        view.getKey() + "." + member.getName());
            }
        }
    }

    private static List<String> schema(String name) throws IOException {
        List<String> lines = Files.readAllLines(
                RepositoryRoot.locate().resolve("docs/developer/reference/openapi/morpheus-v1.yaml"),
                StandardCharsets.UTF_8);
        int start = lines.indexOf("    " + name + ":");
        assertTrue(start >= 0, "the contract has no schema " + name);
        List<String> schema = new ArrayList<>();
        for (int index = start + 1; index < lines.size() && lines.get(index).startsWith("      "); index++) {
            schema.add(lines.get(index));
        }
        return schema;
    }

    private static Map<String, String> properties(List<String> schema) {
        Map<String, String> properties = new LinkedHashMap<>();
        String current = null;
        for (String line : schema.subList(schema.indexOf("      properties:") + 1, schema.size())) {
            Matcher property = PROPERTY.matcher(line);
            current = property.find() ? property.group(1) : current;
            properties.merge(current, line, String::concat);
        }
        return properties;
    }
}
