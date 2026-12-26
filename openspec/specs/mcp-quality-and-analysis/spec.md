# mcp-quality-and-analysis Specification

## Purpose

Définir ce qu'un client MCP peut lire de la qualité d'un snapshot publié et de l'impact d'un changement proposé, à
l'identique de la CLI. Page durable : `/docs/developer/specifications/mcp-quality-and-analysis.md`.

## Requirements

### Requirement: Le serveur MCP rend le rapport qualité du snapshot en vigueur

Le serveur MCP DOIT (MUST) servir un outil `get_quality_report` qui rend, pour un `projectId`, le rapport qualité du
snapshot `ACTIVE`, avec le même contenu que `quality --json`. Les constats, dont le nombre croît avec le projet, DOIVENT
(MUST) être rendus par page ; les métriques, qui comptent tous les constats, sont entières dans chaque page. L'outil NE DOIT
PAS (MUST NOT) écrire dans la base ni lire le workspace.

#### Scenario: Projet synchronisé
- **GIVEN** un projet dont le snapshot `ACTIVE` existe
- **WHEN** un client appelle `get_quality_report` et lit les pages de constats jusqu'à la dernière
- **THEN** le résultat porte les mêmes métriques et les mêmes constats, dans le même ordre, que `quality --json` sur la même
  base

#### Scenario: Projet dont les constats dépassent une page
- **GIVEN** un snapshot `ACTIVE` qui porte plus de constats que la limite demandée
- **WHEN** un client appelle `get_quality_report`
- **THEN** la page ne dépasse pas la limite, dit le nombre total de constats et qu'il en reste

#### Scenario: Projet sans snapshot
- **GIVEN** un projet enregistré jamais synchronisé
- **WHEN** un client appelle `get_quality_report`
- **THEN** le résultat est un échec d'outil qui dit l'absence de snapshot `ACTIVE`, et la session reste ouverte

### Requirement: Le serveur MCP analyse l'impact d'un changement sans rien publier

Le serveur MCP DOIT (MUST) servir un outil `analyze_change` qui rend, pour un `projectId` et un `changeId`, la même
analyse que `analyze-change --json`. L'outil lit le workspace enregistré du projet et NE DOIT PAS (MUST NOT) publier de
snapshot, modifier l'état de synchronisation ni accepter de chemin.

#### Scenario: Analyse d'un changement proposé
- **GIVEN** un projet synchronisé et un changement proposé dans son workspace
- **WHEN** un client appelle `analyze_change`
- **THEN** le résultat porte le même résumé et les mêmes avertissements que la CLI
- **AND** le snapshot `ACTIVE`, l'état de synchronisation et les liaisons d'identité sont inchangés

#### Scenario: Changement qui propose une exigence nouvelle
- **GIVEN** un changement dont un delta ajoute une exigence que la base ne connaît pas
- **WHEN** l'analyse est demandée par MCP, puis par la CLI
- **THEN** l'exigence figure dans l'analyse sous sa clé externe
- **AND** aucune ligne n'est ajoutée à la base

#### Scenario: Synchronisation après une analyse
- **GIVEN** un changement analysé dont un delta ajoute une exigence que la base ne connaît pas
- **WHEN** le projet est synchronisé
- **THEN** chaque entité déjà connue garde son identité, et l'exigence nouvelle en reçoit une, enregistrée

#### Scenario: Changement inconnu
- **WHEN** un client appelle `analyze_change` avec un `changeId` absent du workspace
- **THEN** le résultat est un échec d'outil nommé, sans effet persisté

#### Scenario: Profondeur hors bornes
- **WHEN** un client appelle `analyze_change` avec une profondeur au-delà de la borne déclarée par le schéma
- **THEN** l'appel est refusé comme entrée invalide avant toute lecture

### Requirement: Le rapport qualité et l'analyse ont chacun un seul assembleur

L'assemblage du rapport qualité, et l'enchaînement de l'analyse d'un changement, DOIVENT (MUST) être écrits chacun une
seule fois, dans `morpheus-application`. Une classe d'un adaptateur de transport NE DOIT PAS (MUST NOT) construire
elle-même `QualityReportService` ni `ChangeAnalysisService`.

#### Scenario: Un transport construit le rapport
- **GIVEN** une classe de `morpheus-cli`, `morpheus-api` ou `morpheus-mcp` qui construit `QualityReportService`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe
- **AND** la règle, sans cette violation plantée, passe sur un ensemble de classes non vide

#### Scenario: Sorties inchangées
- **WHEN** `quality` et `analyze-change` sont appelés après le déplacement
- **THEN** leurs sorties sont identiques aux transcriptions enregistrées
