## ADDED Requirements

### Requirement: Une option acceptée par une commande figure sur sa ligne d'usage

Le build DOIT (MUST) échouer quand une commande accepte une option que sa ligne d'usage ne porte pas, en nommant la ligne et
l'option. Les options essayées sont toutes celles qu'écrit l'aide et celles que déclarent les tables d'options par action.
Les options globales et la commande `help` ne sont pas jugées. Un contrôle qui n'essaie aucune option DOIT échouer.

#### Scenario: L'aide de la révision courante est complète

- **GIVEN** l'aide embarquée de la révision courante
- **WHEN** le contrôle ajoute à chaque commande documentée chaque option absente de sa ligne
- **THEN** chaque commande refuse l'option par une erreur d'usage, code `2`, et le contrôle réussit

#### Scenario: Une option acceptée manque à la ligne

- **GIVEN** une ligne `policy audit --id ID` et une commande qui accepte `--offset` et `--limit`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la ligne et les options `--offset` et `--limit`

#### Scenario: L'aide de la lecture du journal des politiques montre sa pagination

- **WHEN** l'utilisateur lance `morpheus help policy audit`
- **THEN** la ligne rendue porte `--id ID`, `[--offset N]` et `[--limit N]`
- **AND** le code de sortie est `0`

#### Scenario: Aucune option n'est essayée

- **GIVEN** une aide dont aucune ligne n'est lue
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a rien jugé

### Requirement: Une option facultative d'une ligne d'usage est acceptée par sa commande

Le build DOIT (MUST) échouer quand une option écrite entre crochets sur une ligne d'usage est refusée par une erreur d'usage,
code `2`, une fois ajoutée à la commande documentée, en nommant la ligne, l'option et le refus. L'option est ajoutée seule, ou avec
l'option ou la valeur de la même ligne dont elle dépend. Un renvoi à un groupe
d'options décrit ailleurs dans l'aide DOIT être remplacé par les options de ce groupe avant d'être jugé.

#### Scenario: Les options facultatives de la révision courante sont acceptées

- **GIVEN** l'aide embarquée de la révision courante
- **WHEN** le contrôle ajoute à chaque commande documentée chacune de ses options entre crochets
- **THEN** aucune n'est refusée par une erreur d'usage et le contrôle réussit

#### Scenario: Une option facultative documentée n'existe pas

- **GIVEN** une ligne d'usage qui porte `[--page N]` pour une commande qui ne connaît pas cette option
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la ligne, l'option `--page` et le refus de la commande

#### Scenario: Une option dépend d'une autre

- **GIVEN** une option acceptée seulement avec une valeur donnée d'une autre option de sa ligne
- **WHEN** le contrôle est exécuté
- **THEN** les deux sont essayées ensemble, et la dépendance est nommée dans le contrôle

#### Scenario: Un groupe d'options est écrit par renvoi

- **GIVEN** une ligne d'usage qui porte `[query options]`
- **WHEN** le contrôle est exécuté
- **THEN** chacune des options de requête est essayée sur cette commande
- **AND** un renvoi que l'aide ne décrit pas fait échouer le contrôle
