# cli-help-organization Specification

## Purpose

Définir l'ordre et les titres des sections de l'aide embarquée de la CLI, pour qu'un utilisateur y trouve une commande par
ce qu'il veut faire. Page durable : `/docs/developer/specifications/cli-help-organization.md`.

## Requirements

### Requirement: L'aide embarquée ne nomme aucun jalon

Le texte de l'aide embarquée NE DOIT PAS (MUST NOT) contenir d'identifiant de jalon du projet, tel que `M26` ou `M18`. Un
titre de section DOIT (MUST) dire un usage.

#### Scenario: Aide générale
- **WHEN** `morpheus help` est appelé
- **THEN** aucune ligne de la sortie ne contient un identifiant de jalon

#### Scenario: Un titre reprend un jalon
- **GIVEN** un titre de section de l'aide auquel un identifiant de jalon est ajouté
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme la ligne
- **AND** le contrôle, sans cette violation plantée, a lu un texte d'aide non vide

### Requirement: Les sections de l'aide suivent l'ordre d'usage déclaré

Les sections de l'aide embarquée DOIVENT (MUST) apparaître dans l'ordre d'usage déclaré, des premiers pas à
l'administration des serveurs. Le réordonnancement NE DOIT PAS (MUST NOT) ajouter, retirer ni modifier une ligne d'usage.

#### Scenario: Ordre des sections
- **WHEN** `morpheus help` est appelé
- **THEN** les titres de section apparaissent dans l'ordre déclaré, et la section du serveur distant vient après celles de lecture et de gouvernance

#### Scenario: Lignes d'usage conservées
- **GIVEN** l'ensemble des lignes d'usage de la transcription `help` d'avant le changement
- **WHEN** il est comparé à celui de la nouvelle sortie
- **THEN** les deux ensembles sont égaux
