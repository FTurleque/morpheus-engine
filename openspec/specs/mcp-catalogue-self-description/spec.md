# mcp-catalogue-self-description Specification

## Purpose

Définir ce que le serveur MCP dit de lui-même et de chacun de ses outils à un client qui ne connaît ni la CLI ni la
documentation. Page durable : `/docs/developer/specifications/mcp-catalogue-self-description.md`.

## Requirements

### Requirement: Le serveur MCP donne son mode d'emploi à l'initialisation

La réponse du serveur MCP à `initialize` DOIT (MUST) porter un champ `instructions` non vide qui nomme l'outil par lequel
obtenir un `projectId`, dit que les lectures portent sur le snapshot `ACTIVE`, et dit que certains outils écrivent. Tout
nom d'outil cité DOIT être celui d'un outil servi. Le texte NE DOIT PAS (MUST NOT) dépasser la borne déclarée.

#### Scenario: Initialisation d'un client
- **WHEN** un client envoie `initialize`
- **THEN** la réponse porte `instructions`, non vide
- **AND** chaque nom d'outil qui y figure est présent dans la réponse à `tools/list`

#### Scenario: Les instructions citent un outil retiré
- **GIVEN** un outil cité par les instructions et retiré du serveur
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme l'outil cité qui n'est plus servi

#### Scenario: Texte à la borne et au-delà
- **GIVEN** la borne déclarée de longueur des instructions
- **WHEN** le texte a exactement cette longueur, puis un caractère de plus
- **THEN** le build passe dans le premier cas et échoue dans le second en nommant la borne

### Requirement: Chaque paramètre d'un outil servi est décrit

Chaque propriété du schéma d'entrée de chaque outil servi DOIT (MUST) porter une `description` non vide. Un outil servi
dont une propriété est sans description DOIT faire échouer le build, qui nomme l'outil et la propriété.

#### Scenario: Catalogue complet
- **WHEN** un client lit `tools/list`
- **THEN** chaque propriété de chaque `inputSchema` porte une `description` non vide

#### Scenario: Un paramètre ajouté sans description
- **GIVEN** un outil servi auquel une propriété est ajoutée sans description
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme l'outil et la propriété
- **AND** le contrôle, sans cette violation plantée, a examiné un nombre d'outils non nul

### Requirement: Chaque outil servi déclare s'il se borne à lire

Chaque outil servi DOIT (MUST) porter l'annotation `readOnlyHint`. Elle DOIT valoir `true` quand la ligne du manifeste de
convergence qui nomme l'outil porte l'intention `READ`, et `false` quand elle porte `WRITE`. Un écart entre l'annotation
et le manifeste DOIT faire échouer le build.

#### Scenario: Outil de lecture
- **WHEN** un client lit la définition de `find_requirements`
- **THEN** son annotation `readOnlyHint` vaut `true`

#### Scenario: Outil d'écriture
- **WHEN** un client lit la définition de `apply_change_lifecycle_transition`
- **THEN** son annotation `readOnlyHint` vaut `false`

#### Scenario: Annotation contraire au manifeste
- **GIVEN** un outil dont la ligne de manifeste porte `WRITE` et dont l'annotation vaut `true`
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme l'outil, l'intention déclarée et l'annotation publiée

### Requirement: Décrire le catalogue ne change ni un outil ni une réponse

L'ajout des instructions, des descriptions et des annotations NE DOIT PAS (MUST NOT) changer le nom d'un outil, le nom, le
type, les bornes ou le caractère obligatoire d'un paramètre, ni le contenu d'une réponse d'outil.

#### Scenario: Schémas comparés avant et après
- **GIVEN** les schémas d'entrée enregistrés avant le changement
- **WHEN** ils sont comparés aux schémas servis, descriptions et annotations ôtées
- **THEN** ils sont identiques, outil par outil

#### Scenario: Une borne modifiée en passant
- **GIVEN** un outil dont la borne maximale d'un paramètre entier est changée pendant la conversion
- **WHEN** la comparaison s'exécute
- **THEN** elle échoue et nomme l'outil, le paramètre et les deux bornes
