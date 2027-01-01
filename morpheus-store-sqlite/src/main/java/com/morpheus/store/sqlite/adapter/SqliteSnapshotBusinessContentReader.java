package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.FiledRequirementWriting;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.domain.acceptance.AcceptanceCriterion;
import com.morpheus.domain.acceptance.AcceptanceCriterionId;
import com.morpheus.domain.acceptance.VerificationStatus;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintApplicability;
import com.morpheus.domain.constraint.ConstraintBlockingMode;
import com.morpheus.domain.constraint.ConstraintBlockingPolicy;
import com.morpheus.domain.constraint.ConstraintId;
import com.morpheus.domain.constraint.ConstraintSatisfaction;
import com.morpheus.domain.constraint.ConstraintSeverity;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.decision.DesignDecisionId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.evidence.SourceRange;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.scenario.ScenarioId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;
import com.morpheus.domain.version.SpecificationVersionId;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Reads immutable snapshot business-content projections from SQLite rows. */
final class SqliteSnapshotBusinessContentReader {
    /** Evidence looked up at a time; well under the bound SQLite puts on the parameters of one statement. */
    static final int LOOKUP_SLICE = 200;

    /** The archived changes of the snapshot bound to the first parameter of the statement. */
    private static final String ARCHIVED =
            "(SELECT change_id FROM snapshot_changes WHERE snapshot_id = ?1 AND archived_in_source = 1)";
    /** Every citation of an evidence by a change of the snapshot or by what it owns. */
    private static final String CITATIONS = "("
            + "SELECT change_id, evidence_id FROM snapshot_changes WHERE snapshot_id = ?1 "
            + "UNION ALL SELECT change_id, evidence_id FROM snapshot_constraints WHERE snapshot_id = ?1 "
            + "UNION ALL SELECT owner.change_id, cited.value FROM snapshot_constraints owner "
            + "JOIN snapshot_constraint_supporting_evidence cited "
            + "ON cited.snapshot_id = owner.snapshot_id AND cited.constraint_id = owner.constraint_id "
            + "WHERE owner.snapshot_id = ?1 "
            + "UNION ALL SELECT change_id, evidence_id FROM snapshot_design_decisions WHERE snapshot_id = ?1 "
            + "UNION ALL SELECT change_id, evidence_id FROM snapshot_implementation_tasks WHERE snapshot_id = ?1 "
            + "UNION ALL SELECT change_id, evidence_id FROM snapshot_acceptance_criteria "
            + "WHERE snapshot_id = ?1 AND change_id IS NOT NULL "
            + "UNION ALL SELECT owner.change_id, cited.evidence_id FROM snapshot_acceptance_criteria owner "
            + "JOIN snapshot_acceptance_verification_evidence cited ON cited.snapshot_id = owner.snapshot_id "
            + "AND cited.acceptance_criterion_id = owner.acceptance_criterion_id "
            + "WHERE owner.snapshot_id = ?1 AND owner.change_id IS NOT NULL)";

    private static final String CHANGE_ID_COLUMN = "change_id";
    private static final String REQUIREMENT_ID_COLUMN = "requirement_id";
    private static final String SOURCE_SCHEME_COLUMN = "source_scheme";
    private static final String SOURCE_VALUE_COLUMN = "source_value";
    private static final String EVIDENCE_ID_COLUMN = "evidence_id";

    private static final String BY_CHANGE_AND_ORDINAL = " ORDER BY change_id, ordinal";
    private static final String BY_CONSTRAINT_AND_ORDINAL = " ORDER BY constraint_id, ordinal";

    private static final String OWNED_BY_A_CHANGE = " AND change_id NOT IN " + ARCHIVED;
    private static final String OWNED_BY_A_CONSTRAINT =
            " AND constraint_id NOT IN (SELECT constraint_id FROM snapshot_constraints "
                    + "WHERE snapshot_id = ?1 AND change_id IN " + ARCHIVED + ")";
    private static final String OWNED_BY_A_CRITERION =
            " AND acceptance_criterion_id NOT IN (SELECT acceptance_criterion_id "
                    + "FROM snapshot_acceptance_criteria WHERE snapshot_id = ?1 AND change_id IN " + ARCHIVED + ")";

