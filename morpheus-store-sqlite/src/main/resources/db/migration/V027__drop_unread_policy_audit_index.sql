-- No statement reads policy_audit by the text of its instant: a page follows idx_policy_audit_pack_order
-- (pack_id, at_key, id) and the count filters on pack_id alone, which the same index serves, as it serves the lookup of
-- the children of a pack for the foreign key. The index on (pack_id, at, id) is maintained on every write of a journal
-- that only grows and read by nothing.
DROP INDEX idx_policy_audit_pack;
