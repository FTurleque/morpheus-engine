# entity-identity-persistence Specification

## Purpose

Définir quand les identités attribuées par la lecture d'un provider sont enregistrées, ce qu'elles coûtent et ce qui arrive quand
deux processus les attribuent en même temps. Page durable : `/docs/developer/specifications/entity-identity-persistence.md`.

## Requirements

### Requirement: Les identités neuves d'une lecture sont enregistrées en une transaction

Une publication DOIT (MUST) enregistrer toutes les identités neuves de sa lecture dans une seule transaction, avant d'écrire le
snapshot. Le nombre de transactions NE DOIT PAS (MUST NOT) dépendre du nombre d'identités. Une identité déjà enregistrée DOIT
être reprise telle quelle.

#### Scenario: Première synchronisation
- **GIVEN** un projet jamais synchronisé, puis un autre dont le workspace porte cent fois plus d'éléments
- **WHEN** chacun est synchronisé
- **THEN** l'enregistrement des identités ouvre une transaction dans les deux cas

#### Scenario: Seconde synchronisation avec un élément neuf
- **GIVEN** un projet synchronisé auquel une exigence est ajoutée
- **WHEN** il est synchronisé de nouveau
- **THEN** chaque élément existant garde son identité et seule la liaison neuve est écrite

#### Scenario: Aucune identité neuve
- **GIVEN** un projet synchronisé, republié avec `--force` sans source modifiée
- **WHEN** la publication s'exécute
- **THEN** aucune transaction d'identité n'est ouverte

#### Scenario: Une même clé demandée deux fois par une lecture
- **WHEN** une lecture résout deux fois une clé encore inconnue
- **THEN** elle reçoit deux fois la même identité, et une seule liaison est écrite

### Requirement: Une lecture refusée n'enregistre aucune identité

Quand une lecture est refusée, ou quand l'enregistrement groupé échoue, aucune liaison de cette lecture NE DOIT (MUST NOT)
rester dans le store. Le snapshot `ACTIVE` DOIT rester en place.

#### Scenario: Source rejetée
- **GIVEN** un workspace dont une source est mal formée et d'autres portent des éléments neufs
- **WHEN** le projet est synchronisé
- **THEN** la publication est refusée et le store d'identités est identique à ce qu'il était, en mémoire et en SQLite

#### Scenario: Échec au milieu de l'enregistrement
- **GIVEN** un store qui échoue sur la dernière liaison du lot
- **WHEN** l'enregistrement est tenté
- **THEN** aucune liaison du lot n'est lisible, aucun snapshot n'est créé et le plan est clos en échec

### Requirement: La liaison enregistrée la première fait autorité

Quand un autre processus a enregistré une même clé sous une autre identité avant l'enregistrement groupé, rien du lot NE DOIT
(MUST NOT) être écrit, et la lecture DOIT (MUST) être refaite une seule fois avec les liaisons enregistrées. Une seconde course
perdue DOIT refuser la publication par un conflit d'identité nommé.

#### Scenario: Course perdue une fois
- **GIVEN** deux processus qui lisent chacun un workspace portant une même clé encore inconnue
- **WHEN** le second enregistre après le premier
- **THEN** le snapshot du second porte l'identité enregistrée par le premier, et la clé n'a qu'une liaison

#### Scenario: Course perdue deux fois
- **GIVEN** un store qui fait perdre la course à deux enregistrements successifs
- **WHEN** le projet est synchronisé
- **THEN** la publication est refusée par un conflit d'identité, rien n'est publié et aucune troisième lecture n'a lieu
