# Spec delta : historical-change-reading

## ADDED Requirements

### Requirement: Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé

Quand l'appelant désigne un changement archivé, l'évaluation de ses contraintes, son état et ses conditions bloquantes DOIVENT (MUST)
être refusés comme état : code 4 par la CLI, 409 `STATE_CONFLICT` par HTTP, résultat d'outil en erreur par MCP. Le refus DOIT nommer
le changement et dire qu'il est archivé. La réponse NE DOIT PAS (MUST NOT) être une page vide, ni dire le changement introuvable. Un
changement que le snapshot ne porte pas DOIT rester introuvable.

#### Scenario: Évaluation des contraintes d'un changement archivé
- **GIVEN** un snapshot avec un changement archivé qui portait des contraintes
- **WHEN** `constraints evaluate --change` le désigne
- **THEN** la commande sort en 4 et dit que ce changement est archivé
- **AND** aucune page n'est écrite, ni en texte ni en JSON

#### Scenario: État et conditions bloquantes par MCP
- **GIVEN** le même changement, rendu par `list_changes` avec `archived`
- **WHEN** `get_change_status` puis `get_blocking_conditions` le désignent
- **THEN** chaque outil rend une erreur qui dit que le changement est archivé

#### Scenario: État et conditions bloquantes par HTTP
- **WHEN** les routes `status` et `blocking-conditions` désignent ce changement
- **THEN** chacune répond 409 `STATE_CONFLICT` et dit que le changement est archivé

#### Scenario: Changement absent
- **WHEN** les mêmes lectures désignent un identifiant que le snapshot ne porte pas
- **THEN** la réponse est « introuvable » : 3 par la CLI, 404 par HTTP, erreur nommée par MCP

#### Scenario: Orchestration et transition d'un changement archivé
- **WHEN** l'état d'orchestration ou une transition de ce changement archivé est demandé
- **THEN** la réponse reste « introuvable » : 3 par la CLI, 404 par HTTP, erreur nommée par MCP

#### Scenario: Changement en cours sans contrainte
- **GIVEN** un changement non archivé qui ne porte aucune contrainte
- **WHEN** `constraints evaluate` le désigne
- **THEN** la page est vide et la commande sort en 0

#### Scenario: Descriptions des outils
- **WHEN** un client MCP lit le catalogue
- **THEN** les descriptions de `get_change_status` et de `get_blocking_conditions` disent qu'un changement archivé est refusé
