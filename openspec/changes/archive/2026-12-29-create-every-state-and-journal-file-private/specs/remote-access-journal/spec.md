# Spec delta : remote-access-journal

## MODIFIED Requirements

### Requirement: The journal SHALL be bounded, private and separate from the identity file

The journal MUST be a file of its own, bounded in size and in generations, created with the permissions of a private
file, and MUST NOT be written into the identity file or its credential audit. Each file MUST be private from the moment
it exists, rotations included. When the journal is opened, a file found open to another account MUST be restricted to
the account that runs MORPHEUS before any record is written, or the opening refused.

#### Scenario: Rotation at the bound

- **GIVEN** a journal that already keeps as many generations as its bound allows
- **WHEN** the journal reaches its size bound
- **THEN** it is rotated and the number of generations kept does not exceed its bound

#### Scenario: A rotation in a directory other accounts can traverse

- **GIVEN** a POSIX file system, a umask of `022` and an identity file directory that exists as `rwxr-xr-x`
- **WHEN** the journal is rotated and a new file is created
- **THEN** the new file is `rw-------` before any record is written to it

#### Scenario: A journal restored with wider permissions

- **GIVEN** a stopped server, and a current journal file and an older generation that are both `rw-r--r--`
- **WHEN** the remote server starts
- **THEN** both files are `rw-------` before the server accepts a request, and their records are unchanged

#### Scenario: A journal that cannot be restricted

- **GIVEN** a journal file that belongs to another account
- **WHEN** the remote server starts
- **THEN** the start fails with a message that begins with `ACCESS_JOURNAL_UNAVAILABLE` and names no path
