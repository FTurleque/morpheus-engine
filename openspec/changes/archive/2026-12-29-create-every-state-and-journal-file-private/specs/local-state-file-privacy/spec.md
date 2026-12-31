# Spec delta : local-state-file-privacy

## Purpose

Garantir qu'un autre compte de l'hôte ne peut lire à aucun moment la base MORPHEUS, ses copies ni les répertoires que
MORPHEUS crée pour elles. Page durable : `/docs/developer/specifications/local-state-file-privacy.md`.

## ADDED Requirements

### Requirement: Une base et ses copies sont privées dès leur création

MORPHEUS DOIT (MUST) créer une base neuve, une copie avant migration, une sauvegarde et la copie de travail d'une restauration avec un
accès réservé au compte qui l'exécute, dès l'instant où le fichier existe et avant d'y écrire. Il NE DOIT PAS (MUST NOT) les
créer avec des droits plus larges pour les restreindre ensuite. S'il ne peut pas les créer ainsi, il DOIT (MUST) refuser
l'opération.

#### Scenario: Copie avant migration dans un répertoire traversable
- **GIVEN** un système POSIX, un umask de `022`, une base d'un schéma antérieur dans un répertoire existant en `rwxr-xr-x`
- **WHEN** MORPHEUS ouvre la base et écrit la copie avant migration
- **THEN** la copie porte `rw-------` avant que son contenu soit écrit, pendant l'écriture et après
- **AND** les droits du répertoire ne sont pas modifiés

#### Scenario: Sauvegarde dans un répertoire traversable
- **GIVEN** un système POSIX, un umask de `022` et un répertoire de sauvegarde existant en `rwxr-xr-x`
- **WHEN** l'opérateur lance `server backup create`
- **THEN** le fichier de sauvegarde porte `rw-------` avant que son contenu soit écrit, et la sauvegarde est vérifiée comme avant

#### Scenario: Base neuve
- **GIVEN** un répertoire de données existant que les autres comptes peuvent traverser, sans base
- **WHEN** une commande ouvre la base pour la première fois
- **THEN** le fichier de la base est privé avant la première connexion SQLite

#### Scenario: Deux processus ouvrent ensemble une base absente
- **GIVEN** aucune base dans le répertoire de données
- **WHEN** deux processus MORPHEUS du même compte l'ouvrent en même temps
- **THEN** les deux ouvertures réussissent sur le même fichier privé

#### Scenario: Restauration d'une sauvegarde lisible par d'autres
- **GIVEN** un système POSIX et une sauvegarde valide dont le fichier porte `rw-r--r--`
- **WHEN** l'opérateur la restaure avec la confirmation explicite
- **THEN** la copie de travail et la base restaurée portent `rw-------` à tout instant

#### Scenario: Répertoire Windows dont les droits hérités ouvrent la lecture
- **GIVEN** un système de fichiers à ACL et un répertoire dont une entrée héritable donne la lecture à un autre compte
- **WHEN** MORPHEUS crée une base, une copie avant migration ou une sauvegarde dans ce répertoire
- **THEN** l'ACL du fichier, lue avant l'écriture du contenu, n'accorde aucun droit à cet autre compte

#### Scenario: Copie avant migration impossible à créer privée
- **GIVEN** une base d'un schéma antérieur et un emplacement qui n'applique pas les droits demandés
- **WHEN** MORPHEUS ouvre la base
- **THEN** l'ouverture est refusée avec `PRE_MIGRATION_BACKUP_FAILED`, sans chemin dans le message
- **AND** le schéma n'a pas avancé et aucun fichier de copie ne subsiste

#### Scenario: Échec pendant l'écriture d'une sauvegarde
- **GIVEN** une sauvegarde dont l'écriture échoue après la création du fichier
- **WHEN** l'échec est rendu à l'opérateur
- **THEN** la commande est refusée et le fichier incomplet est supprimé

### Requirement: Un répertoire d'état créé par MORPHEUS est privé

Quand un répertoire de données, de sauvegarde ou d'identités n'existe pas, MORPHEUS DOIT (MUST) le créer, avec chacun de ses parents
absents, réservé au compte qui l'exécute, quelle que soit la commande qui s'exécute la première. Un répertoire déjà présent DOIT
garder ses droits, et rester refusé si un autre compte peut y écrire.

#### Scenario: Premier démarrage du serveur distant sans répertoire de données
- **GIVEN** un système POSIX, un umask de `022` et aucun répertoire de données
- **WHEN** le serveur distant démarre
- **THEN** le répertoire de données est créé en `rwx------`

#### Scenario: Première sauvegarde sans répertoire de sauvegarde
- **GIVEN** un système POSIX, un umask de `022` et aucun répertoire de sauvegarde
- **WHEN** l'opérateur lance `server backup create`
- **THEN** le répertoire de sauvegarde est créé en `rwx------`

#### Scenario: Première identité distante sans répertoire
- **GIVEN** un système POSIX, un umask de `022` et aucun répertoire pour le fichier d'identités
- **WHEN** l'opérateur crée la première identité
- **THEN** le répertoire est créé en `rwx------`

#### Scenario: Répertoire existant inscriptible par un autre compte
- **GIVEN** un répertoire de sauvegarde existant où un autre compte peut écrire
- **WHEN** l'opérateur lance `server backup create`
- **THEN** la commande est refusée, aucune sauvegarde n'est écrite et les droits du répertoire ne changent pas
