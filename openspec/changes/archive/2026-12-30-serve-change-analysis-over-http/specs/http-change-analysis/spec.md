# Spec delta : http-change-analysis

## Purpose

Définir la route HTTP qui analyse l'impact d'un changement en cours sur le snapshot en vigueur : ce qu'elle rend, qui peut
l'appeler à distance, ce qu'elle refuse et ce qu'elle ne divulgue pas. Page durable :
`/docs/developer/specifications/http-change-analysis.md`.

## ADDED Requirements

### Requirement: L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP

`GET /api/v1/projects/{projectId}/changes/{changeId}/analysis` DOIT (MUST) rendre, dans l'enveloppe commune des succès, le même contenu que l'outil
`analyze_change` et que `analyze-change` en JSON pour le même projet, le même changement et la même profondeur. Le paramètre `depth`
DOIT avoir le défaut et la borne des autres lectures de changement ; tout autre paramètre DOIT être refusé.

#### Scenario: Même analyse sur les trois surfaces
- **GIVEN** un projet synchronisé et un changement en cours qui modifie une exigence publiée
- **WHEN** l'analyse est demandée par HTTP, par MCP et par la CLI en JSON, à la même profondeur
- **THEN** les trois contenus sont égaux, avertissements et raison de troncature compris, aux identités près des entités que la base ne connaît
  pas, `evidenceId` compris

#### Scenario: Profondeur qui borne les dépendances
- **GIVEN** une exigence modifiée au début d'une chaîne de dépendances publiée plus longue que la première profondeur demandée
- **WHEN** l'analyse est demandée par HTTP à cette profondeur, puis à une profondeur qui couvre la chaîne
- **THEN** la première dit sa troncature, la seconde rend toute la chaîne, et chacune égale celle de la CLI

#### Scenario: Changement modifié depuis la dernière synchronisation
- **GIVEN** un changement publié, dont un delta a été modifié dans le workspace sans nouvelle synchronisation
- **WHEN** son analyse est demandée par HTTP
- **THEN** elle porte sur le delta du workspace, comparé au snapshot `ACTIVE`, et ce snapshot est inchangé

#### Scenario: Profondeur à la borne et au-delà
- **GIVEN** la borne de profondeur des lectures de changement
- **WHEN** l'analyse est demandée à cette borne, puis à la valeur suivante
- **THEN** la première est servie et la seconde reçoit `400` avant toute lecture du workspace

#### Scenario: Paramètre inconnu
- **GIVEN** une demande qui porte un paramètre autre que `depth`, tel qu'un chemin de workspace
- **WHEN** elle est reçue
- **THEN** elle est refusée par `400`, et le paramètre n'a aucun effet

### Requirement: La route d'analyse ne publie rien et ne divulgue aucun emplacement

L'analyse par HTTP NE DOIT PAS (MUST NOT) modifier la base, l'état de synchronisation ni le workspace. Elle DOIT (MUST) lire le seul
workspace du projet enregistré, par le provider enregistré, et, quand des racines autorisées sont configurées, refuser un workspace
qui en sort, liens compris. Aucune réponse, succès ou refus, NE DOIT contenir un chemin absolu du serveur.

#### Scenario: Aucune écriture
- **GIVEN** un projet synchronisé, dont la base est relevée table par table
- **WHEN** l'analyse est servie, puis refusée pour un changement inconnu
- **THEN** la base est identique et le snapshot `ACTIVE` est le même

#### Scenario: Workspace hors des racines autorisées
- **GIVEN** un serveur aux racines autorisées configurées, et un projet enregistré dont la racine en sort, directement ou par un lien
- **WHEN** l'analyse est demandée
- **THEN** elle est refusée avant la lecture du workspace, avec le statut que `sync` donne à ce refus, et sans nommer la racine

#### Scenario: Sources rendues relatives
- **GIVEN** une analyse servie à un client distant
- **WHEN** ses provenances sont lues
- **THEN** chaque source de fichier est relative au workspace

