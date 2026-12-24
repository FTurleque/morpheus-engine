# project-ingestion-port Specification

## Purpose

Define how the content of a project reaches a published snapshot, and what is refused on the way.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/project-ingestion-port.md](../../../docs/developer/specifications/project-ingestion-port.md).

## Requirements

### Requirement: The publication path SHALL read a project through the provider port

Every capability that reads the content of a workspace to publish or to analyse it MUST obtain that content through
`SpecificationContentReader`. A transport adapter MUST NOT depend on a provider's type that implements neither
`SpecificationContentReader` nor `SpecificationProvider`.

#### Scenario: A sync reads through the port

- **WHEN** a project is synced from the CLI or over HTTP
- **THEN** its content is the one the provider's `SpecificationContentReader` returned

#### Scenario: A transport depends on a reader outside the port

- **WHEN** a class of `api`, `cli` or `mcp` comes to depend on a provider type that implements neither port
- **THEN** the architecture suite fails and names the class

#### Scenario: The same path with another provider

- **WHEN** the publication use case is given the OpenSpec, the Markdown and the synthetic reader in turn on their
  fixtures
- **THEN** each produces a published snapshot, and the test that proves it is part of the anti-lock-in suite

### Requirement: An incomplete read SHALL NOT be published

A sync MUST refuse, by name, a read result that carries no content, in which a requested category failed, or in which
a requested category was read partially because a source was rejected. The refusal MUST name the categories, the sync
MUST be recorded as failed, and the active snapshot MUST be unchanged. A category read partially for another reason,
or one the provider does not support, MUST be published with a diagnostic that names it.

#### Scenario: One group of sources cannot be read

- **WHEN** a sync reads a workspace whose changes cannot be parsed while its specifications can
- **THEN** the sync is refused with a named refusal that lists the categories not read, and the project's active
  snapshot is the one it had before

#### Scenario: A category that is simply absent

- **WHEN** a workspace has no change at all and everything else is read
- **THEN** the sync publishes

#### Scenario: A requirement the provider could not normalize

- **WHEN** a sync reads a workspace in which one requirement of a delta follows a fence that is never closed
- **THEN** the sync publishes, and its diagnostics name the requirement and the fence

#### Scenario: A category the provider does not support

- **WHEN** the provider reports a published category as unsupported
- **THEN** the content is published and a warning names the category

#### Scenario: The refusal over HTTP discloses no server path

- **WHEN** the refused sync was requested through the remote server
- **THEN** the response names the categories and carries no path of the server

### Requirement: A complete read SHALL be published as the port returned it

A workspace whose published categories are all read MUST be published with exactly the content the provider port
returned, so that a re-sync of an unchanged workspace publishes the same business content.

#### Scenario: A project is synced again without any source change

- **WHEN** a published project is synced again without any source change
- **THEN** the sync reports no requirement, scenario, change or traceability difference

### Requirement: The scanned directories SHALL be stated by the provider module

The directories a sync scans for a project MUST be stated once, in the module of the provider that reads them. A
transport adapter MUST NOT name a provider's source directory.

#### Scenario: A transport names the directory

- **WHEN** the literal of a provider's source directory appears in a source file of `api`, `cli` or `mcp`
- **THEN** the architecture suite fails and names the file

### Requirement: A refused read SHALL carry the error diagnostics of the provider
The refusal of an incomplete read MUST carry every distinct diagnostic of severity ERROR the provider reported, with its code, its details and its source, in the order the provider reported them, so that a surface can relay what the provider knew. The text of the refusal MUST keep relaying the messages only, bounded as before.

#### Scenario: A refusal whose provider reported an error with details
- **GIVEN** a provider that returns no content and one ERROR diagnostic with details, and one WARNING diagnostic
- **WHEN** a publication reads the workspace through the provider port
- **THEN** the read is refused, the refusal carries the ERROR diagnostic with its details, and does not carry the WARNING
- **AND** nothing is published

#### Scenario: More errors than the text relays
- **GIVEN** a provider that reports more distinct errors than the text of the refusal relays
- **WHEN** the read is refused
- **THEN** the text relays the first messages and counts the rest, and the refusal carries every distinct ERROR diagnostic
- **AND** nothing is published

#### Scenario: A refusal without any provider error
- **GIVEN** a provider that reports a failed category and no diagnostic
- **WHEN** the read is refused
- **THEN** the refusal carries no diagnostic and its text is the one it had before
- **AND** nothing is published

### Requirement: A publication SHALL read a project through the reader of its registered provider

A sync and a change analysis MUST read the content of a project through the `SpecificationContentReader` of the
provider recorded for the project, from the CLI and over HTTP alike. A project whose recorded provider is not packaged
by the launcher MUST be refused by name, before any read, and nothing MUST be published.

#### Scenario: A Structured Markdown project is synced
- **GIVEN** a project registered with the provider `structured-markdown`
- **WHEN** it is synced through `sync` or `POST /api/v1/projects/{projectId}/sync`
- **THEN** a snapshot is published whose content is the one the Structured Markdown reader returned
- **AND** the project's active snapshot is the new one

#### Scenario: An OpenSpec project is synced as before
- **GIVEN** a project registered with the provider `openspec`
- **WHEN** it is synced
- **THEN** the published content is the one the OpenSpec reader returned, unchanged from a sync before this change

#### Scenario: A change of a Structured Markdown project is analysed
- **GIVEN** a project registered with the provider `structured-markdown` that has an active snapshot
- **WHEN** `analyze-change` is run on one of its changes
- **THEN** the proposal is read through the Structured Markdown reader
- **AND** nothing is published

#### Scenario: The recorded provider is not packaged
- **GIVEN** a project whose recorded provider is not packaged by the running launcher
- **WHEN** it is synced
- **THEN** the sync is refused with a refusal that names the provider, before any source is read
- **AND** no snapshot is published

### Requirement: A sync SHALL scan the directories its registered provider states

The source inventory of a sync MUST be scanned under the directories that the provider recorded for the project
states, and under no directory that another provider states.

#### Scenario: A Structured Markdown project changes its source
- **GIVEN** a synced project registered with the provider `structured-markdown`
- **WHEN** its Structured Markdown source is edited and the project is synced again
- **THEN** the sync reports the source change and publishes a new snapshot

#### Scenario: An OpenSpec project keeps its scanned directory
- **GIVEN** a project registered with the provider `openspec`
- **WHEN** it is synced
- **THEN** the inventory holds the sources under the directories the OpenSpec provider states, as before this change

### Requirement: No transport class SHALL construct a specification provider

A class of `com.morpheus.api`, `com.morpheus.cli` or `com.morpheus.mcp` MUST NOT construct a type of a provider
module, except the process wiring that the architecture suite names. The architecture suite MUST fail and name the
class that does.

#### Scenario: A command constructs a reader
- **GIVEN** a CLI command class that calls the constructor of `OpenSpecSpecificationContentReader`
- **WHEN** the architecture suite runs
- **THEN** it fails and names that class and the constructed type

#### Scenario: The process wiring builds the catalogue
- **GIVEN** the named process wiring that constructs every packaged provider and its reader
- **WHEN** the architecture suite runs
- **THEN** the rule passes, and it fails if the named wiring no longer constructs any provider
