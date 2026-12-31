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

### Requirement: Une garde de politique dont le changement est absent ou archivé rend UNKNOWN

Une règle `CONSTRAINT_GUARD` ou `LIFECYCLE_GUARD` qui nomme un changement absent du snapshot `ACTIVE`, ou archivé, DOIT (MUST)
rendre `UNKNOWN` à l'origine, sans preuve, et NE DOIT PAS (MUST NOT) rendre `PASS` ni `BLOCK`. Sa raison DOIT (MUST) nommer le
changement, dire s'il est absent ou archivé et, absent, combien de changements archivés manquent au snapshot. Une garde DOIT (MUST)
lire ses contraintes dans un seul snapshot. Un changement en cours sans contrainte garde `PASS`.

#### Scenario: Garde de contraintes sur un changement absent
- **GIVEN** un snapshot `ACTIVE` et une règle `CONSTRAINT_GUARD` de sévérité `BLOCKER` qui nomme un changement qu'il ne porte pas
- **WHEN** le pack est évalué, par l'évaluation de la portée ou par un essai à blanc
- **THEN** la règle rend `UNKNOWN`, sa liste de preuves est vide et sa raison dit que le changement est absent
- **AND** la CLI imprime la décision et sort en 4, HTTP répond `200` et l'outil MCP rend le rapport, avec la même décision
- **AND** rien n'est persisté

#### Scenario: Garde de contraintes sur un changement archivé
- **GIVEN** un snapshot `ACTIVE` qui porte le changement nommé, archivé par sa source, avec une contrainte
- **WHEN** la règle `CONSTRAINT_GUARD` est évaluée
- **THEN** elle rend `UNKNOWN` et sa raison dit que le changement est archivé, sur le store mémoire et sur SQLite

#### Scenario: Changement archivé après la création du pack
- **GIVEN** une garde active sur un changement en cours, dont la source déplace ensuite le répertoire sous l'archive
- **WHEN** le projet est synchronisé puis la portée évaluée
- **THEN** la garde rend `UNKNOWN`, parce que l'identité qu'elle nomme n'est plus dans le snapshot, et jamais `PASS`

#### Scenario: Garde de cycle de vie sur un changement absent ou archivé
- **GIVEN** une règle `LIFECYCLE_GUARD` qui nomme un changement absent, et une autre qui nomme un changement archivé
- **WHEN** elles sont évaluées
- **THEN** chacune rend `UNKNOWN` avec la raison de son cas, et aucune erreur n'est rendue à l'appelant

#### Scenario: Changement en cours sans contrainte
- **GIVEN** un changement non archivé, présent dans le snapshot et sans contrainte
- **WHEN** la règle `CONSTRAINT_GUARD` qui le nomme est évaluée
- **THEN** elle rend `PASS`, comme avant ce changement

#### Scenario: Override explicite sur une garde inconnue
- **GIVEN** une garde qui rend `UNKNOWN` parce que son changement est archivé, et un override `FORCE_BLOCK` sur sa règle
- **WHEN** la portée est évaluée
- **THEN** la décision effective est `BLOCK`, et la décision d'origine rapportée reste `UNKNOWN`

#### Scenario: Publication pendant le parcours des contraintes
- **GIVEN** un changement en cours de 150 contraintes, dont une bloquante après la première page
- **WHEN** un snapshot qui retire 60 contraintes de la première page est publié pendant l'évaluation de sa garde
- **THEN** la garde décide sur le snapshot lu au départ et rend `BLOCK` pour une sévérité `BLOCKER`, jamais `PASS`

#### Scenario: Changement absent d'un historique tronqué
- **GIVEN** un snapshot `ACTIVE` dont la publication a laissé trois changements archivés de côté
- **WHEN** une garde de contraintes et une garde de cycle de vie nomment un changement qu'il ne porte pas
- **THEN** chacune rend `UNKNOWN` et sa raison finit par `; archived changes left out of this snapshot: 3`
- **AND** la raison ne porte aucun décompte quand rien n'a été laissé de côté

### Requirement: Une garde dont le changement manque n'arrête pas l'évaluation des autres règles

Quand une règle nomme un changement absent ou archivé, l'évaluation de gouvernance DOIT (MUST) rendre un résultat pour chaque
autre règle de chaque pack actif de la portée, avec la décision que cette règle aurait eue sans la première.

