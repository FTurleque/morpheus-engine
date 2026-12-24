# schema-upgrade-guidance Specification

## Purpose
Define what the operator documentation states when a MORPHEUS version advances the SQLite schema — the version reached,
the backup that keeps a way back possible, and the way back — and how that statement is kept equal to the code.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/schema-upgrade-guidance.md](../../../docs/developer/specifications/schema-upgrade-guidance.md).

## Requirements

### Requirement: The latest upgrade guide SHALL state the schema version the code supports

The upgrade guide with the highest version among `docs/user/UPGRADE_*.md` MUST state, as the schema version reached, the
value of `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`, and the build MUST fail when the two differ.

#### Scenario: The guide of the version being released names the schema reached

- **WHEN** the documentation coherence test runs on a checkout whose constant is `N`
- **THEN** it selects the guide with the highest version in its file name, finds `V0N` (three digits, as the migration
  files are named) stated as the schema reached, and passes

#### Scenario: A migration added without touching the guide fails the build

- **WHEN** a migration is added and `SUPPORTED_SCHEMA_VERSION` is raised by one while no upgrade guide changes
- **THEN** the test fails, names the guide it selected, the version it states and the version the constant declares

#### Scenario: A patch release without a migration needs no new guide

- **WHEN** the product version advances and the constant does not
- **THEN** the test passes without any new `UPGRADE_*.md`

#### Scenario: The rule holds no copy of the value

- **WHEN** the test source is read
- **THEN** it contains no integer literal equal to the schema version; the expected value is the constant

### Requirement: The latest upgrade guide SHALL make the pre-upgrade backup mandatory and say which program takes it

The latest upgrade guide MUST present the backup as a required step, placed before the installation step, taken and
verified with the version already installed, and MUST state that a backup created after the new version has been started
is at the new schema.

#### Scenario: The backup step comes first and is not optional

- **WHEN** the latest guide is read
- **THEN** a section whose title marks the backup as mandatory appears before the installation section, names
  `server backup create` and `server backup verify`, and contains no wording that makes the backup conditional on the
  operator's wish

#### Scenario: The guide warns against a backup taken by the new version

- **WHEN** the latest guide is read
- **THEN** it states that `server backup create` brings the database to the schema of the program that runs it, and
  therefore that the backup allowing a way back is the one taken before the new version is started

### Requirement: The latest upgrade guide SHALL describe the way back and quote the refusal an older program gives

The latest upgrade guide MUST state that returning to an earlier version requires restoring a backup taken before the
upgrade, and MUST quote, in the words of the source, the refusal the program gives when it meets a database newer than
itself.

#### Scenario: The quoted refusal is the one in the code

- **WHEN** the documentation coherence test runs
- **THEN** it finds the sentence `is newer than supported` both in the latest guide and in `SqliteSchemaManager.java`

#### Scenario: A reworded refusal fails the build

- **GIVEN** a latest guide that quotes the refusal as the code writes it
- **WHEN** the refusal message of `SqliteSchemaManager` is reworded and the guide is not
- **THEN** the test fails and names the sentence the guide still quotes

#### Scenario: The way back names the offline restore

- **WHEN** the latest guide is read
- **THEN** its rollback section orders: stop the server, reinstall the earlier version, `server restore --confirm` of the
  pre-upgrade backup, start — and says that work recorded after the backup is not carried back

### Requirement: The guide that leaves 1.2.0 SHALL say that 1.2.0 does not refuse a migrated database

`docs/user/UPGRADE_1_2_1.md` MUST state that the published 1.2.0 opens a database migrated by a later version without
refusing it, MUST forbid starting 1.2.0 on such a database, and MUST name the check 1.2.0 does make, on a backup.

#### Scenario: The guide does not promise a refusal that 1.2.0 never gives

- **WHEN** `UPGRADE_1_2_1.md` is read
- **THEN** it says 1.2.0 does not refuse a migrated database, forbids starting it on one, and shows that
  `server backup verify` of 1.2.0 answers `backup schema version <N> is newer than supported 15`

#### Scenario: The statement stays on that guide when a later guide exists

- **WHEN** a guide with a higher version is added
- **THEN** the test still reads `UPGRADE_1_2_1.md` by name for this statement, and does not require it of the new guide

### Requirement: An earlier upgrade guide SHALL name the release it describes and point to the latest guide

Every `docs/user/UPGRADE_*.md` other than the latest MUST open with a notice naming the release it describes and linking
the latest guide.

#### Scenario: A statement true of an earlier release no longer reads as current

- **WHEN** `UPGRADE_1_2.md` is read
- **THEN** its opening notice says it describes the upgrade to 1.2.0 and links the latest guide, and the sentence about
  an unchanged schema on the way back to 1.1.0 is bounded to 1.2.0

#### Scenario: A new guide demotes the previous one

- **WHEN** a guide with a higher version is added and the previously latest guide receives no notice
- **THEN** the test fails and names the guide that lacks the link to the latest one

### Requirement: The reactor version SHALL follow the schema past the last release

An upgrade guide MUST NOT describe a version the reactor has not opened. Once the supported schema has moved past the
level of the last released version, the reactor MUST carry a higher version than that release, and the latest upgrade
guide MUST be the guide of the reactor's version.

#### Scenario: A migration is added without opening a version

- **WHEN** the last released version is 1.2.1 at schema level 20, the code supports schema 24 and the reactor still
  carries 1.2.1
- **THEN** the build fails and says that the reactor still carries 1.2.1 while the schema moved from level 20 to 24

#### Scenario: A guide is written ahead of the reactor

- **WHEN** the latest upgrade guide describes 1.2.2 and the reactor carries 1.2.1
- **THEN** the build fails and says that the guide describes a version the reactor has not opened

#### Scenario: The version is opened without its guide

- **GIVEN** a last released version 1.2.1 at schema level 20, and a code that supports schema 24
- **WHEN** the reactor carries 1.2.2 and the latest upgrade guide is still the one of 1.2.1
- **THEN** the build fails, names that guide and asks for the guide of 1.2.2
