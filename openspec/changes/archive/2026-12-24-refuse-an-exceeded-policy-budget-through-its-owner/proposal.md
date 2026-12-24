# Proposition : refuser un budget de politique dépassé par son seul propriétaire (réserve d'AUD-QUA-33)

## Why

`PolicyBudgets` décide si une portée a encore de la place pour une activation ou une surcharge, et les stores l'appellent.
`PolicyPackService` recopie pourtant les deux comparaisons et les deux textes de refus. Une borne ou un texte changé d'un
seul côté donnerait deux réponses au même dépassement. La revérification du 19/12/2026 garde ce doublon comme réserve
d'AUD-QUA-33 (docs/project/audits/2026-11-17/reverification-2026-12-19.md).

## What Changes

- `PolicyPackService.activate` et la pose d'une surcharge appellent `PolicyBudgets.requireRoomForActivation` et
  `PolicyBudgets.requireRoomForOverride`.
- Les bornes, les types d'exception et les textes ne changent pas.

## Capabilities

### New Capabilities

### Modified Capabilities

Aucune : le refus rendu est le même.

## Périmètre et exclusions

**Inclus :** les deux sites de `PolicyPackService` et leurs tests.

**Exclus :** les bornes elles-mêmes, les stores, les autres réserves de l'audit.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Les deux textes sont identiques des deux côtés | existant vérifié | lecture de `PolicyPackService` et de `PolicyBudgets`, 24/12/2026 |

## Impact

- `morpheus-application`, paquet `policy` : une classe et ses tests.

## Questions ouvertes

Aucune.
