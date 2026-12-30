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

### Requirement: Une révision de source n'est attachée qu'à un snapshot publié

La révision de l'état de synchronisation DOIT (MUST) être, après toute synchronisation réussie, celle du snapshot `ACTIVE`. Une
synchronisation qui ne publie rien NE DOIT PAS (MUST NOT) enregistrer une révision demandée qui en diffère, et son reçu DOIT
dire que cette révision n'a pas été attachée.

#### Scenario: Révision différente sans source modifiée
- **GIVEN** un projet publié avec la révision `A`, dont aucune source n'a changé
- **WHEN** `sync --revision B` ou `sync_project` avec la révision `B` est appelé
- **THEN** le reçu porte `published=false` et `unattachedRevision=B`
- **AND** `sync-status` rend la révision `A`, et l'`ACTIVE` est inchangé

#### Scenario: Première révision donnée à un projet publié sans révision
- **GIVEN** un projet publié sans révision, dont aucune source n'a changé
- **WHEN** `sync --revision B` est appelé
- **THEN** le reçu porte `published=false` et `unattachedRevision=B`, et `sync-status` ne rend aucune révision connue

#### Scenario: Même révision
- **GIVEN** un projet publié avec la révision `A`, dont aucune source n'a changé
- **WHEN** `sync --revision A` est appelé
- **THEN** le reçu porte `published=false` et aucune révision non attachée

#### Scenario: Révision différente avec une source modifiée
- **GIVEN** un projet publié avec la révision `A`, dont une source a changé
- **WHEN** `sync --revision B` est appelé
- **THEN** un snapshot est publié avec la révision `B`, `sync-status` rend `B` et le reçu ne porte aucune révision non attachée

#### Scenario: Publication forcée
- **GIVEN** un projet publié avec la révision `A`, dont aucune source n'a changé
- **WHEN** `sync --force --revision B` ou `POST /api/v1/projects/{projectId}/sync` avec la révision `B` est appelé
- **THEN** un snapshot est publié avec la révision `B`, et l'état porte `B`

#### Scenario: Base dont l'état est déjà en écart
- **GIVEN** une base écrite par une version antérieure, dont l'état porte `B` et l'`ACTIVE` porte `A`, sans source modifiée
- **WHEN** `sync --revision B` est appelé
- **THEN** l'état porte `A` et le reçu porte `unattachedRevision=B`

### Requirement: Un refus nommé d'une synchronisation est un refus d'état sur chaque surface

Quand le cas d'usage de synchronisation refuse par une exception que l'application nomme, chaque surface DOIT (MUST) rendre un refus
d'état : code 4 `STATE_ERROR` par la CLI, 409 `STATE_CONFLICT` par HTTP, résultat d'outil en erreur par MCP, avec le message filtré
selon la surface. Aucune NE DOIT (MUST NOT) le compter comme erreur interne. Un refus antérieur à la publication DOIT laisser
l'`ACTIVE` en place ; un refus postérieur NE DOIT PAS la défaire.

#### Scenario: Collision d'identité par HTTP
- **GIVEN** un projet synchronisé dont le provider demande la continuité d'une identité vers une clé externe déjà liée à une autre
- **WHEN** `POST /api/v1/projects/{projectId}/sync` est appelé
- **THEN** la réponse est un 409 `STATE_CONFLICT` qui dit la collision, sans chemin du serveur
- **AND** le compteur d'erreurs internes HTTP n'augmente pas et le snapshot `ACTIVE` est inchangé

#### Scenario: Chaque refus sur les trois surfaces
- **GIVEN** la liste des refus nommés que la synchronisation peut lever : scan incomplet, lecture refusée, état dépassé par un autre écrivain, collision d'identité, continuité d'identité, validation du snapshot, provider non embarqué, baseline incohérente
- **WHEN** chacun survient pendant une synchronisation demandée par la CLI, par HTTP et par MCP
- **THEN** la CLI sort en 4, HTTP répond 409 et MCP rend un résultat d'outil en erreur, chacun avec le texte du refus

#### Scenario: Refus après la publication
- **GIVEN** une synchronisation qui publie un snapshot pendant qu'un autre écrivain déplace l'état
- **WHEN** l'écriture de l'état est refusée comme dépassée
- **THEN** la surface rend le refus d'état, et le snapshot publié par cet appel reste `ACTIVE`

#### Scenario: Échec imprévu
- **WHEN** une synchronisation échoue par une exception que l'application ne nomme pas
- **THEN** la CLI sort en 10 et HTTP répond 500, comme avant ce changement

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
