## Purpose

Définir qui publie un snapshot composé de plusieurs providers, l'ordre dans lequel ses états sont écrits et ce qui est refusé
avant toute publication. Page durable : `/docs/developer/specifications/composed-snapshot-publication.md`.

## ADDED Requirements

### Requirement: Une publication composée est exécutée par un seul cas d'usage applicatif

La sonde des providers, le scan de leurs répertoires, le plan, les lectures, la publication, l'état de composition et la clôture
du plan DOIVENT (MUST) être enchaînés dans `morpheus-application`. Une classe d'un transport NE DOIT PAS (MUST NOT) dépendre du
service qui publie un snapshot.

#### Scenario: Composition par la CLI
- **GIVEN** un projet dont le workspace est supporté par deux providers
- **WHEN** `composition sync --project <id>` est appelé
- **THEN** un snapshot composé est `ACTIVE` et la sortie de la commande a la même forme qu'avant ce changement
- **AND** `sync-status` rend `FRESH`, et son nombre de sources compte celles des deux providers

#### Scenario: Un transport publie lui-même
- **GIVEN** une classe de `morpheus-cli`, `morpheus-api` ou `morpheus-mcp` qui construit le service de publication
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la classe
- **AND** la règle, privée de cette violation plantée, passe sur un ensemble de classes non vide

### Requirement: Un snapshot composé n'est jamais ACTIVE sans son état de composition

L'état de composition DOIT (MUST) être enregistré avant l'activation du snapshot qu'il décrit. Un échec de cet enregistrement
DOIT laisser le snapshot précédent `ACTIVE`, le candidat en échec et le plan clos en échec.

#### Scenario: L'enregistrement de l'état échoue
- **GIVEN** un projet avec un snapshot `ACTIVE` et un store qui refuse d'enregistrer l'état de composition
- **WHEN** `composition sync` est appelé
- **THEN** la commande échoue, le snapshot `ACTIVE` est le précédent et le candidat est `FAILED`
- **AND** l'état de synchronisation demande une reconstruction

#### Scenario: Arrêt entre l'activation et la clôture du plan
- **GIVEN** un snapshot composé activé et une clôture du plan qui n'a pas eu lieu
- **WHEN** le projet est lu
- **THEN** `composition status` rend l'état du snapshot `ACTIVE` et `sync-status` rend `REBUILD_REQUIRED`
- **AND** un nouveau `composition sync` rétablit un état complet

### Requirement: Une composition ne publie que des lectures complètes

Chaque provider retenu DOIT (MUST) satisfaire la règle qui régit la publication d'un seul provider : une catégorie publiée en
échec, ou partielle parce qu'une source est rejetée, refuse la composition entière. Le refus DOIT nommer le provider et les
catégories. Un scan incomplet DOIT refuser avant toute lecture.

#### Scenario: Un des deux providers rejette une source
- **GIVEN** un workspace composé dont un changement OpenSpec est mal formé et dont la source Structured Markdown est lisible
- **WHEN** `composition sync` est appelé
- **THEN** la commande est refusée, le refus nomme `openspec` et les catégories non lues
- **AND** le snapshot `ACTIVE` et son état de composition sont inchangés

#### Scenario: Scan incomplet
- **GIVEN** un workspace composé dont une source ne peut pas être observée
- **WHEN** `composition sync` est appelé
- **THEN** la commande est refusée comme `sync` l'est dans ce cas, et aucun provider n'est lu
- **AND** l'état de synchronisation porte `SCAN_INCOMPLETE`

#### Scenario: Deux publications concurrentes
- **GIVEN** une composition en cours et une autre synchronisation du même projet qui déplace l'état la première
- **WHEN** la composition se clôt
- **THEN** elle est refusée comme conflit d'état et n'efface pas l'état de l'autre
