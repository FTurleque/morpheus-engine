# sqlite-schema-history Specification

## Purpose
Define how the SQLite knowledge store identifies the schema migrations applied to a database, which recorded
migration histories it accepts when opening or restoring a database, and what it refuses.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/sqlite-schema-history.md](../../../docs/developer/specifications/sqlite-schema-history.md).

## Requirements

### Requirement: Migration identity is independent of the build platform

The store SHALL compute the checksum of a migration from its text with line endings normalised, so that two builds
of the same MORPHEUS version produce the same checksum for the same migration whatever line endings their checkout
used.

#### Scenario: A database created by a Windows build opens with a Linux build

- **WHEN** a database whose migrations were applied by a Windows build of a version is opened by a Linux build of
  the same version
- **THEN** the store opens it without a migration history mismatch

#### Scenario: A database created by a Linux build opens with a Windows build

- **WHEN** a database whose migrations were applied by a Linux build of a version is opened by a Windows build of
  the same version
- **THEN** the store opens it without a migration history mismatch

#### Scenario: A changed migration is still refused

- **WHEN** the recorded checksum of an applied migration differs from the canonical checksum of that migration for
  a reason other than line endings
- **THEN** the store refuses to open the database with an explicit migration history mismatch naming the version

### Requirement: Recorded histories are never rewritten silently

The store SHALL accept a migration recorded with the checksum of the same text under either line-ending convention,
and MUST NOT rewrite the recorded checksum of an applied migration when it accepts it.

#### Scenario: A legacy Windows ledger is accepted as recorded

- **WHEN** a database records, for an applied migration, the checksum of its CRLF text
- **THEN** the store opens the database and the recorded checksum is unchanged afterwards

### Requirement: Released migrations are pinned

Every released migration SHALL have its canonical checksum pinned by the build, so that a change to the content of
a released migration fails the build.

#### Scenario: Editing a released migration fails the build

- **WHEN** one byte of a released migration other than a line ending is changed
- **THEN** the build fails and names the migration whose pinned checksum no longer matches

### Requirement: Offline restore verifies the ledger before replacing the database

An offline restore SHALL verify that every migration recorded in the backup is a migration the running version
knows, under the same acceptance rule as opening a database, before the live database is moved aside, and MUST
leave the live database in place when the verification fails.

#### Scenario: A backup with an incompatible ledger is refused

- **WHEN** an offline restore is confirmed for a backup whose ledger records a migration the running version does
  not accept
- **THEN** the restore is refused with an explicit reason and the live database is unchanged and still opens

#### Scenario: A backup from the other platform is restored

- **WHEN** an offline restore is confirmed for a backup created by a build of the same version on the other
  platform
- **THEN** the restore succeeds and the restored database opens

### Requirement: The ledger of a migrated database holds one entry per supported version

After the store has applied its migrations, `schema_migrations` SHALL hold exactly one row for each version from 1 to
`SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`, each carrying a SHA-256 checksum of 64 hexadecimal digits, and opening the
database again MUST NOT add, remove or duplicate a row.

#### Scenario: A new database records every supported migration once

- **WHEN** a store is opened on a new database file and closed
- **THEN** `SELECT COUNT(*) FROM schema_migrations` equals `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`, every
  `checksum` is 64 hexadecimal digits, and `currentVersion` equals the same constant

#### Scenario: Reopening is a no-op

- **GIVEN** a database file that a store has already brought to the supported version
- **WHEN** the same database file is opened and closed a second time
- **THEN** the row count and the set of versions in `schema_migrations`, captured after each opening, are identical

### Requirement: Store tests derive the expected schema version from the declaring constant

A test of `morpheus-store-sqlite` SHALL NOT compare the schema version read from a database, or the ledger count, with an
integer literal; it MUST read `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`, except where a test is listed by name, with a
reason, as asserting a frozen historical baseline.

#### Scenario: The replay test names the invariant and reads the constant

- **WHEN** `SqliteSchemaMigrationTest` is read after the change
- **THEN** the replay method is named `…LedgerContainsOneEntryPerSupportedMigration`, and its three former literals
  (`currentVersion` twice and the ledger count once) are the constant

#### Scenario: A restated version is refused

- **WHEN** a test under `morpheus-store-sqlite/src/test/java` calls `assertEquals` with an integer literal as expected
  value and `currentVersion(` or the ledger count as actual value
