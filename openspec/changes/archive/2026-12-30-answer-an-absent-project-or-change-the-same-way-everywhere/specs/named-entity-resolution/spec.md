# Spec delta : named-entity-resolution

## Purpose

Définir ce que la CLI, MCP et HTTP répondent quand un identifiant donné par l'appelant ne désigne rien, ou quand le projet
qu'il désigne n'a rien publié, et qui en décide. Page durable, à créer :
`/docs/developer/specifications/named-entity-resolution.md`.

## ADDED Requirements

### Requirement: Un projet absent reçoit la même réponse sur chaque surface

Une opération qui lit un projet enregistré ou agit sur lui DOIT (MUST), quand aucun projet ne porte l'identifiant donné, être
refusée avant toute autre lecture et sans effet persisté : code 3 `NOT_FOUND` par la CLI, 404 `NOT_FOUND` par HTTP, résultat
d'outil en erreur par MCP. Le refus DOIT nommer l'identifiant et dire le projet introuvable. L'opération NE DOIT PAS (MUST NOT)
répondre par un succès, vide ou `UNKNOWN`.

#### Scenario: Chaque commande de la CLI
- **GIVEN** une base sans projet et la liste des commandes qui lisent un projet ou agissent sur lui
- **WHEN** chacune est appelée avec un identifiant bien formé que rien ne porte
- **THEN** chacune sort en 3 et sa ligne d'erreur porte `project not found: <id>`
- **AND** aucune ligne n'est ajoutée à la base

#### Scenario: Routes HTTP qui répondaient 409
- **WHEN** un client appelle, pour un projet absent, les routes `composition`, `composition/conflicts`, `orchestration`, `transition-check` et `lifecycle-transitions`
- **THEN** chaque réponse est un 404 `NOT_FOUND` qui nomme l'identifiant

#### Scenario: Fraîcheur d'un projet absent
- **WHEN** `sync-status`, `get_sync_status` et la route `sync-status` sont appelés pour un projet absent
- **THEN** la CLI sort en 3, l'outil rend une erreur et la route répond 404, et aucun ne rend l'état `UNKNOWN`

#### Scenario: Requête à portée projet
- **GIVEN** une requête, une vue enregistrée et un export dont la portée est un projet absent
- **WHEN** chacun est exécuté sur les trois surfaces
- **THEN** chacun est refusé comme projet introuvable, au lieu de rendre zéro ligne

#### Scenario: Évaluation de politiques d'un projet absent
- **GIVEN** un identifiant de projet que rien ne porte et aucune politique active
- **WHEN** `policy evaluate` et `policy dry-run` sont demandés pour cette portée par la CLI, HTTP et MCP
- **THEN** la CLI sort en 3, HTTP répond 404 et l'outil rend une erreur, chacun nommant l'identifiant, au lieu de rendre `PASS`

#### Scenario: Valeur malformée et projet absent
- **WHEN** une commande de la CLI reçoit un projet absent et une option malformée ou sans valeur
- **THEN** elle sort en 2 et parle de l'option

### Requirement: Un projet enregistré sans snapshot ACTIVE est un refus d'état

Une opération qui lit le snapshot `ACTIVE` d'un projet enregistré qui n'en a pas DOIT (MUST) être refusée comme état, en disant
cette absence : code 4 `STATE_ERROR` par la CLI, 409 `STATE_CONFLICT` par HTTP, erreur d'outil par MCP. Trois opérations DOIVENT
garder leur réponse : l'état de synchronisation réussit avec `UNKNOWN` ; une évaluation de politiques rend `UNKNOWN` pour chaque
règle qui lit ce snapshot ; une mutation de cycle de vie rend son propre état de résultat.

#### Scenario: Lectures de la CLI sur un projet jamais synchronisé
- **GIVEN** un projet enregistré jamais synchronisé
- **WHEN** chaque commande qui lit le snapshot `ACTIVE` est appelée pour ce projet
- **THEN** chacune sort en 4 et sa ligne d'erreur dit que le projet n'a pas de snapshot `ACTIVE`

#### Scenario: Première synchronisation et fraîcheur
- **GIVEN** le même projet
- **WHEN** `sync-status` puis `sync` sont appelés
- **THEN** `sync-status` sort en 0 avec l'état `UNKNOWN`, et `sync` publie un premier snapshot

