# openspec-provider-reading Specification

## Purpose
Define which OpenSpec workspaces and document dialects the OpenSpec provider reads, how it reports content it
cannot read, and to which file each failure is attributed.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/openspec-provider-reading.md](../../../docs/developer/specifications/openspec-provider-reading.md).

## Requirements

### Requirement: The probe only claims what the reader can read

The provider SHALL report a schema as SUPPORTED only if a workspace written with that schema's default templates is
read without a FAILED category; a category for which that dialect has no source MUST be reported ABSENT, never
invented.

#### Scenario: A workspace produced by the OpenSpec CLI is read

- **WHEN** the provider reads a workspace whose changes were written from the `spec-driven` templates of a supported
  OpenSpec CLI version
- **THEN** CURRENT_SPECIFICATIONS, REQUIREMENTS, SCENARIOS, CHANGES, REQUIREMENT_DELTAS and IMPLEMENTATION_TASKS are
  READ, and CONSTRAINTS and DESIGN_DECISIONS, which those templates do not structure, are ABSENT

#### Scenario: An unreadable dialect is not reported as supported

- **WHEN** the probe inspects a workspace whose proposals use a dialect the reader does not read
- **THEN** the probe does not report the schema as SUPPORTED without a diagnostic naming the unreadable dialect

### Requirement: Failures are attributed and contained

A malformed document SHALL produce a FAILED category with an INVALID_SOURCE diagnostic whose source is the
workspace-relative path of that document, and the provider MUST NOT let an exception escape `read` for content it
reads.

#### Scenario: A requirement duplicated in a delta

- **GIVEN** a workspace whose schema the probe reports as SUPPORTED
- **WHEN** a change delta declares the same requirement twice under ADDED Requirements
- **THEN** REQUIREMENT_DELTAS is FAILED, the diagnostic names the delta file relative to the workspace, and no
  exception escapes the read

#### Scenario: One malformed change among valid ones

- **WHEN** one change of a workspace has a malformed proposal and the others are valid
- **THEN** the diagnostic names that change's proposal and the categories report the outcome explicitly instead of
  silently dropping the valid changes

### Requirement: Encoding variants are accepted

The provider SHALL accept a leading UTF-8 byte order mark in every file it reads, and a `schema:` value written as a
quoted YAML scalar.

#### Scenario: A BOM before the schema declaration

- **WHEN** `openspec/config.yaml` starts with a UTF-8 BOM followed by `schema: spec-driven`
- **THEN** the probe reports the `spec-driven` schema

#### Scenario: A BOM before a specification title

- **GIVEN** a workspace whose schema the probe reports as SUPPORTED
- **WHEN** a `spec.md` starts with a UTF-8 BOM followed by its title
- **THEN** CURRENT_SPECIFICATIONS is READ

### Requirement: Section boundaries follow Markdown structure

A requirement of a current specification SHALL end at the next requirement or at the next level-two heading, and
headings inside a fenced code block MUST NOT start or end a requirement.

#### Scenario: A requirement example inside a code fence

- **WHEN** a specification shows `### Requirement: X` inside a fenced code block of its Purpose section
- **THEN** no requirement X is published

#### Scenario: Notes after the last requirement

- **WHEN** a `## Notes` section follows the last requirement of a specification
- **THEN** the notes are not part of that requirement's statement

### Requirement: A project schema is read only when it declares that it derives from spec-driven
The probe SHALL report a schema other than `spec-driven` as SUPPORTED only when `openspec/schemas/<schema>/schema.yaml` exists in the workspace and declares `derives: spec-driven`; it MUST then report the declared schema name and the capabilities of `spec-driven`. Any other schema MUST stay UNSUPPORTED with an `UNSUPPORTED_PROVIDER_SCHEMA` diagnostic whose details name the refusal reason.

#### Scenario: A derived schema that declares its parent
- **GIVEN** a workspace whose `openspec/config.yaml` declares `schema: detailed-uml` and whose `openspec/schemas/detailed-uml/schema.yaml` declares `derives: spec-driven`, with specifications and changes written in the `spec-driven` structure
- **WHEN** the provider probes and reads the workspace
- **THEN** the probe is SUPPORTED, reports the schema `detailed-uml` and the same capabilities as for `spec-driven`
- **AND** the categories are read as they are for the same content declared `spec-driven`, with no diagnostic

