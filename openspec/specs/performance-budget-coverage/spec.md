# performance-budget-coverage Specification

## Purpose
Define when a cost that grows with the data counts as budgeted: declared before the code that bounds it, and measured
on a fixture that holds the rows it grows with.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/performance-budget-coverage.md](../../../docs/developer/specifications/performance-budget-coverage.md).

## Requirements

### Requirement: A cost a correction claims to bound SHALL have a budget declared before the correction

The read of a snapshot's business content, the analysis of a change and the read of a journal page MUST each have a
row in `docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md`, dated, stating the operation, the fixture and the bound, and
that row MUST be committed before the code it judges is changed. The bound MUST be checked by a gate that
`validate-m19` runs on both platforms.

#### Scenario: The budget precedes the correction

- **WHEN** the history of the repository is read
- **THEN** the commit that adds each row and its gate is an ancestor of the commit that changes the code the row judges

#### Scenario: The uncorrected code is measured

- **WHEN** a new gate is first run, on the code as it was before the correction
- **THEN** its `M19_METRIC` lines and its verdict are recorded in the pull request that adds it, whether the budget
  is met or missed

#### Scenario: A missed budget fails the lane

- **WHEN** one of the three operations exceeds its declared bound on a reference environment
- **THEN** the validator exits non-zero and the nightly job of that platform ends failed

### Requirement: A budget SHALL be measured on a fixture that holds the rows the cost grows with

A gate that measures the read of a snapshot's content MUST read a snapshot holding the numbers of changes and
acceptance criteria that the frozen fixture profile declares, with at least one row in every child table of the
content projection; a gate that measures the analysis of a change MUST analyse a proposal whose dependency traversals
reach the traversal's node budget in both directions.

#### Scenario: The content fixture fills every child table

- **WHEN** the content-read gate has published its snapshot
- **THEN** each child table of the content projection holds rows for that snapshot, and the gate fails before
  measuring if one is empty

#### Scenario: The analysis fixture reaches the node budget

- **WHEN** the change-analysis gate runs its proposal
- **THEN** the analysis reports the traversal truncated at the node budget for at least one requirement in each
  direction, and the gate fails before measuring if it does not

### Requirement: A new budget SHALL NOT move an existing one

Adding a budget MUST leave every existing row of the budget document, every existing fixture size and the measurement
protocol unchanged, and the existing gates MUST measure the same content as before.

#### Scenario: The publication gate publishes what it published

- **WHEN** the publication gate runs after the change
- **THEN** it publishes the same counts of requirements, scenarios and links as before, and reports the same metric
  names

#### Scenario: The heap budget is not raised to make room

- **WHEN** the new fixtures do not fit in the heap the validator grants
- **THEN** the fixtures are reduced and their rows state the size used; the heap setting of the validator is unchanged

### Requirement: L'orchestration, le rapport qualité, l'évaluation de gouvernance et le portfolio ont un budget déclaré avant leur correction

L'état d'orchestration d'un change, le rapport qualité d'un snapshot, l'évaluation d'un pack de gouvernance et la
lecture d'une page de références d'un portfolio DOIVENT (MUST) chacun avoir une ligne datée dans
`docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md` qui donne l'opération, la fixture et la borne, validée avant tout
commit qui modifie le code qu'elle juge, et tenue par un gate que `validate-m19` lance sur les deux plateformes.

#### Scenario: Le budget précède la correction

- **GIVEN** une correction qui borne le coût de l'une des quatre opérations
- **WHEN** l'historique du dépôt est lu
- **THEN** le commit qui ajoute la ligne de cette opération est un ancêtre du commit de la correction
- **AND** aucune ligne existante du document des budgets n'a changé dans ce commit

#### Scenario: Le code non corrigé est mesuré

- **WHEN** l'un des quatre gates est exécuté pour la première fois, sur le code d'avant la correction
- **THEN** ses lignes `M19_METRIC` et son verdict sont consignés dans le document des budgets, que la borne soit tenue
  ou manquée

#### Scenario: Un budget manqué fait échouer la lane

- **WHEN** l'une des quatre opérations dépasse sa borne déclarée sur un environnement de référence
- **THEN** le validateur sort avec un code non nul et le job nocturne de cette plateforme échoue

### Requirement: Chacun des quatre budgets est mesuré sur une fixture qui tient les lignes avec lesquelles son coût croît

Le gate de l'état d'orchestration et celui du rapport qualité DOIVENT (MUST) mesurer un snapshot qui tient les nombres
de requirements, de changes et de critères du profil gelé ; le gate de gouvernance DOIT évaluer un pack qui tient le
nombre maximal de règles que le contrat de politique admet ; le gate du portfolio DOIT lire une page d'un portfolio
dont les références dépassent plusieurs pages. Chaque gate DOIT échouer avant de mesurer si sa fixture est plus petite.

#### Scenario: Le pack de gouvernance est au nombre maximal de règles

- **GIVEN** le gate de l'évaluation de gouvernance
- **WHEN** il construit son pack
- **THEN** le pack tient le nombre maximal de règles admis par pack, et le gate échoue avant de mesurer s'il en tient
  moins

#### Scenario: Le portfolio dépasse une page

- **GIVEN** le gate de la page de références d'un portfolio
- **WHEN** il a écrit sa fixture
- **THEN** le portfolio tient plus de références qu'une page n'en rend, et la page mesurée n'est pas la première

#### Scenario: Une fixture de portfolio ne déplace pas les mesures existantes

- **WHEN** le gate du portfolio écrit ses références
- **THEN** il les écrit dans une base à lui, et la taille de la base, le temps de publication et les mesures des
  autres gates sont ceux d'avant ce changement
