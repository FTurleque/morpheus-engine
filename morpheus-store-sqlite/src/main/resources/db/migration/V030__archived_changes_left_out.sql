-- A snapshot keeps how many archived changes its publication left out because they exceeded the read budget of the
-- archive. The existing rows get zero. It is exact for a snapshot 1.2.5 published, since an archive beyond the budget
-- refused the whole publication there. Versions before 1.2.5 did not read the archive at all, so for their snapshots
-- zero does not say that the history is complete. ADD COLUMN rebuilds nothing: the tables that reference
-- snapshot_business_content(snapshot_id) are left as they are.
ALTER TABLE snapshot_business_content
    ADD COLUMN archived_changes_left_out INTEGER NOT NULL DEFAULT 0 CHECK (archived_changes_left_out >= 0);