#### Scenario: Portée portefeuille
- **GIVEN** un portefeuille dont un membre est synchronisé et l'autre ne l'a jamais été
- **WHEN** une requête à portée portefeuille est exécutée
- **THEN** elle réussit et rend les lignes du membre synchronisé, comme avant ce changement

#### Scenario: Mutation de cycle de vie sur un projet jamais synchronisé
- **GIVEN** un projet enregistré jamais synchronisé, sans fournisseur qui expose `WRITE_CHANGE`
- **WHEN** une transition est demandée par `lifecycle apply` et par la route `lifecycle-transitions`
- **THEN** la commande sort en 4 et la route répond 200, chacune avec l'état de résultat `NOT_AUTHORIZED`, sans rien persister

#### Scenario: Assertion de politique sur un projet jamais synchronisé
- **GIVEN** une règle `QUERY_ASSERTION` active qui attend zéro ligne, sur un projet sans snapshot `ACTIVE`
- **WHEN** la portée est évaluée
- **THEN** la règle rend `UNKNOWN`, jamais `PASS`, et les autres règles gardent leur résultat
- **AND** `policy evaluate` rend un rapport d'évaluation, et non le refus d'état d'une lecture

### Requirement: Un changement, une exigence ou une référence absents ne se lisent jamais comme une page vide

Une lecture ou une mutation qui nomme un changement, une exigence ou une référence externe que le snapshot `ACTIVE` ne porte pas
DOIT (MUST) être refusée comme entité introuvable (3, 404 ou résultat d'outil en erreur), avec un message qui nomme l'identifiant
et la nature de l'entité. Une page vide DOIT signifier que l'entité existe et ne porte aucun élément.

#### Scenario: Lectures filtrées par un changement absent
- **GIVEN** un projet synchronisé
- **WHEN** `constraints list`, `decisions list`, `tasks list`, `constraints evaluate` et `acceptance-criteria list --change` nomment un changement absent
- **THEN** chacune sort en 3 et nomme le changement, sans imprimer de page

#### Scenario: Changement présent sans contrainte
- **GIVEN** un changement en cours qui ne porte aucune contrainte
- **WHEN** `constraints list` et `constraints evaluate` le nomment
- **THEN** chacune sort en 0 avec une page vide

#### Scenario: Critères d'une exigence absente
- **WHEN** `acceptance-criteria list --requirement` nomme une exigence que le snapshot ne porte pas
- **THEN** la commande sort en 3 et nomme l'exigence

#### Scenario: Orchestration, contexte et transition d'un changement absent
- **WHEN** l'état d'orchestration, une évaluation de transition, une transition ou le contexte augmenté d'un changement absent est demandé par la CLI, HTTP et MCP
- **THEN** la CLI sort en 3, HTTP répond 404 et MCP rend un résultat d'outil en erreur, chacun nommant le changement
- **AND** aucune mutation ni aucun audit n'est persisté

#### Scenario: Trace d'une exigence absente
- **GIVEN** un projet synchronisé
- **WHEN** `trace-requirement` nomme une exigence absente
- **THEN** la commande sort en 3 avec un message qui parle de l'exigence seule, sans évoquer le snapshot

### Requirement: L'existence d'un projet est vérifiée par un seul point de l'application

La vérification qu'un projet existe, et celle qu'il a un snapshot `ACTIVE`, DOIVENT (MUST) être écrites une fois, dans
`morpheus-application`, avec leurs messages. Une classe d'un adaptateur de transport NE DOIT PAS (MUST NOT) chercher elle-même
un projet par son identifiant dans le store. La suite d'architecture DOIT échouer en nommant la classe qui le fait.

#### Scenario: Un transport recopie le contrôle
- **GIVEN** une classe de `morpheus-cli`, `morpheus-api` ou `morpheus-mcp` qui appelle `SpecificationKnowledgeStore#findProject`
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe
- **AND** la règle, privée de cette violation plantée, passe sur un ensemble de classes non vide

#### Scenario: Une commande ajoutée échappe à la table
- **GIVEN** un chemin de commande qui admet `--project`, absent de la table du test d'inventaire et de ses exclusions nommées
- **WHEN** la suite de tests de la CLI s'exécute
- **THEN** elle échoue et nomme le chemin
