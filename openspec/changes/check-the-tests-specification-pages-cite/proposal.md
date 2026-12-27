# Proposition : contrôler les tests que citent les pages de spécification

## Why

Les pages de `docs/developer/specifications/` donnent, pour chaque scénario, le test qui le prouve. Quatre de ces preuves
nomment une méthode qu'aucun test ne déclare (AUD-DOC-11) : la méthode a été renommée ou retirée, la page est restée. Quatre
tables de traçabilité disent encore « changement actif » pour un travail archivé le 26 décembre 2026. Le lecteur qui suit la
preuve ne trouve rien, et l'exigence paraît tenue sans l'être. Les citations des ADR sont contrôlées depuis
`decision-record-source-citations` ; celles des pages de spécification, bien plus nombreuses, ne le sont pas.

## What Changes

- Les quatre citations désignent la méthode qui porte aujourd'hui la preuve ; les quatre tables nomment leur changement.
- Le build refuse une page de spécification qui cite un test ou une méthode que le dépôt ne déclare pas.
- Le build refuse une table de traçabilité qui parle d'un changement sans le nommer, et un changement archivé dont le
  dossier n'existe pas.

## Type et parties touchées

Type : documentaire, avec un gate. Parties : Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `stated-fact-currency` : ajout des exigences « Un test cité par une page de spécification DOIT exister avec la méthode nommée » et « Une page de spécification DOIT nommer un changement qui existe ».

## Périmètre et exclusions

**Inclus :** les pages Markdown de `docs/developer/specifications/`, tests Java et Python cités compris.

**Exclus :**

- Les ADR, déjà tenus par `decision-record-source-citations`, dont aucune exigence ne change.
- Les chemins de fichiers écrits en code dans ces pages : beaucoup désignent un produit de build, absent d'un dépôt propre.
- La justesse de la preuve : le contrôle établit que le test existe, pas qu'il prouve le scénario.
- Les autres pages de `docs/developer/` et les relevés datés de `docs/project/`.

## Acteurs et surfaces concernés

Contributeur qui renomme un test ; agent ou relecteur qui suit une preuve. Aucune surface (CLI, MCP, HTTP local, HTTP distant) ne change.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Quatre méthodes citées n'existent pas | existant vérifié | pages `openspec-provider-reading.md` (deux), `provider-ingestion-budget.md`, `requirement-scenario-coverage.md` ; relevé du 27 décembre 2026 |
| Quatre tables disent « changement actif » sans nom | existant vérifié | `mcp-project-bootstrap.md`, `mcp-quality-and-analysis.md`, `project-synchronization.md`, `requirement-scenario-coverage.md` |
| Toutes les autres méthodes citées seules sont déclarées par un test du dépôt | existant vérifié | même relevé |
| Un changement actif se cite par son nom | exigence de rédaction | `docs/developer/specifications/README.md`, Conventions |
| Une méthode citée seule est cherchée dans tous les tests | proposition | `design.md`, D2 |

## Impact

Six pages de spécification, un test dans `morpheus-architecture-tests`, un lecteur partagé avec `AdrSourceCitationTest`. Renommer un test cité fera échouer le build tant que la page garde l'ancien nom. Aucune rupture, aucune migration, aucun ADR.

## Questions ouvertes

Aucune.
