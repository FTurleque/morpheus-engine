# Proposition : résoudre chaque source que cite un ADR en vigueur (réserve d'AUD-ARC-33)

## Why

Quatre ADR acceptés ont décrit des classes et des tests disparus sans qu'aucun contrôle le voie :
`RepositoryDocumentationCoherenceTest` ne résout que les liens Markdown, alors qu'un ADR cite ses preuves en spans de code.
`archgate review-context` remet ces textes aux agents, qui peuvent chercher un test inexistant ou recréer du code retiré.

Le registre est juste aujourd'hui parce qu'il vient d'être réécrit en entier ; rien ne le garde juste au prochain
renommage. C'est la seconde moitié de l'action d'`AUD-ARC-33` (docs/project/audits/2026-11-17/findings.md), relevée ouverte le 23/12/2026.

## What Changes

- Un nouveau contrôle de cohérence échoue quand un ADR du registre cite en span de code un chemin du dépôt ou un test qui
  n'existe pas, et nomme l'ADR, la ligne et la citation.
- Les mentions qui ne désignent pas un fichier du dépôt sont listées une à une, avec leur raison.

## Capabilities

### New Capabilities
- `decision-record-source-citations` : ce qu'un ADR en vigueur cite du dépôt existe dans le dépôt.

### Modified Capabilities

## Périmètre et exclusions

**Inclus :** les ADR de `docs/architecture/adr/`, leurs chemins de fichiers et leurs noms de tests, méthode comprise.

**Exclus :**
- l'archive `docs/project/history/adr/`, qui ne fait plus autorité ;
- les relevés datés de `docs/project/`, cités à leur date ;
- les noms de classes de production sans chemin, que la prose emploie aussi pour une option écartée.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Aucun contrôle ne résout ces citations | existant vérifié | `AdrIndexCoherenceTest`, `AdrBriefingBudgetTest`, `RepositoryDocumentationCoherenceTest` |
| Les citations du registre se résolvent, hors quelques mentions légitimes | mesuré le 23/12/2026 sur `b2f32d14` | script de préparation, à rejouer par le test |
| Le contrôle échoue sur une citation morte | exigence | delta `decision-record-source-citations` |

## Impact

- `morpheus-architecture-tests` : une classe `@CoherenceCheck` ajoutée (à justifier dans la PR).
- Documentation : page durable et index de `docs/developer/specifications/`, section « Contrôles » de `.claude/rules/adr.md`.
- Aucun ADR nouveau : le contrôle tient une règle déjà écrite (`.claude/rules/adr.md`).

## Questions ouvertes

Aucune.
