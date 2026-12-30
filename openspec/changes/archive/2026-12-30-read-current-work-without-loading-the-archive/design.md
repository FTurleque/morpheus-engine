# Conception : lire le travail en cours sans charger l'archive

**Profil :** complet — deux ports changent et une règle de filtrage est écrite une seconde fois, en SQL.

## Contexte

- [EXISTANT VÉRIFIÉ] `findUnarchivedContent` est une méthode par défaut du port : lecture complète, puis
  `SnapshotBusinessContent#withoutArchivedChanges`. `ArchivedChangesReaderArchitectureTest` nomme les trois classes qui lisent tout.
- [EXISTANT VÉRIFIÉ] `SqliteSnapshotBusinessContentReader` exécute un nombre fixe d'instructions, une par table.
- [EXISTANT VÉRIFIÉ] La règle des preuves : est écartée une preuve citée par un changement archivé et par aucun changement en
  cours. Une preuve qu'aucun changement ne cite est gardée.
- [EXISTANT VÉRIFIÉ] `ProposedChangeSet#from` traite un changement archivé comme inconnu ; la référence d'une analyse vient de
  `findUnarchivedContent`.
- [EXISTANT VÉRIFIÉ] `ProviderReadRequest` est reçu par les plugins ; seuls l'ingestion et la composition la construisent en production.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `snapshot-content-read-cost` | A read of the current content SHALL NOT read the archived changes | §Persistance, D1 |
| `snapshot-content-read-cost` | A compact view SHALL read only the evidence its answer cites | §Composants, D3 |
| `current-workspace-read` | L'analyse d'un changement ne lit pas l'archive du workspace | §Traitements, D2 |
| `current-workspace-read` | Une lecture sans archive est une demande explicite | §Contrats, D2 |

## Composants et frontières

- `SnapshotBusinessContentStore` : `findUnarchivedContent` redéfinie par le store SQLite ; nouvelle lecture `findEvidence` d'un
  ensemble d'identifiants, servie par les deux stores.
- `CompactQueryViewService` collecte les identifiants cités, puis les lit. Il sort de la liste des lecteurs du contenu complet.
- `ProjectContentIngestion` gagne une lecture sans archive, employée par `WorkspaceChangeAnalysis` seul.
- `OpenSpecSpecificationContentReader` n'énumère pas l'archive quand la requête l'exclut.
- Cherché avant d'écrire : `readValuesByOwner` lit déjà les tables filles par instantané ; la lecture bornée d'un ensemble
  d'identifiants, par tranches, existe déjà dans `SqliteTraceabilityStore` et sert de modèle à `findEvidence`.
- Frontières inchangées ; aucun module n'en gagne une.

## Modèle de domaine et invariants

- `findUnarchivedContent(s)` = `findSnapshotContent(s).withoutArchivedChanges()`, pour tout snapshot et tout store.
- Le décompte des changements laissés de côté, ajouté par `give-the-archive-its-own-ingestion-budget`, est rendu par les deux.
- Une requête sans archive ne contient pas `ARCHIVES`.

## Traitements et interactions

L'analyse demande les catégories publiées, sans archive. Les refus d'une lecture incomplète restent ceux d'une publication pour
le contenu courant. Les deltas ne sont lus que des changements actifs, comme aujourd'hui.

## États et transitions

Sans objet : aucun cycle de vie ne change.

## Contrats d'interface

- `ProviderReadRequest` gagne un booléen, archive comprise par défaut ; le constructeur à trois arguments reste. Un plugin qui
  l'ignore rend plus que demandé, sans fausser l'analyse. `docs/developer/PROVIDER_SDK.md` le documente.
- Aucune surface CLI, MCP ou HTTP ne change de forme.

## Persistance et intégrité

- Changements : `archived_in_source = 0`. Contraintes, décisions, tâches et critères : leur changement n'est pas archivé ; un
  critère sans changement est gardé. Tables filles : même filtre par leur propriétaire.
- Preuves : toutes, moins celles que cite un changement archivé et qu'aucun changement en cours ne cite, preuves à l'appui des
  contraintes et de la vérification des critères comprises.
- Aucun index nouveau n'est supposé : la clé primaire commence par `snapshot_id`. `SqliteQueryPlanGuardTest` juge les plans ; un
  index ne serait ajouté que sur un plan qui le demande, par une migration à décider alors.

## Transactions, concurrence et idempotence

Lectures seules, sur un snapshot immuable.

## Sécurité et isolation

L'analyse ouvre moins de fichiers non fiables ; les contrôles de chemin restent les mêmes (SEC-0157). Les identifiants de
`findEvidence` sont des paramètres liés.

## Gestion des erreurs et reprise

