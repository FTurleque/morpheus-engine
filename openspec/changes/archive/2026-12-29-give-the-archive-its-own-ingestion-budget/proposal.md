# Proposition : donner à l'archive OpenSpec son propre budget de lecture

## Why

Les changements archivés sont lus sur le même budget que les exigences courantes. La borne de 100 000 lignes est commune :
ce dépôt en occupe 60 137 (11 990 de spécifications, 48 147 pour 185 archives), et la synchronisation est refusée en bloc
dès 335 archives (AUD-PRF-33, audit du 2026-12-27). Au rythme relevé, ce refus tombe entre sept semaines et quatre mois : une
archive, qui ne fait que grandir, rend alors illisibles les exigences courantes. Le guide de la CLI conseille en outre
d'archiver pour repasser sous la borne, ce qui n'est plus vrai (AUD-DOC-13).

## What Changes

- Le provider OpenSpec lit l'archive sur une seconde session de budget, aux mêmes valeurs déclarées. Le contenu courant
  garde la première pour lui seul.
- Une borne atteinte par l'archive ne refuse plus la publication : les changements archivés les plus récents sont publiés,
  chacun en entier, et les autres sont laissés de côté et comptés.
- **Un historique tronqué se dit** : diagnostic dans le reçu, décompte enregistré avec le snapshot (migration SQLite), rendu
  par le reçu de `sync` même quand rien n'est publié, par la liste des changements archivés et par le refus d'un changement
  introuvable, en CLI, MCP et HTTP, et par l'état de composition.
- `ProviderSdk.API_VERSION` passe à 2 : `NormalizedProjectContent` gagne un composant. **BREAKING** pour un plugin provider, à
  reconstruire.
- Un avertissement est émis dès qu'une session de budget dépasse la moitié d'une borne.
- Le reçu de synchronisation, la page des changements archivés et l'état de composition gagnent un champ ; l'énumération
  des codes de diagnostic gagne une valeur. **BREAKING** pour un client HTTP qui valide ces réponses contre l'ancien schéma fermé.
- `docs/user/CLI.md` ne conseille plus d'archiver pour réduire la lecture.

## Type et parties touchées

Type : fonctionnel, avec un format persisté étendu.
Parties : Providers et plugins ; Ingestion et publication ; Requêtes et analyse ; Persistance ; CLI et câblage ; Serveur MCP ;
API HTTP locale et distante ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `provider-ingestion-budget` : MODIFIED « The default evidence budget is qualified on measured corpora » (un dépassement dû
  à l'archive n'est plus un refus) ; ADDED budget propre à l'archive et avertissement à mi-borne.
- `historical-change-reading` : MODIFIED « Un changement archivé est publié comme historique » (dans la limite du budget de
  l'archive) ; ADDED « Un historique laissé de côté est annoncé partout où il se lit ».

## Périmètre et exclusions

**Inclus :** la lecture OpenSpec, la publication, les deux stores, les trois surfaces, les guides et pages durables.

**Exclus :**
- Rendre les bornes réglables ou en changer les valeurs.
- Publier une archive **mal formée** : elle refuse toujours la publication (`historical-change-reading`, « Archive illisible »).
- Purger la base (AUD-PRF-36, sans action : ADR-0176).
- Ne plus lire l'archive pour les lectures courantes : `read-current-work-without-loading-the-archive`.
- Les providers Structured Markdown et synthétique, qui n'ont pas d'archive, hors avertissement à mi-borne.

## Acteurs et surfaces concernés

Utilisateur de la CLI (`sync`, `changes list --archived`, `changes get`) ; client MCP (`sync_project`, `list_changes`,
`get_change`) ; client HTTP local et client distant de rôle READ ou WRITE (`POST …/sync`, `GET …/changes?archived=true`).

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Archive et courant partagent une session de budget | existant vérifié | `OpenSpecSpecificationContentReader#readAvailableGroups` |
| Un dépassement met toutes les catégories en `FAILED` | existant vérifié | `OpenSpecSpecificationContentReader#read` |
| La publication ne demande pas la catégorie `ARCHIVES` | existant vérifié | `ProjectContentIngestion#PUBLISHED_CATEGORIES` |
| 60 137 lignes, refus dès 335 archives | existant vérifié (audit) | AUD-PRF-33, 2026-12-27 |
| L'archive a son propre budget ; son dépassement ne refuse pas le courant | [DÉCISION] mainteneur, 2026-12-27 | AUD-PRF-33 |
| Mêmes valeurs, plus récents d'abord, changement entier ou absent | [PROPOSITION] | `design.md`, D1 et D2 |
| Décompte enregistré avec le snapshot | [PROPOSITION] | `design.md`, D3 |

## Impact

- Modules : `morpheus-provider-openspec`, `morpheus-application`, `morpheus-store-sqlite`, `morpheus-store-memory`,
  `morpheus-cli`, `morpheus-mcp`, `morpheus-api`, `morpheus-architecture-tests`.
- Persistance : une migration additive ; elle ouvre la version de produit qui la portera et la déclaration de niveau de schéma
  de la dernière version publiée. Aucune donnée existante n'est réécrite.
- Contrats : `docs/developer/reference/openapi/morpheus-v1.yaml` ; notes de `project.sync` et `change.list` dans
  `contracts/public-surfaces.tsv`.
- Taille : ajouter un composant à `NormalizedProjectContent` et à `SnapshotBusinessContent` toucherait plus de quarante
  fichiers de test ; un constructeur secondaire évite cette diffusion (`design.md`, D3).
- ADR : aucun. Le choix est réversible sans perte et vit dans la spec ; DATA-0194, DATA-0176 et BE-0028 restent vrais.
- Coûteux à inverser : la colonne persistée et le champ public, une fois publiés.
- Ordre : à archiver **en premier** du lot. `attach-a-source-revision-only-to-a-published-snapshot` et
  `publish-a-composed-snapshot-through-an-application-use-case` étendent le même reçu ; `link-a-requirement-to-the-changes-that-wrote-it`,
  s'il lit des deltas archivés, les compte sur la session de l'archive.

## Questions ouvertes

Aucune.
