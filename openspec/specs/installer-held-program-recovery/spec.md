# installer-held-program-recovery Specification

## Purpose

Définir ce que l'installeur Windows fait quand un programme lancé depuis le répertoire d'installation tient ses fichiers
ouverts. Page durable : `/docs/developer/specifications/installer-held-program-recovery.md`.

## Requirements

### Requirement: L'installeur nomme les programmes lancés depuis l'installation avant d'y toucher

Avant de déplacer un fichier d'une installation existante, l'installeur DOIT (MUST) relever les processus dont l'exécutable
est sous le répertoire d'installation. S'il y en a, il DOIT afficher leur nom, leur nombre et, quand il est connu, le
programme qui les a lancés. Un processus dont l'exécutable est hors de ce répertoire NE DOIT PAS (MUST NOT) être nommé.

#### Scenario: Serveurs MCP ouverts par un client IA
- **GIVEN** une installation dont deux `morpheus.exe` tournent, lancés par un client IA
- **WHEN** l'installeur d'une version suivante arrive à l'étape de remplacement
- **THEN** il nomme `morpheus.exe`, leur nombre et le client IA, avant tout déplacement de fichier

#### Scenario: Aucun programme ouvert
- **GIVEN** une installation dont aucun programme ne tourne
- **WHEN** l'installeur arrive à la même étape
- **THEN** il remplace les fichiers sans rien demander

#### Scenario: Répertoire voisin au nom proche
- **GIVEN** un `morpheus.exe` qui tourne depuis un répertoire dont le nom commence comme celui de l'installation
- **WHEN** le relevé est fait
- **THEN** ce processus n'est pas nommé

#### Scenario: Répertoire que MORPHEUS n'a pas créé
- **GIVEN** un répertoire non vide, sans trace d'installation MORPHEUS, dont un programme tourne
- **WHEN** l'installeur est dirigé vers ce répertoire
- **THEN** il refuse parce que le répertoire n'est pas à MORPHEUS, sans nommer ni proposer de fermer ce programme

#### Scenario: Relevé impossible
- **GIVEN** un poste dont Windows ne rend pas la liste des processus
- **WHEN** l'installeur arrive à l'étape de remplacement
- **THEN** il poursuit sans rien fermer, et rétablit la version précédente si un fichier reste tenu à la fin de l'attente

### Requirement: L'installeur ne ferme un programme qu'après un choix explicite

L'installeur DOIT (MUST) proposer trois choix : réessayer, fermer les programmes nommés, annuler. Il NE DOIT PAS (MUST NOT)
fermer un processus sans le deuxième choix, ni fermer un processus dont l'exécutable est hors du répertoire d'installation,
ni fermer un processus d'un répertoire qui ne porte pas le marqueur d'installation de MORPHEUS.

#### Scenario: Fermeture acceptée
- **GIVEN** des serveurs MCP ouverts depuis l'installation
- **WHEN** l'utilisateur choisit de les fermer
- **THEN** ces seuls processus sont fermés, la nouvelle version est en place et le client IA qui les avait lancés tourne encore

#### Scenario: Annulation
- **GIVEN** les mêmes serveurs
- **WHEN** l'utilisateur annule
- **THEN** aucun processus n'est fermé, aucun fichier n'est déplacé et la version précédente reste utilisable

#### Scenario: Fermeture manuelle puis nouvel essai
- **GIVEN** les mêmes serveurs, que l'utilisateur ferme lui-même
- **WHEN** il choisit de réessayer
- **THEN** le relevé est refait et l'installation se poursuit

### Requirement: Un serveur relancé pendant le remplacement ne fait pas échouer la mise à jour

Une fois la fermeture acceptée, le moteur DOIT (MUST) mettre le lanceur `morpheus.exe` de côté avant tout autre fichier, et
fermer tout processus de l'installation relancé entre-temps, dans l'attente bornée existante. Si un fichier reste tenu à la
fin de cette attente, il DOIT rétablir la version précédente.

#### Scenario: Client qui relance son serveur
- **GIVEN** un programme qui relance `morpheus.exe` dès qu'il s'arrête
- **WHEN** l'utilisateur a accepté la fermeture
- **THEN** la nouvelle version est en place, sans mélange de fichiers des deux versions

#### Scenario: Fichier encore tenu
- **GIVEN** un fichier de l'installation tenu par un programme situé hors du répertoire d'installation
- **WHEN** l'attente bornée expire
- **THEN** la version précédente est rétablie et le programme étranger tourne encore

### Requirement: Un refus nomme ce qui tient l'installation

Quand le remplacement est refusé, le message affiché et `install.log` DOIVENT (MUST) porter le fichier ou le dossier tenu et
les programmes relevés, ou dire qu'aucun programme de l'installation n'est en cause. Ils NE DOIVENT PAS (MUST NOT) dire tenu
ce que Windows refuse pour une autre raison : ils DOIVENT alors porter cette raison. S'il existe une version précédente, et
seulement alors, ils DOIVENT dire qu'elle est conservée. Une ligne de commande NE DOIT PAS y figurer.

#### Scenario: Installation silencieuse
- **GIVEN** un serveur MCP ouvert et un installeur lancé en mode silencieux
- **WHEN** il arrive à l'étape de remplacement
- **THEN** il ne ferme rien, échoue avec un code non nul, et `install.log` nomme `morpheus.exe` et le programme qui l'a lancé

#### Scenario: Aucun programme de l'installation en cause
- **GIVEN** un fichier tenu par un programme étranger
- **WHEN** le remplacement est refusé
- **THEN** `install.log` nomme le fichier et dit qu'aucun programme de l'installation ne tourne

#### Scenario: Refus sans fichier tenu
- **GIVEN** un dossier de l'installation que les droits d'accès interdisent de déplacer
- **WHEN** le remplacement est refusé
- **THEN** le motif donné par Windows est porté, et aucun fichier n'est dit tenu

#### Scenario: Première installation refusée
- **GIVEN** un répertoire sans version précédente
- **WHEN** l'installation est refusée
- **THEN** ni le message ni `install.log` ne parlent d'une version précédente
