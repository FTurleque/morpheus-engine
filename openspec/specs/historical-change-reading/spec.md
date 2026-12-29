# historical-change-reading Specification

## Purpose

Définir ce qu'un changement archivé devient dans un snapshot publié et comment une lecture le demande, sans qu'il soit
jamais présenté comme actif. Page durable : `/docs/developer/specifications/historical-change-reading.md`.

## Requirements

### Requirement: Un changement archivé est publié comme historique

Quand un workspace OpenSpec contient des changements sous `openspec/changes/archive/`, la publication DOIT (MUST) inclure
chacun, dans la limite du budget propre à l'archive, comme un changement archivé dans la source, avec son titre, son
intention, ses décisions et ses tâches, et sa date d'archivage quand le nom du répertoire la porte. Les deltas d'exigences
d'un changement archivé NE DOIVENT PAS (MUST NOT) être publiés comme propositions.

#### Scenario: Workspace avec archive
- **GIVEN** un workspace avec un changement actif et deux changements archivés
- **WHEN** le projet est synchronisé
- **THEN** le snapshot porte trois changements, dont deux archivés dans la source, sur le store mémoire et sur SQLite
- **AND** la catégorie `ARCHIVES` est rapportée lue

#### Scenario: Deltas d'un changement archivé
- **GIVEN** un changement archivé qui porte un delta d'exigence
- **WHEN** le projet est synchronisé
- **THEN** aucune exigence d'état `PROPOSED` n'est publiée pour ce delta

#### Scenario: Répertoire archivé sans date
- **GIVEN** un changement archivé dont le nom de répertoire ne commence pas par une date
- **WHEN** le projet est synchronisé
- **THEN** le changement est publié comme archivé, et sa date d'archivage est absente

#### Scenario: Archive illisible
- **GIVEN** un changement archivé dont la proposition ne peut pas être lue
- **WHEN** le projet est synchronisé
- **THEN** la publication est refusée, comme pour un changement actif illisible, et le refus nomme le fichier
- **AND** le snapshot `ACTIVE` précédent reste en place

### Requirement: Une lecture de changements ne rend l'historique que sur demande

Une lecture qui énumère des changements, des contraintes, des décisions, des tâches ou des critères DOIT (MUST) écarter, sans
filtre, ceux des changements archivés. La liste des changements DOIT rendre les changements archivés quand l'appelant le
demande par le filtre `archived`, sur la CLI, MCP et HTTP. Chaque changement rendu DOIT dire s'il est archivé.

#### Scenario: Liste par défaut
- **GIVEN** un snapshot avec un changement actif et deux historiques
- **WHEN** `changes list` est appelé sans filtre
- **THEN** un seul changement est rendu, comme avant ce changement

#### Scenario: Historique demandé
- **GIVEN** le même snapshot
- **WHEN** la liste est demandée avec le filtre `archived`, par la CLI, par `list_changes` et par HTTP
- **THEN** chaque surface rend les deux changements archivés, dans le même ordre, chacun avec sa date d'archivage

#### Scenario: Tâches d'un changement archivé
- **GIVEN** le même snapshot, dont les changements archivés portent des tâches et des décisions
- **WHEN** les tâches et les décisions du projet sont lues sans désigner de changement
- **THEN** seules celles du changement actif sont rendues, comme avant ce changement

#### Scenario: Valeur de filtre inconnue
- **WHEN** la liste est demandée avec une valeur de filtre qui n'est pas un booléen
- **THEN** la demande est refusée comme entrée invalide, sans lecture du snapshot

### Requirement: Un changement historique ne compte pas comme travail en cours

Les mesures et constats de qualité qui portent sur les changements et les tâches en cours NE DOIVENT PAS (MUST NOT)
compter un changement archivé ni ses tâches. Une transition de cycle de vie demandée sur un changement archivé DOIT (MUST)
être refusée comme celle d'un changement que la lecture par défaut ne rend pas.

#### Scenario: Rapport qualité
- **GIVEN** un snapshot dont tous les changements sont archivés
- **WHEN** le rapport qualité est demandé
- **THEN** les décomptes de tâches en cours sont ceux d'un projet sans changement actif

#### Scenario: Transition sur un historique
- **WHEN** une transition de cycle de vie est demandée sur un changement archivé
- **THEN** elle est refusée comme changement introuvable et rien n'est persisté

### Requirement: Un historique laissé de côté est annoncé partout où il se lit

Le nombre de changements archivés laissés de côté à la publication DOIT (MUST) être enregistré avec le snapshot. Le reçu de
synchronisation, publiée ou non, l'état de composition, la liste des changements archivés et le refus d'un changement
introuvable DOIVENT le dire sur la CLI, MCP et HTTP quand il n'est pas nul. Une réponse NE DOIT PAS (MUST NOT) présenter un historique tronqué comme complet.

#### Scenario: Reçu d'une publication
- **GIVEN** un workspace dont trois changements archivés dépassent le budget de l'archive
- **WHEN** le projet est synchronisé par la CLI, par `sync_project` ou par HTTP
- **THEN** le reçu porte `published=true`, `archivedChangesLeftOut=3` et un avertissement qui nomme la borne atteinte, sans chemin

#### Scenario: Reçu d'une synchronisation sans changement
- **GIVEN** le même projet, dont aucune source n'a changé depuis
- **WHEN** `sync` est rappelé
- **THEN** le reçu porte `published=false` et encore `archivedChangesLeftOut=3`, lu du snapshot `ACTIVE`

#### Scenario: Liste des changements archivés
- **GIVEN** le même snapshot, sur le store mémoire et sur SQLite, base rouverte
- **WHEN** la liste est demandée avec le filtre `archived` sur chaque surface
- **THEN** chaque page porte `archivedChangesLeftOut=3`, distinct du nombre total de résultats

#### Scenario: État de composition
- **GIVEN** le même workspace, publié par `composition sync`
- **WHEN** la réponse de cette commande est lue, puis l'état de composition sur chaque surface
- **THEN** chacun porte `archivedChangesLeftOut=3`

#### Scenario: Changement laissé de côté demandé par son identifiant
- **GIVEN** un changement archivé publié dans un snapshot antérieur et laissé de côté par le snapshot `ACTIVE`
- **WHEN** il est demandé par son identifiant
- **THEN** la réponse garde le statut d'un changement introuvable et dit que trois changements archivés ne sont pas dans le snapshot

#### Scenario: Snapshot publié par une version antérieure
- **GIVEN** une base au niveau de schéma de 1.2.5, qui refusait de publier une archive au-delà d'une borne, avec un snapshot `ACTIVE`
- **WHEN** elle est ouverte puis lue
- **THEN** le décompte de ce snapshot est zéro et son contenu est inchangé

### Requirement: Un changement archivé garde son identité hors de la fenêtre lue

Un changement archivé que la lecture laisse de côté NE DOIT PAS (MUST NOT) perdre la liaison d'identité qu'une publication
antérieure lui a donnée. S'il est lu de nouveau, il DOIT (MUST) être publié sous la même identité, et les snapshots
antérieurs qui le portent DOIVENT rester lisibles sans changement.

#### Scenario: Sortie puis retour dans la fenêtre
- **GIVEN** un changement archivé publié, puis laissé de côté par la publication suivante
- **WHEN** des archives plus récentes sont retirées du workspace et que le projet est synchronisé
- **THEN** le changement est publié de nouveau avec l'identifiant qu'il portait
- **AND** le premier snapshot le rend toujours, avec ses décisions et ses tâches
