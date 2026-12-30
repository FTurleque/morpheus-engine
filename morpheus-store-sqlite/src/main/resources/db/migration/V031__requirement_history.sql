-- What the archived changes of a snapshot declare to have written, and how much of it each provider read. No snapshot
-- published before these tables existed read a history, so neither holds a row for it: the absence of a coverage row is
-- how a snapshot says so. Both tables leave with their snapshot content.
CREATE TABLE snapshot_requirement_writings (
    snapshot_id TEXT NOT NULL,
    change_id TEXT NOT NULL,
    ordinal INTEGER NOT NULL CHECK (ordinal >= 0),
    kind TEXT NOT NULL CHECK (kind IN ('ADDED', 'MODIFIED', 'REMOVED', 'RENAMED')),
    requirement_id TEXT NOT NULL,
    previous_requirement_id TEXT,
    previous_title TEXT,
    title TEXT NOT NULL,
    source_scheme TEXT NOT NULL,
    source_value TEXT NOT NULL,
    PRIMARY KEY (snapshot_id, change_id, ordinal),
    FOREIGN KEY (snapshot_id, change_id) REFERENCES snapshot_changes(snapshot_id, change_id) ON DELETE CASCADE,
    CHECK ((kind = 'RENAMED') = (previous_requirement_id IS NOT NULL)),
    CHECK ((kind = 'RENAMED') = (previous_title IS NOT NULL)),
    CHECK (previous_requirement_id IS NULL OR previous_requirement_id <> requirement_id)
);

CREATE INDEX idx_snapshot_requirement_writings_requirement
    ON snapshot_requirement_writings(snapshot_id, requirement_id, change_id, ordinal);

CREATE TABLE snapshot_requirement_history_coverage (
    snapshot_id TEXT NOT NULL,
    provider_id TEXT NOT NULL,
    coverage TEXT NOT NULL CHECK (coverage IN ('COMPLETE', 'PARTIAL')),
    PRIMARY KEY (snapshot_id, provider_id),
    FOREIGN KEY (snapshot_id) REFERENCES snapshot_business_content(snapshot_id) ON DELETE CASCADE
);
