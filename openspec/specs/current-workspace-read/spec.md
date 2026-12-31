# current-workspace-read Specification

## Purpose

Définir ce que lit, rend et ignore une lecture de workspace qui se passe de l'archive, et qui peut la demander. Page durable :
`/docs/developer/specifications/current-workspace-read.md`.

## Requirements

### Requirement: L'analyse d'un changement ne lit pas l'archive du workspace

L'analyse d'un changement DOIT (MUST) demander au provider une lecture sans changements archivés, et le provider OpenSpec NE DOIT
PAS (MUST NOT) énumérer ni ouvrir alors un fichier de `openspec/changes/archive/`. Le résultat de l'analyse d'un changement en
cours DOIT être celui d'une lecture complète.

#### Scenario: Workspace avec archive
- **GIVEN** un workspace avec un changement actif et des changements archivés
- **WHEN** le changement actif est analysé par la CLI puis par `analyze_change`
- **THEN** aucun fichier de l'archive n'est ouvert, aucune identité d'un changement archivé n'est cherchée
- **AND** la réponse est celle rendue avant ce changement

#### Scenario: Archive mal formée
- **GIVEN** le même workspace, dont un changement archivé est illisible
- **WHEN** le changement actif est analysé
- **THEN** l'analyse aboutit, et une synchronisation du même workspace reste refusée en nommant le fichier

#### Scenario: Changement archivé demandé
- **WHEN** l'analyse d'un changement archivé est demandée
- **THEN** elle est refusée comme aujourd'hui et rien n'est publié

### Requirement: Une lecture sans archive est une demande explicite

Une requête de lecture DOIT (MUST) comprendre l'archive sauf demande contraire de l'appelant, et une publication DOIT la
comprendre. Un provider qui ignore la demande NE DOIT PAS (MUST NOT) faire apparaître un changement archivé comme changement en
cours. Une requête sans archive qui demande la catégorie `ARCHIVES` DOIT être refusée à sa construction.

#### Scenario: Publication
- **GIVEN** un workspace avec des changements archivés
- **WHEN** le projet est synchronisé
- **THEN** le snapshot porte les changements archivés, comme avant ce changement

#### Scenario: Provider qui ignore la demande
- **GIVEN** un provider qui rend un changement archivé malgré une requête sans archive
- **WHEN** une analyse passe par lui
- **THEN** ce changement n'est pas analysable et le résultat pour un changement en cours est inchangé

#### Scenario: Demande contradictoire
- **WHEN** une requête sans archive est construite avec la catégorie `ARCHIVES`
- **THEN** la construction est refusée par un argument invalide, avant toute lecture
