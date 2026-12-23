# Spec delta : openspec-provider-reading

## ADDED Requirements

### Requirement: A requirement example inside a closed code fence is never reported as a skipped requirement
A `### Requirement:` line of a change delta inside a fenced code block that is closed MUST NOT be counted as a skipped requirement nor raise a diagnostic, whether or not a requirement delta section is open. A `### Requirement:` line after a fence that is never closed MUST still be counted and named.

#### Scenario: An example under a notes section
- **GIVEN** a delta with one ADDED requirement, followed by `## Notes` and a closed fenced block that shows `### Requirement: Example`
- **WHEN** the provider reads the change
- **THEN** the ADDED requirement is read, no requirement is skipped and no `PARTIAL_INGESTION` diagnostic is raised
- **AND** no requirement delta titled `Example` is published

#### Scenario: An example before the first delta section
- **GIVEN** a delta whose text before its first section shows `### Requirement: Example` inside a closed fenced block
- **WHEN** the provider reads the change
- **THEN** no requirement is skipped, no diagnostic is raised, and the requirement deltas are READ

#### Scenario: A requirement after a fence that never closes
- **GIVEN** a delta whose text opens a fence that is never closed, followed by `### Requirement: Keep the audit trail`
- **WHEN** the provider reads the change
- **THEN** the requirement is counted as skipped and a `PARTIAL_INGESTION` diagnostic names it with its line
- **AND** no requirement delta is published for it
