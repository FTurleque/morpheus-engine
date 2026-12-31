# public-payload-convergence Specification

## Purpose
Define what a domain value looks like when a transport shows it, who owns that shape, and what proves that two
transports show the same one.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/public-payload-convergence.md](../../../docs/developer/specifications/public-payload-convergence.md).

## Requirements

### Requirement: A domain type shown on more than one transport SHALL have one public shape

For each domain type that more than one of the HTTP, MCP and CLI surfaces shows, the keys of its public shape and the
value given to each key MUST be defined once, and every transport that shows the type MUST use that definition. The
list of such types MUST be explicit and MUST state, for each, the transports that show it.

#### Scenario: A requirement on two transports

- **WHEN** the same published requirement is read through the HTTP surface and through the MCP surface
- **THEN** both answers carry the same keys with the same values for that requirement

#### Scenario: A field is added to a shared shape

- **WHEN** a key is added to the public shape of a shared domain type
- **THEN** every transport that shows the type carries it, without a change to an adapter

### Requirement: The transports SHALL be compared on the content of their answers

The architecture suite MUST, for one published fixture, obtain each shared domain type through every transport that
shows it and fail when two transports disagree on a key or on a value, naming the domain type, the key and the two
transports. What each transport wraps around the shape MUST be named by the comparison, not ignored silently.

#### Scenario: One transport alters a shape on its way out

- **GIVEN** a published fixture and a shared domain type two transports show
- **WHEN** an adapter renames or drops a key of a shared shape before answering
- **THEN** the architecture suite fails and names the domain type, the key and the two transports

#### Scenario: A shared type nobody compares

- **WHEN** a domain type is declared as shown on two transports and the comparison does not exercise it
- **THEN** the architecture suite fails and names the type

### Requirement: A transport adapter SHALL NOT declare its own projection of a shared domain type

The architecture suite MUST fail when a type of a transport adapter declares a method that takes a shared domain type
and returns its payload, whatever the method is called, and MUST name the type and the method.

#### Scenario: A pasted projection

- **WHEN** an adapter class declares a private method that turns a requirement into a map
- **THEN** the architecture suite fails and names the class and the method

#### Scenario: An adapter-only type

- **WHEN** an adapter projects a type that only its own transport shows
- **THEN** the suite does not fail

### Requirement: Sharing the shapes SHALL NOT change a public answer

Moving the projections MUST leave every HTTP answer and every MCP tool result byte-identical, and MUST NOT require a
change to the convergence manifest or to an OpenAPI document.

#### Scenario: The adapter suites and the contracts

- **WHEN** the adapter suites and the route convergence gates run after the move
- **THEN** they pass with no expected payload, manifest line or OpenAPI operation edited

### Requirement: Un résultat de l'application montré par deux transports a une seule projection

Pour chaque résultat calculé par l'application que HTTP et MCP montrent avec la même forme, les clés, les valeurs et l'écriture d'une
valeur absente DOIVENT (MUST) être définies une fois, dans `morpheus-application`. Un adaptateur NE DOIT PAS (MUST NOT) en déclarer
une projection, hors d'une liste nommée où chaque entrée dit en quoi sa forme diffère. La liste des résultats partagés DOIT être
explicite et comprendre la fraîcheur, la complétude d'un changement et le constat de qualité.

#### Scenario: Fraîcheur sur deux transports
- **GIVEN** un projet synchronisé, puis un projet enregistré jamais synchronisé
- **WHEN** sa fraîcheur est lue par `GET /api/v1/projects/{projectId}/sync-status` et par `get_sync_status`
- **THEN** les deux réponses portent les mêmes clés, avec les mêmes valeurs hors de l'âge, qui dépend de l'instant

#### Scenario: Un adaptateur projette lui-même un résultat partagé
- **GIVEN** une classe de `morpheus-api` ou de `morpheus-mcp` qui déclare une méthode prenant un `SyncFreshness` et rendant sa projection
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe et la méthode

#### Scenario: Un résultat partagé que personne ne compare
- **WHEN** un résultat est ajouté à la liste sans que la comparaison des réponses l'exerce
- **THEN** la suite d'architecture échoue et nomme le type

#### Scenario: Les réponses ne changent pas
- **WHEN** les suites des adaptateurs et les transcriptions MCP sont rejouées après le déplacement
- **THEN** elles passent sans qu'une réponse attendue, le manifeste ou un document OpenAPI soit modifié

### Requirement: L'état d'un changement et son snapshot viennent d'une seule lecture

La réponse qui donne la complétude ou les conditions bloquantes d'un changement DOIT (MUST) porter l'identifiant du snapshot sur
lequel elles ont été calculées. Elle NE DOIT PAS (MUST NOT) relire le snapshot `ACTIVE` pour obtenir cet identifiant.

#### Scenario: Publication pendant la lecture
- **GIVEN** un changement présent dans le snapshot `ACTIVE` S1
- **WHEN** S2 est publié entre le calcul de la complétude et l'écriture de la réponse
- **THEN** la réponse porte S1 et les constats calculés sur S1