#### Scenario: A schema that declares no parent
- **GIVEN** a workspace that declares `schema: detailed-uml` and whose `openspec/schemas/detailed-uml/schema.yaml` has no `derives` key
- **WHEN** the provider probes the workspace
- **THEN** the probe is UNSUPPORTED with an `UNSUPPORTED_PROVIDER_SCHEMA` diagnostic naming the schema and `spec-driven` as the supported schema
- **AND** no category is read and nothing is published

#### Scenario: A declared schema whose directory is missing
- **GIVEN** a workspace that declares `schema: detailed-uml` and has no `openspec/schemas/detailed-uml/schema.yaml`
- **WHEN** the provider probes the workspace
- **THEN** the probe is UNSUPPORTED with an `UNSUPPORTED_PROVIDER_SCHEMA` diagnostic whose details say the schema definition is missing
- **AND** nothing is published

#### Scenario: A schema that derives from an unknown parent
- **GIVEN** a workspace whose project schema declares `derives: another-schema`
- **WHEN** the provider probes the workspace
- **THEN** the probe is UNSUPPORTED with an `UNSUPPORTED_PROVIDER_SCHEMA` diagnostic naming the declared parent
- **AND** nothing is published

#### Scenario: A schema definition that cannot be read
- **GIVEN** a workspace whose `openspec/schemas/detailed-uml/schema.yaml` is not a readable regular file, or is a symbolic link
- **WHEN** the provider probes the workspace
- **THEN** the probe is INVALID with a diagnostic naming `openspec/schemas/detailed-uml/schema.yaml` relative to the workspace
- **AND** no exception escapes the probe

### Requirement: The refusal of a project schema says what would make it readable
The message of an `UNSUPPORTED_PROVIDER_SCHEMA` diagnostic MUST name the schema definition file the probe expects, relative to the workspace, and the declaration `derives: spec-driven` that makes a project schema readable, for every refusal reason. It MUST name the declared schema when that name is a valid schema name of at most 32 characters, and MUST NOT copy any other declared value. A refused read that relays this message MUST stay relayable to a caller outside the machine.

#### Scenario: A schema that declares no parent
- **GIVEN** a workspace that declares `schema: detailed-uml` and whose `openspec/schemas/detailed-uml/schema.yaml` has no `derives` key
- **WHEN** the provider probes the workspace
- **THEN** the diagnostic message names `detailed-uml`, `openspec/schemas/detailed-uml/schema.yaml` and `derives: spec-driven`
- **AND** nothing is published

#### Scenario: A declared schema whose definition is missing
- **GIVEN** a workspace that declares `schema: detailed-uml` and has no `openspec/schemas/detailed-uml/schema.yaml`
- **WHEN** the provider probes the workspace
- **THEN** the diagnostic message says that `openspec/schemas/detailed-uml/schema.yaml` must exist and declare `derives: spec-driven`
- **AND** nothing is published

#### Scenario: A schema that derives from another parent
- **GIVEN** a workspace whose project schema declares `derives: another-schema`
- **WHEN** the provider probes the workspace
- **THEN** the diagnostic message says that the definition declares another parent and that only `derives: spec-driven` is read, the parent itself staying in the detail `declaredParent`
- **AND** nothing is published

#### Scenario: A declared name that is not a schema name, or is too long to repeat
- **GIVEN** a workspace whose `openspec/config.yaml` declares a schema whose name is not a valid schema name, or a valid name longer than 32 characters whose definition declares no parent
- **WHEN** the provider probes the workspace
- **THEN** the diagnostic message does not contain the declared name, names `openspec/schemas/<schema>/schema.yaml` and `derives: spec-driven`, and the name stays in the detail `schema`
- **AND** nothing is published

#### Scenario: The refused read stays relayable
- **GIVEN** a workspace refused for each reason in turn, with a schema name of 32 characters
- **WHEN** a publication reads it through the provider port and refuses it
- **THEN** the text of the refusal is accepted by the filter that guards a caller outside the machine, and contains the message of the diagnostic
- **AND** nothing is published

