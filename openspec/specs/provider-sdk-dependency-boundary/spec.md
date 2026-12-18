# provider-sdk-dependency-boundary Specification

## Purpose
Define what the published provider SDK may depend on, and that the sibling dependency rules cover every subject they
announce.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/provider-sdk-dependency-boundary.md](../../../docs/developer/specifications/provider-sdk-dependency-boundary.md).

## Requirements

### Requirement: The provider SDK SHALL depend on no adapter

No production class under `com.morpheus.sdk..` MUST depend on a class of a store, of a provider, of an integration, of
the MCP adapter, of the HTTP adapter or of the CLI, and the build MUST fail when one does.

#### Scenario: A dependency from the SDK to a store fails the build

- **WHEN** a class of `morpheus-provider-sdk` references a class under `com.morpheus.store..`
- **THEN** the architecture suite fails, names both classes, and gives the reason that the SDK depends inward only

#### Scenario: The rule judges at least one class

- **WHEN** the rule runs
- **THEN** its subject is not empty, and the package pattern it uses resolves to imported classes

### Requirement: The sibling rules SHALL have every subject they declare

The class that holds the sibling dependency rules MUST declare the package families it takes as subjects, and the build
MUST fail when a declared family is the subject of none of its rules.

#### Scenario: A subject is declared and no rule has it

- **WHEN** a package family is added to the declared subjects without a rule whose subject it is
- **THEN** the architecture suite fails and names the family

#### Scenario: The documentation of the class does not restate the list

- **WHEN** the Javadoc of the class is read
- **THEN** it refers to the declared subjects and does not enumerate them in prose

### Requirement: The repository rules SHALL name the SDK's package as the code does

The pages under `.claude/` that describe the SDK boundary MUST spell the package `com.morpheus.sdk.provider` and cite
the rule that enforces the boundary by its method name.

#### Scenario: The misspelled package is gone

- **WHEN** `.claude/` is searched for `provider.sdk` as a package name
- **THEN** no page uses it

### Requirement: Le serveur MCP NE DOIT dépendre d'aucune intégration MINOS ou NEXUS

Aucune classe de production de `com.morpheus.mcp..` NE DOIT (MUST NOT) dépendre d'une classe de
`com.morpheus.integration..`, et le build DOIT (MUST) échouer en nommant les deux classes sinon, même quand le POM de
`morpheus-mcp` déclare la dépendance. Un outil MCP qui sollicite un pair passe par un port de l'application.

#### Scenario: Une dépendance du serveur MCP vers une intégration fait échouer le build

- **GIVEN** une classe de `morpheus-mcp` qui référence une classe de `com.morpheus.integration.minos`, la dépendance
  étant déclarée dans le POM du module
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue, nomme les deux classes et donne la raison que les adaptateurs sont frères
- **AND** aucun fichier n'est réécrit

#### Scenario: La règle juge au moins une classe

- **GIVEN** les classes de production importées par la suite
- **WHEN** la règle s'exécute
- **THEN** son sujet et chacun des paquets qu'elle nomme retiennent au moins une classe

### Requirement: Le serveur MCP NE DOIT dépendre d'aucune classe du SDK provider

Aucune classe de production de `com.morpheus.mcp..` NE DOIT (MUST NOT) dépendre d'une classe de `com.morpheus.sdk..`,
et le build DOIT (MUST) échouer en nommant les deux classes sinon : le transport model-facing n'atteint ni la
découverte ni le probe de plugins.

#### Scenario: Le serveur MCP sans dépendance au SDK

- **GIVEN** l'arbre après le retrait de l'outil MCP de plugins
- **WHEN** la suite d'architecture s'exécute
- **THEN** la règle passe et `morpheus-mcp` ne déclare plus `morpheus-provider-sdk`

#### Scenario: Une classe MCP qui importe la découverte de plugins fait échouer le build

- **GIVEN** une classe de `com.morpheus.mcp` qui référence `ProviderPluginDiscovery`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme les deux classes
- **AND** aucun fichier n'est réécrit

### Requirement: L'adaptateur HTTP N'atteint le SDK provider que par des classes nommées

