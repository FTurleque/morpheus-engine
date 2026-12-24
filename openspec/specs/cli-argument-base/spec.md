# cli-argument-base Specification

## Purpose
Define what every CLI sub-command shares when it reads its arguments and reports a failure, and what refuses a
sub-command that carries its own copy.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/cli-argument-base.md](../../../docs/developer/specifications/cli-argument-base.md).

## Requirements

### Requirement: Every CLI failure SHALL be reported through one error line

A failure of any CLI command, the `api`, `mcp` and remote server launchers included, MUST be written to the error
stream as one line that carries the exit code and the failure's text, in one format, produced by one writer:
`MORPHEUS error [<code>]: <message>`, or its JSON object when the invocation carries `--json`. The text of a failure
MUST be its message, or the name of its type when it has no message or a blank one. Writing the line MUST NOT change the exit code the command answers.

#### Scenario: Two sub-commands, the same kind of failure

- **WHEN** two different sub-commands are called with a required option missing
- **THEN** both write an error line of the same format with the usage exit code

#### Scenario: A failure without a message

- **WHEN** a sub-command fails with a failure that has no message
- **THEN** the error line carries the name of the failure's type, on every sub-command

#### Scenario: The format after the change

- **WHEN** the CLI suites run
- **THEN** every error line they expect is `MORPHEUS error [<code>]: <message>` or its JSON object, and every exit code
  they expect is the one the command answered before the format was unified

#### Scenario: A command family that answered with its own prefix

- **GIVEN** the commands `update-check`, `reason analyze`, `provider-plugins probe` and `server restore`
- **WHEN** each is called with an option it does not declare
- **THEN** each writes `MORPHEUS error [2]: unknown option: --<option>` and exits with the usage exit code

#### Scenario: A refused launch of a server

- **GIVEN** the `mcp`, `api` or remote server launcher
- **WHEN** it is called with an option it does not accept
- **THEN** it writes one line `MORPHEUS error [2]: <message>` and exits with the usage exit code

#### Scenario: A refusal under the JSON output

- **WHEN** a command of any family is refused and the invocation carries `--json`
- **THEN** the error stream carries one JSON object with `exitCode`, `code` and `message`, and the exit code is the
  same as without `--json`

### Requirement: The command token SHALL be read in one place

The token that selects a command MUST be the first argument that is neither a global flag nor the value of one, and
every sub-command MUST obtain it from the same reader.

#### Scenario: Global flags before the command

- **WHEN** a command is called with a layout option and its value before the command token
- **THEN** every sub-command reads the same token as the command

### Requirement: A sub-command SHALL declare its options to one shared parser

Every sub-command MUST parse its options through a shared parser to which it declares the value options and the flags
it accepts. The parser MUST refuse, by name, an option that was not declared, an option given twice, a value option
without a value and a blank value. A sub-command MUST NOT be able to obtain parsed options without having declared
what it accepts.

#### Scenario: An undeclared option

- **WHEN** any sub-command is called with an option it does not declare
- **THEN** the call is refused with the usage exit code and the option is named

#### Scenario: An option given twice

- **WHEN** any sub-command is called with the same value option twice
- **THEN** the call is refused and the option is named

#### Scenario: A flag and a value option on the same sub-command

- **WHEN** a sub-command that declares a flag and a value option is called with both
- **THEN** the flag reads as set and the value option reads as its value, without a parser of the sub-command's own

#### Scenario: A value option without a value

- **WHEN** a sub-command is called with a declared value option that ends the arguments
- **THEN** the call is refused and the option is named

#### Scenario: A blank value

- **WHEN** a sub-command is called with a declared value option whose value is blank
- **THEN** the call is refused and the option is named

### Requirement: The same malformed input SHALL be refused the same way by every sub-command

For each kind of malformed option input, every sub-command MUST give the same refusal, unless the sub-command declares
a different treatment. A declared difference MUST be listed where the parser is tested.

#### Scenario: A value that looks like an option

- **GIVEN** two sub-commands that declare a value option and no different treatment of it
- **WHEN** two sub-commands are given a value option followed by another option instead of a value
- **THEN** both refuse with the same wording, naming the option

#### Scenario: A declared difference

- **WHEN** a sub-command treats a malformed input differently from the others
- **THEN** that difference appears in the tested list of declared differences, with the sub-command's name

### Requirement: A private copy of the argument base SHALL be refused

The architecture suite MUST fail, naming the type and the member, when a CLI type other than the owner declares a
method that turns a failure into text, a raw argument vector into a command token, or a code and a message into an
error line; when the error line's format is spelled in more than one source file; or when a type that parses option
tokens is neither the shared parser nor a named exception.

#### Scenario: A new sub-command pastes the helpers

- **WHEN** a sub-command class is added with its own failure-to-text method under any name
- **THEN** the architecture suite fails and names the class and the method

#### Scenario: A second spelling of the format

- **WHEN** a class writes the error line's literal itself
- **THEN** the architecture suite fails and names the file

#### Scenario: A private option parser

- **WHEN** a sub-command declares a nested type that parses its option tokens
- **THEN** the architecture suite fails and names the type

### Requirement: Aucune commande n'écrit son propre préfixe d'erreur