Une archive illisible ne fait plus échouer une analyse. Une base dont le contenu en cours est incohérent échoue à la construction du
contenu. Deux détections changent : une corruption limitée à l'archive n'est vue que par une lecture complète, puisque la lecture du
contenu en cours ne lit pas ces lignes ; une vue compacte ne valide plus tout le contenu, et une preuve citée qui manque donne
l'avertissement `EVIDENCE_NOT_FOUND`.

## Observabilité

Sans objet : aucune métrique nouvelle.

## Performance et stratégie de mesure

- Invariant tenu à chaque build : nombre de lignes et d'instructions indépendant de l'archive, par compteur, sans chronomètre.
- `findEvidence` borne ses paramètres liés par lots ; leur nombre suit la réponse, déjà bornée, pas le snapshot.
- Le gate M19 de lecture du contenu continue de mesurer la lecture complète ; aucune ligne de budget ne bouge.
- `analyze-change` : mesurer avant et après sur ce dépôt et consigner la valeur, sans en faire une borne.

## Compatibilité, migration et retour arrière

Aucune donnée ne change. Retour arrière : retirer la redéfinition rend la méthode par défaut, au même résultat.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui lit l'archive, et qui s'en passe ? | Requêtes et analyse, Ingestion et publication, Persistance, Providers et plugins | `current-workspace-read` › Une lecture sans archive est une demande explicite | page durable `current-workspace-read` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que lit l'analyse d'un changement, et que refuse-t-elle ? | surface, analyse, ingestion, provider, store | `current-workspace-read` › L'analyse d'un changement ne lit pas l'archive du workspace | page durable `current-workspace-read` |
| Activité ou décision | flowchart (activité) | Quelle preuve une lecture courante garde-t-elle ? | Persistance | `snapshot-content-read-cost` › A read of the current content SHALL NOT read the archived changes | page durable `snapshot-content-read-cost` |
| Domaine et ports | classDiagram (UML) | Que gagnent les deux ports ? | Persistance, Providers et plugins | `snapshot-content-read-cost` › A compact view SHALL read only the evidence its answer cites | page durable `snapshot-content-read-cost` |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance n'est ajoutée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande ni option nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui lit l'archive, et qui s'en passe ?

Type : flowchart (composants, adaptation UML) · Portée : existant et cible · Exigences : `current-workspace-read` › Une lecture sans archive est une demande explicite

```mermaid
flowchart LR
    sync["ProjectSynchronization"] -->|"archive comprise"| ingestion["ProjectContentIngestion"]
    analysis["WorkspaceChangeAnalysis"] -.->|"sans archive"| ingestion
    ingestion --> provider["OpenSpecSpecificationContentReader"]
    current["Lectures courantes : qualité, DSL, orchestration"] -->|"findUnarchivedContent"| port{{"port SnapshotBusinessContentStore"}}
    analysis -->|"findUnarchivedContent"| port
    compact["CompactQueryViewService"] -.->|"findEvidence"| port
    named["Changement désigné ou filtre archived"] -->|"findSnapshotContent"| port
    port -.->|"filtre en SQL"| sqlite["store SQLite"]
```

### Que lit l'analyse d'un changement, et que refuse-t-elle ?

Type : sequenceDiagram (UML) · Portée : cible · Exigences : `current-workspace-read` › L'analyse d'un changement ne lit pas l'archive du workspace

```mermaid
sequenceDiagram
    autonumber
    actor A as Utilisateur CLI ou client MCP
    participant W as WorkspaceChangeAnalysis
    participant I as ProjectContentIngestion
    participant P as Provider OpenSpec
    participant B as SnapshotBusinessContentStore
    A->>W: analyse du changement
    W->>I: lecture sans archive
    I->>P: catégories publiées, archive exclue
    alt contenu courant illisible
        P-->>I: catégorie refusée
        I-->>A: refus nommé
    else changement absent ou archivé
        W-->>A: changement inconnu
    else
        P-->>W: contenu courant
        W->>B: contenu courant de l'ACTIVE
        W-->>A: analyse, rien publié
    end
```

### Quelle preuve une lecture courante garde-t-elle ?

Type : flowchart (activité, adaptation UML) · Portée : existant, écrit aussi en SQL par la cible · Exigences : `snapshot-content-read-cost` › A read of the current content SHALL NOT read the archived changes

```mermaid
flowchart TD
    e(["Une preuve du snapshot"]) --> a{"Citée par un changement archivé ou ce qu'il possède ?"}
    a -->|non| keep(["Gardée"])
    a -->|oui| c{"Citée aussi par un changement en cours ou ce qu'il possède ?"}
    c -->|oui| keep
    c -->|non| drop(["Écartée"])
```

### Que gagnent les deux ports ?

Type : classDiagram (UML) · Portée : existant et cible · Exigences : `snapshot-content-read-cost` › A compact view SHALL read only the evidence its answer cites

