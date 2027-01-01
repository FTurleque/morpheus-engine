## Purpose

Définir ce que MORPHEUS envoie au moteur de contexte technique optionnel : la requête d'intention, la place des contraintes et les
bornes à respecter. Page durable : `/docs/developer/specifications/technical-context-request.md`.

## ADDED Requirements

### Requirement: La requête d'intention d'un changement porte ses contraintes
La requête envoyée pour un changement DOIT (MUST) porter, pour chaque contrainte de ce changement dans le snapshot ACTIVE, une
ligne `Constraint: <énoncé>`, dans un ordre déterministe. Ces contraintes NE DOIVENT PAS (MUST NOT) être placées dans l'argument
`constraints` du moteur.

#### Scenario: Un changement avec des contraintes
- **GIVEN** un changement actif avec deux contraintes et un appelant qui n'en donne aucune
- **WHEN** son contexte augmenté est demandé
- **THEN** la requête reçue par le moteur porte les deux lignes `Constraint:` dans le même ordre à chaque appel
- **AND** l'argument `constraints` est absent, et rien n'est persisté

#### Scenario: Un changement sans contrainte
- **GIVEN** un changement actif sans contrainte
- **WHEN** son contexte augmenté est demandé
- **THEN** la requête ne porte aucune ligne `Constraint:` et l'argument `constraints` est absent

### Requirement: La coupe de la requête retire les autres sections avant les contraintes
Dans la requête d'un changement, les lignes de contraintes DOIVENT (MUST) précéder les exigences touchées, les décisions de
conception et les tâches, et suivre le titre, l'intention et le périmètre.

#### Scenario: Des exigences touchées dépassent la borne
- **GIVEN** un changement avec une contrainte et des exigences touchées dont le texte dépasse la borne de la requête
- **WHEN** son contexte augmenté est demandé
- **THEN** la requête porte la ligne de la contrainte et finit par `[context trimmed]`

#### Scenario: Les sections qui précèdent remplissent la borne
- **GIVEN** un changement dont l'intention seule dépasse la borne de la requête
- **WHEN** son contexte augmenté est demandé
- **THEN** la requête finit par `[context trimmed]`, sans ligne `Constraint:`
- **AND** `intentContext.constraints` de la réponse porte toujours toutes les contraintes

### Requirement: La requête d'intention tient dans les bornes du moteur
La requête, marque de coupe comprise, DOIT (MUST) tenir à la fois dans 16 000 caractères et dans 16 384 octets UTF-8. Une requête
coupée DOIT (MUST) finir par `[context trimmed]` et NE DOIT PAS (MUST NOT) contenir un caractère partiel. Cette règle vaut pour une
exigence comme pour un changement.

#### Scenario: Borne en octets exacte
- **GIVEN** une intention de 16 384 octets UTF-8 et de moins de 16 000 caractères
- **WHEN** la requête est composée
- **THEN** elle est envoyée entière, sans marque de coupe

#### Scenario: Un octet au-delà
- **GIVEN** une intention de 16 385 octets UTF-8 et de moins de 16 000 caractères
- **WHEN** la requête est composée
- **THEN** elle tient dans 16 384 octets et finit par `[context trimmed]`

#### Scenario: Coupe au milieu d'une paire de substitution
- **GIVEN** une intention où la borne tombe à l'intérieur d'un caractère hors du plan de base
- **WHEN** la requête est composée
- **THEN** ce caractère est retiré en entier

### Requirement: Les contraintes données par l'appelant sont relayées sans interprétation
Les contraintes que l'appelant donne par la CLI, MCP ou HTTP DOIVENT (MUST) être transmises telles quelles dans l'argument
`constraints`. Un refus du moteur DOIT (MUST) rendre le contexte technique `UNAVAILABLE` en gardant l'intention, et NE DOIT PAS
(MUST NOT) provoquer un second appel sans les contraintes.

#### Scenario: Le moteur accepte les contraintes
- **GIVEN** un appelant qui donne `language=java` et un moteur qui l'accepte
- **WHEN** le contexte augmenté est demandé
- **THEN** le moteur reçoit exactement `language=java` dans `constraints`

#### Scenario: Le moteur refuse les contraintes
- **GIVEN** un moteur NEXUS qui refuse toute map `constraints` non vide
- **WHEN** l'appelant demande un contexte augmenté avec `language=java`
- **THEN** le statut technique est `UNAVAILABLE` et la réponse garde l'intention, contraintes du changement comprises
- **AND** un seul appel d'outil a eu lieu et rien n'est persisté