    /*
     * Every statement is a whole compile-time constant: nothing is put together when it runs. A statement named
     * UNARCHIVED_ is the one of the same name with the condition that leaves out what an archived change owns.
     */
    private static final String REQUIREMENT_WRITINGS =
            "SELECT * FROM snapshot_requirement_writings WHERE snapshot_id = ?"
                    + BY_CHANGE_AND_ORDINAL;
    private static final String UNARCHIVED_REQUIREMENT_WRITINGS =
            "SELECT * FROM snapshot_requirement_writings WHERE snapshot_id = ?" + OWNED_BY_A_CHANGE
                    + BY_CHANGE_AND_ORDINAL;

    private static final String SCENARIO_PRECONDITIONS =
            "SELECT scenario_id, value FROM snapshot_scenario_preconditions WHERE snapshot_id = ?"
                    + " ORDER BY scenario_id, ordinal";

    private static final String CHANGE_SCOPE =
            "SELECT change_id, value FROM snapshot_change_scope WHERE snapshot_id = ?"
                    + BY_CHANGE_AND_ORDINAL;
    private static final String UNARCHIVED_CHANGE_SCOPE =
            "SELECT change_id, value FROM snapshot_change_scope WHERE snapshot_id = ?" + OWNED_BY_A_CHANGE
                    + BY_CHANGE_AND_ORDINAL;
    private static final String CHANGE_OUT_OF_SCOPE =
            "SELECT change_id, value FROM snapshot_change_out_of_scope WHERE snapshot_id = ?"
                    + BY_CHANGE_AND_ORDINAL;
    private static final String UNARCHIVED_CHANGE_OUT_OF_SCOPE =
            "SELECT change_id, value FROM snapshot_change_out_of_scope WHERE snapshot_id = ?" + OWNED_BY_A_CHANGE
                    + BY_CHANGE_AND_ORDINAL;
    private static final String CHANGE_RISKS =
            "SELECT change_id, value FROM snapshot_change_risks WHERE snapshot_id = ?"
                    + BY_CHANGE_AND_ORDINAL;
    private static final String UNARCHIVED_CHANGE_RISKS =
            "SELECT change_id, value FROM snapshot_change_risks WHERE snapshot_id = ?" + OWNED_BY_A_CHANGE
                    + BY_CHANGE_AND_ORDINAL;
    private static final String CHANGES =
            "SELECT * FROM snapshot_changes WHERE snapshot_id = ?"
                    + " ORDER BY change_id";
    private static final String UNARCHIVED_CHANGES =
            "SELECT * FROM snapshot_changes WHERE snapshot_id = ?" + " AND archived_in_source = 0"
                    + " ORDER BY change_id";

    private static final String BLOCKING_TARGETS =
            "SELECT constraint_id, value FROM snapshot_constraint_blocking_targets WHERE snapshot_id = ?"
                    + BY_CONSTRAINT_AND_ORDINAL;
    private static final String UNARCHIVED_BLOCKING_TARGETS =
            "SELECT constraint_id, value FROM snapshot_constraint_blocking_targets WHERE snapshot_id = ?"
                    + OWNED_BY_A_CONSTRAINT + BY_CONSTRAINT_AND_ORDINAL;
    private static final String SUPPORTING_EVIDENCE =
            "SELECT constraint_id, value FROM snapshot_constraint_supporting_evidence WHERE snapshot_id = ?"
                    + BY_CONSTRAINT_AND_ORDINAL;
    private static final String UNARCHIVED_SUPPORTING_EVIDENCE =
            "SELECT constraint_id, value FROM snapshot_constraint_supporting_evidence WHERE snapshot_id = ?"
                    + OWNED_BY_A_CONSTRAINT + BY_CONSTRAINT_AND_ORDINAL;
    private static final String CONSTRAINTS =
            "SELECT * FROM snapshot_constraints WHERE snapshot_id = ?"
                    + " ORDER BY constraint_id";
    private static final String UNARCHIVED_CONSTRAINTS =
            "SELECT * FROM snapshot_constraints WHERE snapshot_id = ?" + OWNED_BY_A_CHANGE
                    + " ORDER BY constraint_id";

    private static final String DESIGN_DECISIONS =
            "SELECT * FROM snapshot_design_decisions WHERE snapshot_id = ?"
                    + " ORDER BY design_decision_id";
    private static final String UNARCHIVED_DESIGN_DECISIONS =
            "SELECT * FROM snapshot_design_decisions WHERE snapshot_id = ?" + OWNED_BY_A_CHANGE
                    + " ORDER BY design_decision_id";

