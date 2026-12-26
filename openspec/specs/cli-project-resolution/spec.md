# cli-project-resolution Specification

## Purpose

Définir comment une commande de la CLI détermine son projet quand l'option `--project` est absente, et dans quels cas elle
refuse de le deviner. Page durable : `/docs/developer/specifications/cli-project-resolution.md`.

## Requirements

### Requirement: Une commande résout son projet depuis le répertoire courant quand `--project` est absent

Quand `--project` est absent d'une commande qui l'admet implicitement, la CLI DOIT (MUST) retenir le projet enregistré dont
la racine locale est le répertoire courant ou l'un de ses ancêtres, s'il est le seul dans ce cas. La sortie de la commande
DOIT être la même que si l'identifiant de ce projet avait été passé par `--project`.

#### Scenario: Depuis la racine du projet
- **GIVEN** un projet enregistré dont la racine est le répertoire courant
- **WHEN** `morpheus requirements find --query session` est appelé sans `--project`
- **THEN** la sortie est identique à celle de la même commande avec `--project <id du projet>`

#### Scenario: Depuis un sous-répertoire
- **GIVEN** le même projet et un répertoire courant situé trois niveaux sous sa racine
- **WHEN** `morpheus sync-status` est appelé sans `--project`
- **THEN** le projet est retenu et la sortie est celle de `sync-status --project <id>`

#### Scenario: `--project` explicite
- **GIVEN** un répertoire courant sous la racine d'un projet A
- **WHEN** une commande est appelée avec `--project <id de B>`
- **THEN** le projet B est utilisé et le répertoire courant n'est pas consulté

### Requirement: Une résolution impossible ou ambiguë est refusée sans choix

Quand `--project` est absent et qu'aucun projet enregistré n'a pour racine le répertoire courant ou l'un de ses ancêtres,
ou que plusieurs sont dans ce cas, la commande DOIT (MUST) être refusée comme erreur d'usage. Le message DOIT dire lequel
des deux cas s'applique et, dans le second, nommer les identifiants candidats. La CLI NE DOIT PAS (MUST NOT) en choisir un.

#### Scenario: Aucun projet ne contient le répertoire
- **GIVEN** un répertoire courant hors de toute racine enregistrée
- **WHEN** `morpheus quality` est appelé sans `--project`
- **THEN** le code de sortie est celui d'une erreur d'usage et le message dit qu'aucun projet enregistré ne contient ce répertoire
- **AND** aucune lecture d'un snapshot n'est faite

#### Scenario: Deux racines imbriquées
- **GIVEN** deux projets enregistrés dont l'un a pour racine un sous-répertoire de la racine de l'autre, et un répertoire courant sous les deux
- **WHEN** `morpheus changes list` est appelé sans `--project`
- **THEN** la commande est refusée et le message nomme les deux identifiants
- **AND** aucun des deux n'est utilisé

#### Scenario: Projet à racine non locale
- **GIVEN** un seul projet enregistré, dont la racine n'est pas de schéma `file`
- **WHEN** une commande est appelée sans `--project`
- **THEN** ce projet n'est pas candidat et la commande est refusée pour absence de projet

### Requirement: Une écriture à révision attendue exige `--project`

Une commande dont l'usage déclare `--expected-revision` ou `--confirm`, et une commande qui admet `--portfolio` à la place
de `--project`, NE DOIVENT PAS (MUST NOT) résoudre leur projet depuis le répertoire courant. Sans `--project`, elles DOIVENT
(MUST) être refusées comme aujourd'hui.

#### Scenario: Mutation de cycle de vie sans projet
- **GIVEN** un répertoire courant sous la racine d'un projet enregistré
- **WHEN** `morpheus lifecycle apply --change c --expected-revision 0 --to PROPOSED --idempotency-key k --actor u --confirm` est appelé sans `--project`
- **THEN** la commande est refusée comme erreur d'usage, en nommant `--project`
- **AND** aucune mutation n'est persistée

#### Scenario: Synchronisation sans projet
- **GIVEN** un répertoire courant sous la racine d'un seul projet enregistré
- **WHEN** `morpheus sync` est appelé sans `--project`
- **THEN** le projet est résolu et la synchronisation s'exécute comme avec `--project <id>`