Le build DOIT (MUST) échouer, en nommant le fichier, quand une source principale de la CLI autre que l'écrivain de la
ligne d'erreur contient, hors commentaire, un littéral qui commence par `MORPHEUS ` et contient le mot `error`.

#### Scenario: Un préfixe propre réintroduit

- **GIVEN** une classe de commande de la CLI
- **WHEN** elle écrit `err.println("MORPHEUS server error: " + texte)`
- **THEN** la suite d'architecture échoue et nomme le fichier
- **AND** aucune exception de liste ne permet de l'admettre

#### Scenario: Une ligne d'information n'est pas un préfixe d'erreur

- **GIVEN** un lanceur qui écrit `MORPHEUS API listening on <adresse>`
- **WHEN** la suite d'architecture lit les sources
- **THEN** cette ligne n'est pas refusée, car elle ne contient pas le mot `error`

### Requirement: The error line of a refused project read SHALL relay the provider's error diagnostics
When a CLI command is refused because a project read is incomplete, the one writer of the error line MUST relay the error diagnostics the refusal carries, in the format of a published `sync`: in text, one `diagnostic=` line per diagnostic after the error line; under `--json`, a `diagnostics` member in the one JSON object of the error. The error line, the exit code and the error object of every other failure MUST NOT change.

#### Scenario: A sync refused for an unsupported schema, in text
- **GIVEN** a registered workspace whose OpenSpec schema declares no parent
- **WHEN** `sync` is called without `--json`
- **THEN** the error stream carries the line `MORPHEUS error [4]: <message>` followed by one line `diagnostic=ERROR UNSUPPORTED_PROVIDER_SCHEMA` that shows the details `reason`, `schema` and `supportedSchema`, and the exit code is the state exit code
- **AND** the sync is recorded as failed and nothing is published

#### Scenario: The same refusal under the JSON output
- **GIVEN** the same workspace
- **WHEN** `sync` is called with `--json`
- **THEN** the error stream carries one JSON object with `exitCode`, `code`, `message` and `diagnostics`, whose items carry the code and the details of the diagnostic
- **AND** nothing is published

#### Scenario: A refused read whose provider reported no error
- **GIVEN** a project read refused without any provider error diagnostic
- **WHEN** the command is refused
- **THEN** the error stream carries the error line alone in text, and under `--json` an object whose `diagnostics` has no item

#### Scenario: Any other failure
- **WHEN** a command fails for another reason than an incomplete project read
- **THEN** its error line and its JSON object are the ones it had, with `exitCode`, `code` and `message` only

### Requirement: Un échec qu'aucune commande ne prévoit sort avec le code d'erreur interne

Toute commande de la CLI DOIT (MUST) répondre à un échec qu'aucun de ses refus ne classe — ni usage, ni entité
absente, ni état, ni entrée-sortie — par le code de sortie `10` (`INTERNAL_ERROR`) et sa ligne d'erreur, quelle que
soit sa famille. Un échec qu'une commande classe comme refus d'état DOIT garder le code `4` (`STATE_ERROR`), refus nommés de
l'application compris. Les valeurs numériques des codes NE DOIVENT PAS (MUST NOT) changer.

#### Scenario: Un défaut interne sous une famille qui le rendait en 4

- **GIVEN** une base de connaissances valide et une commande `portfolio`, `policy` ou `query` dont l'exécution lève un
  `NullPointerException` qu'aucun refus de la commande ne classe
- **WHEN** la commande est appelée
- **THEN** la sortie d'erreur porte la ligne `MORPHEUS error [10]: <texte de l'échec>` et le code de sortie est `10`
- **AND** aucune écriture n'est persistée au-delà de ce que la commande avait déjà validé avant l'échec

#### Scenario: Le même défaut sur deux familles

- **GIVEN** le même échec imprévu levé sous `projects` et sous `portfolio`
- **WHEN** chacune des deux commandes est appelée
- **THEN** les deux sortent avec le code `10` et la même forme de ligne d'erreur

#### Scenario: Un refus d'état garde son code

- **GIVEN** un projet sans snapshot `ACTIVE`
- **WHEN** une commande de lecture de ces familles est appelée sur ce projet
- **THEN** elle sort avec le code `4` et la ligne d'erreur nomme l'absence de snapshot actif
- **AND** rien n'est persisté

#### Scenario: Un refus nommé de l'application garde le code 4

- **GIVEN** un pack de politique modifié entre sa lecture et son écriture
- **WHEN** `policy pack update` est appelée avec la révision périmée
- **THEN** la commande sort avec le code `4` et le refus n'est pas compté comme un défaut interne
- **AND** il en va de même des refus nommés `PolicyConflict`, `SyncStateConflict`, `PublishedHistory`,
  `IdentityCollision`, `IdentityContinuity` et `SnapshotValidation`, que l'API HTTP et le serveur MCP traitent déjà
  comme attendus

#### Scenario: Un défaut interne sous la sortie JSON

- **GIVEN** une invocation qui porte `--json`
- **WHEN** la commande échoue sur un échec imprévu
- **THEN** la sortie d'erreur porte un objet JSON dont `exitCode` vaut `10`, et le code de sortie est `10`
