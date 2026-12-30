# mcp-tool-profile Specification

## Purpose

Définir quels outils le serveur MCP sert selon le profil demandé au lancement, et ce qu'il répond pour un outil hors de
ce profil. Page durable : `/docs/developer/specifications/mcp-tool-profile.md`.

## Requirements

### Requirement: Le serveur MCP sert le profil d'outils demandé au lancement

Lancé avec `--tools core`, le serveur MCP DOIT (MUST) ne lister que les outils du profil `core` ; lancé avec `--tools all`,
il DOIT lister tous les outils du câblage complet. Sans l'option, il DOIT servir le profil par défaut déclaré. Une valeur
qui n'est pas un profil déclaré DOIT être refusée au lancement, avant toute écriture sur la sortie du protocole.

#### Scenario: Profil réduit
- **WHEN** le serveur est lancé avec `--tools core` et reçoit `tools/list`
- **THEN** la réponse ne porte que des outils du profil `core`, et aucun outil de portefeuille, de vue enregistrée ou de pack de règles

#### Scenario: Profil complet
- **WHEN** le serveur est lancé avec `--tools all` et reçoit `tools/list`
- **THEN** la réponse porte chaque outil que le manifeste de convergence nomme dans sa colonne MCP

#### Scenario: Profil inconnu
- **WHEN** le serveur est lancé avec `--tools tout`
- **THEN** le lancement est refusé par une erreur d'usage qui nomme les profils déclarés
- **AND** rien n'est écrit sur la sortie standard

### Requirement: Un outil hors du profil servi n'est pas appelable

Un appel à un outil qui existe dans le câblage complet mais pas dans le profil servi DOIT (MUST) recevoir la réponse d'un
outil inconnu, qui nomme l'outil demandé. Il NE DOIT PAS (MUST NOT) être exécuté, ni fermer la session.

#### Scenario: Outil d'administration sous le profil réduit
- **GIVEN** un serveur lancé avec `--tools core`
- **WHEN** un client appelle `create_policy_pack`
- **THEN** l'appel échoue comme outil inconnu, en nommant `create_policy_pack`
- **AND** aucun pack n'est créé et la session reste ouverte

#### Scenario: Outil inexistant
- **WHEN** un client appelle un outil qu'aucun profil ne sert
- **THEN** l'appel échoue comme outil inconnu, et la session reste ouverte

### Requirement: Chaque outil servi appartient à un profil déclaré

Chaque outil du câblage complet DOIT (MUST) appartenir à un profil déclaré. Le profil `all` DOIT contenir tout outil du
profil `core`. Un outil sans profil DOIT faire échouer le build, qui le nomme.

#### Scenario: Outil ajouté sans profil
- **GIVEN** un outil servi dont la classe de capacité ne déclare aucun profil
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme l'outil
- **AND** le contrôle, sans cette violation plantée, a examiné un nombre d'outils non nul

#### Scenario: Les instructions disent le profil servi
- **WHEN** un client initialise une session sur un serveur lancé avec `--tools core`
- **THEN** les instructions nomment le profil servi et l'option qui sert l'autre

### Requirement: Le guide des clients liste exactement ce que le profil core ne sert pas

Le guide utilisateur des clients MCP DOIT (MUST) lister par leur nom tous les outils que le profil `all` sert et que le profil
`core` ne sert pas, et aucun autre. Le build DOIT échouer en nommant l'outil quand la liste en oublie un, en garde un de trop ou
en répète un. Une autre page qui décrit le profil `core` DOIT renvoyer à cette liste.

#### Scenario: La liste correspond au catalogue
- **GIVEN** le guide et les deux profils déclarés
- **WHEN** la suite d'architecture compare la liste à la différence entre `all` et `core`
- **THEN** les deux ensembles sont égaux
- **AND** la liste contient `execute_query`, `export_query` et `evaluate_policies`

#### Scenario: Un outil ajouté hors de core sans mise à jour du guide
- **GIVEN** un outil nouveau déclaré dans le seul profil `all`
- **WHEN** la suite d'architecture s'exécute sans que le guide change
- **THEN** elle échoue et nomme l'outil absent de la liste

#### Scenario: Un outil entré dans core reste dans la liste
- **GIVEN** un outil que le profil `core` sert et que le guide liste encore comme absent
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme l'outil en trop

#### Scenario: La liste est introuvable
- **GIVEN** un guide dont la section qui porte la liste a été renommée ou vidée
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue au lieu de comparer un ensemble vide

### Requirement: Les instructions du profil core nomment chaque famille absente

Les instructions que le serveur remet sous le profil `core` DOIVENT (MUST) nommer chaque famille d'outils absente de ce profil,
requêtes et exports compris, et dire par quelle option l'utilisateur obtient l'autre profil. Elles NE DOIVENT PAS (MUST NOT)
nommer un outil que le profil ne sert pas, ni dépasser la borne déclarée des instructions.

#### Scenario: Un modèle lit les absences du profil réduit
- **GIVEN** un serveur lancé avec `--tools core`
- **WHEN** un client l'initialise
- **THEN** les instructions citent les portefeuilles, les requêtes et leurs exports, les vues enregistrées, les packs de règles et
  leur évaluation, le raisonnement et l'application d'une transition
- **AND** elles citent `--tools all`

#### Scenario: Aucun outil absent n'est nommé
- **GIVEN** les mêmes instructions
- **WHEN** elles sont comparées au catalogue
- **THEN** aucun nom d'outil hors du profil `core` n'y figure

#### Scenario: Les instructions restent dans leur borne
- **GIVEN** les instructions de chaque profil
- **WHEN** leur longueur est mesurée
- **THEN** elle ne dépasse pas la borne que le serveur déclare, et une construction au-delà échoue dans les tests

#### Scenario: Le profil complet n'annonce aucune absence
- **GIVEN** un serveur lancé avec `--tools all`
- **WHEN** un client l'initialise
- **THEN** les instructions disent que tous les outils sont servis
