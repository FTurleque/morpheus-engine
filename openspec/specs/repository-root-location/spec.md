# repository-root-location Specification

## Purpose
Define how a test finds the repository it runs in, who owns that decision in each test module, and what refuses a
private copy.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/repository-root-location.md](../../../docs/developer/specifications/repository-root-location.md).

## Requirements

### Requirement: A test module SHALL locate the repository root through one owner

Each test module whose tests read files of the repository MUST have exactly one type that locates the repository root,
and every test class of that module MUST obtain the root from it. The owner MUST identify the root by one anchor,
documented where it is declared, and MUST find it from the module directory, from the repository root and from any
directory below them.

#### Scenario: A suite run from its module directory

- **WHEN** an architecture suite runs with the module directory as working directory
- **THEN** it receives the directory that holds the reactor's root POM

#### Scenario: A suite run from the repository root

- **WHEN** the same suite runs with the repository root as working directory
- **THEN** it receives the same directory

#### Scenario: A nested checkout

- **WHEN** the suite runs inside a worktree nested in another checkout of the repository
- **THEN** it receives the worktree's own root, not the outer one

### Requirement: A failed location SHALL say where it started and what it looked for

When no ancestor of the working directory is the repository root, the owner MUST fail with an unchecked failure whose
message names the directory the search started from and the anchor it looked for.

#### Scenario: A test run outside the repository

- **WHEN** the owner is asked for the root from a directory that has no repository above it
- **THEN** the failure names that directory and the anchor
- **AND** no test method needs a checked exception clause because of the location

### Requirement: A private repository locator SHALL be refused

The architecture suite MUST fail when a test source other than a named owner declares a method that derives a
repository location by climbing from the working directory, whatever the method is called, and MUST name the file and
the method. A climb that serves another purpose MUST be listed by name with its reason.

#### Scenario: A new suite pastes the locator

- **GIVEN** a test module that already has its named owner
- **WHEN** a test class is added with its own `repositoryRoot()` climbing from the working directory
- **THEN** the architecture suite fails and names the file and the method

#### Scenario: A renamed copy

- **WHEN** the pasted method is given a name none of the existing copies used
- **THEN** the suite fails in the same way

#### Scenario: A fixture locator

- **WHEN** a test class climbs from the working directory to find the shared fixtures instead of asking its module's
  owner
- **THEN** the suite fails in the same way

### Requirement: The owners of different modules SHALL stay in step

Where two test modules each have an owner, the architecture suite MUST fail when their anchors or their failure
wording differ.

#### Scenario: One owner is edited alone

- **GIVEN** two test modules whose owners declare the same anchor and the same failure wording
- **WHEN** the anchor of one module's owner is changed and the other is not
- **THEN** the architecture suite fails and names both owners

### Requirement: A walk of the whole repository SHALL go through one owner that skips copies of the repository

A test that reads files across the whole repository MUST obtain them from one owner. That owner MUST leave out
directories of generated output, the workspace copies under `.claude/worktrees`, and any directory below the root that
carries its own `.git`, file or directory; it MUST NOT follow symbolic links, and it MUST still read the rest of
`.claude`. A walk of the repository root anywhere else in the test sources MUST be refused.

#### Scenario: A workspace copy sits under the root

- **WHEN** a full copy of the repository lies under `.claude/worktrees` and a gate counts the reactor POMs
- **THEN** the gate counts the POMs of the repository only

#### Scenario: A nested checkout elsewhere in the tree

- **WHEN** a directory below the root carries its own `.git` file
- **THEN** none of its files is returned by the walk

#### Scenario: A test walks the root itself

- **WHEN** a test source walks the repository root without going through the owner
- **THEN** the architecture suite fails and names the source and the line

#### Scenario: Generated output is left out and the rest of `.claude` is read

- **GIVEN** a repository root that holds files under `target`, `dist`, `validation-output` and `.claude/hooks`
- **WHEN** the owner walks the repository
- **THEN** no file of the generated directories is returned
- **AND** the files under `.claude/hooks` are returned

### Requirement: A validator SHALL read only the POMs and the Surefire reports of the modules the root POM declares

A script of `scripts/` that counts reactor POMs or Surefire executions MUST read the root POM and, for each module the
root POM declares, that module's POM and its `target/surefire-reports`. It MUST NOT walk the repository root
recursively, so a workspace copy under `.claude/worktrees` or a nested checkout changes none of its counts.

#### Scenario: A workspace copy does not fail D2

- **GIVEN** a full copy of the repository under `.claude/worktrees/<name>` with its own POMs and Surefire reports
- **WHEN** `validate-d2.sh` or `validate-d2.ps1` runs on a sound build of the repository
- **THEN** the reactor POM check passes and names no POM of the copy
- **AND** the written, generated and architecture counts equal those of the repository alone

#### Scenario: The executions of a copy do not hide a drop

- **GIVEN** a repository whose written count is one below `testsMinimum`, and a workspace copy holding enough reports
  to make up the difference
- **WHEN** `validate-m21` runs on either platform
- **THEN** it refuses, naming `testsMinimum`, the observed count of the repository and the required count
- **AND** it writes no passing `validation-summary.txt`

#### Scenario: A module that produced no report is not filled from elsewhere

- **GIVEN** a declared module without `target/surefire-reports` and a copy of that module's reports under
  `.claude/worktrees`
- **WHEN** a validator counts the executions
- **THEN** the module contributes no execution to the count

#### Scenario: A recursive walk of the root in a script is refused

- **GIVEN** a script of `scripts/` edited to read `rglob(` or `Get-ChildItem -Recurse` from the repository root
- **WHEN** the architecture suite runs
- **THEN** the build fails and names the script and the line
