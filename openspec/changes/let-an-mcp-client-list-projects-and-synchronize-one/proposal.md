# Proposition : laisser un client MCP lister les projets et en synchroniser un

## Why

Un assistant branché par `morpheus mcp --stdio` ne peut pas commencer seul. Tous les outils de lecture exigent un
`projectId`, et aucun outil ne liste les projets : `contracts/public-surfaces.tsv` porte `EXPLICITLY_NOT_EXPOSED` dans la
colonne MCP de `project.list`, avec la note « no MCP tool lists them today ». Il ne peut pas non plus rafraîchir ce qu'il
lit : `project.sync` porte le même sentinelle. Relevé du 25 décembre 2026 sur le jar 1.2.4 : `tools/list` rend 58 outils,
dont aucun ne nomme un projet ni ne publie un snapshot ; `get_sync_status` dit qu'un projet est périmé sans offrir d'y
remédier. L'utilisateur doit copier un UUID à la main et repasser par la CLI à chaque modification de spec. Le README
présente pourtant MCP comme la surface des assistants.

## What Changes

- Ajout de l'outil MCP `list_projects` (lecture) : projets enregistrés, avec la forme publique déjà servie par
  `projects list` et `GET /api/v1/projects`.
- Ajout de l'outil MCP `sync_project` (écriture) : publie un snapshot du projet nommé, par le cas d'usage
  `ProjectSynchronization` du changement `synchronize-a-project-through-one-application-use-case`.
- `contracts/public-surfaces.tsv` : la colonne MCP de `project.list` et `project.sync` nomme ces outils.
- Le serveur MCP reçoit du câblage le catalogue des providers empaquetés ; il n'en construit aucun.

## Type et parties touchées

Type : fonctionnel. Parties : Serveur MCP ; CLI et câblage ; Ingestion et publication (appelée, non modifiée) ;
Gates et preuves.

## Capabilities

### New Capabilities
- `mcp-project-bootstrap` : ce qu'un client MCP peut découvrir et rafraîchir sans autre surface, et ce qui lui reste
  refusé.

### Modified Capabilities

Aucune : `public-surface-convergence` et `mcp-tool-failure-contract` s'appliquent aux deux outils sans changer de texte.

## Périmètre et exclusions

**Inclus :** `list_projects`, `sync_project`, leurs lignes de manifeste, la documentation MCP.

**Exclus :**
- `projects add` par MCP : le modèle choisirait un chemin arbitraire du poste à faire lire. L'enregistrement reste un
  geste humain (CLI) ou d'un client HTTP autorisé. Le sentinelle de `project.register` reste en place.
- `quality.report` et `change.analysis` par MCP : leur assemblage vit encore dans les adaptateurs (`MorpheusQualityCli`,
  `MorpheusChangeCli`) ; les exposer demande d'abord le même déplacement que pour la synchronisation. À traiter ensuite.
- `composition sync`.
- Les descriptions et annotations des outils : changement `describe-the-mcp-catalogue-to-its-client`.

## Acteurs et surfaces concernés

Client MCP (assistant de code) ; utilisateur qui l'a branché. Surfaces voisines : CLI et HTTP exposent déjà les deux
capacités ; ce changement supprime l'écart, il n'en crée pas.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Aucun outil MCP ne liste les projets ni ne synchronise | existant vérifié | `contracts/public-surfaces.tsv`, lignes `project.list` et `project.sync` ; `tools/list` du jar 1.2.4, 25/12/2026 |
| La forme publique d'un projet existe sur deux surfaces | existant vérifié | `MorpheusProjectCli` (`ProjectView`), `GET /api/v1/projects` |
| Un échec d'outil est un résultat d'outil | exigence | `mcp-tool-failure-contract` › Tool failures are tool results |
| DATA-0144 cite le sentinelle MCP de `project.sync` parmi ses moyens de contrôle | existant vérifié | `docs/architecture/adr/DATA-0144-…`, section Automated Enforcement |
| `sync_project` n'exige pas d'argument de confirmation | proposition à valider | ce changement, question ouverte |
| L'enregistrement d'un projet reste hors MCP | décision | SEC-0157 : contenu de workspace non fiable, chemin non choisi par le modèle |

## Impact

- `morpheus-mcp` (nouvelle classe de capacité, `MorpheusMcpServer#toolSpecifications`), `morpheus-cli` (câblage du
  lancement MCP), `contracts/public-surfaces.tsv`, `docs/developer/MCP.md`, `docs/user/MCP_CLIENTS.md`.
- Tests touchés : `PublicSurfaceManifestCoversEveryServedToolTest`, `ServedToolsAreClaimedOnceTest`, le test de
  `mcp-tool-failure-contract` qui parcourt tous les outils servis.
- **ADR** : DATA-0144 nomme le sentinelle MCP de `project.sync` comme moyen de contrôle. Le lever sans y toucher rendrait
  l'ADR faux. ADR à proposer : un ADR consolidé qui remplace DATA-0144 sur ce point (jamais un amendement).
- Dépend de `synchronize-a-project-through-one-application-use-case`.

## Questions ouvertes

- **Confirmation** (mainteneur) : `sync_project` doit-il exiger un argument explicite, comme les mutations de cycle de vie
  exigent `--confirm` en CLI ? Proposé : non, la publication est atomique et laisse l'ancien snapshot consultable.
- **Durée** (mainteneur) : une synchronisation complète du dépôt MORPHEUS a pris 13 s (973 sources, jar 1.2.4,
  25/12/2026). Faut-il une borne de durée propre à cet outil, et laquelle ? Aucun seuil n'est proposé ici.
