# Proposition : synchroniser un projet par un seul cas d'usage applicatif

## Why

La synchronisation d'un projet (scanner les sources, planifier, lire par le provider, publier, clore le plan) est écrite
deux fois, dans deux adaptateurs : `MorpheusProjectCli#sync` (`morpheus-cli`) et `MorpheusProjectSyncApiService#sync`
(`morpheus-api`). Les deux copies ont déjà divergé : la CLI ne clôt pas le plan en échec quand le scan est incomplet, alors
que l'API appelle `IncrementalSyncService#fail` ; et le reçu d'une synchronisation sans changement affiche
`requirements=0 traceLinks=0` alors que le snapshot `ACTIVE` en porte (relevé du 25 décembre 2026 sur le dépôt MORPHEUS :
471 exigences publiées, puis `requirements=0` au second `sync`). `ProjectRegistration` montre la forme attendue : un cas
d'usage dans `morpheus-application`, appelé par les deux transports. Ce changement est le préalable de l'outil MCP de
synchronisation (`let-an-mcp-client-list-projects-and-synchronize-one`) : sans lui, MCP porterait une troisième copie.

## What Changes

- Ajout d'un cas d'usage de synchronisation dans `morpheus-application`, seul à enchaîner scan, plan, lecture, publication
  et clôture du plan.
- `MorpheusProjectCli` et `MorpheusProjectSyncApiService` l'appellent et ne gardent que la lecture des arguments et la
  mise en forme du reçu.
- Un scan incomplet clôt le plan en échec sur toutes les surfaces (aujourd'hui seulement en HTTP).
- **BREAKING (reçu CLI)** : le reçu d'une synchronisation qui ne publie rien porte les décomptes du snapshot `ACTIVE`
  au lieu de zéros ; `published=false` continue de dire que rien n'a été publié.
- Une règle d'architecture refuse qu'une classe de transport enchaîne elle-même les étapes.

## Type et parties touchées

Type : architectural, avec un changement de comportement borné (reçu, clôture du plan).
Parties : Ingestion et publication ; CLI et câblage ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities
- `project-synchronization` : qui exécute une synchronisation, ce que son reçu affirme et dans quel état elle laisse le
  plan après un refus.

### Modified Capabilities

Aucune exigence existante ne change : `project-ingestion-port` continue de régir la lecture et la publication, que le
cas d'usage appelle telles quelles.

## Périmètre et exclusions

**Inclus :** `sync` (CLI) et `POST /api/v1/projects/{projectId}/sync` (HTTP local et distant).

**Exclus :**
- `composition sync`, qui lit par tous les providers et publie un état de composition (`MorpheusCompositionCli`) : même
  défaut de forme, traité à part pour ne pas mêler deux reçus.
- L'outil MCP : changement `let-an-mcp-client-list-projects-and-synchronize-one`.
- Le sens de `mode` et l'absence d'exécuteur incrémental : fixés par DATA-0144, inchangés.
- L'écart de déclenchement entre surfaces (HTTP force toujours une reconstruction complète, la CLI s'en dispense quand rien
  n'a changé) : conservé, et rendu visible comme paramètre du cas d'usage.

## Acteurs et surfaces concernés

Utilisateur de la CLI ; client HTTP local ; client distant de rôle WRITE ; scripts qui lisent le reçu.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| La séquence de synchronisation existe en deux copies | existant vérifié | `MorpheusProjectCli#sync`, `MorpheusProjectSyncApiService#sync` |
| La CLI ne clôt pas le plan quand le scan est incomplet | existant vérifié | `MorpheusProjectCli#sync` lève `CliFailure.state` sans appeler `fail` ; l'API l'appelle |
| Le reçu sans changement porte des zéros | existant vérifié | `MorpheusProjectCli#sync`, construction de `SyncView` ; relevé du 25/12/2026 |
| Les deux surfaces rendent le même reçu sur une même base | existant vérifié | `SyncReceiptSaysWhatRanOnEverySurfaceTest` |
| Le reçu sans changement doit porter les décomptes du snapshot `ACTIVE` | proposition à valider | ce changement |
| Un seul cas d'usage dans `morpheus-application` | décision | même forme que `ProjectRegistration` |

## Impact

- `morpheus-application` (paquet `sync` ou `ingestion`), `morpheus-cli`, `morpheus-api`, `morpheus-architecture-tests`.
- Contrats : aucune ligne de `contracts/public-surfaces.tsv` ni d'OpenAPI ne change de forme ; les valeurs du reçu sans
  changement changent.
- Tests à relire : `MorpheusCliTest` (reçus), `SyncReceiptSaysWhatRanOnEverySurfaceTest`,
  `MorpheusApiProjectSyncIntegrationTest`, transcriptions de `CliCommandTranscriptTest`.
- ADR : DATA-0144 reste vrai (publication complète, sens de `mode`). Aucun ADR nouveau : le déplacement d'une séquence
  vers l'application applique l'hexagone, il ne le redéfinit pas.
- Documentation : page durable `docs/developer/specifications/project-synchronization.md`, arc42 §6.1, `docs/user/CLI.md`.

## Questions ouvertes

- **Reçu sans changement** (mainteneur, avant l'apply) : décomptes du snapshot `ACTIVE`, comme proposé, ou zéros conservés
  avec une ligne `unchanged=true` ajoutée ? La seconde voie ne rompt aucun script mais garde un `requirements=0` trompeur.
