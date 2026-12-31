# Proposition : classer une seule fois les refus nommés d'une synchronisation

## Why

Un refus que l'application nomme est énuméré par chaque transport, et les listes ont divergé (AUD-ARC-38). La CLI liste six types
dans `CliCommandRun#isNamedApplicationRefusal`, MCP quatre dans `MorpheusProjectMcpTools#synchronize`, HTTP un seul dans
`MorpheusProjectSyncApiService#sync`. Une validation de snapshot en échec pendant `POST /projects/{projectId}/sync` répond donc 500
`INTERNAL_ERROR`, là où la CLI sort en 4 et où `sync_project` rend un refus lisible. Une collision d'identité et une continuité
non établie auraient la même réponse ; aucun provider embarqué ne demande une continuité, donc ne les provoque. ADR-0194 annonce pourtant les mêmes préconditions sur les trois surfaces, et chaque refus
ajouté demande de penser à trois listes.

## What Changes

- Les refus d'état nommés de l'application étendent `IllegalStateException`, famille que chaque transport classe déjà. Sont
  concernés `SyncStateConflictException`, `IdentityCollisionException`, `IdentityContinuityException`,
  `SnapshotValidationException`, `PublishedHistoryException` et `PolicyConflictException`.
- **BREAKING (HTTP)** : les trois refus omis répondent 409 `STATE_CONFLICT` avec leur texte filtré, au lieu de 500.
- L'événement `SNAPSHOT_PUBLISH_FAILED` porte le type de la cause (`causeType`), jamais son message : une validation en échec n'étant
  plus comptée comme erreur interne, un défaut qu'elle emballe reste visible dans le journal.
- Les énumérations des trois transports disparaissent ; aucun code CLI ni texte MCP de `sync_project` ne change.
- Une règle d'architecture refuse un refus applicatif hors des familles que les transports classent.

## Type et parties touchées

Type : architectural, avec un changement de statut HTTP.
Parties : Ingestion et publication ; Socle applicatif ; CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `project-synchronization` : exigence ajoutée, un refus nommé d'une synchronisation est un refus d'état sur chaque surface.
- `http-failure-status-mapping` : exigence ajoutée, un refus que l'application nomme appartient à une famille déjà classée.

## Périmètre et exclusions

**Inclus :** les exceptions publiques de `morpheus-application` et leur classement par les trois transports.

**Exclus :**
- le contenu des messages et leur filtre de frontière, inchangés ;
- `IncompleteSourceScanException` et `IncompleteProjectReadException` : déjà classées, et rendues avec leur détail propre ;
- la correspondance propre `REVISION_CONFLICT` des routes de politique, qui reste examinée avant la famille commune ;
- le refus d'un `sync` qui remplacerait un snapshot composé : `publish-a-composed-snapshot-through-an-application-use-case`, dont le
  refus suit la règle posée ici.

## Acteurs et surfaces concernés

Client HTTP local, client distant de rôle WRITE, agent MCP.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| HTTP n'intercepte que deux refus de synchronisation | existant vérifié | `MorpheusProjectSyncApiService#sync` |
| Les trois autres tombent dans la branche 500 | existant vérifié (lecture) | `MorpheusHttpFailureResponses#answer` ; exceptions filles directes de `RuntimeException` |
| Mêmes préconditions en CLI, HTTP et MCP | exigence | ADR-0194, « Reçus de la CLI et de MCP » |
| `IdentityCollisionException` et `IdentityContinuityException` ne naissent que d'une demande de continuité, que ne fait aucun provider embarqué | existant vérifié | `PersistentEntityIdentityResolver#continueIdentity`, sans appelant de production |
| `analyze_change` ne lève ni l'une ni l'autre | existant vérifié | `ReadOnlyEntityIdentityResolver` |
| Rattacher les refus à `IllegalStateException` plutôt que créer un super-type | proposition | `design.md`, D1 |

## Impact

- `morpheus-application` (six exceptions), `morpheus-cli`, `morpheus-api`, `morpheus-mcp`, `morpheus-architecture-tests`.
- Contrats : aucun ; 409 est déjà déclaré pour `POST /projects/{projectId}/sync`.
- Documentation : pages durables `project-synchronization` et `http-failure-status-mapping`, `docs/developer/API.md`, notes de version.
- ADR : ADR-0186 et ADR-0194 appliqués, aucun à proposer.
- Archivage : `answer-an-absent-project-or-change-the-same-way-everywhere` modifie une autre exigence de
  `http-failure-status-mapping`, et le lot synchronisation d'autres exigences de `project-synchronization` ; ce change n'ajoute que
  des exigences, l'ordre d'archivage est libre.

## Questions ouvertes

Aucune.
