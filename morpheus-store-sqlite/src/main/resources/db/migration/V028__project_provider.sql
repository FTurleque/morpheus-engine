-- A project keeps the provider it was registered with: a sync, a change analysis and the write capability of the
-- project read through it. Every project registered before this column existed was published through the OpenSpec
-- provider alone, so that is the value the existing rows take. ADD COLUMN rebuilds nothing: the foreign keys that
-- reference projects(id) are left as they are.
ALTER TABLE projects ADD COLUMN provider_id TEXT NOT NULL DEFAULT 'openspec';
