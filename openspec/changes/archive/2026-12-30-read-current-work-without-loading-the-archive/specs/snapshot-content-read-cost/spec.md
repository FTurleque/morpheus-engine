## ADDED Requirements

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
