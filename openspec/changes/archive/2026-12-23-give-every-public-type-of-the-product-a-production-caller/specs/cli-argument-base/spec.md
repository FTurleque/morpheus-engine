# Spec delta : cli-argument-base

## MODIFIED Requirements

### Requirement: Un échec qu'aucune commande ne prévoit sort avec le code d'erreur interne

Toute commande de la CLI DOIT (MUST) répondre à un échec qu'aucun de ses refus ne classe — ni usage, ni entité
absente, ni état, ni entrée-sortie — par le code de sortie `10` (`INTERNAL_ERROR`) et sa ligne d'erreur, quelle que
soit sa famille. Un échec qu'une commande classe comme refus d'état DOIT garder le code `4` (`STATE_ERROR`), refus nommés de
l'application compris. Les valeurs numériques des codes NE DOIVENT PAS (MUST NOT) changer.

#### Scenario: Un défaut interne sous une famille qui le rendait en 4

- **GIVEN** une base de connaissances valide et une commande `portfolio`, `policy` ou `query` dont l'exécution lève un
  `NullPointerException` qu'aucun refus de la commande ne classe
- **WHEN** la commande est appelée
- **THEN** la sortie d'erreur porte la ligne `MORPHEUS error [10]: <texte de l'échec>` et le code de sortie est `10`
- **AND** aucune écriture n'est persistée au-delà de ce que la commande avait déjà validé avant l'échec

#### Scenario: Le même défaut sur deux familles

- **GIVEN** le même échec imprévu levé sous `projects` et sous `portfolio`
- **WHEN** chacune des deux commandes est appelée
- **THEN** les deux sortent avec le code `10` et la même forme de ligne d'erreur

#### Scenario: Un refus d'état garde son code

- **GIVEN** un projet sans snapshot `ACTIVE`
- **WHEN** une commande de lecture de ces familles est appelée sur ce projet
- **THEN** elle sort avec le code `4` et la ligne d'erreur nomme l'absence de snapshot actif
- **AND** rien n'est persisté

#### Scenario: Un refus nommé de l'application garde le code 4

- **GIVEN** un pack de politique modifié entre sa lecture et son écriture
- **WHEN** `policy pack update` est appelée avec la révision périmée
- **THEN** la commande sort avec le code `4` et le refus n'est pas compté comme un défaut interne
- **AND** il en va de même des refus nommés `PolicyConflict`, `SyncStateConflict`, `PublishedHistory`,
  `IdentityCollision`, `IdentityContinuity` et `SnapshotValidation`, que l'API HTTP et le serveur MCP traitent déjà
  comme attendus

#### Scenario: Un défaut interne sous la sortie JSON

- **GIVEN** une invocation qui porte `--json`
- **WHEN** la commande échoue sur un échec imprévu
- **THEN** la sortie d'erreur porte un objet JSON dont `exitCode` vaut `10`, et le code de sortie est `10`
