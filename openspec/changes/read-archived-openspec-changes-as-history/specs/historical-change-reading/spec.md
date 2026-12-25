## Purpose

Définir ce qu'un changement archivé devient dans un snapshot publié et comment une lecture le demande, sans qu'il soit
jamais présenté comme actif. Page durable : `/docs/developer/specifications/historical-change-reading.md`.

## ADDED Requirements

### Requirement: Un changement archivé est publié comme historique

Quand un workspace OpenSpec contient des changements sous `openspec/changes/archive/`, la publication DOIT (MUST) inclure
chacun comme un changement d'état temporel `HISTORICAL`, avec son titre, son intention, ses décisions et ses tâches, et sa
date d'archivage quand le nom du répertoire la porte. Les deltas d'exigences d'un changement archivé NE DOIVENT PAS (MUST
NOT) être publiés comme propositions.

#### Scenario: Workspace avec archive
- **GIVEN** un workspace avec un changement actif et deux changements archivés
- **WHEN** le projet est synchronisé
- **THEN** le snapshot porte trois changements, dont deux d'état `HISTORICAL`
- **AND** la catégorie `ARCHIVES` est rapportée lue

#### Scenario: Deltas d'un changement archivé
- **GIVEN** un changement archivé qui porte un delta d'exigence
- **WHEN** le projet est synchronisé
- **THEN** aucune exigence d'état `PROPOSED` n'est publiée pour ce delta

#### Scenario: Archive illisible
- **GIVEN** un changement archivé dont la proposition ne peut pas être lue
- **WHEN** le projet est synchronisé
- **THEN** la publication est refusée ou le changement est écarté avec un diagnostic qui le nomme, selon la règle déjà appliquée à un changement actif illisible
- **AND** le snapshot `ACTIVE` précédent reste en place en cas de refus

### Requirement: Une lecture de changements ne rend l'historique que sur demande

Une lecture de la liste des changements DOIT (MUST) ne rendre, sans filtre, que les changements qui ne sont pas
historiques. Elle DOIT rendre les changements historiques quand l'appelant le demande par le filtre d'état temporel, sur
la CLI, MCP et HTTP. Chaque changement rendu DOIT porter son état temporel.

#### Scenario: Liste par défaut
- **GIVEN** un snapshot avec un changement actif et deux historiques
- **WHEN** `changes list` est appelé sans filtre
- **THEN** un seul changement est rendu, comme avant ce changement

#### Scenario: Historique demandé
- **GIVEN** le même snapshot
- **WHEN** la liste est demandée avec le filtre d'état historique, par la CLI, par `list_changes` et par HTTP
- **THEN** chaque surface rend les deux changements historiques, dans le même ordre, chacun avec son état et sa date d'archivage

#### Scenario: Valeur de filtre inconnue
- **WHEN** la liste est demandée avec une valeur de filtre qui n'est pas un état temporel
- **THEN** la demande est refusée comme entrée invalide, sans lecture du snapshot

### Requirement: Un changement historique ne compte pas comme travail en cours

Les mesures et constats de qualité qui portent sur les changements et les tâches en cours NE DOIVENT PAS (MUST NOT)
compter un changement historique ni ses tâches. Une transition de cycle de vie demandée sur un changement historique DOIT
(MUST) être refusée par un refus nommé.

#### Scenario: Rapport qualité
- **GIVEN** un snapshot dont tous les changements sont historiques
- **WHEN** le rapport qualité est demandé
- **THEN** les décomptes de tâches en cours sont ceux d'un projet sans changement actif

#### Scenario: Transition sur un historique
- **WHEN** une transition de cycle de vie est demandée sur un changement historique
- **THEN** elle est refusée par un refus nommé et rien n'est persisté
