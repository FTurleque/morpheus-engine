## MODIFIED Requirements

### Requirement: Moving the page SHALL NOT change what a paged read returns

For every query, specification, offset and limit, the three paged requirement reads MUST return the same items in the
same order, the same total and the same indication that more remain as before the page moved. A term MUST match
without regard to case for every letter the application's normalisation folds, not only ASCII letters; a character
that is a wildcard in SQL MUST match only itself; and every term MUST be found for a requirement to match.

#### Scenario: An accented upper-case term

- **WHEN** a requirement's title holds an accented letter in upper case and the query holds it in lower case
- **THEN** the requirement matches on both stores

#### Scenario: A percent sign is a percent sign

- **WHEN** the query term is `%`
- **THEN** only the requirements whose search corpus contains that character match

#### Scenario: An offset beyond the total

- **WHEN** the offset is greater than or equal to the number of matches
- **THEN** the page is empty, the total is the number of matches and nothing more is announced

#### Scenario: The public contract is untouched

- **WHEN** the change is built
- **THEN** the convergence gates pass with no edit to the surface manifest or to an OpenAPI path, parameter or schema; only a description may change

## ADDED Requirements

### Requirement: Le corpus de recherche d'une exigence inclut ses scénarios

Le corpus dans lequel un terme est cherché DOIT (MUST) réunir, pour une exigence, sa clé, son titre, son énoncé, et le
titre, l'action et le résultat attendu de chaque scénario du même snapshot qui la référence. Un scénario qui ne référence
aucune exigence NE DOIT PAS (MUST NOT) entrer dans le corpus d'une exigence.

#### Scenario: Un terme présent seulement dans un scénario
- **GIVEN** un snapshot publié où un terme figure dans le résultat attendu d'un scénario et nulle part dans la clé, le titre ou l'énoncé de son exigence
- **WHEN** ce terme est cherché
- **THEN** l'exigence est rendue, sur le store mémoire et sur le store SQLite

#### Scenario: Deux termes répartis entre l'énoncé et un scénario
- **GIVEN** une exigence dont l'énoncé porte un terme et dont un scénario porte l'autre
- **WHEN** les deux termes sont cherchés ensemble
- **THEN** l'exigence est rendue

#### Scenario: Un scénario sans exigence
- **GIVEN** un scénario qui ne référence aucune exigence et qui porte un terme absent de toute exigence
- **WHEN** ce terme est cherché
- **THEN** la page est vide et le total vaut zéro

#### Scenario: Un scénario d'un autre snapshot
- **GIVEN** un terme présent seulement dans un scénario d'un snapshot retiré
- **WHEN** ce terme est cherché dans le snapshot `ACTIVE`
- **THEN** l'exigence n'est pas rendue

### Requirement: Un terme correspond sans tenir compte des signes diacritiques

La normalisation appliquée au corpus et aux termes DOIT (MUST) replier les signes diacritiques en plus de la casse : une
lettre accentuée et sa lettre de base correspondent l'une à l'autre, dans les deux sens. Le repli DOIT être le même sur
chaque store livré, et NE DOIT PAS (MUST NOT) changer le texte rendu d'une exigence.

#### Scenario: Requête sans accent, texte accentué
- **GIVEN** une exigence dont l'énoncé contient « spécification »
- **WHEN** `specification` est cherché
- **THEN** l'exigence est rendue sur les deux stores, et son énoncé est rendu avec ses accents

#### Scenario: Requête accentuée, texte sans accent
- **GIVEN** une exigence dont le titre contient « specification »
- **WHEN** « spécification » est cherché
- **THEN** l'exigence est rendue sur les deux stores

#### Scenario: Le nombre de termes reste borné après repli
- **GIVEN** une recherche dont deux termes ne diffèrent que par un accent
- **WHEN** elle est exécutée
- **THEN** les deux termes comptent pour un seul terme distinct au regard de la borne déclarée
