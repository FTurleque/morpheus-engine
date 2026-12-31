# Spec delta : historical-change-reading

## ADDED Requirements

### Requirement: Une garde de politique dont le changement est absent ou archivé rend UNKNOWN

Une règle `CONSTRAINT_GUARD` ou `LIFECYCLE_GUARD` qui nomme un changement absent du snapshot `ACTIVE`, ou archivé, DOIT (MUST)
rendre `UNKNOWN` à l'origine, sans preuve, et NE DOIT PAS (MUST NOT) rendre `PASS` ni `BLOCK`. Sa raison DOIT (MUST) nommer le
changement, dire s'il est absent ou archivé et, absent, combien de changements archivés manquent au snapshot. Une garde DOIT (MUST)
lire ses contraintes dans un seul snapshot. Un changement en cours sans contrainte garde `PASS`.

#### Scenario: Garde de contraintes sur un changement absent
- **GIVEN** un snapshot `ACTIVE` et une règle `CONSTRAINT_GUARD` de sévérité `BLOCKER` qui nomme un changement qu'il ne porte pas
- **WHEN** le pack est évalué, par l'évaluation de la portée ou par un essai à blanc
- **THEN** la règle rend `UNKNOWN`, sa liste de preuves est vide et sa raison dit que le changement est absent
- **AND** la CLI imprime la décision et sort en 4, HTTP répond `200` et l'outil MCP rend le rapport, avec la même décision
- **AND** rien n'est persisté

#### Scenario: Garde de contraintes sur un changement archivé
- **GIVEN** un snapshot `ACTIVE` qui porte le changement nommé, archivé par sa source, avec une contrainte
- **WHEN** la règle `CONSTRAINT_GUARD` est évaluée
- **THEN** elle rend `UNKNOWN` et sa raison dit que le changement est archivé, sur le store mémoire et sur SQLite

#### Scenario: Changement archivé après la création du pack
- **GIVEN** une garde active sur un changement en cours, dont la source déplace ensuite le répertoire sous l'archive
- **WHEN** le projet est synchronisé puis la portée évaluée
- **THEN** la garde rend `UNKNOWN`, parce que l'identité qu'elle nomme n'est plus dans le snapshot, et jamais `PASS`

#### Scenario: Garde de cycle de vie sur un changement absent ou archivé
- **GIVEN** une règle `LIFECYCLE_GUARD` qui nomme un changement absent, et une autre qui nomme un changement archivé
- **WHEN** elles sont évaluées
- **THEN** chacune rend `UNKNOWN` avec la raison de son cas, et aucune erreur n'est rendue à l'appelant

#### Scenario: Changement en cours sans contrainte
- **GIVEN** un changement non archivé, présent dans le snapshot et sans contrainte
- **WHEN** la règle `CONSTRAINT_GUARD` qui le nomme est évaluée
- **THEN** elle rend `PASS`, comme avant ce changement

#### Scenario: Override explicite sur une garde inconnue
- **GIVEN** une garde qui rend `UNKNOWN` parce que son changement est archivé, et un override `FORCE_BLOCK` sur sa règle
- **WHEN** la portée est évaluée
- **THEN** la décision effective est `BLOCK`, et la décision d'origine rapportée reste `UNKNOWN`

#### Scenario: Publication pendant le parcours des contraintes
- **GIVEN** un changement en cours de 150 contraintes, dont une bloquante après la première page
- **WHEN** un snapshot qui retire 60 contraintes de la première page est publié pendant l'évaluation de sa garde
- **THEN** la garde décide sur le snapshot lu au départ et rend `BLOCK` pour une sévérité `BLOCKER`, jamais `PASS`

#### Scenario: Changement absent d'un historique tronqué
- **GIVEN** un snapshot `ACTIVE` dont la publication a laissé trois changements archivés de côté
- **WHEN** une garde de contraintes et une garde de cycle de vie nomment un changement qu'il ne porte pas
- **THEN** chacune rend `UNKNOWN` et sa raison finit par `; archived changes left out of this snapshot: 3`
- **AND** la raison ne porte aucun décompte quand rien n'a été laissé de côté

### Requirement: Une garde dont le changement manque n'arrête pas l'évaluation des autres règles

Quand une règle nomme un changement absent ou archivé, l'évaluation de gouvernance DOIT (MUST) rendre un résultat pour chaque
autre règle de chaque pack actif de la portée, avec la décision que cette règle aurait eue sans la première.

#### Scenario: Pack mixte
- **GIVEN** un pack qui porte une garde de cycle de vie sur un changement absent, un seuil de qualité tenu et une garde de contraintes violée sur un changement en cours
- **WHEN** la portée est évaluée
- **THEN** le rapport porte trois résultats : `UNKNOWN`, `PASS` et `BLOCK`
- **AND** la décision agrégée est `BLOCK`

#### Scenario: Garde inconnue et règles tenues
- **GIVEN** un pack dont une garde nomme un changement archivé et dont toutes les autres règles rendent `PASS`
- **WHEN** la portée est évaluée
- **THEN** la décision agrégée est `UNKNOWN`, jamais `PASS`
