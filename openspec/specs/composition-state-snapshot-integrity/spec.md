# composition-state-snapshot-integrity Specification

## Purpose

Define that the composition state of a project (providers, provenance and explicit conflicts) exists only for a snapshot that exists, in the memory store and in the SQLite store, and what the migration that enforces it keeps and removes. Durable page: `/docs/developer/specifications/composition-state-snapshot-integrity.md`.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/composition-state-snapshot-integrity.md](../../../docs/developer/specifications/composition-state-snapshot-integrity.md).

## Requirements

### Requirement: A composition state SHALL be saved only for a snapshot that exists

The memory store and the SQLite store MUST refuse to save a composition state whose snapshot is not stored, with a `KnowledgeStoreException` whose message is `snapshot not found for composition state: ` followed by the snapshot id. The refusal MUST happen before anything is written.

#### Scenario: A state for an unknown snapshot is refused by the SQLite store
- **GIVEN** a database holding a snapshot `S1` with a composition state and no snapshot `S2`
- **WHEN** a composition state for `S2` is saved
- **THEN** the save fails with `snapshot not found for composition state: ` and the id of `S2`
- **AND** no row of `composition_snapshot_state`, `composition_provider_state`, `composition_conflict` or `composition_conflict_candidate` exists for `S2`
- **AND** the state of `S1` is unchanged

#### Scenario: A state for an unknown snapshot is refused by the memory store
- **GIVEN** a memory store built on a snapshot store that holds `S1` and not `S2`
- **WHEN** a composition state for `S2` is saved
- **THEN** the save fails with the same exception type and the same message as the SQLite store
- **AND** reading `S2` answers empty

#### Scenario: A second save for an existing snapshot still replaces its state
- **GIVEN** a snapshot `S1` with a saved composition state
- **WHEN** another composition state for `S1` is saved
- **THEN** the read of `S1` returns the second state with its providers and conflicts
- **AND** the first state's providers and conflicts are gone, in both stores

### Requirement: Reading the composition state of an unknown snapshot SHALL answer empty

`find` MUST answer an empty result, not a refusal, for a snapshot that has no composition state, whether or not the snapshot exists.

#### Scenario: A snapshot without a composition state
- **GIVEN** a snapshot `S1` with no composition state, and an id `S9` that is not a stored snapshot
- **WHEN** the state of `S1` and the state of `S9` are read
- **THEN** both reads answer empty, in the memory store and in the SQLite store

### Requirement: The SQLite schema SHALL tie every composition state to its snapshot

`composition_snapshot_state.snapshot_id` MUST reference `knowledge_snapshots(id)` with `ON DELETE CASCADE`, so that the schema itself refuses a state without a snapshot, whoever writes it, and removes the state, providers, conflicts and candidates of a deleted snapshot.

#### Scenario: A direct insert for an unknown snapshot is refused by the schema
- **GIVEN** a migrated database with `PRAGMA foreign_keys = ON` and no snapshot `S2`
- **WHEN** a row for `S2` is inserted into `composition_snapshot_state` outside the store
- **THEN** the insert fails with a foreign key constraint failure
- **AND** `composition_snapshot_state` holds no row for `S2`

#### Scenario: Deleting a snapshot removes its whole composition state
- **GIVEN** a snapshot with a composition state that has providers, a conflict and conflict candidates
- **WHEN** the snapshot is deleted from `knowledge_snapshots`
- **THEN** no row of the four composition tables remains for it
- **AND** the composition states of the other snapshots are unchanged

### Requirement: The migration SHALL keep the composition state of every existing snapshot

The migration that adds the foreign key MUST keep, for every snapshot that exists, its composition state, providers, conflicts and candidates exactly as read through the store before the migration, with the same conflict ids and the same conflict uniqueness rule.

#### Scenario: A database at the last released schema level is upgraded
- **GIVEN** a database at the schema level of the last released version, holding a composition state with two providers and a conflict with two ordered candidates for an existing snapshot
- **WHEN** the current program opens it
- **THEN** the store reads the same state, with providers in priority order and candidates in candidate order
- **AND** a second conflict for the same snapshot, entity type, logical key and field is still refused

#### Scenario: An upgraded database still accepts a new composition state
- **GIVEN** an upgraded database
- **WHEN** a composition state is saved for an existing snapshot
- **THEN** the save succeeds and the state is read back

### Requirement: The migration SHALL remove only the composition state that has no snapshot

The migration MUST NOT fail when composition rows reference a snapshot that does not exist; it MUST remove those rows with their providers, conflicts and candidates, and MUST NOT change any other table. The copy of the database that the store keeps before advancing its schema holds the removed rows.

#### Scenario: A database holds a state without a snapshot
- **GIVEN** a database below the migration's level with a composition state for an existing snapshot `S1` and another, with providers and a conflict, for an id that is not a stored snapshot
- **WHEN** the current program opens it
- **THEN** the open succeeds and the state of `S1` is intact
- **AND** no row of the four composition tables references the other id
- **AND** the pre-migration copy still holds the rows of the other id

#### Scenario: A database without any orphan is migrated unchanged
- **GIVEN** a database below the migration's level whose composition states all have a snapshot
- **WHEN** the current program opens it
- **THEN** the number of rows of each of the four composition tables is the same before and after