### Requirement: A requirement delta follows the same Markdown boundaries as a current requirement
A requirement under an ADDED or MODIFIED delta section MUST end at the next requirement heading or the next level-two heading outside a fenced code block. A heading inside a fenced code block MUST NOT start, end or split a requirement delta, and the statement of a delta MUST equal the statement the current specification reader gives for the same text.

#### Scenario: A level-two example inside a code fence of a delta
- **GIVEN** a change delta whose ADDED requirement shows `## Overview` inside a fenced code block of its statement, followed by a second requirement
- **WHEN** the provider reads the change
- **THEN** the first delta statement contains the whole code block, opening and closing fences included, and the second requirement is read as its own delta
- **AND** no diagnostic is raised and no requirement is skipped

#### Scenario: A requirement heading shown as an example inside a delta section
- **GIVEN** a delta whose ADDED section contains `### Requirement: Example` inside a fenced code block
- **WHEN** the provider reads the change
- **THEN** no requirement delta titled `Example` is published
- **AND** the requirement that contains the block keeps the block in its statement

#### Scenario: The same text read as a delta and as a current specification
- **GIVEN** a requirement whose statement holds a fenced code block with level-two and level-three headings, written once in a change delta and once in a current specification
- **WHEN** the provider reads both
- **THEN** the delta statement and the current requirement statement are equal

### Requirement: A scenario heading inside a code fence does not start a scenario
In a current specification and in a requirement delta, a `#### Scenario:` line inside a fenced code block MUST NOT start a scenario nor end the statement of its requirement.

#### Scenario: A scenario shown as an example in a statement
- **GIVEN** a requirement whose statement shows `#### Scenario: Example` inside a fenced code block, followed by one real scenario
- **WHEN** the provider reads it as a current specification and as a delta
- **THEN** each reading publishes exactly one scenario, and the statement contains the code block
- **AND** no scenario titled `Example` is published

### Requirement: Reading a line costs time linear in its length
The provider MUST recognize a heading, a scenario step, a design decision or a task with a cost that grows linearly with the length of the line. A line of the maximum document size made of a heading followed by whitespace MUST be read without a super-linear cost, and the title it yields MUST be the trimmed text after the heading marker.

#### Scenario: A requirement heading followed by a long run of spaces
- **GIVEN** a current specification whose requirement heading is `### Requirement: a`, then a run of spaces, then `b`, with runs of two lengths, the second twice the first, up to the maximum document size
- **WHEN** the provider reads each workspace
- **THEN** the time of the longer read is bounded by a linear multiple of the shorter, not by four times it
- **AND** the requirement title is `a`, the spaces, `b`, trimmed at both ends

#### Scenario: A title with trailing spaces keeps its identity
- **GIVEN** a requirement heading `### Requirement: Render headings` followed by trailing spaces
- **WHEN** the provider reads it
- **THEN** the title is `Render headings` and the requirement identity is the one derived from that title without the spaces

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

### Requirement: Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré

Avant d'énumérer `openspec/specs`, `openspec/changes`, `openspec/changes/archive` ou un dossier de changement, le provider DOIT (MUST)
refuser un chemin dont un segment est un lien symbolique ou une jonction, où qu'il mène et même rompu. Le refus DOIT être un
diagnostic `INVALID_SOURCE` dont la source est le lien, relatif à l'espace de travail. Il NE DOIT PAS (MUST NOT) nommer la cible ni un
élément qu'elle contient, et aucune exception NE DOIT sortir de `read`.

#### Scenario: L'archive est un lien vers un répertoire hors de l'espace
- **GIVEN** un espace dont un changement actif est valide et dont `openspec/changes/archive` est un lien vers un répertoire extérieur
  contenant `dossier-client-alpha`
- **WHEN** le provider lit l'espace
- **THEN** ARCHIVES est FAILED, CHANGES est PARTIAL, et un seul diagnostic `INVALID_SOURCE` a pour source `openspec/changes/archive`
- **AND** `dossier-client-alpha` et le chemin de la cible n'apparaissent dans aucun diagnostic, et rien n'est publié

#### Scenario: Le répertoire des changements est un lien
- **GIVEN** un espace dont `openspec/changes` est un lien vers un répertoire qui contient des sous-dossiers et un dossier `archive`
- **WHEN** le provider lit l'espace
- **THEN** CHANGES est FAILED et un seul diagnostic a pour source `openspec/changes`
- **AND** aucun nom de sous-dossier de la cible n'apparaît, et rien n'est publié