```mermaid
classDiagram
    class SnapshotBusinessContentStore {
        <<interface>>
        +findSnapshotContent(KnowledgeSnapshotId) Optional
        +findUnarchivedContent(KnowledgeSnapshotId) Optional
        +findEvidence(KnowledgeSnapshotId, Set) List
    }
    class ProviderReadRequest {
        +Path workspaceRoot
        +Set requestedCategories
        +boolean includesArchivedChanges
    }
    class SpecificationContentReader {
        <<interface>>
        +read(ProviderReadRequest, EntityIdentityResolver) ProviderReadResult
    }
    SqliteSnapshotBusinessContentStore ..|> SnapshotBusinessContentStore
    SpecificationContentReader ..> ProviderReadRequest
```

`findEvidence` et `includesArchivedChanges` sont ajoutés ; `findUnarchivedContent` est redéfinie en SQLite. `findEvidence` est vide pour
un snapshot sans contenu, que la vue compacte refuse ; `ProviderReadRequest` est une classe à un constructeur public, car un record ne
garderait pas celui à trois arguments à côté de son constructeur canonique.

## Décisions

### D1 — Filtrer en SQL, sous un test d'égalité avec le filtre Java

- **Nature :** [PROPOSITION], action de l'audit.
- **Exigences servies :** A read of the current content SHALL NOT read the archived changes.
- **Choix :** redéfinir la méthode en SQLite ; la méthode Java reste la définition et sert le store mémoire.
- **Alternatives écartées :** deux jeux de tables (migration et double écriture) ; un cache du contenu filtré (mémoire et
  invalidation pour un coût faible).
- **Compromis :** la règle est écrite deux fois ; un test d'égalité sur un contenu qui couvre chaque branche les tient.
- **ADR :** aucun.

### D2 — Une option de la requête, pas une nouvelle lecture d'`ARCHIVES`

- **Nature :** [PROPOSITION].
- **Exigences servies :** Une lecture sans archive est une demande explicite.
- **Choix :** un booléen, archive comprise par défaut.
- **Alternatives écartées :** faire de la catégorie `ARCHIVES` la seule demande d'archive (la publication devrait l'ajouter, les
  providers sans archive la déclarent non prise en charge et chaque publication gagnerait un avertissement ; un plugin existant
  changerait de sens) ; filtrer après lecture (ne gagne rien).
- **Compromis :** `ARCHIVES` et le booléen se recouvrent ; la combinaison contradictoire est refusée.
- **ADR :** aucun.

### D3 — Lire les preuves par identifiant

- **Nature :** [PROPOSITION], action de l'audit.
- **Exigences servies :** A compact view SHALL read only the evidence its answer cites.
- **Choix :** collecter, puis une lecture groupée.
- **Alternatives écartées :** `findUnarchivedContent` (perd les preuves d'un changement archivé désigné) ; une lecture par preuve
  (une instruction par élément).
- **Compromis :** une opération de plus sur le port.
- **ADR :** aucun.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Une archive mal formée fait échouer l'analyse d'un changement en cours | `ProjectContentIngestion` | `ProposedChangeSet#from`, qui ignore l'archive | corrigé ici ; l'audit ne parle que du coût |
| `ARCHIVES` n'est demandée par aucune publication alors que l'archive est lue | `ProjectContentIngestion#PUBLISHED_CATEGORIES` | `OpenSpecSpecificationContentReader` | gardé et documenté (D2) |

## Stratégie de vérification

| Exigence | Scénario | Preuve (test, validateur, relecture, mesure) | État |
|---|---|---|---|
| A read of the current content SHALL NOT read the archived changes | l'archive grandit | `SqliteSnapshotBusinessContentReadCostTest` | fait |
| A read of the current content SHALL NOT read the archived changes | preuve partagée, sans archive | `SnapshotBusinessContentPersistenceTest` | fait |
| A compact view SHALL read only the evidence its answer cites | les trois | `CompactQueryViewContractTest` | fait |
| L'analyse d'un changement ne lit pas l'archive du workspace | les trois | `WorkspaceChangeAnalysisTest`, `OpenSpecArchivedChangesTest`, `AnalysisLeavesTheArchiveUnreadTest` | fait |
| Une lecture sans archive est une demande explicite | publication | `OpenSpecArchivedChangesTest` | fait |
| Une lecture sans archive est une demande explicite | provider qui ignore, contradiction | `WorkspaceChangeAnalysisTest`, `ProviderReadRequestTest` | fait |

## Documentation durable et diagrammes à mettre à jour

Créer et indexer `docs/developer/specifications/current-workspace-read.md` ; mettre à jour `snapshot-content-read-cost.md`,
`mcp-quality-and-analysis.md`, `docs/developer/OPENSPEC_PROVIDER.md` et `docs/developer/PROVIDER_SDK.md`.

## Questions ouvertes

Aucune.
