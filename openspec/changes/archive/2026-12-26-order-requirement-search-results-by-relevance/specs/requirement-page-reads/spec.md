## ADDED Requirements

### Requirement: Une recherche avec termes ordonne ses résultats par rang de pertinence

Quand une recherche d'exigences porte au moins un terme, ses résultats DOIVENT (MUST) être ordonnés par rang, puis par
l'ordre d'identité déclaré. Rang 1 : chaque terme figure dans le titre ou la clé. Rang 2 : chaque terme figure dans le
titre, la clé ou l'énoncé. Rang 3 : les autres correspondances. L'ordre DOIT rester total et identique sur chaque store.

#### Scenario: Titre avant énoncé
- **GIVEN** deux exigences qui correspondent au terme cherché, l'une par son titre, l'autre par son seul énoncé, la seconde ayant la plus petite identité
- **WHEN** le terme est cherché
- **THEN** l'exigence qui correspond par son titre est rendue la première, sur le store mémoire et sur SQLite

#### Scenario: Plusieurs termes répartis
- **GIVEN** une exigence dont le titre porte un terme et l'énoncé l'autre, et une exigence dont le titre porte les deux
- **WHEN** les deux termes sont cherchés
- **THEN** la seconde est de rang 1 et précède la première, de rang 2

#### Scenario: Égalité de rang
- **GIVEN** trois exigences de même rang
- **WHEN** la recherche est paginée avec une limite de un
- **THEN** les trois pages rendent chacune une exigence, dans l'ordre d'identité, sans répétition ni omission

#### Scenario: Lecture sans terme
- **WHEN** les exigences sont lues sans aucun terme
- **THEN** l'ordre est celui d'avant ce changement
