# policy-findings-metric Specification

## Purpose

Définir quels constats du rapport qualité la métrique `FINDINGS` d'une règle de politique compte, pour qu'un constat qui
informe ne bloque personne. Page durable : `/docs/developer/specifications/policy-findings-metric.md`.

## Requirements

### Requirement: La métrique FINDINGS ne compte que les avertissements et les erreurs

La valeur observée de la métrique `FINDINGS` d'une règle `QUALITY_THRESHOLD` DOIT (MUST) être le nombre de constats du
rapport qualité dont la gravité est `WARNING` ou plus. Un constat `INFO` NE DOIT PAS (MUST NOT) y compter, quel que soit son
code, et DOIT rester dans le rapport qualité et dans son total.

#### Scenario: Le seul constat est une information
- **GIVEN** un snapshot `ACTIVE` dont le rapport qualité porte un seul constat, de gravité `INFO`
- **WHEN** une règle `FINDINGS LTE 0` est évaluée
- **THEN** la règle passe et sa valeur observée est 0
- **AND** le total des constats du rapport reste 1

#### Scenario: Un avertissement compte
- **GIVEN** un snapshot `ACTIVE` dont le rapport porte deux constats `WARNING` et un constat `INFO`
- **WHEN** une règle sur `FINDINGS` est évaluée
- **THEN** la valeur observée est 2, et une règle `FINDINGS LTE 0` échoue

#### Scenario: Aucun constat
- **GIVEN** un snapshot `ACTIVE` dont le rapport ne porte aucun constat
- **WHEN** une règle `FINDINGS EQ 0` est évaluée
- **THEN** la règle passe et sa valeur observée est 0, une mesure et non une inconnue
