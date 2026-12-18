package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.traceability.TraceabilityConfidence;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityLinkOrigin;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import com.morpheus.domain.traceability.TraceabilityResolutionState;
import com.morpheus.store.sqlite.runtime.SqliteStoreConnection;
import com.morpheus.store.sqlite.runtime.SqliteTransactionRunner;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/** SQLite adapter for snapshot-scoped traceability persistence introduced by M4-S2. */
public final class SqliteTraceabilityStore implements TraceabilityStore, AutoCloseable {
    private static final String INSERT_DEFINITION = """
            INSERT INTO traceability_links(
                link_id, source_kind, source_identity_id, relation_type,
                target_kind, target_identity_id, origin, resolution, confidence, observed_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
    /** The identities that are an end of a link of the snapshot: as source, then as target, each once. */
    static final String IDENTITIES_WITH_ANY_LINK = "SELECT l.source_identity_id FROM traceability_links l "
            + "JOIN snapshot_traceability_links m ON m.link_id = l.link_id "
            + "WHERE m.snapshot_id = ? AND l.source_kind = ? "
            + "UNION SELECT l.target_identity_id FROM traceability_links l "
            + "JOIN snapshot_traceability_links m ON m.link_id = l.link_id "
            + "WHERE m.snapshot_id = ? AND l.target_kind = ?";
    /** Rows handed to the driver at a time, so that a large batch does not build an unbounded buffer. */
    private static final int BATCH_SLICE = 500;
    /** Identities looked up at a time; well under the bound SQLite puts on the parameters of one statement. */
    private static final int LOOKUP_SLICE = 200;

    private final Connection connection;
    private boolean closed;

    public SqliteTraceabilityStore(Path databasePath) {
        Objects.requireNonNull(databasePath, "databasePath");
        this.connection = SqliteStoreConnection.openAndMigrate(
                databasePath, "Cannot initialize SQLite traceability store", SqliteTraceabilityStore::configure);
    }

    /** Over a connection the caller opened on a migrated database, so that a test can count what the store prepares. */
    SqliteTraceabilityStore(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    @Override
    public void putLink(KnowledgeSnapshotId snapshotId, TraceabilityLink link) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(link, "link");
        try {
            requireSnapshot(snapshotId);
            SqliteTransactionRunner.runVoid(connection,
                    "Cannot store traceability link " + link.id(), ignored -> {
                putLinkInternal(snapshotId, link);
            });
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot store traceability link " + link.id(), exception);
        }
    }

    @Override
    public void putLinks(KnowledgeSnapshotId snapshotId, List<TraceabilityLink> links) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        List<TraceabilityLink> batch = List.copyOf(Objects.requireNonNull(links, "links"));
        if (batch.isEmpty()) {
            return;
        }
        try {
            requireSnapshot(snapshotId);
            SqliteTransactionRunner.runVoid(connection, "Cannot store traceability link batch",
                    ignored -> putBatchInternal(snapshotId, batch));
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot store traceability link batch", exception);
        }
    }

    @Override
    public Optional<TraceabilityLink> findLink(
            KnowledgeSnapshotId snapshotId,
            TraceabilityLinkId linkId) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(linkId, "linkId");
        try {
            requireSnapshot(snapshotId);
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT l.* FROM traceability_links l
                    JOIN snapshot_traceability_links m ON m.link_id = l.link_id
                    WHERE m.snapshot_id = ? AND l.link_id = ?
                    """)) {
                statement.setString(1, snapshotId.toString());
                statement.setString(2, linkId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? Optional.of(mapLink(result)) : Optional.empty();
                }
            }
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot read traceability link " + linkId, exception);
        }
    }

    @Override
    public List<TraceabilityLink> outgoing(
            KnowledgeSnapshotId snapshotId,
            TraceabilityEntityRef source,
            Set<TraceabilityRelationType> relationTypes) {
        return endpointQuery(snapshotId, source, relationTypes, true);
    }

    @Override
    public List<TraceabilityLink> incoming(
            KnowledgeSnapshotId snapshotId,
            TraceabilityEntityRef target,
            Set<TraceabilityRelationType> relationTypes) {
        return endpointQuery(snapshotId, target, relationTypes, false);
    }

    /**
     * One statement whatever the number of links. The snapshot is checked only when the read returns nothing, for the
     * reason {@link #endpointQuery} gives.
     */
    @Override
    public SortedSet<DomainIdentity> identitiesWithAnyLink(KnowledgeSnapshotId snapshotId, TraceabilityEntityKind kind) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(kind, "kind");
        try (PreparedStatement statement = connection.prepareStatement(IDENTITIES_WITH_ANY_LINK)) {
            statement.setString(1, snapshotId.toString());
            statement.setString(2, kind.name());
            statement.setString(3, snapshotId.toString());
            statement.setString(4, kind.name());
            SortedSet<DomainIdentity> identities = new TreeSet<>();
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    identities.add(DomainIdentity.parse(result.getString(1)));
                }
            }
            if (identities.isEmpty()) {
                requireSnapshot(snapshotId);
            }
            return Collections.unmodifiableSortedSet(identities);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot read the " + kind + " identities that traceability links", exception);
        }
    }

    @Override
    public List<TraceabilityLink> linksBetweenKinds(
            KnowledgeSnapshotId snapshotId,
            Set<TraceabilityEntityKind> sourceKinds,
            Set<TraceabilityRelationType> relationTypes,
            Set<TraceabilityEntityKind> targetKinds) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        List<String> sources = names(Objects.requireNonNull(sourceKinds, "sourceKinds"));
        List<String> relations = names(Objects.requireNonNull(relationTypes, "relationTypes"));
        List<String> targets = names(Objects.requireNonNull(targetKinds, "targetKinds"));
        StatementBinder binder = statement -> {
            statement.setString(1, snapshotId.toString());
            int index = 2;
            for (List<String> filter : List.of(sources, relations, targets)) {
                for (String name : filter) {
                    statement.setString(index++, name);
                }
            }
        };
        try {
            List<LinkRow> rows = readRows(linksBetweenKindsSql(sources.size(), relations.size(), targets.size()), binder);
            if (rows.isEmpty()) {
                requireSnapshot(snapshotId);
                return List.of();
            }
            Map<TraceabilityLinkId, Set<EvidenceId>> evidence = readEvidence(
                    linksBetweenKindsEvidenceSql(sources.size(), relations.size(), targets.size()), binder);
            return withEvidence(rows, evidence);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot read the traceability links of snapshot " + snapshotId, exception);
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        try {
            connection.close();
            closed = true;
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot close SQLite traceability store", exception);
        }
    }

    /**
     * The statement of an endpoint read. Its text depends on the direction and on how many relation types are named,
     * never on which: the types are bound, in the order of the enum. No type named reads every type.
     */
    static String endpointSql(boolean outgoing, int relationTypeCount) {
        return "SELECT l.* FROM traceability_links l "
                + "JOIN snapshot_traceability_links m ON m.link_id = l.link_id "
                + endpointFilter(outgoing, relationTypeCount) + " ORDER BY l.link_id";
    }

    /**
     * The evidence of the links {@link #endpointSql} returns, from the same selection and the same bound values. The
     * order of the rows is not observable: the evidence of a link is a set.
     */
    static String endpointEvidenceSql(boolean outgoing, int relationTypeCount) {
        return "SELECT e.link_id, e.evidence_id FROM traceability_link_evidence e "
                + "JOIN traceability_links l ON l.link_id = e.link_id "
                + "JOIN snapshot_traceability_links m ON m.link_id = l.link_id "
                + endpointFilter(outgoing, relationTypeCount);
    }

    /**
     * The statement of a read of the links between kinds. Its text depends on how many values each filter names, never
     * on which: the values are bound, in the order of their enum. A filter that names none keeps every value.
     */
    static String linksBetweenKindsSql(int sourceKindCount, int relationTypeCount, int targetKindCount) {
        return "SELECT l.* FROM traceability_links l "
                + "JOIN snapshot_traceability_links m ON m.link_id = l.link_id "
                + kindsFilter(sourceKindCount, relationTypeCount, targetKindCount) + " ORDER BY m.link_id";
    }

    /** The evidence of the links {@link #linksBetweenKindsSql} returns, from the same selection and bound values. */
    static String linksBetweenKindsEvidenceSql(int sourceKindCount, int relationTypeCount, int targetKindCount) {
        return "SELECT e.link_id, e.evidence_id FROM traceability_link_evidence e "
                + "JOIN traceability_links l ON l.link_id = e.link_id "
                + "JOIN snapshot_traceability_links m ON m.link_id = l.link_id "
                + kindsFilter(sourceKindCount, relationTypeCount, targetKindCount);
    }

    private static String kindsFilter(int sourceKindCount, int relationTypeCount, int targetKindCount) {
        StringBuilder filter = new StringBuilder("WHERE m.snapshot_id = ?");
        appendIn(filter, "l.source_kind", sourceKindCount);
        appendIn(filter, "l.relation_type", relationTypeCount);
        appendIn(filter, "l.target_kind", targetKindCount);
        return filter.toString();
    }

    private static void appendIn(StringBuilder filter, String column, int count) {
        if (count > 0) {
            filter.append(" AND ").append(column).append(" IN (").append("?, ".repeat(count - 1)).append("?)");
        }
    }

    private static <E extends Enum<E>> List<String> names(Set<E> values) {
        return values.stream().sorted().map(Enum::name).toList();
    }

    private static String endpointFilter(boolean outgoing, int relationTypeCount) {
        String kindColumn = outgoing ? "source_kind" : "target_kind";
        String identityColumn = outgoing ? "source_identity_id" : "target_identity_id";
        StringBuilder filter = new StringBuilder(
                "WHERE m.snapshot_id = ? AND l." + kindColumn + " = ? AND l." + identityColumn + " = ?");
        if (relationTypeCount > 0) {
            filter.append(" AND l.relation_type IN (").append("?, ".repeat(relationTypeCount - 1)).append("?)");
        }
        return filter.toString();
    }

    /**
     * Reads the links of an endpoint and their evidence with two prepared statements whatever the number of links and
     * of evidence. The snapshot is checked only when the read returns no link: that is the one case where an unknown
     * snapshot and a snapshot without link would otherwise look the same.
     */
    private List<TraceabilityLink> endpointQuery(
            KnowledgeSnapshotId snapshotId,
            TraceabilityEntityRef endpoint,
            Set<TraceabilityRelationType> relationTypes,
            boolean outgoing) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(endpoint, "endpoint");
        List<String> filter = names(Objects.requireNonNull(relationTypes, "relationTypes"));
        try {
            StatementBinder binder = endpointBinder(snapshotId, endpoint, filter);
            List<LinkRow> rows = readRows(endpointSql(outgoing, filter.size()), binder);
            if (rows.isEmpty()) {
                requireSnapshot(snapshotId);
                return List.of();
            }
            return withEvidence(rows, readEvidence(endpointEvidenceSql(outgoing, filter.size()), binder));
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot query snapshot traceability for " + endpoint, exception);
        }
    }

    private List<LinkRow> readRows(String sql, StatementBinder binder) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet result = statement.executeQuery()) {
                List<LinkRow> rows = new ArrayList<>();
                while (result.next()) {
                    rows.add(LinkRow.of(result));
                }
                return rows;
            }
        }
    }

    private Map<TraceabilityLinkId, Set<EvidenceId>> readEvidence(String sql, StatementBinder binder)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet result = statement.executeQuery()) {
                Map<TraceabilityLinkId, Set<EvidenceId>> evidence = new HashMap<>();
                while (result.next()) {
                    evidence.computeIfAbsent(TraceabilityLinkId.parse(result.getString(1)), absent -> new HashSet<>())
                            .add(EvidenceId.parse(result.getString(2)));
                }
                return evidence;
            }
        }
    }

    private static List<TraceabilityLink> withEvidence(
            List<LinkRow> rows, Map<TraceabilityLinkId, Set<EvidenceId>> evidence) {
        List<TraceabilityLink> links = new ArrayList<>(rows.size());
        for (LinkRow row : rows) {
            links.add(row.withEvidence(Set.copyOf(evidence.getOrDefault(row.id(), Set.of()))));
        }
        return List.copyOf(links);
    }

    /** Binds the values of one statement, in the order of its placeholders. */
    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement statement) throws SQLException;
    }

    private static StatementBinder endpointBinder(
            KnowledgeSnapshotId snapshotId, TraceabilityEntityRef endpoint, List<String> filter) {
        return statement -> {
            statement.setString(1, snapshotId.toString());
            statement.setString(2, endpoint.kind().name());
            statement.setString(3, endpoint.identity().toString());
            for (int index = 0; index < filter.size(); index++) {
                statement.setString(4 + index, filter.get(index));
            }
        };
    }

    /**
     * Stores a batch with a number of prepared statements that does not depend on how many links it holds: two to
     * read what is already defined, three to write. Every statement is prepared once and run in slices, inside the
     * one transaction of the batch - a snapshot that held half of its links would be worse than a slow one.
     *
     * <p>The whole batch is compared with what exists before anything is written: a link already defined identically,
     * evidence included, is not rewritten; a different definition under the same identity refuses the batch and
     * names the identity.</p>
     */
    private void putBatchInternal(KnowledgeSnapshotId snapshotId, List<TraceabilityLink> batch) throws SQLException {
        Map<TraceabilityLinkId, TraceabilityLink> accepted = new LinkedHashMap<>();
        for (TraceabilityLink link : batch) {
            TraceabilityLink listedEarlier = accepted.putIfAbsent(link.id(), link);
            if (listedEarlier != null && !listedEarlier.equals(link)) {
                throw new KnowledgeStoreException("traceability link identity collision: " + link.id());
            }
        }
        Map<TraceabilityLinkId, TraceabilityLink> defined = findDefinitions(List.copyOf(accepted.keySet()));
        List<TraceabilityLink> undefined = new ArrayList<>();
        for (TraceabilityLink link : accepted.values()) {
            TraceabilityLink existing = defined.get(link.id());
            if (existing == null) {
                undefined.add(link);
            } else if (!existing.equals(link)) {
                throw new KnowledgeStoreException("traceability link identity collision: " + link.id());
            }
        }

        insertDefinitions(undefined);
        insertEvidence(undefined);
        insertMemberships(snapshotId, accepted.keySet());
    }

    private void insertDefinitions(List<TraceabilityLink> links) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT_DEFINITION)) {
            SlicedBatch batch = new SlicedBatch(statement);
            for (TraceabilityLink link : links) {
                bindDefinition(statement, link);
                batch.add();
            }
            batch.flush();
        }
    }

    private void insertEvidence(List<TraceabilityLink> links) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO traceability_link_evidence(link_id, evidence_id) VALUES (?, ?)")) {
            SlicedBatch batch = new SlicedBatch(statement);
            for (TraceabilityLink link : links) {
                for (EvidenceId evidenceId : link.evidenceIds().stream().sorted().toList()) {
                    statement.setString(1, link.id().toString());
                    statement.setString(2, evidenceId.toString());
                    batch.add();
                }
            }
            batch.flush();
        }
    }

    private void insertMemberships(KnowledgeSnapshotId snapshotId, Set<TraceabilityLinkId> linkIds)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT OR IGNORE INTO snapshot_traceability_links(snapshot_id, link_id) VALUES (?, ?)")) {
            SlicedBatch batch = new SlicedBatch(statement);
            for (TraceabilityLinkId linkId : linkIds) {
                statement.setString(1, snapshotId.toString());
                statement.setString(2, linkId.toString());
                batch.add();
            }
            batch.flush();
        }
    }

    /** Hands the rows of one prepared statement to the driver a slice at a time. */
    private static final class SlicedBatch {
        private final PreparedStatement statement;
        private int pending;

        private SlicedBatch(PreparedStatement statement) {
            this.statement = statement;
        }

        private void add() throws SQLException {
            statement.addBatch();
            pending++;
            if (pending == BATCH_SLICE) {
                flush();
            }
        }

        private void flush() throws SQLException {
            if (pending > 0) {
                statement.executeBatch();
                pending = 0;
            }
        }
    }

    /**
     * The definitions that already exist among the given identities, evidence included. Two statements whatever the
     * number of identities: each is prepared once with a fixed number of placeholders and run per slice, the last
     * slice being padded with nulls, which match no row.
     */
    private Map<TraceabilityLinkId, TraceabilityLink> findDefinitions(List<TraceabilityLinkId> linkIds)
            throws SQLException {
        String placeholders = String.join(", ", Collections.nCopies(LOOKUP_SLICE, "?"));
        Map<TraceabilityLinkId, Set<EvidenceId>> evidenceByLink = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT link_id, evidence_id FROM traceability_link_evidence WHERE link_id IN (" + placeholders + ")")) {
            for (int from = 0; from < linkIds.size(); from += LOOKUP_SLICE) {
                bindSlice(statement, linkIds, from);
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        evidenceByLink
                                .computeIfAbsent(TraceabilityLinkId.parse(result.getString(1)), absent -> new HashSet<>())
                                .add(EvidenceId.parse(result.getString(2)));
                    }
                }
            }
        }
        Map<TraceabilityLinkId, TraceabilityLink> definitions = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM traceability_links WHERE link_id IN (" + placeholders + ")")) {
            for (int from = 0; from < linkIds.size(); from += LOOKUP_SLICE) {
                bindSlice(statement, linkIds, from);
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        TraceabilityLinkId linkId = TraceabilityLinkId.parse(result.getString("link_id"));
                        definitions.put(linkId, mapLink(
                                result, linkId, Set.copyOf(evidenceByLink.getOrDefault(linkId, Set.of()))));
                    }
                }
            }
        }
        return definitions;
    }

    private static void bindSlice(PreparedStatement statement, List<TraceabilityLinkId> linkIds, int from)
            throws SQLException {
        for (int offset = 0; offset < LOOKUP_SLICE; offset++) {
            int index = from + offset;
            if (index < linkIds.size()) {
                statement.setString(offset + 1, linkIds.get(index).toString());
            } else {
                statement.setNull(offset + 1, java.sql.Types.VARCHAR);
            }
        }
    }

    private void insertDefinition(TraceabilityLink link) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT_DEFINITION)) {
            bindDefinition(statement, link);
            statement.executeUpdate();
        }
    }

    private static void bindDefinition(PreparedStatement statement, TraceabilityLink link) throws SQLException {
        statement.setString(1, link.id().toString());
        statement.setString(2, link.source().kind().name());
        statement.setString(3, link.source().identity().toString());
        statement.setString(4, link.relationType().name());
        statement.setString(5, link.target().kind().name());
        statement.setString(6, link.target().identity().toString());
        statement.setString(7, link.origin().name());
        statement.setString(8, link.resolution().name());
        if (link.confidence().isPresent()) {
            statement.setDouble(9, link.confidence().orElseThrow().value());
        } else {
            statement.setNull(9, java.sql.Types.REAL);
        }
        statement.setString(10, link.observedAt().toString());
    }

    private void insertEvidence(TraceabilityLink link) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO traceability_link_evidence(link_id, evidence_id) VALUES (?, ?)")) {
            for (EvidenceId evidenceId : link.evidenceIds().stream().sorted().toList()) {
                statement.setString(1, link.id().toString());
                statement.setString(2, evidenceId.toString());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void putLinkInternal(KnowledgeSnapshotId snapshotId, TraceabilityLink link) throws SQLException {
        Objects.requireNonNull(link, "link");
        Optional<TraceabilityLink> existing = findDefinitionInternal(link.id());
        if (existing.isPresent() && !existing.orElseThrow().equals(link)) {
            throw new KnowledgeStoreException("traceability link identity collision: " + link.id());
        }
        if (existing.isEmpty()) {
            insertDefinition(link);
            insertEvidence(link);
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT OR IGNORE INTO snapshot_traceability_links(snapshot_id, link_id) VALUES (?, ?)")) {
            statement.setString(1, snapshotId.toString());
            statement.setString(2, link.id().toString());
            statement.executeUpdate();
        }
    }

    private Optional<TraceabilityLink> findDefinitionInternal(TraceabilityLinkId linkId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM traceability_links WHERE link_id = ?")) {
            statement.setString(1, linkId.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(mapLink(result)) : Optional.empty();
            }
        }
    }

    private TraceabilityLink mapLink(ResultSet result) throws SQLException {
        LinkRow row = LinkRow.of(result);
        return row.withEvidence(evidence(row.id()));
    }

    private static TraceabilityLink mapLink(ResultSet result, TraceabilityLinkId linkId, Set<EvidenceId> evidence)
            throws SQLException {
        return LinkRow.of(result, linkId).withEvidence(evidence);
    }

    /** A row of {@code traceability_links}, waiting for the evidence a link cannot be built without. */
    private record LinkRow(
            TraceabilityLinkId id,
            TraceabilityEntityRef source,
            TraceabilityRelationType relationType,
            TraceabilityEntityRef target,
            TraceabilityLinkOrigin origin,
            TraceabilityResolutionState resolution,
            Optional<TraceabilityConfidence> confidence,
            Instant observedAt) {

        static LinkRow of(ResultSet result) throws SQLException {
            return of(result, TraceabilityLinkId.parse(result.getString("link_id")));
        }

        static LinkRow of(ResultSet result, TraceabilityLinkId linkId) throws SQLException {
            double rawConfidence = result.getDouble("confidence");
            Optional<TraceabilityConfidence> confidence = result.wasNull()
                    ? Optional.empty()
                    : Optional.of(TraceabilityConfidence.of(rawConfidence));
            return new LinkRow(
                    linkId,
                    new TraceabilityEntityRef(
                            TraceabilityEntityKind.valueOf(result.getString("source_kind")),
                            DomainIdentity.parse(result.getString("source_identity_id"))),
                    TraceabilityRelationType.valueOf(result.getString("relation_type")),
                    new TraceabilityEntityRef(
                            TraceabilityEntityKind.valueOf(result.getString("target_kind")),
                            DomainIdentity.parse(result.getString("target_identity_id"))),
                    TraceabilityLinkOrigin.valueOf(result.getString("origin")),
                    TraceabilityResolutionState.valueOf(result.getString("resolution")),
                    confidence,
                    Instant.parse(result.getString("observed_at")));
        }

        TraceabilityLink withEvidence(Set<EvidenceId> evidence) {
            return new TraceabilityLink(id, source, relationType, target, origin, resolution, confidence, evidence, observedAt);
        }
    }

    private Set<EvidenceId> evidence(TraceabilityLinkId linkId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT evidence_id FROM traceability_link_evidence WHERE link_id = ? ORDER BY evidence_id")) {
            statement.setString(1, linkId.toString());
            try (ResultSet result = statement.executeQuery()) {
                Set<EvidenceId> evidence = new HashSet<>();
                while (result.next()) {
                    evidence.add(EvidenceId.parse(result.getString("evidence_id")));
                }
                return Set.copyOf(evidence);
            }
        }
    }

    private void requireSnapshot(KnowledgeSnapshotId snapshotId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM knowledge_snapshots WHERE id = ?")) {
            statement.setString(1, snapshotId.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new KnowledgeStoreException("snapshot not found for traceability link: " + snapshotId);
                }
            }
        }
    }

    private static void configure(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new KnowledgeStoreException("SQLite traceability store is closed");
        }
    }

}