- **THEN** the architecture suite fails and names the file and the line, whatever the literal is, and the rule contains no
  copy of the constant's value

#### Scenario: A frozen historical baseline is excluded by name

- **WHEN** `R2UpgradeCompatibilityTest` asserts the schema version of its frozen fixture against a literal
- **THEN** the guard does not report it, because the test is listed with the reason "frozen historical baseline", and an
  entry without a reason makes the suite fail

#### Scenario: An unrelated assertion is not looked at

- **WHEN** a store test asserts `assertEquals(<any integer>, list.size())`
- **THEN** the guard reports nothing, whatever the integer is

#### Scenario: Adding a migration needs no edit of the replay test

- **WHEN** a migration is added and `SUPPORTED_SCHEMA_VERSION` is raised by one
- **THEN** `SqliteSchemaMigrationTest` compiles and its replay and version assertions hold without being edited

### Requirement: The store SHALL keep a verified copy of an existing database before advancing its schema

When the store opens a database whose ledger records at least one migration and whose highest recorded version is lower
than `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`, it MUST write a copy of that database before applying any
migration, the copy MUST pass an integrity check and record the original version as its highest version, and its name
MUST carry that original version.

#### Scenario: An outdated database is copied, then migrated

- **WHEN** the store opens a database whose ledger stops at version 12 and the supported version is higher
- **THEN** a copy named for version 12 exists afterwards, `PRAGMA integrity_check` on it returns `ok`, its
  `MAX(version)` in `schema_migrations` is 12, and the opened database is at the supported version

#### Scenario: The copy holds the data as it was

- **GIVEN** an outdated database that the store has copied, then migrated
- **WHEN** the copy written before the migration is opened read-only
- **THEN** its tables and row counts are those of the database before the migration, and none of the migrations applied
  afterwards is recorded in it

#### Scenario: A new database is not copied

- **WHEN** the store opens a path where no database exists, or a database without a ledger
- **THEN** it creates and migrates it as before and no copy is written

#### Scenario: An up-to-date database is not copied

- **WHEN** the store opens a database already at the supported version, a first and a second time
- **THEN** no copy is written and the directory listing is unchanged

#### Scenario: A database ahead of the program is still refused first

- **WHEN** the store opens a database whose ledger is ahead of the supported version
- **THEN** it refuses with the existing "is newer than supported" message and writes no copy

#### Scenario: A divergent history is still refused as a history mismatch

- **WHEN** the store opens an outdated database one of whose recorded migrations it does not accept
- **THEN** it refuses with the existing migration history mismatch naming the version, not with a backup failure, and
  the database is not migrated

### Requirement: The store SHALL refuse to advance the schema when the copy cannot be kept

If the copy cannot be written or fails its integrity check, the store MUST refuse to open the database with a failure
that names `PRE_MIGRATION_BACKUP_FAILED`, the original version and the supported version, MUST NOT put a file-system
location in that message, and MUST leave the ledger at the original version.

#### Scenario: A copy that cannot be written stops the migration

- **WHEN** the store opens an outdated database and the copy cannot be created
- **THEN** opening fails with `PRE_MIGRATION_BACKUP_FAILED`, the message names both versions and no path, and the
  database's `MAX(version)` is still the original version

#### Scenario: The refusal is repeatable

- **GIVEN** an outdated database whose opening was refused because its copy could not be written
- **WHEN** the same open is attempted again without the cause being removed
- **THEN** it fails the same way and the database is still unchanged

#### Scenario: Once the cause is removed the upgrade completes

- **GIVEN** an outdated database whose opening was refused because its copy could not be written
- **WHEN** the cause is removed and the store opens the database again
- **THEN** the copy is written, the database is migrated, and it opens

#### Scenario: A refusal raised inside a remote request discloses nothing

- **WHEN** the first open of an outdated database happens while serving a remote request and the copy cannot be written
- **THEN** the response carries no server path, and the database is not migrated

### Requirement: A pre-migration copy MUST NOT replace a file nor be mistaken for another database's copy

Each attempt to advance the schema MUST write its copy under a name no existing file holds, MUST NOT replace, rename or
delete a file it did not write during that attempt, and MUST discard its own copy when that copy does not record the
original version it is named for.

#### Scenario: A retry writes a new copy and leaves the first one alone

