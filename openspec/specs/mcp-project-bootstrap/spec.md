# mcp-project-bootstrap Specification

## Purpose

Définir ce qu'un client MCP peut découvrir et rafraîchir par le seul serveur MCP : les projets enregistrés et leur
snapshot publié, et ce qui lui reste refusé. Page durable : `/docs/developer/specifications/mcp-project-bootstrap.md`.

## Requirements

### Requirement: Le serveur MCP liste les projets enregistrés

Le serveur MCP DOIT (MUST) servir un outil `list_projects` qui rend, sans argument obligatoire, les projets enregistrés
dans un ordre déclaré, chacun avec son identifiant, son workspace et son provider, sous la forme publique partagée avec
la CLI et HTTP. L'outil NE DOIT PAS (MUST NOT) écrire dans la base ni lire un workspace.

#### Scenario: Base avec deux projets
- **GIVEN** une base où deux projets sont enregistrés
- **WHEN** un client appelle `list_projects`
- **THEN** le résultat porte les deux projets, dans le même ordre que `projects list --json`, avec les mêmes champs
- **AND** aucune ligne de la base n'est modifiée

#### Scenario: Base sans projet
- **GIVEN** une base sans projet enregistré
- **WHEN** un client appelle `list_projects`
- **THEN** le résultat est une liste vide et `isError` vaut `false`

#### Scenario: Page suivante
- **GIVEN** une base où trois projets sont enregistrés
- **WHEN** un client appelle `list_projects` avec `limit` à deux, puis avec `offset` à deux
- **THEN** les deux pages rendent chaque projet une seule fois, avec le total et l'indication qu'il en reste ou non

#### Scenario: Argument inconnu
- **WHEN** un client appelle `list_projects` avec une propriété que le schéma ne déclare pas
- **THEN** l'appel est refusé comme entrée invalide, sans lecture de la base

### Requirement: Le serveur MCP synchronise un projet enregistré sur demande explicite

Le serveur MCP DOIT (MUST) servir un outil `sync_project` qui publie un snapshot du projet désigné par `projectId`, par le
même cas d'usage que la CLI et HTTP, et rend le même reçu. L'outil NE DOIT PAS (MUST NOT) accepter de chemin : il ne lit
que le workspace avec lequel le projet a été enregistré.

#### Scenario: Synchronisation réussie
- **GIVEN** un projet enregistré dont une spec a changé depuis le dernier snapshot
- **WHEN** un client appelle `sync_project` avec son `projectId`
- **THEN** le résultat porte `published=true`, le nouvel identifiant de snapshot et ses décomptes
- **AND** une lecture suivante par `find_requirements` voit le nouveau contenu

#### Scenario: Projet inconnu
- **WHEN** un client appelle `sync_project` avec un `projectId` qu'aucun projet ne porte
- **THEN** le résultat est un échec d'outil qui nomme le projet introuvable
- **AND** rien n'est publié et la session reste ouverte

#### Scenario: Lecture refusée par le provider
- **GIVEN** un projet dont le workspace n'est plus lisible par son provider
- **WHEN** un client appelle `sync_project`
- **THEN** le résultat est un échec d'outil qui porte les diagnostics d'erreur du provider
- **AND** le snapshot `ACTIVE` précédent reste publié

### Requirement: Le serveur MCP n'enregistre aucun projet

Le serveur MCP NE DOIT PAS (MUST NOT) servir d'outil qui enregistre un workspace. La ligne `project.register` du manifeste
de convergence DOIT (MUST) garder son sentinelle dans la colonne MCP, avec sa raison.

#### Scenario: Un outil d'enregistrement est ajouté
- **GIVEN** un outil MCP servi dont la ligne de manifeste est `project.register`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme l'outil

#### Scenario: Le sentinelle est en place
- **WHEN** le manifeste est lu
- **THEN** la colonne MCP de `project.register` est un sentinelle `EXPLICITLY_*` et sa note dit pourquoi
