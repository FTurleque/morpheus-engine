## MODIFIED Requirements

### Requirement: The default evidence budget is qualified on measured corpora
The default ingestion budget MUST admit every corpus of the qualification set, which holds the specification corpus of this repository and a deterministic corpus larger than the largest measured project, archived changes included in both, while keeping the declared margin under its evidence limit. Current content beyond the limit MUST still be refused explicitly, with nothing published; archived content beyond it MUST NOT refuse the current content.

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
- **GIVEN** a deterministic workspace whose counted evidence, archived changes set aside, exceeds the default evidence limit
- **WHEN** the provider reads it
- **THEN** the read is refused with an `INVALID_SOURCE` diagnostic whose message names the evidence quantity, the total and the maximum
- **AND** every requested category is FAILED and nothing is published

## ADDED Requirements

### Requirement: The archive is read under a budget of its own
Archived changes MUST be counted on a budget session distinct from the one of the current content, with the same declared bounds. A bound reached by the archive MUST NOT fail any category of the current content, except that an archive of more directories than a source scan admits MUST refuse the read. Each archived change MUST be read whole or left out whole, the most recently archived first, in an order that depends only on directory names.

#### Scenario: An archive larger than its budget
- **GIVEN** a workspace whose current content fits the budget and whose archived changes together exceed its line bound
- **WHEN** the project is synced
- **THEN** a snapshot is published with the whole current content and the most recently archived changes that fit
- **AND** `ARCHIVES`, when requested, is `PARTIAL` with `PARTIAL_INGESTION` and without `INVALID_SOURCE`

#### Scenario: The archive does not consume the room of the current content
- **GIVEN** a workspace whose current content and archive each fit the budget and together exceed one bound
- **WHEN** the project is synced
- **THEN** the snapshot holds the whole current content and every archived change, without a budget refusal

#### Scenario: A change that does not fit is not published in part
- **GIVEN** an archived change whose proposal fits in the room left and whose tasks do not
- **WHEN** the archive is read
- **THEN** neither the change, nor a decision, task or evidence of it is part of the content, and it is counted as left out
- **AND** no older archived change is read

#### Scenario: One archived document larger than the document bound
- **GIVEN** an archived change that exceeds a bound by itself, with one document larger than the per-document bound or longer than the whole line bound, and older ones that fit
- **WHEN** the archive is read
- **THEN** that change alone is left out and counted, and the older ones are read

#### Scenario: More archived directories than the file bound
- **GIVEN** an archive with more directories than the file bound admits
- **WHEN** the project is synced twice, on file systems that enumerate them in different orders
- **THEN** both reads keep the same archived changes and count the same number left out, without a refusal

#### Scenario: More archived directories than a source scan admits
- **GIVEN** an archive of more than 50 000 directories, whose left out changes cannot be counted
- **WHEN** the provider reads the workspace
- **THEN** every requested category is FAILED with an `INVALID_SOURCE` diagnostic that names the directory count, and nothing is published

### Requirement: A budget session past half of a bound SHALL be announced before it is exhausted
When a completed read used more than half of a cumulative bound of one of its sessions, the read MUST carry one WARNING diagnostic per bound and session, which names the session, the quantity, the total and the maximum, and no path. An archive whose read a cumulative bound stopped MUST carry its truncation warning instead. This warning MUST NOT change a category status nor refuse a publication.

#### Scenario: Current content past half of the line bound
- **GIVEN** a workspace whose current content uses more than half of the line bound and less than the whole
- **WHEN** the project is synced
- **THEN** the snapshot is published, and the receipt carries one warning naming the current session, the line count and the maximum

#### Scenario: An archive read in part
- **GIVEN** an archive session past half of a bound, and one change left out because it exceeds a bound by itself
- **WHEN** no cumulative bound stops the read, then when one does
- **THEN** the first read carries the warning of the archive session beside the one of that change
- **AND** the second carries the truncation warning, first of its diagnostics, and no warning of the archive session

#### Scenario: Under half of every bound
- **GIVEN** a workspace that uses less than half of every bound in both sessions
- **WHEN** the project is synced
- **THEN** the receipt carries no budget warning
