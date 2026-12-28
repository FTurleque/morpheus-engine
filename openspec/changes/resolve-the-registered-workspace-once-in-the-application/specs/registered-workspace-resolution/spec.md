# Spec delta : registered-workspace-resolution

## Purpose

Définir comment la racine d'un projet enregistré devient le répertoire que MORPHEUS lit, ce que chaque surface répond quand
elle ne le peut pas, et ce qu'elle dit du chemin. Page durable, à créer :
`/docs/developer/specifications/registered-workspace-resolution.md`.

## ADDED Requirements

### Requirement: Un répertoire de projet indisponible est un refus d'état

Quand la racine enregistrée d'un projet n'est pas locale, ou n'est plus un répertoire, une opération qui doit la lire DOIT (MUST)
être refusée avant tout scan et sans effet persisté, comme refus d'état : code 4 par la CLI, 409 `STATE_CONFLICT` par HTTP,
résultat d'outil en erreur par MCP. Le refus DOIT nommer le projet et dire lequel des deux cas s'applique.

#### Scenario: Répertoire disparu par la CLI
- **GIVEN** un projet synchronisé dont le répertoire a été déplacé
- **WHEN** `sync`, `analyze-change` et `composition sync` sont appelés pour ce projet
- **THEN** chacune sort en 4 et nomme le projet et le chemin enregistré
- **AND** le snapshot `ACTIVE` et l'état de synchronisation sont inchangés

#### Scenario: Répertoire disparu par HTTP, avec ou sans racines autorisées
- **GIVEN** le même projet, servi une fois sans racines autorisées et une fois avec une racine autorisée qui contenait le répertoire
- **WHEN** `POST /api/v1/projects/{projectId}/sync` est appelé
- **THEN** la réponse est dans les deux cas le même 409 `STATE_CONFLICT`

#### Scenario: Racine non locale
- **GIVEN** un projet dont la racine enregistrée porte un schéma autre que `file`
- **WHEN** sa synchronisation est demandée par chaque surface
- **THEN** chacune refuse en nommant le schéma, sans interroger de provider

#### Scenario: Chemin fourni par l'appelant
- **WHEN** `projects add --workspace` nomme un répertoire qui n'existe pas
- **THEN** la commande sort en 2, comme avant ce changement, et n'enregistre rien

### Requirement: Seule la CLI dit le chemin enregistré

Le refus rendu à un client HTTP ou MCP NE DOIT PAS (MUST NOT) contenir le chemin enregistré, que cet appelant n'a pas fourni :
il DOIT (MUST) nommer le projet. La CLI DOIT ajouter le chemin, parce que son utilisateur doit le corriger ou le restaurer.

#### Scenario: Refus relayé à un client distant
- **GIVEN** un projet dont le répertoire a disparu
- **WHEN** un client distant demande sa synchronisation
- **THEN** la réponse porte l'identifiant du projet et aucun segment du chemin

#### Scenario: Refus relayé à un agent
- **WHEN** `sync_project` ou `analyze_change` est appelé pour ce projet
- **THEN** l'erreur nomme le projet, renvoie à `list_projects` pour le chemin et n'en cite aucun

### Requirement: Le répertoire d'un projet enregistré est résolu par un seul point de l'application

La traduction de la racine enregistrée en répertoire (schéma, normalisation lexicale, existence) DOIT (MUST) être écrite une
fois, dans `morpheus-application`. Une classe d'un adaptateur de transport NE DOIT PAS (MUST NOT) lire la racine d'un projet, hors
d'une liste nommée où chaque entrée dit sa raison. La politique des racines autorisées du serveur distant DOIT s'appliquer au
répertoire résolu, avant toute lecture.

#### Scenario: Un transport résout lui-même la racine
- **GIVEN** une classe de `morpheus-cli`, `morpheus-api` ou `morpheus-mcp` absente de la liste, qui appelle `ProjectStoreEntry#rootLocator`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe
- **AND** elle échoue aussi quand une entrée de la liste ne lit plus la racine

#### Scenario: Répertoire hors des racines autorisées
- **GIVEN** un serveur distant et un projet dont le répertoire existe hors de ses racines autorisées
- **WHEN** un client de rôle WRITE demande sa synchronisation
- **THEN** la demande est refusée comme avant ce changement, et aucune source n'est lue
