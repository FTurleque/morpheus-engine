# Proposition : publier un snapshot composé par un cas d'usage de l'application

## Why

`composition sync` publie depuis la classe CLI, sans scan ni état de synchronisation, et enregistre l'état de composition après
l'activation (AUD-ARC-36, audit du 2026-12-27). Trois effets : `sync-status` répond `UNKNOWN` d'un projet qui vient d'être
publié ; un échec entre les deux écritures laisse un snapshot `ACTIVE` composé que rien ne dit composé ; et le `sync` suivant,
que le serveur MCP recommande justement pour un état non frais, remplace la composition par le contenu du seul provider
enregistré, sans un mot dans le reçu. L'audit l'a rejoué : deux exigences avant, une après, aucun diagnostic.

## What Changes

- Un cas d'usage de l'application, frère de `ProjectSynchronization`, exécute `composition sync` : sonde, scan de tous les
  répertoires concernés, plan, lectures, publication, état de composition, état de synchronisation.
- L'état de composition est enregistré **avant** l'activation : un snapshot composé n'est jamais `ACTIVE` sans lui.
- **BREAKING** : `sync` (CLI), `sync_project` (MCP) et `POST /api/v1/projects/{projectId}/sync` refusent quand l'`ACTIVE` tient
  du contenu d'un autre provider que celui du projet. Le refus nomme `composition sync`. Rien n'est lu ni publié.
- Nouvelle option CLI `sync --replace-composition`, seule façon de remplacer une composition ; `--force` ne suffit pas.
- **BREAKING** : `composition sync` refuse quand un provider ne prend plus en charge le workspace alors que ses sources sont là, au
  lieu de l'écarter en silence, et quand un scan est incomplet, là où aucun scan n'avait lieu.
- `composition sync` applique la règle de publication existante. Une source rejetée était déjà refusée, au moment d'écrire le
  snapshot : le refus vient maintenant avant tout candidat et nomme le provider et les catégories.
- Une règle d'architecture interdit à un transport de dépendre du service de publication.

## Type et parties touchées

Type : architectural et fonctionnel.
Parties : Ingestion et publication ; CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities

- `composed-snapshot-publication` : qui publie un snapshot composé, dans quel ordre ses états sont écrits, et ce qui est refusé.

### Modified Capabilities

- `project-synchronization` : ADDED « Une synchronisation simple ne remplace pas une composition sans demande explicite ».

## Périmètre et exclusions

**Inclus :** `composition sync`, les trois surfaces de `sync`, la règle d'architecture, les textes que lit un agent MCP.

**Exclus :**
- Exposer `composition sync` par MCP ou HTTP : le manifeste garde ses sentinelles.
- Les règles de fusion et de conflit (`MultiProviderCompositionService`, ADR-0084).
- La réponse à un projet absent, à un projet sans `ACTIVE` et le classement commun des refus :
  `answer-an-absent-project-or-change-the-same-way-everywhere` et `classify-named-synchronization-refusals-once`.
- Rétablir l'état d'un snapshot composé publié sans lui par une version antérieure : rien ne permet de le reconnaître.

## Acteurs et surfaces concernés

Utilisateur de la CLI ; client MCP ; client HTTP local ; client distant de rôle WRITE. Les trois derniers ne peuvent plus
rafraîchir un projet composé : ils sont renvoyés à la CLI.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| La CLI enchaîne elle-même la publication composée | existant vérifié | `MorpheusCompositionCli#sync` |
| L'état de composition est écrit après l'activation | existant vérifié | même méthode, `compositions().save` après `publishFull` |
| Aucun rapport de catégorie n'est contrôlé dans une composition | existant vérifié | `MultiProviderReadService#read` |
| HTTP force toujours, donc remplace toujours une composition | existant vérifié | `MorpheusProjectSyncApiService#sync` |
| `sync` refuse sur un `ACTIVE` composé, option CLI explicite | [DÉCISION] mainteneur, 2026-12-27 | AUD-ARC-36 |
| Nom `--replace-composition` ; critère « un autre provider y a contribué » | [PROPOSITION] | `design.md`, D2 et D3 |

## Impact

- Modules : `morpheus-application`, `morpheus-cli`, `morpheus-mcp`, `morpheus-api`, `morpheus-architecture-tests`.
- Contrats : lignes `project.sync` et `composition.sync` du manifeste, description de l'OpenAPI ; aucune route ni aucun outil nouveau.
- Persistance : aucun schéma ne change ; `composition_snapshot_state` accepte déjà un snapshot non actif.
- ADR : ADR-0194, consolidé, remplace DATA-0193 (archivé) : ses points 5 et 7 (un cas d'usage ; HTTP publie toujours) gagnent
  la publication composée et le refus. ADR-0084 reste vrai.
- Coûteux à inverser : l'option publique et le refus, une fois publiés.
- Ordre : après `give-the-archive-its-own-ingestion-budget` (décompte de l'archive additionné dans une composition). Fichiers
  communs avec `classify-named-synchronization-refusals-once` et `resolve-the-registered-workspace-once-in-the-application`.

## Questions ouvertes

Aucune.
