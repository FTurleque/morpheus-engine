# provider-ingestion-budget Specification

## Purpose
Bound the work a provider does to ingest one workspace, and word each refusal so that the operator can tell which
quantity was exceeded and where. Durable page: /docs/developer/specifications/provider-ingestion-budget.md.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/provider-ingestion-budget.md](../../../docs/developer/specifications/provider-ingestion-budget.md).

## Requirements

### Requirement: A cumulative budget refusal names the whole read, not the file being read
When a quantity counted over the whole ingestion session exceeds its budget, the refusal MUST state that the total of the whole read exceeds the budget, with that total and the maximum, and MUST name the file being read only as the place where the read stopped. A refusal of a per-document quantity MUST name the document as the one that exceeds the budget.

#### Scenario: Evidence accumulated over many small files
- **GIVEN** a workspace whose cited evidence exceeds the evidence budget only when summed over many specifications, the last one read being smaller than the budget
- **WHEN** the provider reads the workspace
- **THEN** the refusal says that evidence bytes for the whole read exceed the budget, gives the session total and the maximum, and names the last file as where the read stopped
- **AND** the refusal does not say that this file exceeds the budget, and nothing is published

#### Scenario: One document larger than the per-document budget
- **GIVEN** a workspace with one document larger than the per-document byte budget
- **WHEN** the provider reads that document
- **THEN** the refusal names that document as exceeding the document budget, with the maximum, and with its size only when the size was measured
- **AND** nothing is published

#### Scenario: A bounded read that stops before the total is known
- **GIVEN** a read stopped by its byte bound before the document was fully measured, while a cumulative budget has less room left than that document
- **WHEN** the refusal is written
- **THEN** it says that the total of the whole read would be more than the maximum, without printing a measured value it does not have

### Requirement: The default evidence budget is qualified on measured corpora
The default ingestion budget MUST admit every corpus of the qualification set, which holds the specification corpus of this repository and a deterministic corpus larger than the largest measured project, archived changes included in both, while keeping the declared margin under its evidence limit. A corpus beyond the limit MUST still be refused explicitly, with nothing published.

#### Scenario: The qualification corpus larger than the largest measured project
- **GIVEN** a deterministic OpenSpec workspace, with active and archived changes, whose current specifications and whose cited evidence each exceed in volume those of the largest project measured by the qualification
- **WHEN** the provider reads it with the default budget
- **THEN** every requested category is READ with no budget diagnostic, and the archived changes are part of the content
- **AND** the evidence counted stays under the limit by at least the declared margin

#### Scenario: The specification corpus of this repository
- **GIVEN** the `openspec/` directory of this repository, as committed, its archived changes included
- **WHEN** the provider reads it with the default budget
- **THEN** no category fails on a budget refusal

#### Scenario: A corpus beyond the limit
- **GIVEN** a deterministic workspace whose counted evidence exceeds the default evidence limit
- **WHEN** the provider reads it
- **THEN** the read is refused with an `INVALID_SOURCE` diagnostic whose message names the evidence quantity, the total and the maximum
- **AND** every requested category is FAILED and nothing is published

### Requirement: The synthetic and structured Markdown providers word a refusal of a whole read the same way
When the synthetic or the structured Markdown provider refuses a whole read, because its ingestion budget is exceeded or because its source cannot be read, every requested category MUST fail with the same diagnostic code, the same detail keys and the same category reason in both providers; only the provider identifier, the group and the relayed cause MAY differ.

#### Scenario: A budget exceeded by either provider
- **GIVEN** a synthetic workspace and a structured Markdown workspace that each exceed the ingestion budget
- **WHEN** each provider reads its workspace
- **THEN** each read fails every requested category with `INVALID_SOURCE` and the reason `provider ingestion budget exceeded`, and each diagnostic carries the detail keys `provider`, `group` and `exception`
- **AND** no content is returned and nothing is published

#### Scenario: A source that cannot be read by either provider
- **GIVEN** a synthetic workspace and a structured Markdown workspace whose source file cannot be parsed
- **WHEN** each provider reads its workspace
- **THEN** each read fails every requested category with `INVALID_SOURCE` and the same category reason, and each diagnostic carries the detail keys `provider` and `source`
- **AND** no content is returned and nothing is published
