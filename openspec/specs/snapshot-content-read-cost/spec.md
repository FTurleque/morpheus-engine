# snapshot-content-read-cost Specification

## Purpose
Define what reading the business content of a snapshot costs, and what it returns.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/snapshot-content-read-cost.md](../../../docs/developer/specifications/snapshot-content-read-cost.md).

## Requirements

### Requirement: Reading a snapshot's content SHALL cost a number of statements that does not depend on its size

The SQLite store MUST read the business content of a snapshot with a number of prepared and executed statements that
is the same for a snapshot holding one element of each kind and for a snapshot holding many.

#### Scenario: Two snapshots of different sizes cost the same

- **WHEN** the content of a snapshot holding one scenario, change, constraint and acceptance criterion is read, then
  the content of a snapshot holding a hundred of each, every one with several ordered values
- **THEN** the two reads prepare the same number of statements and execute the same number of queries

#### Scenario: The count is checked on every build

- **GIVEN** a read that issues one statement per child table
- **WHEN** a child value is again read by a query issued per parent row
- **THEN** a test of the ordinary suite fails, on both platforms, and states the two counts it compared

#### Scenario: The time is held by the budget

- **WHEN** the content-read gate runs on the fixture its budget declares
- **THEN** the read meets the bound of `docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md`

### Requirement: The content read SHALL be the value that was stored

The read MUST return the same elements in the same order as before this change, each with its ordered values in the
order of their ordinal, and the memory and SQLite stores MUST return equal values for the same stored content.

#### Scenario: Ordered values keep their order and their owner

- **WHEN** a snapshot is stored whose changes have scope, out-of-scope and risk values, whose constraints have blocking
  targets and supporting evidence, whose scenarios have preconditions and whose criteria have verification evidence,
  with several values per owner
- **THEN** each store returns every value under the owner it was stored for, in the order it was stored

#### Scenario: An owner without values gets an empty list

- **WHEN** a change is stored with no risk and a scenario with no precondition
- **THEN** the content read holds an empty list for each, and the other owners keep their values

#### Scenario: A snapshot without content is still absent

- **GIVEN** a stored snapshot that has no content projection
- **WHEN** the content of a snapshot that has no content projection is read
- **THEN** the store answers that there is none, without reading any child table

### Requirement: A read of the current content SHALL NOT read the archived changes

The SQLite store MUST leave out, in its queries, the archived changes of a snapshot, what they own and the evidence only they cite. The number of rows such a read fetches MUST NOT depend on the number of archived changes. Its result MUST equal the whole content filtered by `withoutArchivedChanges`, and MUST be the same in the memory and SQLite stores.

#### Scenario: The archive grows and the current content does not
- **GIVEN** two snapshots with the same current content, one with one archived change and one with a hundred
- **WHEN** the current content of each is read from the SQLite store
- **THEN** both reads fetch the same number of rows and execute the same number of statements

#### Scenario: Evidence shared with a current element
- **GIVEN** a snapshot where one evidence is cited by an archived and by a current change, one by an archived change only, and one by nothing
- **WHEN** the current content is read from each store
- **THEN** both stores return the shared and the uncited evidence, and not the one only the archived change cites

#### Scenario: A snapshot without archive
- **GIVEN** a snapshot that holds no archived change
- **WHEN** its whole and its current content are read
- **THEN** the two values are equal

### Requirement: A compact view SHALL read only the evidence its answer cites

A compact view of requirements, of a requirement trace or of a change MUST read the evidence it returns by identifier, and MUST NOT load the business content of the snapshot for it. Its answer MUST be the one returned before this change, the evidence of an archived change included.

#### Scenario: A trace in a snapshot with a large archive
- **GIVEN** a requirement whose trace cites three evidences, in a snapshot that holds a hundred archived changes
- **WHEN** its compact trace is asked for
- **THEN** at most three evidence rows are read, and the answer is unchanged

#### Scenario: The context of an archived change
- **GIVEN** an archived change whose decisions and tasks cite evidence
- **WHEN** its compact context is asked for by its identifier
- **THEN** the answer carries that evidence, as before

#### Scenario: A cited evidence the snapshot does not hold
- **WHEN** an answer cites an evidence the snapshot does not hold
- **THEN** the view reports it exactly as it did before this change
