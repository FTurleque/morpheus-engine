## MODIFIED Requirements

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

## ADDED Requirements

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
