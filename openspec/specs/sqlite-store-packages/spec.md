# sqlite-store-packages Specification

## Purpose
Define the two packages of the SQLite store, which classes may reach its runtime, what its adapter package may
contain, and which modules the store may depend on.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/sqlite-store-packages.md](../../../docs/developer/specifications/sqlite-store-packages.md).

## Requirements

### Requirement: The SQLite store SHALL be split into an adapter package and a runtime package

Every main class of `morpheus-store-sqlite` MUST reside in `com.morpheus.store.sqlite.adapter` or in
`com.morpheus.store.sqlite.runtime`. A class that implements an interface of `com.morpheus.application..` MUST reside
in the adapter package. The adapter package MUST NOT contain a top-level class that implements no such interface,
except `SqliteSnapshotBusinessContentReader` and `SqliteSnapshotBusinessContentWriter`.

#### Scenario: A helper class is added to the adapter package

- **WHEN** a top-level class that implements no interface of `com.morpheus.application..` is added to
  `com.morpheus.store.sqlite.adapter` and is not one of the two named collaborators
- **THEN** the architecture suite fails and names the class

#### Scenario: A class is left in the parent package

- **WHEN** a main class of the module resides directly in `com.morpheus.store.sqlite`
- **THEN** the architecture suite fails and names the class

### Requirement: Only the SQLite store SHALL reach its runtime package, except two named classes

A production class outside `com.morpheus.store.sqlite..` MUST NOT depend on a class of
`com.morpheus.store.sqlite.runtime`, other than `SqliteOperationRuntime` and `SqliteServerMaintenance` and their
nested types. A main source outside `morpheus-store-sqlite` MUST NOT name another class of that package, so that a
compile-time constant read across the boundary is refused as well.

#### Scenario: A transport adapter uses the transaction runner

- **WHEN** a main class of `morpheus-api`, `morpheus-cli` or `morpheus-mcp` depends on `SqliteTransactionRunner`
- **THEN** the architecture suite fails and names both classes

#### Scenario: A transport adapter reads a constant of the runtime

- **WHEN** a main class of `morpheus-cli` reads a public compile-time constant of a runtime class other than the two
  named ones, so that no dependency is compiled
- **THEN** the textual companion of the rule fails and names the source file

#### Scenario: The named exceptions keep working

- **WHEN** `morpheus-api`, `morpheus-cli` and `morpheus-mcp` depend on `SqliteOperationRuntime` and
  `morpheus-api` and `morpheus-cli` on `SqliteServerMaintenance`
- **THEN** the rule passes

### Requirement: The named entry points of the runtime SHALL be a debt counter that only shrinks

The two named classes MUST be the debt counter `RUNTIME_ENTRY_POINTS`, declared under ADR-0177: every entry MUST still
be reached from outside the store, and its size MUST equal its key in `config/debt-counter-ratchets.properties`.

#### Scenario: An entry point is no longer used

- **WHEN** no class outside the store depends on one of the two named classes any more
- **THEN** the architecture suite fails until the entry leaves `RUNTIME_ENTRY_POINTS` and its ratchet is lowered

#### Scenario: An entry point is added

- **WHEN** a third runtime class is added to `RUNTIME_ENTRY_POINTS` without raising its key
- **THEN** the architecture suite fails because the list is longer than its ratchet allows

### Requirement: The public types of the runtime package SHALL only shrink

The public types of `com.morpheus.store.sqlite.runtime`, nested ones included, MUST be exactly the debt counter
`RUNTIME_PUBLIC_TYPES`, declared under ADR-0177. They are public for the adapter package, not for the other modules.

#### Scenario: A runtime type becomes public

- **WHEN** a package-private type of `com.morpheus.store.sqlite.runtime` is made public
- **THEN** the architecture suite fails and names the type

#### Scenario: A runtime type is no longer public

- **WHEN** a type of `RUNTIME_PUBLIC_TYPES` loses its public modifier
- **THEN** the architecture suite fails until the type leaves the list and its ratchet is lowered

### Requirement: The SQLite store SHALL NOT depend on another persistence module or on a provider

