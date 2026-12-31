# Proposition : un projet, un changement ou une exigence absents reçoivent la même réponse partout

## Why

Le même identifiant faux reçoit une réponse différente selon la commande ou la route (AUD-ARC-35). Pour un projet absent,
la CLI sort en 3, en 4 ou en 0 selon la famille ; cinq routes HTTP répondent 409 au lieu de 404 ; `get_sync_status` répond
`UNKNOWN` en succès. Une faute de frappe dans `constraints list --change` se lit « aucune contrainte », avec le code 0. Un
projet jamais synchronisé sort en 3 dans une moitié des commandes et en 4 dans l'autre, alors que HTTP répond 409 partout.
`docs/user/CLI.md` §20 et ADR-0186 promettent pourtant qu'un script peut se fier au code seul.

## What Changes

La règle : ce que l'appelant nomme n'existe pas → **3 / 404 / erreur d'outil qui le nomme** ; le projet existe mais n'a pas
de snapshot `ACTIVE` → **4 / 409 / erreur d'outil qui le dit**.

- **BREAKING (CLI, projet absent)** : 4 devient 3 pour `constraints evaluate`, `acceptance-criteria list`,
  `change-orchestration`, `lifecycle apply`, `augmented-context`, `external-references`, `composition` ; 0 devient 3 pour
  `sync-status`, et pour `query execute`, `views execute` et `export` à portée projet.
- **BREAKING (CLI, projet sans snapshot `ACTIVE`)** : 3 devient 4 pour `requirements find`, `trace-requirement`, `changes`,
  `constraints list`, `decisions list`, `tasks list`, `change-context`, `analyze-change`, `quality` ; 0 devient 4 pour les
  requêtes, vues et exports à portée projet.
- **BREAKING (CLI, changement, exigence ou référence absents)** : 0 devient 3 pour `constraints list`, `decisions list`,
  `tasks list`, `constraints evaluate`, `acceptance-criteria list --change` et `--requirement` ; 4 devient 3 pour
  `change-orchestration`, `lifecycle apply`, `augmented-context`, `external-references resolve`.
- **BREAKING (HTTP)** : 409 devient 404 pour un projet absent sous `composition`, `composition/conflicts`, `orchestration`,
  `transition-check`, `lifecycle-transitions`, et pour un changement, une exigence ou une référence absents sous ces trois
  dernières routes, `augmented-context` et `external-references/{referenceId}/resolution`. Requêtes, vues et exports à portée
  projet : 200 vide devient 404 ou 409.
- **BREAKING (MCP)** : `get_sync_status` refuse un projet absent ; `execute_query`, `execute_saved_view` et les exports à portée
  projet aussi. Les lectures qui disaient « no ACTIVE snapshot » pour un projet absent disent « project not found ».
- Une politique `QUERY_ASSERTION` rend `UNKNOWN`, et non un décompte de zéro, sur un projet sans snapshot `ACTIVE` ;
  `policy evaluate` n'est donc pas refusée dans ce cas.
- **BREAKING (politiques, projet absent)** : `policy evaluate` et `policy dry-run` à portée projet rendaient une décision, `PASS`
  sans politique active. Un projet absent est refusé : 3, 404 ou erreur d'outil. Un projet enregistré garde son rapport.
- La résolution est écrite une fois dans `morpheus-application` ; les contrôles recopiés disparaissent.

`sync-status`, `get_sync_status` et la route `sync-status` gardent `UNKNOWN` en succès pour un projet **enregistré** jamais
synchronisé : elles décrivent l'état de synchronisation, qui existe sans snapshot.

## Type et parties touchées

Type : fonctionnel, avec une unification de code.
Parties : Socle applicatif ; Requêtes et analyse ; Gouvernance et portefeuille ; Persistance (runtime) ; CLI et câblage ; Serveur
MCP ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities
- `named-entity-resolution` : ce que chaque surface répond quand un identifiant ne désigne rien, ou quand le projet désigné
  n'a rien publié, et qui en décide.

