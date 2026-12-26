-- A change keeps whether its source holds it as archived, and the date the source gives when it gives one. No change
-- published before these columns existed was read from an archive, so the existing rows are not archived. ADD COLUMN
-- rebuilds nothing: the tables that reference snapshot_changes(snapshot_id, change_id) are left as they are.
ALTER TABLE snapshot_changes ADD COLUMN archived_in_source INTEGER NOT NULL DEFAULT 0 CHECK (archived_in_source IN (0, 1));
ALTER TABLE snapshot_changes ADD COLUMN archived_on TEXT CHECK (archived_on IS NULL OR archived_in_source = 1);
