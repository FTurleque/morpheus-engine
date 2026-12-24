# architecture-rule-vacuity-guard Specification

## Purpose
Define what the architecture suite guarantees about a rule that selects no class, and what it refuses so that the
guarantee cannot be switched off.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/architecture-rule-vacuity-guard.md](../../../docs/developer/specifications/architecture-rule-vacuity-guard.md).

## Requirements

### Requirement: A rule of the architecture suite that retains no class SHALL fail, and the suite SHALL prove it by evaluating one

The architecture suite MUST contain a test that evaluates, in the configuration the gates run under, a rule whose
selection retains no class, and that passes only when the evaluation fails for the reason that no class was checked.

#### Scenario: The guard is active

- **WHEN** the suite runs with the configuration of the repository
- **THEN** the vacuous rule fails for having checked no class, and the test that expects it passes

#### Scenario: The guard is disabled globally

- **GIVEN** a rule of the suite whose selection retains no class
- **WHEN** a configuration file on the test classpath, or a system property of the test run, makes ArchUnit accept a
  rule that checks no class
- **THEN** the test fails and says that a rule selecting nothing now passes

#### Scenario: The vacuous rule fails for another reason

- **WHEN** the evaluation of the vacuous rule fails because the classes could not be imported
- **THEN** the test fails: only the failure for emptiness is accepted

### Requirement: No rule of the suite SHALL opt out of failing when it retains no class

The test sources of the architecture suite MUST NOT call the per-rule opt-out that lets a rule pass on an empty
selection.

#### Scenario: A rule is allowed to be empty

- **WHEN** a rule of the suite is written with the opt-out, so that it passes while its package holds no class
- **THEN** the suite fails and names the file and the line

#### Scenario: The opt-out is only mentioned

- **WHEN** the opt-out is named in a comment or in a string of a test
- **THEN** the suite does not fail on it

### Requirement: No committed setting SHALL disable the guard for any invocation of the gates

A configuration file of the architecture rule engine, a POM, a validator or a workflow of the repository MUST NOT
set the guard to off. A configuration file that sets other properties MUST be accepted.

#### Scenario: A property file turns the guard off

- **WHEN** an `archunit.properties` anywhere in the repository sets `archRule.failOnEmptyShould` to `false`
- **THEN** the suite fails and names the file

#### Scenario: A validator passes the setting on its command line

- **WHEN** a script under `scripts/` or a workflow passes the system property that turns the guard off to Maven
- **THEN** the suite fails and names the file

#### Scenario: A property file for another setting

- **WHEN** an `archunit.properties` is committed that sets only the number of cycles to report
- **THEN** the suite passes

### Requirement: A textual order assertion of the suite SHALL fail when one of its anchors is absent

An assertion of the architecture suite that requires one text to come before another in a file MUST fail, naming the
missing anchor and the file, when either text is absent, whatever the order of what remains. The suite MUST refuse an
assertion whose condition compares the position of a text found by `indexOf` outside the one helper that applies this
rule, naming the class and the line.

#### Scenario: The role check of the remote server is renamed

- **GIVEN** a `MorpheusRemoteHttpServer` whose role check is no longer written `identity.role().allows(route.role())`
- **WHEN** the architecture suite runs
- **THEN** the remote access journal contract fails and names that anchor as missing
- **AND** it does not pass on the ground that `-1` precedes the accepted record

#### Scenario: The build step disappears from the Sonar job

- **GIVEN** a `ci.yml` whose `sonar` job no longer contains `clean verify`
- **WHEN** the architecture suite runs
- **THEN** the workflow contract fails and names `clean verify` as missing from the job

#### Scenario: A step of the security workflow is renamed

- **GIVEN** a `security.yml` whose OWASP scan step over build and test dependencies is renamed, or whose trusted update
  step no longer calls `org.owasp:dependency-check-maven`
- **WHEN** the architecture suite runs
- **THEN** the corresponding contract fails and names the missing step or call

#### Scenario: Anchors present in the right order pass

- **GIVEN** the files of the repository as they stand
- **WHEN** the architecture suite runs
- **THEN** every order assertion passes

#### Scenario: A new bare comparison is refused

- **GIVEN** a test of the suite edited to assert `text.indexOf("a") < text.indexOf("b")` without the helper
- **WHEN** the architecture suite runs
- **THEN** the build fails and names the class and the line