### Modified Capabilities
- `http-failure-status-mapping` : la famille commune gagne la réponse 404 `NOT_FOUND` d'une entité de projet introuvable.
- `change-orchestration-state` : un changement absent est refusé comme entité introuvable, plus comme panne du store.

## Périmètre et exclusions

**Inclus :** les commandes, routes et outils qui lisent un projet ou agissent sur lui, par un `projectId`, un `changeId`, un `requirementId` ou un
`externalReferenceId` ; l'inventaire est dans `design.md`.

**Exclus :**
- un changement archivé : change `say-that-a-named-change-is-archived` (AUD-ARC-37) ;
- les refus d'une synchronisation et le répertoire disparu : `classify-named-synchronization-refusals-once` (AUD-ARC-38),
  `resolve-the-registered-workspace-once-in-the-application` (AUD-ARC-40) ;
- un policy pack, un portefeuille ou une vue inconnus en HTTP : ils gardent le 400 que leur OpenAPI déclare et que
  `MorpheusPolicyAuditPagingHttpTest` fixe ;
- une portée seulement déclarée (activation, override et leurs listes, `portfolio`, définition d'une vue) : elle désigne un projet sans le lire, et le
  registre des portefeuilles est distinct de celui des projets ;
- une requête à portée portefeuille, qui continue d'ignorer un membre sans snapshot ;
- `external-references list --owner` : l'identité donnée n'a pas de type, son absence ne se constate pas.

## Acteurs et surfaces concernés

Scripts qui lisent un code de sortie, clients HTTP locaux et distants, agents MCP. Un script qui traitait 3 comme « pas encore
synchronisé » doit lire 4.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Projet sans snapshot `ACTIVE` : 4 sur toute la CLI ; entité absente : 3, 404 ou erreur MCP nommée | décision | [DÉCISION] mainteneur, 2026-12-27 |
| Sept familles CLI rendent 4 pour un projet absent | existant vérifié | `IllegalStateException("project not found: …")`, par exemple `MorpheusCompositionCli`, `MorpheusAugmentedContextCli` |
| Cinq lectures filtrées rendent une page vide pour un changement absent | existant vérifié | transcriptions `constraints-list-absent-change`, `decisions-list-absent-change`, `tasks-list-absent-change` ; `MorpheusConstraintSemanticsCli`, `MorpheusAcceptanceCriteriaCli` |
| Une requête à portée projet rend zéro ligne pour un projet absent | existant vérifié | `QueryExecutionService#projectRows` |
| Étendre la règle aux requêtes, aux vues, aux exports et aux références externes | proposition | la décision dit « toute la CLI » ; écarts trouvés en relisant l'inventaire |
| `QUERY_ASSERTION` rend `UNKNOWN` sans snapshot `ACTIVE` | proposition | ADR-0093, décision 4 ; même réponse que les trois autres types de règle |

## Impact

- `morpheus-application` (`store`, `query`, `orchestration`, `context`, `reference`, `lifecycle`, `policy`, `analysis`),
  `morpheus-store-sqlite` (runtime), `morpheus-cli`, `morpheus-api`, `morpheus-mcp`, `morpheus-architecture-tests`.
- Contrats : `morpheus-v1.yaml` et `morpheus-v1-query-m24.yaml` déclarent 404 et 409 là où ils manquent ;
  `contracts/public-surfaces.tsv` ne change pas.
- Documentation : `docs/user/CLI.md` §19, `docs/developer/API.md` §16, `docs/developer/MCP.md`, notes de la version qui portera le
  changement, page durable `docs/developer/specifications/named-entity-resolution.md` (à créer).
- ADR : ADR-0186, point 5, est appliqué, pas modifié. Aucun ADR à proposer.
- Taille : plus de quarante fichiers, tests compris. Découpage par partie proposé : application et CLI (groupes 1 à 3), HTTP
  (groupe 4), MCP (groupe 5).
- Ordre : après `answer-unknown-when-a-guarded-change-is-absent-or-archived`, dont il lit le résultat pour `constraints
  evaluate` ; avant `say-that-a-named-change-is-archived`.

## Questions ouvertes

Aucune.