#### Scenario: Pack mixte
- **GIVEN** un pack qui porte une garde de cycle de vie sur un changement absent, un seuil de qualité tenu et une garde de contraintes violée sur un changement en cours
- **WHEN** la portée est évaluée
- **THEN** le rapport porte trois résultats : `UNKNOWN`, `PASS` et `BLOCK`
- **AND** la décision agrégée est `BLOCK`

#### Scenario: Garde inconnue et règles tenues
- **GIVEN** un pack dont une garde nomme un changement archivé et dont toutes les autres règles rendent `PASS`
- **WHEN** la portée est évaluée
- **THEN** la décision agrégée est `UNKNOWN`, jamais `PASS`

### Requirement: Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé

Quand l'appelant désigne un changement archivé, l'évaluation de ses contraintes, son état et ses conditions bloquantes DOIVENT (MUST)
être refusés comme état : code 4 par la CLI, 409 `STATE_CONFLICT` par HTTP, résultat d'outil en erreur par MCP. Le refus DOIT nommer
le changement et dire qu'il est archivé. La réponse NE DOIT PAS (MUST NOT) être une page vide, ni dire le changement introuvable. Un
changement que le snapshot ne porte pas DOIT rester introuvable.

#### Scenario: Évaluation des contraintes d'un changement archivé
- **GIVEN** un snapshot avec un changement archivé qui portait des contraintes
- **WHEN** `constraints evaluate --change` le désigne
- **THEN** la commande sort en 4 et dit que ce changement est archivé
- **AND** aucune page n'est écrite, ni en texte ni en JSON

#### Scenario: État et conditions bloquantes par MCP
- **GIVEN** le même changement, rendu par `list_changes` avec `archived`
- **WHEN** `get_change_status` puis `get_blocking_conditions` le désignent
- **THEN** chaque outil rend une erreur qui dit que le changement est archivé

#### Scenario: État et conditions bloquantes par HTTP
- **WHEN** les routes `status` et `blocking-conditions` désignent ce changement
- **THEN** chacune répond 409 `STATE_CONFLICT` et dit que le changement est archivé

#### Scenario: Changement absent
- **WHEN** les mêmes lectures désignent un identifiant que le snapshot ne porte pas
- **THEN** la réponse est « introuvable » : 3 par la CLI, 404 par HTTP, erreur nommée par MCP

#### Scenario: Orchestration et transition d'un changement archivé
- **WHEN** l'état d'orchestration ou une transition de ce changement archivé est demandé
- **THEN** la réponse reste « introuvable » : 3 par la CLI, 404 par HTTP, erreur nommée par MCP

#### Scenario: Changement en cours sans contrainte
- **GIVEN** un changement non archivé qui ne porte aucune contrainte
- **WHEN** `constraints evaluate` le désigne
- **THEN** la page est vide et la commande sort en 0

#### Scenario: Descriptions des outils
- **WHEN** un client MCP lit le catalogue
- **THEN** les descriptions de `get_change_status` et de `get_blocking_conditions` disent qu'un changement archivé est refusé

### Requirement: Un lecteur du contenu archivé est nommé avec sa raison

Les classes qui lisent le contenu entier d'un snapshot, changements archivés compris, DOIVENT (MUST) être nommées avec la raison de
chacune. Une classe non nommée qui appelle cette lecture, ou la transmet en référence de méthode, DOIT faire échouer le build.
Une classe nommée qui ne l'emploie plus DOIT le faire échouer jusqu'à son retrait de la liste.

#### Scenario: Lecture transmise en référence de méthode
- **GIVEN** une classe de production absente de la liste
- **WHEN** elle transmet la lecture du contenu entier en référence de méthode, sans l'appeler
- **THEN** la suite d'architecture échoue et nomme la classe

#### Scenario: Lecture appelée directement
- **GIVEN** une classe de production absente de la liste
- **WHEN** elle appelle la lecture du contenu entier
- **THEN** la suite d'architecture échoue et nomme la classe

#### Scenario: Lecteur nommé qui emploie une référence
- **GIVEN** une classe nommée dont le seul usage de cette lecture est une référence de méthode
- **WHEN** la suite vérifie que chaque classe nommée lit encore le contenu entier
- **THEN** la classe est acceptée

#### Scenario: Lecteur nommé devenu inutile
- **GIVEN** une classe nommée qui n'emploie plus cette lecture
- **WHEN** la suite s'exécute
- **THEN** elle échoue et demande de retirer la classe de la liste
