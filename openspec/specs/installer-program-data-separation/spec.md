# installer-program-data-separation Specification

## Purpose

Garantir qu'aucune opération de l'installeur Windows, installation, mise à jour ou désinstallation, ne détruit un état
persistant de MORPHEUS. Page durable : `/docs/developer/specifications/installer-program-data-separation.md`.

## Requirements

### Requirement: L'installeur refuse une racine persistante placée sous le répertoire du programme

L'installeur DOIT (MUST) refuser une racine de données ou de configuration égale au répertoire du programme ou située
dessous, quel que soit le type d'installation, avant de modifier un fichier. La comparaison DOIT ignorer la casse, les noms
courts de Windows et le séparateur final. Le refus DOIT nommer la racine et le répertoire du programme.

#### Scenario: Racine choisie sous le programme dans l'assistant
- **GIVEN** une installation Avancée dont le programme va dans `D:\MORPHEUS`
- **WHEN** l'utilisateur choisit `D:\morpheus\data` comme répertoire de données et passe à la page suivante
- **THEN** l'assistant reste sur la page et nomme les deux répertoires
- **AND** aucun fichier n'est créé dans `D:\MORPHEUS`

#### Scenario: Répertoire du programme qui contient les racines par défaut
- **GIVEN** une installation Standard dont le répertoire du programme choisi est `%LOCALAPPDATA%\MORPHEUS`
- **WHEN** l'utilisateur valide ce répertoire
- **THEN** l'installeur refuse, car la racine de données par défaut est dessous

#### Scenario: Installation silencieuse
- **GIVEN** une installation silencieuse dont `/DIR` contient la racine de données effective
- **WHEN** elle est lancée
- **THEN** elle échoue avec un code de sortie non nul et le motif est dans `install.log`
- **AND** le répertoire du programme et les données sont inchangés

#### Scenario: Répertoire voisin au nom proche
- **GIVEN** un programme dans `D:\MORPHEUS`
- **WHEN** l'utilisateur choisit `D:\MORPHEUS-data`
- **THEN** l'installeur l'accepte

### Requirement: La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS

Avant de mettre une entrée de côté ou d'en supprimer une, le moteur de mise à jour DOIT (MUST) chercher un état persistant
de MORPHEUS sous le répertoire du programme, mise de côté d'une transaction interrompue comprise. S'il en trouve un, il NE
DOIT PAS (MUST NOT) le supprimer : il refuse, le laisse ou le remet à sa place, la nomme et dit de le déplacer hors du
programme.

#### Scenario: Base de données sous le programme
- **GIVEN** une installation dont le répertoire porte `data\morpheus.db`
- **WHEN** une mise à jour est lancée
- **THEN** elle est refusée, la fenêtre et `install.log` nomment `data`
- **AND** la base est identique octet pour octet et la version installée répond toujours

#### Scenario: Base déplacée seule, journal resté
- **GIVEN** une installation dont le répertoire porte `data\morpheus.db-journal` sans sa base
- **WHEN** une mise à jour est lancée
- **THEN** elle est refusée, nomme le journal et dit de déplacer une base avec ses fichiers voisins
- **AND** le journal est identique octet pour octet

#### Scenario: État écrit pendant la mise de côté
- **GIVEN** une mise à jour dont la recherche n'a trouvé aucun état
- **WHEN** un programme écrit une base sous le programme avant la fin de la mise de côté
- **THEN** la version précédente et la base reviennent à leur place, et le refus nomme la base

#### Scenario: État dans la mise de côté d'une transaction interrompue
- **GIVEN** une transaction arrêtée à la phase `committed`, dont la mise de côté porte une base
- **WHEN** l'installeur est relancé
- **THEN** il refuse avant de supprimer la mise de côté et nomme l'emplacement de la base

#### Scenario: Fichier obsolète du programme
- **GIVEN** une installation qui porte un fichier absent de la nouvelle version et aucun état MORPHEUS
- **WHEN** la mise à jour est lancée
- **THEN** elle réussit et ce fichier a disparu

#### Scenario: Répertoire illisible
- **GIVEN** un sous-répertoire du programme que le moteur ne peut pas lire
- **WHEN** la mise à jour est lancée
- **THEN** elle est refusée et nomme ce répertoire, sans conclure qu'il ne porte aucun état

### Requirement: La désinstallation ne retire que les fichiers du programme

La désinstallation DOIT (MUST) retirer les fichiers que l'installeur a posés et laisser en place toute autre entrée du
répertoire du programme. Le répertoire lui-même n'est retiré que s'il est vide.

#### Scenario: État persistant sous le programme
- **GIVEN** une installation dont le répertoire porte `data\morpheus.db`
- **WHEN** l'utilisateur désinstalle MORPHEUS
- **THEN** la base est toujours là, identique, et les fichiers du programme ont disparu

#### Scenario: Répertoire qui ne porte que le programme
- **GIVEN** une installation sans autre fichier que ceux de l'installeur
- **WHEN** l'utilisateur désinstalle MORPHEUS
- **THEN** le répertoire du programme et la clé de désinstallation n'existent plus

#### Scenario: Entrée ajoutée à la charge utile sans être déclarée
- **GIVEN** une charge utile dont une entrée de premier niveau n'est pas dans la liste retirée par la désinstallation
- **WHEN** l'installeur est construit
- **THEN** la construction échoue et nomme l'entrée