### Requirement: L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire

En HTTP distant, la route DOIT (MUST) demander le rôle WRITE, être comptée dans le plafond des requêtes privilégiées et suivre l'échéance
de ce rôle. Une réponse au-delà de la borne du mandataire DOIT être refusée entière, jamais tronquée. Une analyse interrompue par
l'échéance NE DOIT PAS (MUST NOT) laisser d'effet dans la base.

#### Scenario: Rôle READ
- **GIVEN** un client distant de rôle READ
- **WHEN** il demande une analyse
- **THEN** il reçoit `403` avant toute lecture du workspace

#### Scenario: Rôles WRITE et ADMIN
- **GIVEN** un client distant de rôle WRITE, puis un client de rôle ADMIN
- **WHEN** chacun demande une analyse
- **THEN** chacun reçoit la réponse du serveur local

#### Scenario: Plafond des requêtes privilégiées atteint
- **GIVEN** autant de requêtes privilégiées en cours que le plafond en admet
- **WHEN** une analyse de plus est demandée
- **THEN** elle reçoit `429` avec le code du plafond privilégié, et une lecture de rôle READ est servie tant qu'un exécutant de base du
  serveur local est libre

#### Scenario: Échéance dépassée
- **GIVEN** une analyse plus longue que l'échéance du mandataire
- **WHEN** l'échéance passe
- **THEN** le client reçoit le statut et le code d'échéance de ce rôle, et la base est inchangée

### Requirement: Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide

La route DOIT (MUST) rendre `404` pour un projet ou un changement que l'analyse ne connaît pas, changement archivé compris, et `409`
quand le projet n'a pas de snapshot `ACTIVE`, que son provider n'est pas embarqué, que son workspace a disparu, que sa lecture est
incomplète ou que le changement écrit une même exigence sous deux sections. Elle NE DOIT PAS (MUST NOT) rendre une analyse vide ou
partielle à la place d'un refus.

#### Scenario: Changement inconnu ou archivé
- **GIVEN** un projet synchronisé
- **WHEN** l'analyse est demandée pour un changement absent du workspace, puis pour un changement que la source archive
- **THEN** chaque demande reçoit `404` et nomme le changement

#### Scenario: Changement jamais publié
- **GIVEN** un changement écrit dans le workspace depuis la dernière synchronisation, donc sans identité enregistrée
- **WHEN** une analyse est demandée pour l'identité qu'il n'a pas encore
- **THEN** elle reçoit `404`, et aucune identité n'est enregistrée pour lui

#### Scenario: Projet jamais synchronisé
- **GIVEN** un projet enregistré sans snapshot `ACTIVE`
- **WHEN** l'analyse est demandée
- **THEN** elle reçoit `409`, et le workspace n'est pas lu

#### Scenario: Lecture incomplète du workspace
- **GIVEN** un workspace dont un fichier de changement est illisible
- **WHEN** l'analyse est demandée
- **THEN** elle reçoit `409`, avec la catégorie non lue et le fichier relatif au workspace, et aucune analyse partielle

#### Scenario: Exigence écrite sous deux sections
- **GIVEN** un changement en cours qui écrit la même exigence sous `ADDED` et sous `MODIFIED`
- **WHEN** l'analyse est demandée
- **THEN** elle reçoit `409`, qui nomme le changement, l'exigence et les deux sections

#### Scenario: Workspace disparu
- **GIVEN** un projet enregistré dont le répertoire n'existe plus
- **WHEN** l'analyse est demandée
- **THEN** elle reçoit `409`, qui nomme le projet et non le répertoire

#### Scenario: Identifiant mal formé
- **GIVEN** un identifiant de projet ou de changement qui n'est pas une identité valide
- **WHEN** l'analyse est demandée
- **THEN** elle reçoit `400` avant toute lecture
