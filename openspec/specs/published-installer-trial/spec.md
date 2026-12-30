# published-installer-trial Specification

## Purpose

Garantir que l'installeur Windows publié s'installe, sert et se désinstalle sur une machine qui n'a jamais porté MORPHEUS.
Page durable : `/docs/developer/specifications/published-installer-trial.md`.

## Requirements

### Requirement: L'essai porte sur l'installeur publié, vérifié avant d'être exécuté

L'essai DOIT (MUST) télécharger l'installeur de la release nommée par son tag, et NE DOIT PAS (MUST NOT) en construire un.
Avant de l'exécuter, il DOIT vérifier sa somme publiée et son attestation de provenance. Un tag mal formé, une release
absente ou une vérification en échec DOIT arrêter l'essai sans rien exécuter.

#### Scenario: Release publiée
- **GIVEN** une release publiée avec son installeur, sa somme et son attestation
- **WHEN** l'essai est lancé avec son tag
- **THEN** l'installeur exécuté est le fichier téléchargé, et le relevé porte son nom, sa somme et le tag

#### Scenario: Somme différente
- **GIVEN** un installeur téléchargé dont la somme diffère de celle publiée
- **WHEN** l'essai le contrôle
- **THEN** il échoue, nomme les deux sommes et n'a lancé aucun installeur

#### Scenario: Tag mal formé
- **WHEN** l'essai est lancé avec une valeur qui n'a pas la forme `vX.Y.Z`
- **THEN** il échoue avant tout téléchargement et nomme la forme attendue

### Requirement: L'essai se fait sur une machine sans MORPHEUS

L'essai DOIT (MUST) refuser une machine où MORPHEUS est enregistré ou dont le profil porte déjà un répertoire de données de
MORPHEUS. Il DOIT retirer Java de l'environnement des programmes qu'il lance.

#### Scenario: Machine déjà équipée
- **GIVEN** une machine où MORPHEUS est installé
- **WHEN** l'essai est lancé
- **THEN** il refuse avant tout téléchargement, et l'installation et ses données sont inchangées

#### Scenario: Runner qui fournit un JDK
- **GIVEN** un runner dont `JAVA_HOME` et `PATH` nomment un JDK
- **WHEN** l'essai lance l'installeur puis `morpheus`
- **THEN** aucun des deux ne reçoit ces valeurs, et l'essai réussit avec le seul runtime embarqué

### Requirement: L'essai couvre les deux PowerShell

L'installeur publié DOIT (MUST) être lancé une fois depuis PowerShell 7 et une fois depuis Windows PowerShell 5.1, chacune
sur sa propre machine. Le relevé DOIT porter la version de l'interpréteur ; un essai qui n'a pas eu lieu sous
l'interpréteur attendu DOIT échouer.

#### Scenario: Installeur lancé depuis PowerShell 7
- **GIVEN** une session PowerShell 7, dont `PSModulePath` nomme ses propres modules
- **WHEN** l'installeur publié est lancé
- **THEN** l'installation, la réinstallation et la désinstallation réussissent

#### Scenario: Interpréteur inattendu
- **GIVEN** l'essai prévu sous PowerShell 7 et lancé sous Windows PowerShell 5.1
- **WHEN** il démarre
- **THEN** il échoue et nomme les deux versions

### Requirement: L'essai exerce un usage réel

L'essai DOIT (MUST) constater que la version installée est celle du tag, enregistrer et synchroniser un projet, obtenir
d'un échange MCP une exigence de ce projet, puis désinstaller. Après la désinstallation, le programme DOIT avoir disparu et
la base DOIT être inchangée.

#### Scenario: Parcours complet
- **GIVEN** l'installeur publié installé aux emplacements par défaut
- **WHEN** l'essai synchronise un projet d'exemple puis interroge le serveur MCP
- **THEN** la réponse contient une exigence de ce projet
- **AND** après la désinstallation, le répertoire du programme et la clé de désinstallation n'existent plus et la base est identique

#### Scenario: Version différente du tag
- **GIVEN** un installeur publié qui installe une autre version que celle du tag
- **WHEN** l'essai lit la version
- **THEN** il échoue et nomme les deux versions

### Requirement: Le relevé de qualification nomme l'essai

La procédure de release DOIT (MUST) exiger un essai vert du tag publié. À partir de la version qui suit 1.2.5, le build
DOIT refuser un relevé de qualification qui ne nomme pas l'exécution de l'essai. Un essai en échec DOIT être consigné tel
quel et laisse la release non qualifiée.

#### Scenario: Relevé sans essai
- **GIVEN** un relevé d'une version postérieure à 1.2.5, sans la ligne de l'essai
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme le relevé et la ligne manquante

#### Scenario: Relevé antérieur
- **GIVEN** le relevé de 1.2.5, qui n'a pas cette ligne
- **WHEN** la suite de build s'exécute
- **THEN** elle l'accepte sans qu'il soit réécrit