    private static final String TASKS =
            "SELECT * FROM snapshot_implementation_tasks WHERE snapshot_id = ?"
                    + " ORDER BY task_id";
    private static final String UNARCHIVED_TASKS =
            "SELECT * FROM snapshot_implementation_tasks WHERE snapshot_id = ?" + OWNED_BY_A_CHANGE
                    + " ORDER BY task_id";

    private static final String VERIFICATION_EVIDENCE =
            "SELECT acceptance_criterion_id, evidence_id FROM snapshot_acceptance_verification_evidence "
                    + "WHERE snapshot_id = ?" + " ORDER BY acceptance_criterion_id, ordinal";
    private static final String UNARCHIVED_VERIFICATION_EVIDENCE =
            "SELECT acceptance_criterion_id, evidence_id FROM snapshot_acceptance_verification_evidence "
                    + "WHERE snapshot_id = ?" + OWNED_BY_A_CRITERION + " ORDER BY acceptance_criterion_id, ordinal";
    private static final String ACCEPTANCE_CRITERIA =
            "SELECT * FROM snapshot_acceptance_criteria WHERE snapshot_id = ?"
                    + " ORDER BY acceptance_criterion_id";
    private static final String UNARCHIVED_ACCEPTANCE_CRITERIA =
            "SELECT * FROM snapshot_acceptance_criteria WHERE snapshot_id = ?"
                    + " AND (change_id IS NULL OR change_id NOT IN " + ARCHIVED + ")"
                    + " ORDER BY acceptance_criterion_id";

    private static final String EVIDENCE =
            "SELECT * FROM snapshot_evidence WHERE snapshot_id = ?"
                    + " ORDER BY evidence_id";
    private static final String UNARCHIVED_EVIDENCE =
            "SELECT * FROM snapshot_evidence WHERE snapshot_id = ?"
                    + " AND (evidence_id NOT IN (SELECT evidence_id FROM " + CITATIONS + " WHERE change_id IN " + ARCHIVED
                    + ") OR evidence_id IN (SELECT evidence_id FROM " + CITATIONS + " WHERE change_id NOT IN " + ARCHIVED + "))"
                    + " ORDER BY evidence_id";

    private static final String TEN_PARAMETERS = "?, ?, ?, ?, ?, ?, ?, ?, ?, ?";
    private static final String FIFTY_PARAMETERS = TEN_PARAMETERS + ", " + TEN_PARAMETERS + ", " + TEN_PARAMETERS
            + ", " + TEN_PARAMETERS + ", " + TEN_PARAMETERS;
    /**
     * As many parameters as {@link #LOOKUP_SLICE}; the ones a shorter slice leaves over are bound to NULL, which no
     * identity equals.
     */
    private static final String EVIDENCE_BY_IDENTITY =
            "SELECT cited.* FROM snapshot_business_content content "
                    + "LEFT JOIN snapshot_evidence cited ON cited.snapshot_id = content.snapshot_id "
                    + "AND cited.evidence_id IN (" + FIFTY_PARAMETERS + ", " + FIFTY_PARAMETERS + ", " + FIFTY_PARAMETERS
                    + ", " + FIFTY_PARAMETERS + ") WHERE content.snapshot_id = ? ORDER BY cited.evidence_id";

    /**
     * What a read takes of the snapshot. {@link #UNARCHIVED} writes in SQL the rule that
     * {@link SnapshotBusinessContent#withoutArchivedChanges} defines.
     */
    private enum Extent {
        WHOLE,
        UNARCHIVED;

        private String statement(String whole, String unarchived) {
            return this == WHOLE ? whole : unarchived;
        }
    }

    /** The writings of one requirement identity with their change, found by their index. */
    static final String WRITINGS_OF_A_REQUIREMENT =
            "SELECT w.*, c.change_key, c.title AS change_title, c.archived_on FROM snapshot_requirement_writings w "
                    + "JOIN snapshot_changes c ON c.snapshot_id = w.snapshot_id AND c.change_id = w.change_id "
                    + "WHERE w.snapshot_id = ? AND w.requirement_id = ? ORDER BY w.change_id, w.ordinal";

    private final Connection connection;

