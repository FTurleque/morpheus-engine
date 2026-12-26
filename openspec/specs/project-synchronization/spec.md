# project-synchronization Specification

## Purpose

Définir qui exécute la synchronisation d'un projet, ce que son reçu affirme et l'état laissé après un refus, pour toute
surface qui la déclenche. Page durable : `/docs/developer/specifications/project-synchronization.md`.

## Requirements

### Requirement: Une synchronisation est exécutée par un seul cas d'usage applicatif

L'enchaînement d'une synchronisation (scan des sources, plan, lecture par le provider enregistré, publication, clôture du
plan) DOIT (MUST) être écrit une seule fois, dans `morpheus-application`. Une classe d'un adaptateur de transport NE DOIT
PAS (MUST NOT) enchaîner elle-même ces étapes : elle lit ses arguments, appelle le cas d'usage et met en forme le reçu.

#### Scenario: Deux surfaces, un même reçu
- **GIVEN** un projet enregistré et une base commune
- **WHEN** la synchronisation est déclenchée par `sync` puis par `POST /api/v1/projects/{projectId}/sync`
- **THEN** les deux reçus portent les mêmes champs et les mêmes valeurs pour un même état du workspace
- **AND** un seul snapshot est `ACTIVE` après chaque appel

#### Scenario: Une classe de transport enchaîne les étapes
- **GIVEN** une classe de `morpheus-cli`, `morpheus-api` ou `morpheus-mcp` qui construit elle-même le planificateur de synchronisation
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe, avec le remède : appeler le cas d'usage
- **AND** la règle, privée de cette violation plantée, passe sur un ensemble de classes non vide

### Requirement: Un scan incomplet clôt le plan en échec sur toute surface

Quand le scan des sources est incomplet, la synchronisation DOIT (MUST) être refusée sans rien lire ni publier, et le plan
préparé DOIT être clos en échec, quelle que soit la surface. Le snapshot `ACTIVE` DOIT rester en place.

#### Scenario: Scan incomplet par la CLI
- **GIVEN** un projet dont le snapshot `ACTIVE` existe et un workspace dont une source ne peut pas être lue
- **WHEN** `sync --project <id>` est appelé
- **THEN** la commande sort avec le code d'état incompatible et nomme le scan incomplet
- **AND** l'état de synchronisation persisté est celui d'un échec, identique à celui que laisse la route HTTP
- **AND** le snapshot `ACTIVE` est inchangé

#### Scenario: Scan incomplet par HTTP
- **GIVEN** la même situation
- **WHEN** `POST /api/v1/projects/{projectId}/sync` est appelé
- **THEN** la réponse est le refus de conflit existant, sans chemin du serveur dans son message
- **AND** l'état persisté est le même que par la CLI

### Requirement: Le reçu d'une synchronisation qui ne publie rien décrit le snapshot en vigueur

Quand une synchronisation constate qu'aucune source n'a changé et ne publie rien, son reçu DOIT (MUST) porter
`published=false`, l'identifiant du snapshot `ACTIVE` et les décomptes d'exigences et de liens de ce snapshot. Il NE DOIT
PAS (MUST NOT) afficher zéro pour un contenu qui est publié.

#### Scenario: Second appel sans changement
- **GIVEN** un projet synchronisé dont le snapshot `ACTIVE` porte des exigences
- **WHEN** `sync --project <id>` est rappelé sans qu'aucune source ait changé
- **THEN** le reçu porte `published=false`, `mode=INCREMENTAL` et le même `snapshotId`
- **AND** `requirements` et `traceLinks` sont ceux du snapshot `ACTIVE`, non nuls
- **AND** aucun snapshot n'est créé

#### Scenario: Premier appel sur un projet sans snapshot
- **GIVEN** un projet enregistré jamais synchronisé
- **WHEN** `sync --project <id>` est appelé
- **THEN** le reçu porte `published=true` et les décomptes du snapshot qui vient d'être publié
