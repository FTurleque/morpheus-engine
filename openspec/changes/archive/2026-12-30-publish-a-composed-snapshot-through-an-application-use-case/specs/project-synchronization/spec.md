## ADDED Requirements

### Requirement: Une synchronisation simple ne remplace pas une composition sans demande explicite

Quand le snapshot `ACTIVE` tient du contenu d'un provider autre que celui du projet, une synchronisation simple DOIT (MUST) être
refusée avant tout scan et toute écriture, sur la CLI, MCP et HTTP. Le refus DOIT nommer les providers et `composition sync`.
Seule l'option CLI `--replace-composition` DOIT permettre le remplacement ; un forçage ne suffit pas.

#### Scenario: Refus sur les trois surfaces
- **GIVEN** un projet enregistré avec `openspec` dont l'`ACTIVE` est composé de `openspec` et `structured-markdown`
- **WHEN** `sync`, `sync --force`, `sync_project` puis `POST /api/v1/projects/{projectId}/sync` sont appelés
- **THEN** la CLI sort avec 4 `STATE_ERROR`, MCP rend un échec d'outil et HTTP rend 409, chacun nommant `composition sync`
- **AND** l'`ACTIVE`, l'état de composition et l'état de synchronisation sont inchangés

#### Scenario: Aucune source modifiée
- **GIVEN** le même projet, dont aucune source n'a changé depuis la composition
- **WHEN** `sync` est appelé
- **THEN** le refus est le même : aucun reçu ne décrit la composition comme le résultat d'une synchronisation simple

#### Scenario: Remplacement volontaire
- **GIVEN** le même projet
- **WHEN** `sync --replace-composition` est appelé
- **THEN** un snapshot du seul provider du projet est publié et devient `ACTIVE`
- **AND** `composition status` n'a plus d'état pour l'`ACTIVE`, et le snapshot composé reste lisible dans l'historique

#### Scenario: Composition du seul provider du projet
- **GIVEN** un `ACTIVE` publié par `composition sync` dont l'unique provider est celui du projet
- **WHEN** `sync` est appelé
- **THEN** la synchronisation s'exécute comme sur un `ACTIVE` sans composition

#### Scenario: Composition activée pendant une synchronisation simple
- **GIVEN** une synchronisation simple en cours, et une composition qui devient `ACTIVE` avant qu'elle publie
- **WHEN** la synchronisation simple atteint l'activation
- **THEN** elle est refusée et la composition reste `ACTIVE`