- **WHEN** a migration failed and rolled back after its copy was written, and the store opens the database again
- **THEN** a second copy exists beside the first, the bytes of the first are unchanged, and the migration is attempted
  again

#### Scenario: A copy from an earlier upgrade is never presented as this one

- **WHEN** a database was upgraded from version 12, then replaced offline by another backup at version 12, and the store
  opens it
- **THEN** a new copy is written from the database being opened, and the copy of the earlier upgrade is untouched

#### Scenario: A copy taken after someone else migrated is discarded

- **WHEN** another process migrates the database between this process's reading of the version and its copy
- **THEN** this process's copy, which records the supported version and not the original one, is deleted by this
  process, and the open succeeds on the migrated database

#### Scenario: Two processes opening at once leave only true copies

- **WHEN** two processes open the same outdated database concurrently
- **THEN** every copy that remains records the original version and passes its integrity check, at least one remains,
  and no process ends on a history mismatch

### Requirement: La vérification de schéma d'une opération lit le registre en une requête sans relire les migrations

La vérification de schéma d'une opération DOIT (MUST) lire le registre `schema_migrations` en une seule requête et
NE DOIT PAS (MUST NOT) relire ni rehacher une ressource de migration que le processus a déjà lue ; le texte canonique
et les empreintes admises d'une migration sont lus au plus une fois par processus.

#### Scenario: Deux opérations successives sur une base à jour

- **GIVEN** un processus qui a déjà vérifié le schéma d'une base à jour une fois
- **WHEN** une seconde opération ouvre une portée sur la même base
- **THEN** sa vérification exécute une seule lecture du registre et ne charge aucune ressource de migration
- **AND** le registre de la base est inchangé

#### Scenario: Une base neuve reçoit toutes ses migrations

- **GIVEN** un fichier de base qui n'existe pas
- **WHEN** une opération l'ouvre
- **THEN** chaque migration supportée est appliquée et inscrite une fois au registre, avec l'empreinte de son texte
  canonique
- **AND** l'opération suivante sur cette base n'applique ni n'inscrit rien

#### Scenario: Une base en retard reçoit seulement ses migrations manquantes

- **GIVEN** une base au niveau de schéma de la dernière version publiée
- **WHEN** une opération l'ouvre
- **THEN** seules les migrations postérieures à ce niveau sont appliquées et inscrites
- **AND** les lignes déjà présentes au registre gardent l'empreinte qu'elles portaient

### Requirement: La vérification de schéma refuse à chaque opération un registre que le programme ne reconnaît pas

Chaque opération DOIT (MUST) comparer le registre lu à cette opération avec les migrations que le programme connaît, et
refuser par le message en vigueur une version future, un nom inconnu ou une empreinte qui n'est ni celle du texte
canonique ni celle de sa variante CRLF, même quand une opération précédente du même processus a accepté la même base.

#### Scenario: Un registre altéré entre deux opérations d'un même processus

- **GIVEN** un processus qui a ouvert une base à jour une première fois
- **WHEN** l'empreinte d'une migration appliquée est modifiée dans le registre, puis une seconde opération ouvre la base
- **THEN** la seconde opération est refusée avec `SQLite migration history mismatch for version <N>`
- **AND** aucune migration n'est appliquée et le registre garde la valeur altérée

#### Scenario: Une version future apparue entre deux opérations

- **GIVEN** un processus qui a ouvert une base à jour
- **WHEN** une ligne d'une version supérieure à la version supportée est ajoutée au registre, puis une opération
  ouvre la base
- **THEN** l'opération est refusée avec `SQLite schema version <N> is newer than supported <M>`
- **AND** rien n'est écrit dans la base

#### Scenario: Un registre écrit par un checkout CRLF reste accepté

- **GIVEN** une base dont le registre porte, pour chaque migration, l'empreinte de son texte en CRLF
- **WHEN** deux opérations successives du même processus l'ouvrent
- **THEN** les deux sont acceptées et le registre est inchangé

#### Scenario: La restauration hors ligne garde sa règle d'acceptation

- **GIVEN** une sauvegarde dont le registre porte une empreinte inconnue
- **WHEN** une restauration hors ligne confirmée la vérifie, après des opérations du même processus qui ont mémorisé
  les empreintes connues
- **THEN** la restauration est refusée avec sa raison explicite
- **AND** la base vivante est inchangée
