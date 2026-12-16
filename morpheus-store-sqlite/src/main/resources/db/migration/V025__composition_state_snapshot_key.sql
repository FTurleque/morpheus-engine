-- The composition state references its snapshot, as every other table of a snapshot does. SQLite adds no constraint to
-- an existing table, so the four composition tables are rebuilt. The copy takes only the states whose snapshot is
-- stored, with their providers, conflicts and candidates: a state without a snapshot is read by no surface, and the
-- copy of the database kept before a migration still holds it.
CREATE TABLE composition_snapshot_state_next (
    snapshot_id TEXT PRIMARY KEY,
    primary_provider_id TEXT NOT NULL,
    FOREIGN KEY (snapshot_id) REFERENCES knowledge_snapshots(id) ON DELETE CASCADE
);

CREATE TABLE composition_provider_state_next (
    snapshot_id TEXT NOT NULL,
    provider_id TEXT NOT NULL,
    priority INTEGER NOT NULL,
    required INTEGER NOT NULL,
    available INTEGER NOT NULL,
    diagnostic_count INTEGER NOT NULL,
    PRIMARY KEY (snapshot_id, provider_id),
    FOREIGN KEY (snapshot_id) REFERENCES composition_snapshot_state_next(snapshot_id) ON DELETE CASCADE
);

CREATE TABLE composition_conflict_next (
    conflict_id INTEGER PRIMARY KEY AUTOINCREMENT,
    snapshot_id TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    logical_key TEXT NOT NULL,
    field_name TEXT NOT NULL,
    resolution TEXT NOT NULL,
    selected_provider_id TEXT,
    reason TEXT NOT NULL,
    FOREIGN KEY (snapshot_id) REFERENCES composition_snapshot_state_next(snapshot_id) ON DELETE CASCADE
);

CREATE TABLE composition_conflict_candidate_next (
    conflict_id INTEGER NOT NULL,
    candidate_order INTEGER NOT NULL,
    provider_id TEXT NOT NULL,
    priority INTEGER NOT NULL,
    candidate_value TEXT NOT NULL,
    source_locator TEXT NOT NULL,
    evidence_id TEXT NOT NULL,
    PRIMARY KEY (conflict_id, candidate_order),
    FOREIGN KEY (conflict_id) REFERENCES composition_conflict_next(conflict_id) ON DELETE CASCADE
);

INSERT INTO composition_snapshot_state_next(snapshot_id, primary_provider_id)
    SELECT snapshot_id, primary_provider_id FROM composition_snapshot_state
    WHERE snapshot_id IN (SELECT id FROM knowledge_snapshots);

INSERT INTO composition_provider_state_next(
        snapshot_id, provider_id, priority, required, available, diagnostic_count)
    SELECT snapshot_id, provider_id, priority, required, available, diagnostic_count FROM composition_provider_state
    WHERE snapshot_id IN (SELECT snapshot_id FROM composition_snapshot_state_next);

INSERT INTO composition_conflict_next(
        conflict_id, snapshot_id, entity_type, logical_key, field_name, resolution, selected_provider_id, reason)
    SELECT conflict_id, snapshot_id, entity_type, logical_key, field_name, resolution, selected_provider_id, reason
    FROM composition_conflict
    WHERE snapshot_id IN (SELECT snapshot_id FROM composition_snapshot_state_next);

INSERT INTO composition_conflict_candidate_next(
        conflict_id, candidate_order, provider_id, priority, candidate_value, source_locator, evidence_id)
    SELECT conflict_id, candidate_order, provider_id, priority, candidate_value, source_locator, evidence_id
    FROM composition_conflict_candidate
    WHERE conflict_id IN (SELECT conflict_id FROM composition_conflict_next);

-- The children are dropped first: with foreign keys enforced, dropping a parent deletes its rows and cascades.
DROP TABLE composition_conflict_candidate;
DROP TABLE composition_conflict;
DROP TABLE composition_provider_state;
DROP TABLE composition_snapshot_state;

-- Renaming a parent rewrites the REFERENCES clause of its children to the final name.
ALTER TABLE composition_snapshot_state_next RENAME TO composition_snapshot_state;
ALTER TABLE composition_provider_state_next RENAME TO composition_provider_state;
ALTER TABLE composition_conflict_next RENAME TO composition_conflict;
ALTER TABLE composition_conflict_candidate_next RENAME TO composition_conflict_candidate;

CREATE UNIQUE INDEX composition_conflict_unique
    ON composition_conflict(snapshot_id, entity_type, logical_key, field_name);