#### Scenario: Un dossier de changement est un lien
- **GIVEN** un espace avec un changement valide et un lien `openspec/changes/linked`, que sa cible contienne ou non un `proposal.md`
- **WHEN** le provider lit l'espace
- **THEN** CHANGES est PARTIAL et le diagnostic a pour source `openspec/changes/linked`, avec le même texte dans les deux cas
- **AND** le changement valide est lu, et la publication est refusée

#### Scenario: Le lien est rompu
- **GIVEN** un espace dont `openspec/changes` est un lien vers un chemin absent
- **WHEN** le provider lit l'espace
- **THEN** CHANGES est FAILED avec un diagnostic dont la source est `openspec/changes`, et non ABSENT
- **AND** le chemin de la cible n'apparaît pas

#### Scenario: Le répertoire des spécifications est un lien
- **GIVEN** un espace dont `openspec/specs` est un lien
- **WHEN** le provider lit l'espace
- **THEN** CURRENT_SPECIFICATIONS est FAILED, le diagnostic a pour source `openspec/specs`, et aucune exception ne sort de la lecture
- **AND** aucun chemin absolu n'apparaît dans le diagnostic

#### Scenario: Un dossier archivé lié, hors de la fenêtre lue
- **GIVEN** une archive plus longue que son budget et un dossier archivé ancien, hors de la fenêtre lue, qui est un lien
- **WHEN** le provider lit l'espace
- **THEN** aucun diagnostic ne nomme ce dossier, et le changement est compté parmi ceux laissés de côté
- **AND** le même lien dans la fenêtre lue est refusé comme un dossier de changement lié

#### Scenario: Une jonction Windows
- **GIVEN** un espace Windows dont `openspec/changes/archive` est une jonction vers un répertoire extérieur
- **WHEN** le provider lit l'espace
- **THEN** le résultat est celui d'un lien symbolique au même endroit

#### Scenario: Un espace sans lien
- **GIVEN** un espace sans lien, avec ou sans `openspec/changes/archive`
- **WHEN** le provider le lit
- **THEN** le contenu, les statuts et les diagnostics sont ceux d'avant ce changement

### Requirement: Un document OpenSpec atteint par un lien est refusé par son nom, quelle que soit sa cible

Avant de tester le type d'un document qu'il lit, le provider DOIT (MUST) refuser un chemin dont un segment est un lien, `openspec`
compris, que la cible soit un fichier, un répertoire ou absente, dans l'espace ou hors de lui. Le refus DOIT être un diagnostic
`INVALID_SOURCE` dont la source est le lien et dont le texte ne dépend pas de la cible. Un document lié NE DOIT PAS (MUST NOT) être
traité comme absent.

#### Scenario: La cible est un fichier
- **GIVEN** un changement dont `proposal.md`, `design.md` ou `tasks.md` est un lien vers un fichier, dans l'espace ou hors de lui
- **WHEN** le provider lit l'espace
- **THEN** le changement est rejeté, le diagnostic a pour source ce lien, et rien n'est publié

#### Scenario: La cible est absente
- **GIVEN** le même lien vers un chemin absent
- **WHEN** le provider lit l'espace
- **THEN** le diagnostic est celui d'une cible fichier, mot pour mot, et rien n'est publié

#### Scenario: La cible est un répertoire
- **GIVEN** le même lien vers un répertoire
- **WHEN** le provider lit l'espace
- **THEN** le diagnostic est celui d'une cible fichier, mot pour mot, et rien n'est publié

#### Scenario: La configuration est un lien
- **GIVEN** un espace dont `openspec/config.yaml` est un lien, quelle que soit sa cible
- **WHEN** le provider sonde l'espace
- **THEN** la sonde est INVALID et son seul diagnostic a pour source `openspec/config.yaml`

#### Scenario: Le répertoire openspec est un lien
- **GIVEN** un espace dont `openspec` est un lien, que sa cible contienne ou non un `config.yaml`, ou soit absente
- **WHEN** le provider sonde l'espace
- **THEN** la sonde est INVALID, et non UNSUPPORTED, et son seul diagnostic a pour source `openspec`
