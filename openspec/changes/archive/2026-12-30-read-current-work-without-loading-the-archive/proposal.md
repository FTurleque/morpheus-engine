# Proposition : lire le travail en cours sans charger l'archive

## Why

Deux lectures qui n'ont que faire des changements archivés les paient en entier (audit du 2026-12-27). Toute lecture courante du
snapshot les charge depuis SQLite puis les écarte en mémoire : 10 406 lignes lues pour 4 226 utiles sur ce dépôt (AUD-PRF-34).
`analyze-change` relit tous leurs fichiers alors qu'il refuse d'analyser un changement archivé : environ 300 ms contre 65 à 83
(AUD-PRF-35). Le coût est faible aujourd'hui, mais il suit une archive qui ne décroît jamais.

## What Changes

- Le store SQLite écarte l'archive dans ses requêtes ; le résultat est, élément par élément, celui d'aujourd'hui.
- Les vues compactes ne lisent que les preuves que leur réponse cite.
- Une lecture de workspace peut demander à se passer de l'archive ; l'analyse d'un changement le demande, la publication non.
- Une archive mal formée ou très grande ne fait plus échouer l'analyse d'un changement en cours.

## Type et parties touchées

Type : fonctionnel (coût), avec un contrat de lecture étendu.
Parties : Providers et plugins ; Ingestion et publication ; Requêtes et analyse ; Persistance ; Gates et preuves.

## Capabilities

### New Capabilities

- `current-workspace-read` : ce qu'une lecture de workspace sans archive lit, rend et ignore.

### Modified Capabilities

- `snapshot-content-read-cost` : ADDED deux exigences, sur les lignes lues par une lecture courante et par les preuves d'une vue
  compacte. Les exigences existantes ne changent pas.

## Périmètre et exclusions

**Inclus :** `findUnarchivedContent` en SQLite, `CompactQueryViewService`, `WorkspaceChangeAnalysis`, le lecteur OpenSpec, le
contrat `ProviderReadRequest`.

**Exclus :**
- La lecture complète pour un changement désigné, archivé ou non (`BusinessContentQueryService`, `ChangeContextQueryService`).
- Le budget de l'archive à la publication : `give-the-archive-its-own-ingestion-budget`.
- Alléger les contrôles de chemin de `SafeWorkspaceFileResolver` : exigés par SEC-0157.
- La place prise en base par l'archive (AUD-PRF-36, sans action).

## Acteurs et surfaces concernés

Utilisateur de la CLI (`analyze-change`), client MCP (`analyze_change`, lectures courantes), client HTTP (lectures courantes),
auteur de plugin (requête de lecture étendue). Aucune réponse ne change de forme.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| La lecture sans archive charge tout puis filtre | existant vérifié | `SnapshotBusinessContentStore#findUnarchivedContent`, non redéfinie en SQLite |
| Les vues compactes chargent tout le contenu pour leurs preuves | existant vérifié | `CompactQueryViewService#collector` |
| L'analyse lit l'archive et la traite comme inconnue | existant vérifié | `WorkspaceChangeAnalysis`, `ProposedChangeSet#from` |
| Le provider lit l'archive dès qu'une catégorie de changement est demandée | existant vérifié | `OpenSpecSpecificationContentReader#readAvailableGroups` |
| Durées et décomptes de lignes | existant vérifié (audit) | AUD-PRF-34 et 35 |
| Une option de la requête, archive comprise par défaut | [PROPOSITION] | `design.md`, D2 |

## Impact

- Modules : `morpheus-application`, `morpheus-provider-openspec`, `morpheus-store-sqlite`, `morpheus-store-memory`,
  `morpheus-provider-testkit`, `morpheus-architecture-tests`.
- Contrats publics : aucun changement de manifeste ni d'OpenAPI. SDK : `ProviderReadRequest` gagne une donnée ; son constructeur
  actuel et ses accesseurs restent, mais ce n'est plus un record. Un plugin de la 1.2.5 déclare l'API 1 : la 1.2.6 le refuse déjà, et il se
  reconstruit contre l'API 2, qui couvre aussi ce changement.
- Persistance : aucun schéma ne change, aucune migration.
- ADR : aucun. BE-0028 et ADR-0192 restent vrais ; `docs/developer/PROVIDER_SDK.md` documente l'option.
- Ordre : après `give-the-archive-its-own-ingestion-budget`, qui réécrit la même lecture d'archive.
  `say-that-a-named-change-is-archived` doit reconnaître un changement archivé dans le snapshot `ACTIVE`, puisque l'analyse ne lit
  plus l'archive du workspace. `see-method-references-in-snapshot-reader-rules` touche la même règle d'architecture.

## Questions ouvertes

Aucune.
