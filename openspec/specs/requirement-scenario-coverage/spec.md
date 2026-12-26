# requirement-scenario-coverage Specification

## Purpose

Définir ce que le rapport qualité dit du lien entre les exigences et les scénarios d'un snapshot, et ce qu'il s'interdit
d'en déduire. Page durable : `/docs/developer/specifications/requirement-scenario-coverage.md`.

## Requirements

### Requirement: Une exigence courante sans scénario est un constat du rapport qualité

Quand un snapshot porte au moins un scénario, son rapport qualité DOIT (MUST) porter un constat de code
`REQUIREMENT_WITHOUT_SCENARIO` pour chaque exigence courante qu'aucun scénario du même snapshot ne référence, dans un ordre
déclaré. Le constat DOIT nommer l'exigence. Il NE
DOIT PAS (MUST NOT) être émis pour une exigence qu'au moins un scénario référence.

#### Scenario: Une exigence sans scénario parmi trois
- **GIVEN** un snapshot de trois exigences courantes, dont une sans scénario
- **WHEN** le rapport qualité est demandé
- **THEN** il porte un seul constat `REQUIREMENT_WITHOUT_SCENARIO`, qui nomme cette exigence
- **AND** le même constat est rendu par `quality --json` et par la route de diagnostics

#### Scenario: Toutes les exigences ont un scénario
- **GIVEN** un snapshot où chaque exigence est référencée par un scénario
- **WHEN** le rapport qualité est demandé
- **THEN** il ne porte aucun constat de ce code

#### Scenario: Scénario d'un autre snapshot
- **GIVEN** une exigence référencée par un scénario d'un snapshot retiré seulement, et un snapshot `ACTIVE` qui porte d'autres scénarios
- **WHEN** le rapport du snapshot `ACTIVE` est demandé
- **THEN** le constat est émis pour cette exigence

### Requirement: La couverture par les scénarios est mesurée ou dite non mesurée

Les métriques du rapport DOIVENT (MUST) porter la part des exigences courantes référencées par au moins un scénario, avec
un statut. Quand le snapshot n'a aucune exigence, ou ne porte aucun scénario, le statut DOIT dire que la mesure n'existe pas, et aucun nombre NE DOIT (MUST NOT) être affiché comme un ratio.

#### Scenario: Mesure sur un snapshot OpenSpec
- **GIVEN** un snapshot de quatre exigences dont trois ont un scénario
- **WHEN** le rapport est demandé
- **THEN** la couverture par les scénarios est mesurée et vaut trois quarts

#### Scenario: Aucune exigence
- **GIVEN** un snapshot sans exigence
- **WHEN** le rapport est demandé
- **THEN** le statut dit une population vide et aucun ratio n'est imprimé

#### Scenario: Aucun scénario observé
- **GIVEN** un snapshot qui a des exigences et aucun scénario, que le provider ne les lise pas ou que la source n'en ait pas
- **WHEN** le rapport est demandé
- **THEN** le statut dit qu'aucun scénario n'est observé, et aucun constat `REQUIREMENT_WITHOUT_SCENARIO` n'est émis

### Requirement: Un scénario n'est jamais compté comme critère d'acceptation

La présence ou l'absence de scénarios NE DOIT PAS (MUST NOT) changer le statut de couverture d'acceptation ni créer, lever
ou modifier un constat portant sur les critères d'acceptation. Le rapport DOIT (MUST) garder les deux mesures distinctes.

#### Scenario: Scénarios présents, aucun critère
- **GIVEN** un snapshot où chaque exigence a un scénario et où aucun critère d'acceptation n'est publié
- **WHEN** le rapport est demandé
- **THEN** la couverture d'acceptation reste `NO_CRITERIA`
- **AND** la couverture par les scénarios est complète