No class of `com.morpheus.store.sqlite..` MUST depend on a class of another `com.morpheus.store..` package or of
`com.morpheus.provider..`. The rules that hold it are `storesDoNotDependOnEachOther` and
`storesDoNotDependOnProvidersTransportsOrIntegrations` of `AdapterSiblingArchitectureTest`, which select
`com.morpheus.store..` and its sub-packages, the adapter and the runtime packages included.

#### Scenario: A store borrows from the memory store

- **WHEN** a class of `com.morpheus.store.sqlite.adapter` depends on a class of `com.morpheus.store.memory`
- **THEN** the architecture suite fails and names both classes

#### Scenario: The runtime borrows from a provider

- **WHEN** a class of `com.morpheus.store.sqlite.runtime` depends on a class of `com.morpheus.provider..`
- **THEN** the architecture suite fails and names both classes

### Requirement: The relocation SHALL NOT change the behaviour of the store

Moving the classes MUST NOT change a query, a schema version, a migration resource, a refusal message or the result of
any test of `morpheus-store-sqlite`, `morpheus-store-memory` or their persistence parity tests. A visibility MUST widen
only where a class of the other package uses the type or member.

#### Scenario: The suites after the move

- **WHEN** `./mvnw clean verify` runs on the relocated module
- **THEN** every test that passed on the base passes, the executed-test counts are not lower, and neither coverage
  scale is lower than on the base

### Requirement: Le runtime du store SQLite ne dépend de son adaptateur que par des arêtes nommées

La suite d'architecture DOIT (MUST) refuser, lue sur les classes compilées et sur le texte hors commentaires des sources
du runtime, toute dépendance d'une classe de `com.morpheus.store.sqlite.runtime` vers une classe de
`com.morpheus.store.sqlite.adapter` qui ne figure pas, origine et cible, dans la liste exacte des arêtes tolérées.

#### Scenario: Une classe du runtime emploie un store

- **GIVEN** la liste exacte des arêtes tolérées
- **WHEN** une classe du runtime qui n'y figure pas vient à dépendre d'une classe de l'adaptateur
- **THEN** la suite d'architecture échoue et nomme l'origine et la cible
- **AND** aucune autre liste ne permet de l'admettre

#### Scenario: Une classe nommée emploie un store de plus

- **WHEN** la classe de maintenance hors ligne vient à dépendre d'un store de l'adaptateur qu'elle n'employait pas
- **THEN** la suite d'architecture échoue et nomme l'arête ajoutée

#### Scenario: Une arête qui ne laisse qu'une mention dans le texte

- **GIVEN** une source du runtime qui nomme une classe de l'adaptateur sans que le bytecode en garde la dépendance
- **WHEN** la liste est comparée au texte des sources du runtime
- **THEN** la suite d'architecture échoue et nomme le fichier et la classe nommée

#### Scenario: Le code en vigueur passe

- **WHEN** la règle est évaluée sur les classes de production, avec les arêtes listées
- **THEN** la suite passe sans que la liste ni le code de production changent

### Requirement: Les arêtes du runtime vers l'adaptateur forment une liste exacte qui ne fait que rétrécir

Les arêtes tolérées DOIVENT (MUST) être un compteur de dette déclaré sous l'ADR accepté qui le nomme : chaque arête listée
DOIT (MUST) être encore mesurée, et la taille de la liste DOIT (MUST) égaler sa clé de
`config/debt-counter-ratchets.properties`.

#### Scenario: Une arête disparue reste listée

- **WHEN** une classe du runtime cesse de dépendre d'une classe de l'adaptateur qui figure dans la liste
- **THEN** la suite d'architecture échoue jusqu'à ce que l'entrée parte et que la clé baisse dans le même changement

#### Scenario: Une arête ajoutée sans relever la clé

- **WHEN** une arête est ajoutée à la liste sans que sa clé soit relevée
- **THEN** la suite d'architecture échoue parce que la liste dépasse ce que sa clé admet
- **AND** relever la clé exige un ADR consolidé qui nomme l'arête

#### Scenario: La liste sans ADR qui la nomme

- **WHEN** la liste est déclarée compteur de dette sous un ADR qui ne la nomme pas par `TestClass.CHAMP`
- **THEN** la suite d'architecture échoue et nomme la liste et l'ADR
