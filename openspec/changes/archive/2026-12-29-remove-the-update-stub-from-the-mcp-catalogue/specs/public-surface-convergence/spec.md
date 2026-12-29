# Spec delta : public-surface-convergence

## ADDED Requirements

### Requirement: Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour

Aucune source de production du module `morpheus-mcp` NE DOIT (MUST NOT) déclarer un outil MCP qui sert la capacité
`product.update-discovery` de `contracts/public-surfaces.tsv`, dont la colonne `mcp` DOIT (MUST) porter
`EXPLICITLY_NOT_EXPOSED`. Le build DOIT échouer quand une de ces sources nomme `check_product_update`. La commande `update-check` et l'outil
`get_product_info` DOIVENT rester servis.

#### Scenario: Le catalogue ne propose plus la recherche de mise à jour
- **GIVEN** le serveur MCP lancé avec le profil `core`, puis avec le profil `all`
- **WHEN** un client lit la liste des outils
- **THEN** aucune des deux listes ne contient `check_product_update`
- **AND** les deux contiennent `get_product_info`

#### Scenario: Un client appelle encore l'ancien nom
- **GIVEN** un client MCP configuré avant le retrait
- **WHEN** il appelle `check_product_update`
- **THEN** il reçoit la réponse d'un outil inconnu, qui nomme l'outil demandé
- **AND** la session reste ouverte et son appel suivant est servi

#### Scenario: La commande de la CLI reste servie
- **GIVEN** un manifeste de mise à jour lisible
- **WHEN** l'opérateur lance `update-check --manifest` avec son URI
- **THEN** la commande rend la même réponse qu'avant le retrait

#### Scenario: Un outil redéclaré fait échouer le build
- **GIVEN** une source de production de `morpheus-mcp` qui nomme l'outil `check_product_update`, qu'un câblage la serve ou non
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la source et l'outil
- **AND** un outil équivalent déclaré sous un autre nom n'est pas vu par ce contrôle

#### Scenario: Le contrôle prouve qu'il a lu des sources
- **GIVEN** un parcours qui ne trouve aucune source du module
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue au lieu de conclure sur un ensemble vide
