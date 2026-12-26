# Proposition : servir le rapport qualité et l'analyse d'un changement aux clients MCP

## Why

Deux lectures parmi les plus utiles à un assistant lui sont fermées. `contracts/public-surfaces.tsv` porte
`EXPLICITLY_NOT_EXPOSED` dans la colonne MCP de `quality.report` (« CLI-only today ») et de `change.analysis` (« CLI-only
today »), et `change.analysis` n'a pas non plus de route HTTP. La cause est la même que pour la synchronisation : leur
assemblage vit dans les adaptateurs. `QualityReportService` est construit avec ses cinq services à trois endroits
(`MorpheusQualityCli`, `MorpheusDiagnosticsApiService`, `PolicyRuntimeServices`), et l'analyse d'un changement enchaîne
dans `MorpheusChangeCli#analyzeChange` la lecture du workspace par le provider, `ProposedChangeSet#from` et
`ChangeAnalysisService`. Les exposer en l'état ferait une copie de plus de chacun.

## What Changes

- Le rapport qualité est assemblé par un seul point de `morpheus-application` ; les trois assembleurs actuels l'appellent.
- L'analyse d'un changement devient un cas d'usage de `morpheus-application` (lecture du projet, jeu de changements
  proposé, analyse), appelé par la CLI.
- Ajout des outils MCP `get_quality_report` et `analyze_change`, tous deux en lecture.
- `contracts/public-surfaces.tsv` : colonnes MCP de `quality.report` et `change.analysis` renseignées.

## Type et parties touchées

Type : fonctionnel et architectural. Parties : Requêtes et analyse ; Serveur MCP ; CLI et câblage ; API HTTP locale et
distante ; Gouvernance et portefeuille (appelant du rapport) ; Gates et preuves.

## Capabilities

### New Capabilities
- `mcp-quality-and-analysis` : ce qu'un client MCP peut lire de la qualité d'un snapshot et de l'impact d'un changement.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** les deux déplacements vers l'application, les deux outils, le manifeste.

**Exclus :**
- Une route HTTP pour `change.analysis` : son sentinelle HTTP reste ; à décider à part.
- `constraint.evaluate` et `composition.sync`, également hors MCP.
- Le contenu du rapport et de l'analyse : inchangés.

## Acteurs et surfaces concernés

Client MCP ; utilisateur de la CLI (sorties inchangées).

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Les deux capacités sont hors MCP | existant vérifié | `contracts/public-surfaces.tsv`, lignes `quality.report` et `change.analysis` |
| Le rapport est assemblé à trois endroits | existant vérifié | recherche de `new QualityReportService` |
| L'analyse lit le workspace par le provider enregistré | existant vérifié | `MorpheusChangeCli#analyzeChange` |
| L'analyse ne promeut ni n'active le contenu proposé | exigence | `docs/user/QUICKSTART.md`, §8 ; note du manifeste |
| `analyze_change` est une lecture bien qu'il lise le workspace | décision | il ne persiste rien ; même intention `READ` que la ligne du manifeste |

## Impact

- `morpheus-application` (paquets `quality`, `analysis`), `morpheus-cli`, `morpheus-api`, `morpheus-mcp`,
  `contracts/public-surfaces.tsv`, `docs/developer/MCP.md`, `docs/developer/CHANGE_ANALYSIS.md`.
- Dépend de `let-an-mcp-client-list-projects-and-synchronize-one` pour la remise du catalogue de providers au serveur MCP.
- ADR : non concerné ; ADR-0187 (« Lire n'écrit jamais ») et ADR-0179 imposent que l'analyse ne persiste aucune liaison
  d'identité.

## Questions ouvertes

Aucune : les réponses sont dans `design.md`, rubrique Questions ouvertes.
