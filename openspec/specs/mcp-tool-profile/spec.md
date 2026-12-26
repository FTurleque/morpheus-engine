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
