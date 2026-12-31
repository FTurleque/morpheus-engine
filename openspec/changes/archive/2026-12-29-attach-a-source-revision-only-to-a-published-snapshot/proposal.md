# Proposition : n'attacher une révision de source qu'à un snapshot publié

## Why

`sync --revision B`, quand aucun fichier n'a changé, enregistre B dans l'état de synchronisation alors que le snapshot `ACTIVE`
garde A (AUD-QUA-44, audit du 2026-12-27, rejoué). `sync-status` annonce donc une révision que le snapshot lu ne porte pas, et la
description de `sync_project` promet une révision « recorded with the snapshot ». Le reçu, lui, ne dit rien.

## What Changes

- Une synchronisation qui ne publie rien laisse dans l'état la révision du snapshot `ACTIVE`, jamais celle qui est demandée.
- Le reçu dit alors quelle révision n'a pas été attachée, sur la CLI et MCP ; le champ existe aussi en HTTP, où il vaut toujours
  `none` puisque cette route publie à chaque appel.
- Un état déjà en écart est réaligné par la première synchronisation sans changement.
- **BREAKING** : `sourceRevision` de `sync-status` ne suit plus une révision demandée sans publication ; un client HTTP qui
  valide le reçu contre l'ancien schéma fermé refuse le champ ajouté.
- La description de `sync_project` et les pages qui la reprennent disent la règle.

## Type et parties touchées

Type : fonctionnel.
Parties : Ingestion et publication ; CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `project-synchronization` : ADDED « Une révision de source n'est attachée qu'à un snapshot publié ». Les exigences existantes,
  dont celle du reçu sans publication, restent vraies telles quelles.

## Périmètre et exclusions

**Inclus :** `sync` (CLI), `sync_project` (MCP), `POST …/sync` et `GET …/sync-status` (HTTP local et distant), `sync-status`,
`get_sync_status`.

**Exclus :**
- Publier parce que la révision seule a changé : écarté par le mainteneur.
- La règle `REVISION_SIGNAL_LOST` (une révision connue, puis omise, republie une fois) : choix d'ADR-0175, inchangé.
- Vérifier qu'une révision correspond au workspace : elle reste opaque.
- `composition sync`, qui publie à chaque appel et attache donc toujours sa révision.

## Acteurs et surfaces concernés

Utilisateur de la CLI, client MCP, client HTTP local ou distant, script de CI qui passe un commit.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| L'état reçoit la révision neuve sans publication | existant vérifié | `ProjectSynchronization#describeActive`, `IncrementalSyncService#complete` |
| Le snapshot garde sa révision | existant vérifié | `KnowledgeSnapshotMetadata`, écrit par `ProjectSnapshotImportService#publishFull` seul |
| HTTP force toujours la publication | existant vérifié | `MorpheusProjectSyncApiService#sync` |
| B n'est pas enregistrée et le reçu le dit | [DÉCISION] mainteneur, 2026-12-27 | AUD-QUA-44 |
| Nom du champ, `unattachedRevision` | [PROPOSITION] | `design.md`, D2 |

## Impact

- Modules : `morpheus-application`, `morpheus-cli`, `morpheus-mcp`, `morpheus-api` (vue partagée), `morpheus-architecture-tests`.
- Contrats : `SyncResult` dans `docs/developer/reference/openapi/morpheus-v1.yaml`, note `project.sync` du manifeste.
- Persistance : aucun schéma ne change, aucune migration.
- ADR : aucun. ADR-0175 (révision opaque, doute donc reconstruction) reste vrai.
- Coûteux à inverser : le nom du champ public.
- Ordre : après `give-the-archive-its-own-ingestion-budget`, qui étend le même reçu et le même schéma.

## Questions ouvertes

Aucune.
