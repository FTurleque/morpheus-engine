# reactor-module-documentation Specification

## Purpose
Define what the current developer and architecture documentation may state about the modules of the Maven reactor, and
how those statements are kept equal to the root POM.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/reactor-module-documentation.md](../../../docs/developer/specifications/reactor-module-documentation.md).

## Requirements

### Requirement: A current page that lists the reactor's modules SHALL list every module the root POM declares

Among the current developer and architecture pages, a page that names more than half of the modules declared in the
`<modules>` block of the root POM MUST name every one of them, and the build MUST fail and name the page and the
missing modules otherwise.

#### Scenario: A module added to the POM and not to the pages

- **GIVEN** a current page that names more than half of the modules the root POM declares
- **WHEN** a module is declared in the root POM and a page that lists the reactor does not name it
- **THEN** the build fails and names the page and the module

#### Scenario: The coverage report module is listed

- **WHEN** the rule runs on the corrected pages
- **THEN** each page that lists the reactor names `morpheus-coverage-report`

#### Scenario: A page that mentions a few modules is not concerned

- **WHEN** a page names fewer than half of the declared modules
- **THEN** the rule does not require it to name the others

#### Scenario: A module removed from the POM and left on a page

- **GIVEN** a current page that names more than half of the modules the root POM declares
- **WHEN** a page that lists the reactor names, in its list, a module the root POM no longer declares
- **THEN** the build fails and names the page and the module

#### Scenario: The rule found something to check

- **WHEN** the rule reads no module from the root POM, or finds no page that lists the reactor
- **THEN** it fails instead of passing

### Requirement: A current page SHALL NOT state how many modules or Maven projects the reactor has

No current developer or architecture page MUST state, as a present fact, a total of modules, of Maven projects or of
POMs of the reactor; a measurement that carries its own date or commit is a record and is not concerned.

#### Scenario: A stated total is refused even when it is right

- **WHEN** a current page states the number of modules the root POM declares today
- **THEN** the build fails and names the page and the sentence

#### Scenario: The four pages of the finding no longer carry a total

- **WHEN** the developer guide, the build guide and the two arc42 sections are read after the change
- **THEN** none of them states a number of modules, of Maven projects or of POMs

#### Scenario: A dated measurement is left as it is

- **WHEN** a table of a current page reports the modules analysed by a run and carries the date of that run
- **THEN** the rule does not refuse it and the table is not rewritten

#### Scenario: A dated record is not scanned

- **WHEN** an ADR, a validation record, an audit or a release note states a module total
- **THEN** the rule does not read it

### Requirement: Une arête dessinée entre deux modules de la vue en blocs DOIT être une dépendance de compilation

Dans les diagrammes Mermaid de `docs/architecture/arc42/05-vue-blocs.md`, chaque arête entre deux nœuds qui désignent
des modules du réacteur DOIT (MUST) correspondre à une dépendance de portée compilation ou exécution déclarée par le
POM du module source vers le module cible, et le build DOIT échouer en nommant le diagramme et l'arête sinon.

#### Scenario: Une arête provider vers SDK que le POM ne déclare pas

- **GIVEN** la vue en blocs qui dessine une arête de `morpheus-provider-openspec` vers `morpheus-provider-sdk`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme le diagramme et l'arête
- **AND** la page n'est pas réécrite par le test

#### Scenario: Une dépendance de test n'autorise pas une arête

- **GIVEN** le POM de `morpheus-api` qui déclare `morpheus-provider-synthetic` en portée de test seulement
- **WHEN** la vue en blocs dessine une arête de `morpheus-api` vers `morpheus-provider-synthetic`
- **THEN** la suite d'architecture échoue et nomme l'arête

### Requirement: Un module de la vue en blocs DOIT atteindre par ses arêtes tout ce que ses POM lui font atteindre

Pour chaque module du réacteur qu'un diagramme de dépendances de `05-vue-blocs.md` dessine, l'ensemble des modules
dessinés qu'il atteint par les arêtes du diagramme DOIT (MUST) égaler l'ensemble des modules dessinés qu'il atteint par
les dépendances de compilation des POM ; le build DOIT échouer en nommant le module et chaque module non atteint.

#### Scenario: Le câblage de la CLI absent du diagramme

- **GIVEN** un diagramme qui dessine `morpheus-cli` et `morpheus-api` sans chemin de l'un vers l'autre, alors que le POM
  de la CLI déclare l'adaptateur HTTP
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme `morpheus-cli` et `morpheus-api`

#### Scenario: Une exception d'ARCH-0162 cachée

- **GIVEN** un diagramme qui ne relie pas `morpheus-mcp` à `morpheus-store-sqlite`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme `morpheus-mcp` et `morpheus-store-sqlite`

#### Scenario: Le contrôle a quelque chose à comparer

- **WHEN** le contrôle ne trouve aucun diagramme, ou aucun nœud qui désigne un module du réacteur
- **THEN** il échoue au lieu de passer