Une classe de production de `com.morpheus.api..` qui dépend d'une classe de `com.morpheus.sdk..` DOIT (MUST) être
nommée par une liste exacte du gate, et une classe nommée qui n'en dépend plus DOIT faire échouer le build jusqu'à son
retrait de la liste. La liste DOIT être déclarée d'une sorte reconnue (compteur de dette ou table de faits).

#### Scenario: Une nouvelle classe HTTP qui atteint le SDK

- **GIVEN** une classe de `morpheus-api` absente de la liste qui appelle `ProviderPluginService`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe et la classe du SDK atteinte

#### Scenario: Une classe nommée qui n'atteint plus le SDK

- **GIVEN** une classe de la liste dont plus aucune dépendance ne vise `com.morpheus.sdk..`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe à retirer de la liste
- **AND** la liste n'est pas réécrite par le test

### Requirement: Les modules qui compilent contre le SDK provider DOIVENT être exactement ceux que le build nomme

L'ensemble des modules du réacteur dont le POM déclare `morpheus-provider-sdk` en portée de compilation DOIT (MUST)
égaler la liste qu'une règle de la suite d'architecture nomme, dans les deux sens, et le build DOIT échouer en nommant
chaque module en trop ou manquant. `morpheus-domain`, `morpheus-application` et les providers intégrés NE DOIVENT
(MUST NOT) jamais y figurer.

#### Scenario: Le launcher porte le SDK et pas le plugin de référence

- **GIVEN** l'arbre courant
- **WHEN** la règle s'exécute
- **THEN** `morpheus-cli`, module du launcher, figure parmi les modules qui compilent contre le SDK
- **AND** le POM de `morpheus-cli` ne déclare pas `morpheus-provider-reference`

#### Scenario: Un module ajoute le SDK sans être nommé

- **GIVEN** le POM de `morpheus-store-sqlite` qui déclare `morpheus-provider-sdk` en compilation
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme `morpheus-store-sqlite` comme module en trop
- **AND** aucun POM ni aucune liste n'est réécrit

#### Scenario: Un module nommé ne déclare plus le SDK

- **GIVEN** un module nommé par la règle dont le POM ne déclare plus `morpheus-provider-sdk`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme le module à retirer de la liste

#### Scenario: Un provider intégré nommé est refusé

- **GIVEN** une liste qui nomme `morpheus-provider-openspec`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue en disant qu'un provider intégré ne dépend pas du SDK

### Requirement: Le SPI publié aux auteurs de plugins NE DOIT contenir que les types destinés aux plugins

Le SPI provider publié aux auteurs de plugins DOIT (MUST) se limiter au contrat qu'un plugin implémente et aux types
qu'il lit (métadonnées, version d'API). Découverte, compatibilité, activation, probe, worker, service et projections
des transports NE DOIVENT (MUST NOT) pas y être déclarés ; le build DOIT échouer en nommant le type sinon.

#### Scenario: Le SPI ne porte que les types d'un plugin

- **GIVEN** l'arbre après la séparation
- **WHEN** la suite d'architecture énumère les types publics du SPI
- **THEN** elle trouve exactement les types qu'un plugin implémente ou lit, et aucun type de découverte, de probe ni de
  projection

#### Scenario: Un type hôte ajouté au SPI fait échouer le build

- **GIVEN** une classe publique de projection remote déclarée dans le SPI
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme le type
- **AND** aucun fichier n'est déplacé par le test

### Requirement: Un plugin NE DOIT dépendre que du SPI, jamais de l'hôte de plugins

Aucune classe de `morpheus-provider-reference` ni de `morpheus-provider-testkit` NE DOIT (MUST NOT) dépendre d'un type
de l'hôte de plugins, et le build DOIT (MUST) échouer en nommant les deux classes sinon, pour les classes que la suite
importe ; un module hors de l'ensemble importé est tenu par son POM.

#### Scenario: Le plugin de référence compile contre le seul SPI

- **GIVEN** l'arbre après la séparation
- **WHEN** la suite d'architecture s'exécute
- **THEN** le plugin de référence ne dépend d'aucun type de l'hôte et la règle passe

#### Scenario: Un plugin qui appelle le service du probe fait échouer le build

- **GIVEN** une classe du plugin de référence qui référence `ProviderPluginService`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme les deux classes
- **AND** aucun fichier n'est réécrit
