# Proposition : résoudre une seule fois le répertoire d'un projet enregistré

## Why

Trois transports traduisent chacun la racine enregistrée d'un projet en répertoire à lire (AUD-ARC-40) :
`ProjectWorkspace#of` (CLI), `MorpheusProjectSyncApiService#projectWorkspace` (HTTP) et `McpProjectWorkspace#of` (MCP). Ils ont
divergé : quand le répertoire a disparu, la CLI sort en 2 (`USAGE`) alors que l'appel est bien formé, HTTP répond 409 et MCP un
refus nommé. `composition sync` est une quatrième copie, qui ne contrôle ni le schéma de la racine ni l'existence du répertoire :
elle conclut « no supported real provider detected ». Une route HTTP d'analyse de changement
(`serve-change-analysis-over-http`) en écrirait une cinquième.

## What Changes

- Ajout, dans `morpheus-application`, d'un résolveur unique du répertoire d'un projet enregistré, avec un refus d'état nommé.
- **BREAKING (CLI)** : `sync` et `analyze-change` sortent en 4 (`STATE_ERROR`) au lieu de 2 quand le répertoire enregistré a
  disparu. `projects add --workspace <chemin inexistant>` garde 2 : l'appelant a fourni ce chemin.
- `composition sync` refuse une racine non locale et un répertoire disparu avec le même refus ; son code reste 4.
- **BREAKING (HTTP distant)** : `POST /api/v1/projects/{projectId}/sync` répond 409 au lieu de 400 quand le répertoire a disparu
  sous un serveur qui impose des racines autorisées.
- Le chemin n'est dit qu'à un appelant de la CLI ; HTTP et MCP nomment le projet.
- Une règle d'architecture refuse qu'une classe de transport lise la racine d'un projet, hors liste nommée.

## Type et parties touchées

Type : architectural, avec un changement de comportement borné.
Parties : Ingestion et publication ; CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities
- `registered-workspace-resolution` : qui traduit la racine d'un projet enregistré en répertoire à lire, ce que chaque surface
  répond quand elle ne le peut pas, et ce qu'elle dit du chemin.

### Modified Capabilities

Aucune exigence existante ne change.

## Périmètre et exclusions

**Inclus :** `sync`, `analyze-change`, `composition sync` ; `POST /projects/{projectId}/sync` ; `sync_project`, `analyze_change`.

**Exclus :**
- le chemin donné par l'appelant à l'enregistrement (`projects add`, `POST /projects`) ;
- la politique des racines autorisées (`AllowedWorkspaceRoots`), propre au serveur distant : elle reste dans l'adaptateur HTTP ;
- le déplacement de `composition sync` dans un cas d'usage : `publish-a-composed-snapshot-through-an-application-use-case`, qui
  reçoit le répertoire déjà résolu ;
- l'observation de `WRITE_CHANGE` (`RegisteredProjectWriteCapabilityResolver`), qui rend un refus de capacité et non une erreur.

## Acteurs et surfaces concernés

Utilisateur de la CLI, scripts, client HTTP local ou distant de rôle WRITE, agent MCP.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| La résolution existe en trois copies et une copie partielle | existant vérifié | `ProjectWorkspace#of`, `MorpheusProjectSyncApiService#projectWorkspace`, `McpProjectWorkspace#of`, `MorpheusCompositionCli#sync` |
| Un répertoire disparu sort en 2 par la CLI | existant vérifié | `ProjectWorkspace#existingDirectory`, `CliFailure.usage` |
| Sous des racines autorisées, HTTP répond 400 dans ce cas | existant vérifié (lecture) | `AllowedWorkspaceRoots#requireAllowedDirectory` lève `IllegalArgumentException` avant le contrôle d'existence |
| `2` est réservé à un appel mal formé | exigence | ADR-0186, point 5 ; `docs/user/CLI.md` §19 |
| La racine est le chemin enregistré, sans découverte | exigence | ADR-0174 |
| Un refus d'état unique, sans chemin hors de la CLI | proposition | action d'AUD-ARC-40 |

## Impact

- `morpheus-application` (`provider`, `files`), `morpheus-cli`, `morpheus-mcp`, `morpheus-api`, `morpheus-architecture-tests`.
- Contrats : aucun ; 409 est déjà déclaré pour la route `sync`.
- Documentation : `docs/user/CLI.md`, notes de la version qui portera le changement, page durable
  `docs/developer/specifications/registered-workspace-resolution.md` (à créer).
- ADR : ADR-0150 et ADR-0174 appliqués, aucun à proposer.
- Ordre : après `answer-an-absent-project-or-change-the-same-way-everywhere` ; avant `serve-change-analysis-over-http` et
  `publish-a-composed-snapshot-through-an-application-use-case`, qui emploient le résolveur.

## Questions ouvertes

Aucune.
