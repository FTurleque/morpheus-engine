# Proposition : ignorer un exemple d'exigence clôturé hors d'une section de delta (AUD-QUA-41)

## Why

Un delta OpenSpec peut montrer `### Requirement:` en exemple dans un bloc de code. Sous une section de delta, le lecteur
l'ignore. Hors d'une telle section, en préambule ou sous `## Notes`, `OpenSpecRequirementDeltaReader` le compte comme une
exigence écartée : le contrôle « hors de toute section » précède le saut des lignes clôturées. La catégorie devient
`PARTIAL` et un diagnostic nomme une exigence qui n'existe pas.

Aucun delta fantôme n'est publié, mais un opérateur ou un gate qui lit `PARTIAL` voit une fausse alerte. Constat
`AUD-QUA-41` (Faible), docs/project/audits/2026-11-17/findings.md.

## What Changes

- Un titre d'exigence dans un bloc de code refermé est ignoré, qu'une section de delta soit ouverte ou non.
- Un titre situé après un bloc jamais refermé reste compté et nommé, comme aujourd'hui.

## Capabilities

### New Capabilities

### Modified Capabilities
- `openspec-provider-reading` : une exigence ajoutée, un exemple clôturé n'est jamais signalé comme exigence écartée.

## Périmètre et exclusions

**Inclus :** le lecteur de deltas, ses tests, la page de la capacité.

**Exclus :** le lecteur de spécifications courantes, déjà juste ; le diagnostic `UNRECOGNIZED_SECTION` de `## Notes`, qui reste.

## Acteurs et surfaces concernés

L'auteur d'un changement qui documente le format, et tout client qui lit l'état de lecture d'un projet publié.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Le contrôle de section précède le saut des lignes clôturées | existant vérifié | `OpenSpecRequirementDeltaReader.normalizeDeltaFile` |
| Le statut passe à `PARTIAL` | existant vérifié | `OpenSpecSpecificationContentReader`, sur `skippedRequirements` |
| Un exemple clôturé n'est pas une exigence écartée | exigence | delta `openspec-provider-reading` |

## Impact

- `morpheus-provider-openspec` : `OpenSpecRequirementDeltaReader`.
- Documentation : `docs/developer/specifications/openspec-provider-reading.md`.
- Persistance, contrats publics, ADR : sans objet.

## Questions ouvertes

Aucune.
