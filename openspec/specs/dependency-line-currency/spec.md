# dependency-line-currency Specification

## Purpose
Define that a dependency deliberately held on a release line still receives the patches of that line, and that the
update bot is configured to propose those patches and not a change of line.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/dependency-line-currency.md](../../../docs/developer/specifications/dependency-line-currency.md).

## Requirements

### Requirement: Reactor SHALL be on a patched release of a maintained line the MCP SDK is qualified on

The Reactor BOM version of the root POM MUST belong to the line the POM comment names, that line MUST still receive
open-source fixes, the MCP SDK version of the POM MUST be qualified on it by the real-process transport tests, and it
MUST NOT be the first release of that line while later ones exist.

#### Scenario: The shipped Reactor is a patched one

- **WHEN** the root POM is read after this change
- **THEN** `reactor-bom.version` is a release of the line the comment beside the import names, with a third number
  greater than zero, and the comment is still beside it

#### Scenario: The transport still works on it

- **GIVEN** the versions of the MCP SDK and of the Reactor BOM that the root POM declares
- **WHEN** the real-process tests of the bounded STDIO transport and the MCP client timeout tests run
- **THEN** they pass unmodified

#### Scenario: The shipped reactor-core is outside the ranges of the two known advisories

- **GIVEN** CVE-2026-47863 and CVE-2026-47857, whose ranges end at `reactor-core` 3.7.19 on the 3.7 line
- **WHEN** the dependency tree of `morpheus-mcp-transport` is produced
- **THEN** the resolved `reactor-core` is a release outside both ranges
- **AND** no suppression is added to `config/dependency-check-suppressions.xml` for either advisory

#### Scenario: A line without open-source fixes fails the build

- **GIVEN** a root POM whose comment names a Reactor line that the line-currency test does not declare maintained
- **WHEN** the architecture suite runs
- **THEN** the test fails and names the line and the property `reactor-bom.version`
- **AND** no file is rewritten by the test

### Requirement: The update bot SHALL propose the patches of a held line and nothing else

While the POM holds Reactor on a line, the bot configuration MUST ignore major and minor updates of the Reactor BOM and
MUST NOT ignore its patch updates, and the build MUST fail when one exists without the other.

#### Scenario: The ignore entry exists with both update types

- **GIVEN** a root POM whose comment keeps the transport on a Reactor line
- **WHEN** the bot configuration is read
- **THEN** the Maven ecosystem carries an `ignore` entry for `io.projectreactor:reactor-bom` listing
  `version-update:semver-major` and `version-update:semver-minor`, and not `version-update:semver-patch`

#### Scenario: Removing the entry while the line is held fails the build

- **GIVEN** a bot configuration that ignores the major and minor updates of the Reactor BOM
- **WHEN** the entry is deleted and the POM still states the Reactor line
- **THEN** the test fails and says the bot would propose a change of line

#### Scenario: Releasing the line removes the entry

- **GIVEN** a bot configuration that still ignores the major and minor updates of the Reactor BOM
- **WHEN** the POM no longer states that the transport stays on a Reactor line
- **THEN** the test fails until the ignore entry is removed, and names it

### Requirement: Le build DOIT refuser une version du SDK MCP qu'aucune entrée ne lie à la ligne Reactor tenue

Le build DOIT (MUST) lire `mcp-sdk.version` dans le POM racine et échouer quand le test de ligne ne déclare pour cette
version aucune ligne Reactor qualifiée, ou quand la ligne qu'il déclare diffère de celle de `reactor-bom.version`. Le
refus DOIT nommer la version du SDK, la ligne attendue et la ligne tenue.

#### Scenario: La version courante du SDK est liée à la ligne tenue

- **GIVEN** le POM racine et la table du test de ligne
- **WHEN** la suite d'architecture s'exécute
- **THEN** la table déclare `mcp-sdk.version` avec la ligne de `reactor-bom.version` et le test passe

#### Scenario: Une montée du SDK proposée seule fait échouer le build

- **GIVEN** une pull request qui ne change que `mcp-sdk.version`, vers une version absente de la table
- **WHEN** la suite d'architecture s'exécute
- **THEN** le test échoue et nomme la version du SDK et la table à compléter
- **AND** aucun fichier n'est réécrit par le test

#### Scenario: Une version déclarée sur une autre ligne fait échouer le build

- **GIVEN** une table qui lie `mcp-sdk.version` à une ligne Reactor différente de celle de `reactor-bom.version`
- **WHEN** la suite d'architecture s'exécute
- **THEN** le test échoue et nomme la version du SDK, la ligne déclarée et la ligne tenue

#### Scenario: Le contrôle a trouvé la propriété à lire

- **GIVEN** le test de ligne, qui cherche dans sa table la valeur de `mcp-sdk.version`
- **WHEN** le POM racine ne déclare plus `mcp-sdk.version`
- **THEN** le test échoue au lieu de passer
