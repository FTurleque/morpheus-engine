# cli-command-help Specification

## Purpose

Définir ce que la CLI répond quand un utilisateur demande l'aide d'une commande, par `help <commande>` ou par `--help`
après la commande. Page durable : `/docs/developer/specifications/cli-command-help.md`.

## Requirements

### Requirement: L'aide d'une commande n'imprime que ses lignes d'usage

Appelée avec un chemin de commande déclaré, la commande `help` DOIT (MUST) écrire sur la sortie standard les lignes d'usage
de l'aide embarquée dont le chemin commence par les mots donnés, dans l'ordre de l'aide générale, et sortir avec le code de
succès. Elle NE DOIT PAS (MUST NOT) ouvrir la base ni écrire sur la sortie d'erreur.

#### Scenario: Une commande à un mot
- **WHEN** `morpheus help sync` est appelé
- **THEN** la sortie standard porte la ligne d'usage de `sync` et aucune ligne d'une autre commande
- **AND** le code de sortie est `0` et aucun fichier de base n'est créé

#### Scenario: Une famille de commandes
- **WHEN** `morpheus help policy` est appelé
- **THEN** la sortie porte toutes les lignes d'usage dont le chemin commence par `policy`, dans l'ordre de l'aide générale

#### Scenario: L'aide générale est inchangée
- **WHEN** `morpheus help` est appelé sans autre mot
- **THEN** la sortie est identique à l'octet à la transcription `help` enregistrée

### Requirement: `--help` après une commande répond par l'aide de cette commande

Un appel dont les mots de commande sont suivis de `--help` ou `-h` DOIT (MUST) produire la même sortie et le même code que
`help` suivi de ces mots. Les autres options de l'appel NE DOIVENT PAS (MUST NOT) être lues ni validées, et la commande NE
DOIT PAS être exécutée. Un `-h` placé juste après une option de la commande est la valeur de cette option et NE DOIT PAS être
lu comme une demande d'aide. `reason --help` garde le texte de `reason help`, qui porte la grammaire de ses preuves.

#### Scenario: Option d'aide seule
- **WHEN** `morpheus sync --help` est appelé
- **THEN** la sortie et le code sont ceux de `morpheus help sync`

#### Scenario: Option d'aide parmi d'autres
- **WHEN** `morpheus lifecycle apply --project abc --help` est appelé
- **THEN** la sortie est l'aide de `lifecycle apply`, la valeur `abc` n'est pas validée et rien n'est écrit dans la base

#### Scenario: Option globale sans valeur
- **WHEN** `morpheus --db` est appelé sans valeur
- **THEN** la commande est refusée par la ligne d'erreur d'usage et aucun texte d'aide n'est écrit

#### Scenario: Valeur d'option égale à `-h`
- **WHEN** `morpheus requirements find --query -h` est appelé
- **THEN** la commande est exécutée avec la valeur `-h`, et aucun texte d'aide n'est écrit

#### Scenario: Aide propre à `reason`
- **WHEN** `morpheus reason --help` est appelé
- **THEN** la sortie est celle de `morpheus reason help`

### Requirement: L'aide d'une commande inconnue est refusée

Appelée avec des mots qui ne commencent aucun chemin de commande déclaré, la commande `help` DOIT (MUST) être refusée comme
erreur d'usage, par la ligne d'erreur commune, en nommant les mots reçus. Elle NE DOIT PAS (MUST NOT) imprimer l'aide
générale à la place.

#### Scenario: Mot inconnu
- **WHEN** `morpheus help frobnicate` est appelé
- **THEN** le code de sortie est celui d'une erreur d'usage, la sortie d'erreur nomme `frobnicate`
- **AND** rien n'est écrit sur la sortie standard

#### Scenario: Aide demandée en JSON
- **WHEN** `morpheus --json help sync` est appelé
- **THEN** la sortie est la même que sans `--json`, comme pour l'aide générale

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
