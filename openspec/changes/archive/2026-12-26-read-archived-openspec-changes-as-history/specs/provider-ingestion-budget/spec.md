## MODIFIED Requirements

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
