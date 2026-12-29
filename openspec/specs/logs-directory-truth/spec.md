# logs-directory-truth Specification

## Purpose
Define the relation between the logs directory the product announces and what it writes there.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/logs-directory-truth.md](../../../docs/developer/specifications/logs-directory-truth.md).

## Requirements

### Requirement: An announced logs directory SHALL have a writer

If the product resolves, prints or documents a logs directory, a mode of the operational log MUST write there; otherwise
the directory MUST NOT be resolved, printed or documented.

#### Scenario: The file mode writes where the layout says

- **GIVEN** a logs directory the product resolves for the arguments of the process
- **WHEN** the operational log mode is the file mode
- **THEN** events are appended as JSON-lines to a file under the directory the `paths` command prints

#### Scenario: The file is bounded

- **GIVEN** a log file in the file mode, with the fixed number of older generations already present
- **WHEN** the file reaches its size bound
- **THEN** it is rotated, at most a fixed number of generations is kept, and the oldest is removed

#### Scenario: The file is private

- **GIVEN** the file mode and a logs directory that holds no log file yet
- **WHEN** the file is created
- **THEN** it has the permissions the product gives a private file it writes
- **AND** it has them from the moment it exists, before any event is written, at the first opening and at each rotation

#### Scenario: A log file found open to other accounts

- **GIVEN** the file mode and a logs directory that holds a log file other accounts can read
- **WHEN** the process starts
- **THEN** the file is restricted to the account that runs MORPHEUS before any event is written, and its events are unchanged
- **AND** a file that cannot be restricted refuses the start with `OPERATIONAL_LOG_FILE_UNUSABLE`

#### Scenario: A directory that cannot be written is refused by name

- **WHEN** the file mode is selected and the logs directory cannot be created or written
- **THEN** the process refuses to start with a named refusal, rather than running without the logs it was asked for
