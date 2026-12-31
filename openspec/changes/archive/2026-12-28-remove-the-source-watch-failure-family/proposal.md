# Proposition : retirer la famille d'échecs `source-watch`

## Why

`docs/developer/OPERABILITY.md` décrit à l'exploitant le compteur `failure.suppressed.source-watch` : un changement sous une racine
surveillée n'a pas pu devenir un signal. Aucun code ne l'incrémente (AUD-DOC-12). La surveillance a été retirée du produit et ADR-0175
l'écarte ; la constante `SuppressedFailureFamily.SOURCE_WATCH` et la ligne de la page sont restées. L'exploitant croit qu'une
surveillance de fichiers existe et attend un compteur qui ne bougera jamais.

Aucun contrôle ne l'a vu : la règle du code mort regarde les types et les méthodes, pas les constantes d'une énumération.

## What Changes

- La constante `SOURCE_WATCH`, sa Javadoc et la ligne d'`OPERABILITY.md` sont retirées ; la question ouverte de la page de spécification est
  close.
- Une famille déclarée doit avoir un émetteur dans le code de production et une ligne dans la page d'exploitation : le build le vérifie, et
  refuse aussi une ligne sans famille.

## Type et parties touchées

Type : bug (documentation et code mort).
Parties : Socle applicatif ; Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `suppressed-failure-trace` : une exigence ajoutée, « Toute famille déclarée a un émetteur et une ligne d'exploitation ».

## Périmètre et exclusions

**Inclus :** l'énumération, la page d'exploitation, la page de spécification, une règle d'architecture.

**Exclus :** les autres familles, toutes émises ; les notes de la version 1.2.1, relevé daté qui cite ce compteur ; toute nouvelle
surveillance des sources.

## Acteurs et surfaces concernés

L'exploitant qui lit les métriques. `GET /api/v1/metrics` ne servait jamais ce compteur : une famille y paraît après son premier
échec. Aucune réponse ne change.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Aucune source ne nomme `SOURCE_WATCH` hors de sa déclaration | existant vérifié | recherche dans toutes les sources Java, 2026-12-27 |
| Les autres familles ont chacune un émetteur | existant vérifié | même recherche, sources principales |
| La surveillance est écartée | décision | ADR-0175 |
| Les noms de compteurs ne sont pas un contrat OpenAPI | existant vérifié | `docs/developer/OPERABILITY.md`, « Échecs écartés » |
| Retirer plutôt que compter de nouveau | proposition | il n'y a plus d'échec à compter |

## Impact

- `morpheus-application` : une constante retirée. `morpheus-architecture-tests` : un test.
- Aucune donnée, aucun contrat, aucune migration. ADR-0175 et ADR-0146 inchangés ; aucun ADR nouveau.

## Questions ouvertes

Aucune.
