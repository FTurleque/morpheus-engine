# Proposition : enregistrer les identités neuves d'une lecture en une seule transaction

## Why

Une première synchronisation valide chaque identité neuve dans sa propre transaction (AUD-PRF-32, audit du 2026-12-27) : 10 264
validations sur ce dépôt, environ cinq écritures forcées sur disque chacune, 5 à 8 s mesurées contre moins de 0,1 s en une seule
transaction. Le coût suit la latence du disque, et `sync_project` occupe pendant ce temps toute la boucle du serveur MCP.

## What Changes

- Les identités neuves d'une lecture sont gardées en mémoire, puis enregistrées en une transaction, avant la publication.
- Une lecture refusée n'enregistre plus aucune identité.
- Si un autre processus a enregistré entre-temps une même clé, sa liaison fait autorité : rien n'est écrit, la lecture est
  refaite une fois, puis refusée si la course se répète.
- `sync` et `composition sync` passent par ce chemin. Aucune surface publique ne change de forme.
- L'écriture liaison par liaison disparaît : `EntityIdentityStore#put` et le mode immédiat du résolveur.

## Type et parties touchées

Type : fonctionnel (coût et atomicité), sans surface nouvelle.
Parties : Ingestion et publication ; Persistance ; Gates et preuves.

## Capabilities

### New Capabilities

- `entity-identity-persistence` : quand et comment les identités attribuées par une lecture sont enregistrées.

### Modified Capabilities

Aucune. `domain-identity-generation` (ordre et forme des identités) reste vraie.

## Périmètre et exclusions

**Inclus :** le port `EntityIdentityStore`, ses stores mémoire et SQLite, les deux cas d'usage de publication.

**Exclus :**
- Grouper aussi les relectures : 0,08 s pour toutes les clés de ce dépôt.
- `PRAGMA synchronous` et le mode de journal : ils relèvent de `sqlite-connection-policy`.
- `ReadOnlyEntityIdentityResolver`, qui n'écrit rien : changement archivé
  `2026-12-30-read-current-work-without-loading-the-archive`.
- Purger les liaisons. ADR-0176 ne porte que sur la conservation de l'historique publié des snapshots.

## Acteurs et surfaces concernés

Tout appelant de `sync` (CLI, MCP, HTTP local et distant) et de `composition sync` : première synchronisation plus courte.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Avant ce changement, une recherche puis une insertion par clé, hors transaction groupée | existant vérifié | `PersistentEntityIdentityResolver` et `SqliteEntityIdentityStore` au commit `c2a6acd36` |
| Les identités sont enregistrées pendant la lecture, avant qu'elle soit jugée | existant vérifié | `ProjectSynchronization#publish` |
| 10 264 validations, 5 à 8 s contre moins de 0,1 s | existant vérifié (audit) | AUD-PRF-32, mesuré sur SQLite hors `sqlite-jdbc` |
| Enregistrement groupé, liaison persistée faisant autorité | [PROPOSITION], action de l'audit | `design.md`, D1 |
| Une relecture, une seule, sur course perdue | [PROPOSITION] | `design.md`, D2 |

## Impact

- Modules : `morpheus-application`, `morpheus-store-memory`, `morpheus-store-sqlite`, `morpheus-architecture-tests` ; les tests de
  `morpheus-api` et `morpheus-cli` sont portés sur `readAndRecord`.
- Contrats : aucun. Le SDK ne change pas : `EntityIdentityResolver`, que reçoit un plugin, garde sa forme et son sens.
- Persistance : aucun schéma ne change, aucune migration.
- ADR : aucun nouveau. Le point 5 de DATA-0168 est précisé, décision inchangée : le lot s'enregistre en une transaction, la
  contrainte persistante arbitre toujours. DATA-0194 (identités par `PersistentEntityIdentityResolver` sur SQLite) et ADR-0176
  restent vrais.
- Budget : une ligne M19 pour la première publication, déclarée avant la correction.
- Ordre : le cas d'usage composé est livré par le changement archivé
  `2026-12-30-publish-a-composed-snapshot-through-an-application-use-case` ; ce changement le branche.

## Questions ouvertes

Aucune.
