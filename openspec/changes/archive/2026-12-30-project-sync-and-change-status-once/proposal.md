# Proposition : écrire une seule fois la fraîcheur et l'état d'un changement

## Why

Deux résultats rendus par HTTP et par MCP y sont projetés deux fois, clé par clé (AUD-ARC-39) : la fraîcheur d'une
synchronisation (`MorpheusProjectSyncApiService#syncStatus` et `MorpheusSyncStatusMcpTools`), et la complétude d'un changement
avec ses conditions bloquantes (`MorpheusDiagnosticsApiService`, et `MorpheusChangeMcpTools` avec `McpContentPayloads`). Les
libellés, les replis `unknown` et `none` et l'assemblage de la complétude y sont recopiés à l'identique. Un champ ajouté d'un
seul côté passe les gates : la capacité `public-payload-convergence` ne couvre que les types du domaine, et ces types viennent de
l'application.

## What Changes

- Les projections de fraîcheur, de complétude, de faits de cycle de vie et de constat sont écrites une fois, dans
  `morpheus-application`, à côté de leur type, comme `ProjectSynchronizationPublicView`.
- L'assemblage de la complétude d'un changement (projet, snapshot, changement) devient une opération de l'application, lue sur un
  seul snapshot.
- Les gates de convergence s'étendent à ces résultats : liste explicite, comparaison des réponses HTTP et MCP, interdiction à un
  adaptateur de lire les composantes d'un résultat partagé.
- Aucune réponse publique ne change.

## Type et parties touchées

Type : architectural.
Parties : Ingestion et publication ; Requêtes et analyse ; Serveur MCP ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `public-payload-convergence` : exigences ajoutées pour les résultats de l'application montrés par plusieurs transports.

## Périmètre et exclusions

**Inclus :** `GET …/sync-status` et `get_sync_status` ; `GET …/changes/{changeId}/status` et `get_change_status` ;
`GET …/blocking-conditions` et `get_blocking_conditions`.

**Exclus :**
- la vue de `morpheus sync-status` (`MorpheusSyncStatusCli`), de forme différente (absence en `null`, âge numérique) : elle est
  nommée comme telle ; l'aligner changerait un contrat public sans demande ;
- le contexte augmenté et l'orchestration, déjà rendus par un objet de l'application ;
- la réponse à un changement archivé : `say-that-a-named-change-is-archived`.

## Acteurs et surfaces concernés

Aucun appelant ne voit de différence. Le mainteneur qui ajoute un champ ne le fait qu'une fois.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Les deux projections ont les mêmes clés et replis | existant vérifié (lecture) | méthodes citées ci-dessus |
| Les types partagés contrôlés sont tous du domaine | existant vérifié | `SharedDomainProjectionArchitectureTest.SHARED_TYPES` |
| `com.morpheus.application.payload` ne dépend que du domaine et de `foundation` | existant vérifié | `SharedDomainProjectionArchitectureTest#theProjectionsDependOnTheDomainAndThePayloadBuilderOnly` |
| `snapshotId` et la complétude viennent du même rapport, mais le snapshot `ACTIVE` est lu deux fois : contrôle d'existence, puis évaluation | existant vérifié (lecture) | `activeReport` de `MorpheusDiagnosticsApiService` et de `MorpheusChangeMcpTools` |
| Une vue à côté de son type | proposition | précédent `ProjectSynchronizationPublicView` |

## Impact

- `morpheus-application` (`sync`, `quality`), `morpheus-api`, `morpheus-mcp`, `morpheus-architecture-tests`.
- Contrats, OpenAPI et manifeste : aucun changement.
- Documentation : page durable `public-payload-convergence`.
- ADR : aucun à proposer.
- Ordre : après `answer-an-absent-project-or-change-the-same-way-everywhere`, dont il emploie les refus ; avant
  `say-that-a-named-change-is-archived`, qui complète l'opération créée ici.

## Questions ouvertes

Aucune.