    SqliteSnapshotBusinessContentReader(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    Optional<SnapshotBusinessContent> find(KnowledgeSnapshotId snapshotId) throws SQLException {
        return find(snapshotId, Extent.WHOLE);
    }

    Optional<SnapshotBusinessContent> findUnarchived(KnowledgeSnapshotId snapshotId) throws SQLException {
        return find(snapshotId, Extent.UNARCHIVED);
    }

    private Optional<SnapshotBusinessContent> find(KnowledgeSnapshotId snapshotId, Extent extent) throws SQLException {
        SpecificationVersionId versionId;
        int archivedChangesLeftOut;
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT specification_version_id, archived_changes_left_out
                FROM snapshot_business_content WHERE snapshot_id = ?
                """)) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }
                versionId = SpecificationVersionId.parse(result.getString("specification_version_id"));
                archivedChangesLeftOut = result.getInt("archived_changes_left_out");
            }
        }

        return Optional.of(new SnapshotBusinessContent(
                snapshotId,
                versionId,
                readSpecifications(snapshotId),
                readScenarios(snapshotId),
                readChanges(snapshotId, extent),
                readConstraints(snapshotId, extent),
                readDesignDecisions(snapshotId, extent),
                readTasks(snapshotId, extent),
                readAcceptanceCriteria(snapshotId, extent),
                readEvidence(snapshotId, extent),
                archivedChangesLeftOut,
                readRequirementHistory(snapshotId, extent)));
    }

    List<FiledRequirementWriting> requirementWritings(KnowledgeSnapshotId snapshotId, RequirementId requirementId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(WRITINGS_OF_A_REQUIREMENT)) {
            statement.setString(1, snapshotId.toString());
            statement.setString(2, requirementId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<FiledRequirementWriting> items = new ArrayList<>();
                while (result.next()) {
                    items.add(new FiledRequirementWriting(
                            writing(result),
                            Optional.ofNullable(result.getString("change_key")),
                            result.getString("change_title"),
                            Optional.ofNullable(result.getString("archived_on")).map(LocalDate::parse)));
                }
                return List.copyOf(items);
            }
        }
    }

    Optional<RequirementHistoryCoverage> requirementHistoryCoverage(KnowledgeSnapshotId snapshotId, ProviderId providerId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT coverage FROM snapshot_requirement_history_coverage WHERE snapshot_id = ? AND provider_id = ?")) {
            statement.setString(1, snapshotId.toString());
            statement.setString(2, providerId.value());
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(RequirementHistoryCoverage.valueOf(result.getString("coverage")))
                        : Optional.empty();
            }
        }
    }

    private RequirementHistory readRequirementHistory(KnowledgeSnapshotId snapshotId, Extent extent) throws SQLException {
        List<RequirementWriting> writings = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                extent.statement(REQUIREMENT_WRITINGS, UNARCHIVED_REQUIREMENT_WRITINGS))) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    writings.add(writing(result));
                }
            }
        }
        Map<ProviderId, RequirementHistoryCoverage> coverage = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT provider_id, coverage FROM snapshot_requirement_history_coverage "
                        + "WHERE snapshot_id = ? ORDER BY provider_id")) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    coverage.put(new ProviderId(result.getString("provider_id")),
                            RequirementHistoryCoverage.valueOf(result.getString("coverage")));
                }
            }
        }
        return new RequirementHistory(writings, coverage);
    }

    private static RequirementWriting writing(ResultSet result) throws SQLException {
        return new RequirementWriting(
                ChangeId.parse(result.getString(CHANGE_ID_COLUMN)),
                result.getInt("ordinal"),
                RequirementWritingKind.valueOf(result.getString("kind")),
                RequirementId.parse(result.getString(REQUIREMENT_ID_COLUMN)),
                Optional.ofNullable(result.getString("previous_requirement_id")).map(RequirementId::parse),
                Optional.ofNullable(result.getString("previous_title")),
                result.getString("title"),
                new SourceLocator(result.getString(SOURCE_SCHEME_COLUMN), result.getString(SOURCE_VALUE_COLUMN)));
    }

    int archivedChangesLeftOut(KnowledgeSnapshotId snapshotId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT archived_changes_left_out FROM snapshot_business_content WHERE snapshot_id = ?")) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt("archived_changes_left_out") : 0;
            }
        }
    }

    NamedChangeStanding standingOf(KnowledgeSnapshotId snapshotId, ChangeId changeId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT archived_in_source FROM snapshot_changes WHERE snapshot_id = ? AND change_id = ?")) {
            statement.setString(1, snapshotId.toString());
            statement.setString(2, changeId.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return result.getInt("archived_in_source") == 1
                            ? NamedChangeStanding.ARCHIVED
                            : NamedChangeStanding.UNARCHIVED;
                }
            }
        }
        if (!holdsContent(snapshotId)) {
            throw new KnowledgeStoreException("published snapshot has no business-content projection: " + snapshotId);
        }
        return NamedChangeStanding.ABSENT;
    }

    private boolean holdsContent(KnowledgeSnapshotId snapshotId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM snapshot_business_content WHERE snapshot_id = ?")) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    Optional<ProjectSpecificationId> snapshotProject(KnowledgeSnapshotId snapshotId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT project_id FROM knowledge_snapshots WHERE id = ?")) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(ProjectSpecificationId.parse(result.getString("project_id")))
                        : Optional.empty();
            }
        }
    }

    Optional<SpecificationVersionId> snapshotVersion(KnowledgeSnapshotId snapshotId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT specification_version_id FROM snapshot_specification_versions WHERE snapshot_id = ?")) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(SpecificationVersionId.parse(result.getString("specification_version_id")))
                        : Optional.empty();
            }
        }
    }

    /**
     * The evidence of the snapshot among {@code evidenceIds}, by identity; empty for a snapshot without content. The
     * statement starts from the header of the content, so its one row says that the content exists when it has no
     * evidence to give.
     */
    Optional<List<Evidence>> findEvidence(KnowledgeSnapshotId snapshotId, Set<EvidenceId> evidenceIds)
            throws SQLException {
        List<String> ordered = evidenceIds.stream().map(EvidenceId::toString).sorted().toList();
        List<Evidence> items = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(EVIDENCE_BY_IDENTITY)) {
            int from = 0;
            do {
                List<String> slice = ordered.subList(from, Math.min(from + LOOKUP_SLICE, ordered.size()));
                for (int index = 0; index < LOOKUP_SLICE; index++) {
                    statement.setString(index + 1, index < slice.size() ? slice.get(index) : null);
                }
                statement.setString(LOOKUP_SLICE + 1, snapshotId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return Optional.empty();
                    }
                    do {
                        if (result.getString(EVIDENCE_ID_COLUMN) != null) {
                            items.add(evidence(result));
                        }
                    } while (result.next());
                }
                from += LOOKUP_SLICE;
            } while (from < ordered.size());
        }
        return Optional.of(List.copyOf(items));
    }

    private List<Evidence> readEvidence(KnowledgeSnapshotId snapshotId, Extent extent) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                extent.statement(EVIDENCE, UNARCHIVED_EVIDENCE))) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<Evidence> items = new ArrayList<>();
                while (result.next()) {
                    items.add(evidence(result));
                }
                return List.copyOf(items);
            }
        }
    }

    private static Evidence evidence(ResultSet result) throws SQLException {
        int start = result.getInt("range_start_line");
        boolean noRange = result.wasNull();
        int end = result.getInt("range_end_line");
        Optional<SourceRange> range = noRange
                ? Optional.empty()
                : Optional.of(new SourceRange(start, end));
        return new Evidence(
                EvidenceId.parse(result.getString(EVIDENCE_ID_COLUMN)),
                new SourceLocator(result.getString(SOURCE_SCHEME_COLUMN), result.getString(SOURCE_VALUE_COLUMN)),
                range,
                Optional.ofNullable(result.getString("excerpt_hash")));
    }

    private List<Specification> readSpecifications(KnowledgeSnapshotId snapshotId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM snapshot_specifications WHERE snapshot_id = ? ORDER BY specification_id")) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<Specification> items = new ArrayList<>();
                while (result.next()) {
                    items.add(new Specification(
                            SpecificationId.parse(result.getString("specification_id")),
                            ProjectSpecificationId.parse(result.getString("project_id")),
                            result.getString("specification_key"),
                            result.getString("title"),
                            Optional.ofNullable(result.getString("description")),
                            mapProvenance(result)));
                }
                return List.copyOf(items);
            }
        }
    }

    private List<Scenario> readScenarios(KnowledgeSnapshotId snapshotId) throws SQLException {
        Map<String, List<String>> preconditions = readValuesByOwner(SCENARIO_PRECONDITIONS, snapshotId);
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM snapshot_scenarios WHERE snapshot_id = ? ORDER BY scenario_id")) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<Scenario> items = new ArrayList<>();
                while (result.next()) {
                    String requirementId = result.getString(REQUIREMENT_ID_COLUMN);
                    ScenarioId scenarioId = ScenarioId.parse(result.getString("scenario_id"));
                    items.add(new Scenario(
                            scenarioId,
                            requirementId == null
                                    ? Optional.empty()
                                    : Optional.of(RequirementId.parse(requirementId)),
                            result.getString("title"),
                            preconditions.getOrDefault(scenarioId.toString(), List.of()),
                            result.getString("action"),
                            result.getString("expected_outcome"),
                            mapProvenance(result)));
                }
                return List.copyOf(items);
            }
        }
    }

    private List<ChangeProposal> readChanges(KnowledgeSnapshotId snapshotId, Extent extent) throws SQLException {
        Map<String, List<String>> scope =
                readValuesByOwner(extent.statement(CHANGE_SCOPE, UNARCHIVED_CHANGE_SCOPE), snapshotId);
        Map<String, List<String>> outOfScope =
                readValuesByOwner(extent.statement(CHANGE_OUT_OF_SCOPE, UNARCHIVED_CHANGE_OUT_OF_SCOPE), snapshotId);
        Map<String, List<String>> risks =
                readValuesByOwner(extent.statement(CHANGE_RISKS, UNARCHIVED_CHANGE_RISKS), snapshotId);
        try (PreparedStatement statement = connection.prepareStatement(
                extent.statement(CHANGES, UNARCHIVED_CHANGES))) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<ChangeProposal> items = new ArrayList<>();
                while (result.next()) {
                    ChangeId changeId = ChangeId.parse(result.getString(CHANGE_ID_COLUMN));
                    items.add(new ChangeProposal(
                            changeId,
                            ProjectSpecificationId.parse(result.getString("project_id")),
                            Optional.ofNullable(result.getString("change_key")),
                            result.getString("title"),
                            result.getString("intent"),
                            scope.getOrDefault(changeId.toString(), List.of()),
                            outOfScope.getOrDefault(changeId.toString(), List.of()),
                            risks.getOrDefault(changeId.toString(), List.of()),
                            mapFiling(result),
                            mapProvenance(result)));
                }
                return List.copyOf(items);
            }
        }
    }

    private static ChangeSourceFiling mapFiling(ResultSet result) throws SQLException {
        return new ChangeSourceFiling(result.getInt("archived_in_source") == 1,
                Optional.ofNullable(result.getString("archived_on")).map(LocalDate::parse));
    }

    private List<Constraint> readConstraints(KnowledgeSnapshotId snapshotId, Extent extent) throws SQLException {
        Map<String, List<String>> blockingTargets =
                readValuesByOwner(extent.statement(BLOCKING_TARGETS, UNARCHIVED_BLOCKING_TARGETS), snapshotId);
        Map<String, List<String>> supportingEvidenceIds =
                readValuesByOwner(extent.statement(SUPPORTING_EVIDENCE, UNARCHIVED_SUPPORTING_EVIDENCE), snapshotId);
        try (PreparedStatement statement = connection.prepareStatement(
                extent.statement(CONSTRAINTS, UNARCHIVED_CONSTRAINTS))) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<Constraint> items = new ArrayList<>();
                while (result.next()) {
                    ConstraintId constraintId = ConstraintId.parse(result.getString("constraint_id"));
                    List<ChangeLifecycleState> targets =
                            blockingTargets.getOrDefault(constraintId.toString(), List.of()).stream()
                                    .map(ChangeLifecycleState::valueOf)
                                    .toList();
                    List<EvidenceId> supportingEvidence =
                            supportingEvidenceIds.getOrDefault(constraintId.toString(), List.of()).stream()
                                    .map(EvidenceId::parse)
                                    .toList();
                    items.add(new Constraint(
                            constraintId,
                            ChangeId.parse(result.getString(CHANGE_ID_COLUMN)),
                            result.getString("statement"),
                            ConstraintApplicability.valueOf(result.getString("applicability")),
                            ConstraintSeverity.valueOf(result.getString("severity")),
                            ConstraintSatisfaction.valueOf(result.getString("satisfaction")),
                            new ConstraintBlockingPolicy(
                                    ConstraintBlockingMode.valueOf(result.getString("blocking_mode")),
                                    targets),
                            supportingEvidence,
                            mapProvenance(result)));
                }
                return List.copyOf(items);
            }
        }
    }

    private List<DesignDecision> readDesignDecisions(KnowledgeSnapshotId snapshotId, Extent extent) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                extent.statement(DESIGN_DECISIONS, UNARCHIVED_DESIGN_DECISIONS))) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<DesignDecision> items = new ArrayList<>();
                while (result.next()) {
                    items.add(new DesignDecision(
                            DesignDecisionId.parse(result.getString("design_decision_id")),
                            ChangeId.parse(result.getString(CHANGE_ID_COLUMN)),
                            result.getString("title"),
                            result.getString("decision"),
                            mapProvenance(result)));
                }
                return List.copyOf(items);
            }
        }
    }

    private List<ImplementationTask> readTasks(KnowledgeSnapshotId snapshotId, Extent extent) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                extent.statement(TASKS, UNARCHIVED_TASKS))) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<ImplementationTask> items = new ArrayList<>();
                while (result.next()) {
                    items.add(new ImplementationTask(
                            TaskId.parse(result.getString("task_id")),
                            ChangeId.parse(result.getString(CHANGE_ID_COLUMN)),
                            Optional.ofNullable(result.getString("task_key")),
                            result.getString("title"),
                            result.getInt("completed") != 0,
                            mapProvenance(result)));
                }
                return List.copyOf(items);
            }
        }
    }

    private List<AcceptanceCriterion> readAcceptanceCriteria(KnowledgeSnapshotId snapshotId, Extent extent)
            throws SQLException {
        Map<String, List<String>> verificationEvidenceIds = readValuesByOwner(
                extent.statement(VERIFICATION_EVIDENCE, UNARCHIVED_VERIFICATION_EVIDENCE), snapshotId);
        try (PreparedStatement statement = connection.prepareStatement(
                extent.statement(ACCEPTANCE_CRITERIA, UNARCHIVED_ACCEPTANCE_CRITERIA))) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<AcceptanceCriterion> items = new ArrayList<>();
                while (result.next()) {
                    String requirementId = result.getString(REQUIREMENT_ID_COLUMN);
                    String changeId = result.getString(CHANGE_ID_COLUMN);
                    AcceptanceCriterionId criterionId = AcceptanceCriterionId.parse(
                            result.getString("acceptance_criterion_id"));
                    items.add(new AcceptanceCriterion(
                            criterionId,
                            requirementId == null
                                    ? Optional.empty()
                                    : Optional.of(RequirementId.parse(requirementId)),
                            changeId == null
                                    ? Optional.empty()
                                    : Optional.of(ChangeId.parse(changeId)),
                            result.getString("title"),
                            result.getString("condition_text"),
                            VerificationStatus.valueOf(result.getString("verification_status")),
                            verificationEvidenceIds.getOrDefault(criterionId.toString(), List.of()).stream()
                                    .map(EvidenceId::parse)
                                    .toList(),
                            mapProvenance(result)));
                }
                return List.copyOf(items);
            }
        }
    }

    /**
     * The values of one child table for the owners of a snapshot the statement keeps, by owner, in their stored order:
     * {@code sql} selects the owner then the value, and takes the snapshot as its parameter.
     *
     * <p>One statement, whatever the snapshot holds: it is read before the parents are, and an owner that has no
     * value is simply absent from the map. A value whose owner is not a parent of the snapshot is read and never
     * used, as the query per owner never asked for it.</p>
     */
    private Map<String, List<String>> readValuesByOwner(String sql, KnowledgeSnapshotId snapshotId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                Map<String, List<String>> valuesByOwner = new HashMap<>();
                while (result.next()) {
                    valuesByOwner.computeIfAbsent(result.getString(1), absent -> new ArrayList<>())
                            .add(result.getString(2));
                }
                valuesByOwner.replaceAll((ownerId, values) -> List.copyOf(values));
                return valuesByOwner;
            }
        }
    }

    private Provenance mapProvenance(ResultSet result) throws SQLException {
        return new Provenance(
                new ProviderId(result.getString("provider_id")),
                Optional.ofNullable(result.getString("provider_version")),
                new SourceLocator(result.getString(SOURCE_SCHEME_COLUMN), result.getString(SOURCE_VALUE_COLUMN)),
                Optional.ofNullable(result.getString("external_id")),
                Optional.ofNullable(result.getString("source_revision")),
                EvidenceId.parse(result.getString(EVIDENCE_ID_COLUMN)));
    }
}
