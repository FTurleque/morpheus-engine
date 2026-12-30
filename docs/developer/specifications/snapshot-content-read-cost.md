# Coût de la lecture du contenu d'un snapshot (`snapshot-content-read-cost`)

Spec de référence : [`spec.md`](../../../openspec/specs/snapshot-content-read-cost/spec.md) · R3 et R4 ajoutées par le changement
`2026-12-30-read-current-work-without-loading-the-archive` · Relevé du 2026-12-24 sur `9edf499a`, complété le 2026-12-30.

## Objet et périmètre

Lire le contenu métier d'un snapshot (`SnapshotBusinessContentStore.findSnapshotContent`) coûte un nombre d'énoncés SQL qui
ne dépend pas de sa taille, et retourne le contenu enregistré : mêmes éléments, même ordre, mêmes valeurs sous le même
propriétaire, sur les deux stores. Une lecture du contenu en cours laisse l'archive dans la base, et une vue compacte ne lit que les
preuves qu'elle cite.

- **Acteurs** : les services qui lisent un snapshot publié (requêtes de contenu et de contexte, contraintes, état
  d'orchestration, transitions, analyse de changement, qualité) ; le store `SqliteSnapshotBusinessContentStore` et son
  lecteur `SqliteSnapshotBusinessContentReader`.
- **Inclus** : la lecture complète du contenu par le store SQLite, celle du contenu en cours, celle de preuves par identifiant, les
  valeurs ordonnées, la parité avec le store mémoire, le budget de temps de la lecture complète.
- **Exclus** : l'écriture du contenu ; une lecture par sorte d'élément ou un cache ; les exigences versionnées, lues par un autre port ;
  la lecture des liens ([`traceability-link-read-cost`](traceability-link-read-cost.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Reading a snapshot's content SHALL cost a number of statements that does not depend on its size | un énoncé par table, jamais un par élément ; le temps est tenu par un budget M19 | `[EXIGENCE]` |
| R2 | The content read SHALL be the value that was stored | éléments et valeurs dans l'ordre, liste vide pour un propriétaire sans valeur, contenu absent rendu absent, stores égaux | `[EXIGENCE]` |
| R3 | A read of the current content SHALL NOT read the archived changes | l'archive est filtrée dans les requêtes ; même valeur que `withoutArchivedChanges` | `[EXIGENCE]` |
| R4 | A compact view SHALL read only the evidence its answer cites | preuves lues par identifiant, celles d'un changement archivé comprises | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` (`SqliteSnapshotBusinessContentReader.find`,
  [source](../../../morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteSnapshotBusinessContentReader.java)) :
  la lecture prépare un énoncé pour l'en-tête `snapshot_business_content`, un par table d'éléments et un par table de
  valeurs ordonnées. Aucun énoncé n'est préparé dans la boucle des éléments.
- **Regroupement** `[EXISTANT VÉRIFIÉ]` : `readValuesByOwner` lit toutes les valeurs d'une table pour le snapshot, triées
  par propriétaire puis `ordinal`, et les groupe en mémoire. Chaque élément prend ensuite sa liste par son identité, ou une
  liste vide.
- **Ordre** `[EXISTANT VÉRIFIÉ]` : les éléments sortent triés par identité, ordre que le constructeur de
  `SnapshotBusinessContent` impose aux deux stores ; les valeurs sortent dans l'ordre de leur `ordinal`.
- **Absence** `[EXISTANT VÉRIFIÉ]` : sans ligne d'en-tête, `find` rend `Optional.empty()` avant toute autre lecture. Un
  snapshot inconnu et un snapshot sans contenu donnent la même réponse.
- **Valeur orpheline** `[EXISTANT VÉRIFIÉ]` : une ligne de valeur dont le propriétaire n'existe pas est lue par la requête
  groupée et n'est rattachée à rien ; elle n'entre pas dans le contenu. La clé étrangère l'interdit en temps normal.
- **Plan** `[EXISTANT VÉRIFIÉ]` : chaque lecture groupée est servie par la clé primaire de sa table
  (`snapshot_id`, propriétaire, `ordinal`), sans tri temporaire.
- **Échec** `[EXISTANT VÉRIFIÉ]` : une erreur SQL devient `KnowledgeStoreException` (« Cannot read snapshot business
  content … ») ; un store fermé refuse la lecture ([`store-closed-refusal`](store-closed-refusal.md)).
- **Cohérence** `[EXISTANT VÉRIFIÉ]` : les énoncés s'exécutent sur la connexion de l'opération, sans transaction de lecture.
  Le contenu d'un snapshot ne change plus une fois écrit : une seconde écriture identique est sans effet, une écriture
  différente est refusée (« snapshot business content collision »).

- **Contenu en cours** (R3) `[EXISTANT VÉRIFIÉ]` : `findUnarchivedContent` prépare les mêmes énoncés que la lecture complète, chacun avec
  son filtre. Un changement archivé, ce qu'il possède (contraintes, décisions, tâches, critères, valeurs ordonnées) et les preuves qu'eux
  seuls citent restent dans la base ; un critère sans changement et une preuve que rien ne cite sont rendus. Le décompte des changements
  archivés laissés de côté est rendu tel quel. `SnapshotBusinessContent.withoutArchivedChanges` définit la règle, et sert le store mémoire.
- **Preuves par identifiant** (R4) `[EXISTANT VÉRIFIÉ]` : `findEvidence` rend, triées, les preuves demandées que le snapshot porte ; une
  absente manque à la liste. SQLite les lit par lots d'identifiants (`LOOKUP_SLICE`), chacun à partir de l'en-tête du contenu : sans en-tête,
  la réponse est vide même si des lignes de preuve subsistent, et
  la vue compacte refuse alors. Une preuve citée et absente donne l'avertissement `EVIDENCE_NOT_FOUND`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Qui lit le contenu d'un snapshot, et par quel port ? | Requêtes et analyse ; Socle applicatif ; Persistance | R1, R2 | ci-dessous |
| Séquence | sequenceDiagram | Combien d'énoncés prépare la lecture d'un contenu ? | Persistance | R1, R2 | ci-dessous |
| Classes | classDiagram | Quelle valeur la lecture rend-elle ? | Socle applicatif | R2 | ci-dessous |
| Classes | classDiagram | Que gagnent les lecteurs des deux ports ? | Persistance ; Providers et plugins | R3, R4 | ci-dessous |
| Persistance | erDiagram | Quelles tables portent les valeurs ordonnées ? | Persistance | R1, R2 | ci-dessous |
| Activité | flowchart | Quelles gardes refusent le retour d'une lecture par élément ? | Gates et preuves ; Distribution et CI | R1 | ci-dessous |
| Activité | flowchart | Quelle preuve une lecture courante garde-t-elle ? | Persistance | R3 | ci-dessous |

Non applicables : états (le contenu est écrit une fois et ne change plus) ; paquets (aucune frontière de module n'est en
jeu) ; cas d'utilisation, contexte et déploiement (la lecture est interne au processus, sans acteur externe ni nœud).

### Qui lit le contenu d'un snapshot, et par quel port ?

Type : diagramme de composants (flowchart) · Existant vérifié dans les appelants du port et ses deux implémentations ·
Exigences R1, R2.

```mermaid
flowchart LR
    subgraph lecteurs["Requêtes et analyse"]
        business["BusinessContentQueryService"]
        context["ChangeContextQueryService, SpecificationContextQueryService"]
        constraints["ConstraintEvaluationQueryService"]
        orchestration["ChangeOrchestrationStateService"]
        analysis["ChangeAnalysisService et services de qualité"]
    end
    port{{"port SnapshotBusinessContentStore"}}
    subgraph persistance["Persistance"]
        sqlite["SqliteSnapshotBusinessContentStore"]
        reader["SqliteSnapshotBusinessContentReader"]
        memory["MemorySnapshotBusinessContentStore"]
        db[("tables snapshot_…")]
    end
    business --> port
    context --> port
    constraints --> port
    orchestration --> port
    analysis --> port
    sqlite -->|"implémente"| port
    memory -->|"implémente"| port
    sqlite -->|"délègue la lecture"| reader
    reader --> db
```

Un lecteur du travail en cours appelle `findUnarchivedContent` ; seuls ceux que nomme `ArchivedChangesReaderArchitectureTest` chargent le
contenu entier. La liste des services est représentative, non exhaustive.

### Combien d'énoncés prépare la lecture d'un contenu ?

Type : diagramme de séquence · Existant vérifié dans `SqliteSnapshotBusinessContentReader` · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant C as Service lecteur
    participant S as SqliteSnapshotBusinessContentStore
    participant R as SqliteSnapshotBusinessContentReader
    participant DB as SQLite
    C->>S: findSnapshotContent(snapshot)
    S->>S: refuser un store fermé
    S->>R: find(snapshot)
    R->>DB: en-tête snapshot_business_content
    alt aucun en-tête
        R-->>C: Optional vide, aucune autre lecture
    else en-tête présent
        loop chaque sorte d'élément, en nombre fixe
            R->>DB: valeurs ordonnées de tous les propriétaires, s'il y en a
            DB-->>R: lignes triées par propriétaire puis ordinal
            R->>R: grouper en mémoire
            R->>DB: éléments du snapshot, triés par identité
            R->>R: rattacher chaque liste, vide par défaut
        end
        R-->>C: SnapshotBusinessContent
    end
```

La boucle porte sur les sortes d'éléments, que le schéma fixe, jamais sur les éléments. Un snapshot plus grand donne des
résultats plus longs aux mêmes énoncés.

### Quelle valeur la lecture rend-elle ?

Type : diagramme de classes · Existant vérifié dans `SnapshotBusinessContent` et `SnapshotBusinessContentStore` ; membres
utiles seulement · Exigence R2.

```mermaid
classDiagram
    class SnapshotBusinessContentStore {
        <<interface>>
        +putSnapshotContent(SnapshotBusinessContent) void
        +findSnapshotContent(KnowledgeSnapshotId) Optional~SnapshotBusinessContent~
    }
    class SnapshotBusinessContent {
        <<record>>
        KnowledgeSnapshotId snapshotId
        SpecificationVersionId specificationVersionId
        specifications
        scenarios
        changes
        constraints
        designDecisions
        tasks
        acceptanceCriteria
        evidence
    }
    class SqliteSnapshotBusinessContentStore
    class MemorySnapshotBusinessContentStore
    SnapshotBusinessContentStore ..> SnapshotBusinessContent
    SnapshotBusinessContentStore <|.. SqliteSnapshotBusinessContentStore
    SnapshotBusinessContentStore <|.. MemorySnapshotBusinessContentStore
```

Le record trie ses listes par identité et refuse un doublon ou une preuve inconnue à sa construction. Deux stores qui
rendent le même contenu rendent donc des valeurs égales, quel que soit l'ordre des lignes lues.

### Que gagnent les lecteurs des deux ports ?

Type : classDiagram (UML) · Existant vérifié dans les deux ports ; membres utiles seulement · Exigences R3, R4.

```mermaid
classDiagram
    class SnapshotBusinessContentStore {
        <<interface>>
        +findSnapshotContent(KnowledgeSnapshotId) Optional
        +findUnarchivedContent(KnowledgeSnapshotId) Optional
        +findEvidence(KnowledgeSnapshotId, Set) Optional
    }
    class ProviderReadRequest {
        +workspaceRoot() Path
        +requestedCategories() Set
        +includesArchivedChanges() boolean
        +withoutArchivedChanges() ProviderReadRequest
    }
    class SpecificationContentReader {
        <<interface>>
        +read(ProviderReadRequest, EntityIdentityResolver) ProviderReadResult
    }
    SqliteSnapshotBusinessContentStore ..|> SnapshotBusinessContentStore
    SpecificationContentReader ..> ProviderReadRequest
```

Le store SQLite redéfinit les deux lectures partielles ; le store mémoire garde celles du port. La demande faite au provider est décrite
dans [`current-workspace-read`](current-workspace-read.md).

### Quelles tables portent les valeurs ordonnées ?

Type : diagramme entité-association · Existant vérifié dans les migrations V007, V009 et V010 ; seules les tables qui ont des
valeurs ordonnées sont montrées · Exigences R1, R2.

```mermaid
erDiagram
    snapshot_business_content ||--o{ snapshot_scenarios : "snapshot_id"
    snapshot_business_content ||--o{ snapshot_changes : "snapshot_id"
    snapshot_business_content ||--o{ snapshot_constraints : "snapshot_id"
    snapshot_business_content ||--o{ snapshot_acceptance_criteria : "snapshot_id"
    snapshot_scenarios ||--o{ snapshot_scenario_preconditions : "scenario_id"
    snapshot_changes ||--o{ snapshot_change_scope : "change_id"
    snapshot_changes ||--o{ snapshot_change_out_of_scope : "change_id"
    snapshot_changes ||--o{ snapshot_change_risks : "change_id"
    snapshot_constraints ||--o{ snapshot_constraint_blocking_targets : "constraint_id"
    snapshot_constraints ||--o{ snapshot_constraint_supporting_evidence : "constraint_id"
    snapshot_acceptance_criteria ||--o{ snapshot_acceptance_verification_evidence : "acceptance_criterion_id"
    snapshot_change_scope {
        text snapshot_id PK "filtre de la lecture groupée"
        text change_id PK "propriétaire, premier critère"
        integer ordinal PK "second critère"
        text value
    }
```

Les sept tables de valeurs ont la même forme de clé que `snapshot_change_scope` : la lecture par snapshot, propriétaire et
rang suit cette clé. Chaque lien d'une table de valeurs porte aussi `snapshot_id`, en cascade ; les spécifications, décisions, tâches et
preuves n'ont pas de table de valeurs.

### Quelles gardes refusent le retour d'une lecture par élément ?

Type : diagramme d'activité (flowchart) · Existant vérifié dans `SqliteSnapshotBusinessContentReadCostTest`,
`M19FullPublishPerformanceGate` et `.github/workflows/nightly.yml` · Exigence R1.

```mermaid
flowchart TD
    A["Modification du lecteur ou du schéma"] --> B["Suite ordinaire, Linux et Windows"]
    B --> C{"Même nombre d'énoncés préparés pour un petit et un grand contenu ?"}
    C -->|"non"| E1["Échec : les deux comptes sont énoncés"]
    C -->|"oui"| D{"Chaque lecture groupée servie par la clé primaire, sans tri ?"}
    D -->|"non"| E2["Échec : plan de la requête"]
    D -->|"oui"| OK["Build accepté"]
    A --> N["Lane nocturne : validate-m19"]
    N --> F{"Temps de lecture sous le budget déclaré ?"}
    F -->|"non"| E3["Échec du gate de performance"]
    F -->|"oui"| OK2["Mesure consignée au relevé M19"]
```

Le compte est une preuve stable, jouée à chaque build ; le temps dépend de la machine et reste à la lane nocturne. Les deux
sont complémentaires : un compte constant ne dit rien d'un énoncé devenu lent.

### Quelle preuve une lecture courante garde-t-elle ?

Type : flowchart (activité, adaptation UML) · Existant vérifié dans `withoutArchivedChanges` et `SqliteSnapshotBusinessContentReader` ·
Exigence R3.

```mermaid
flowchart TD
    e(["Une preuve du snapshot"]) --> a{"Citée par un changement archivé ou ce qu'il possède ?"}
    a -->|non| keep(["Gardée"])
    a -->|oui| c{"Citée aussi par un changement en cours ou ce qu'il possède ?"}
    c -->|oui| keep
    c -->|non| drop(["Écartée"])
```

La règle est écrite en Java et en SQL. Un test d'égalité les tient l'une à l'autre, sur un contenu qui exerce chaque branche.

## Écarts et questions ouvertes

- `[ÉCART]` Le premier scénario de R1 compare un élément de chaque sorte à cent ; le test compare deux propriétaires à
  quarante. Il compte les énoncés **préparés** ; les requêtes **exécutées**, que le scénario nomme aussi, ne sont pas
  comptées à part.
- `[ÉCART]` « without reading any child table » est vrai dans le code (retour avant toute autre lecture) mais aucun test ne
  l'observe : les tests vérifient seulement que la réponse est vide. Preuve manquante.
- `[ÉCART]` « An owner without values gets an empty list » nomme un changement sans risque et un scénario sans précondition ;
  le test de lecture dédié ne couvre que le changement. Preuve partielle.
- `[EXISTANT VÉRIFIÉ]` La lecture ne se fait pas dans une transaction de lecture ; l'immutabilité du contenu écrit la rend
  cohérente.
- `[ÉCART]` La règle ne regarde que ce que cite un changement. Une preuve citée à la fois par un changement archivé et par une
  spécification, un scénario ou un critère sans changement serait écartée, et la construction du contenu refuserait, dans les deux stores.
  Partagée avec une exigence, elle disparaîtrait du contenu en cours **sans refus** : les exigences sont lues par un autre port, et le
  contenu ne contrôle pas leurs preuves. Le cas n'est pas atteignable avec les providers livrés : seul OpenSpec rend des changements
  archivés, et il tire l'identité d'une preuve de la clé du seul élément qu'elle justifie, donc deux éléments n'en partagent pas.
- `[EXISTANT VÉRIFIÉ]` Une corruption de la base limitée à l'archive n'est vue que par une lecture complète : la lecture du contenu en cours
  ne lit pas ces lignes. Une vue compacte ne construit pas le contenu, donc n'en valide pas la cohérence : une preuve citée qui manque
  donne l'avertissement `EVIDENCE_NOT_FOUND`, pas un refus.
- `[QUESTION OUVERTE]` Un service charge toutes les sortes d'élément du travail en cours, même quand il n'en emploie qu'une. Rien ne décide
  d'une lecture par sorte.
- Pas d'ADR : forme de requête interne au store, retour arrière sans coût (`.claude/rules/adr.md`).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Two snapshots of different sizes cost the same | séquence, activité | archive `2026-11-04-read-a-snapshot-content-in-a-fixed-number-of-statements` | [`SqliteSnapshotBusinessContentReadCostTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteSnapshotBusinessContentReadCostTest.java)`#theNumberOfStatementsOfAReadDoesNotGrowWithTheContent` (autres tailles, énoncés préparés, voir Écarts) |
| R1 | The count is checked on every build | activité | idem | même test, suite ordinaire de `morpheus-store-sqlite` ; plan : `#eachGroupedReadIsServedByThePrimaryKeyWithoutASort` |
| R1 | The time is held by the budget | activité | idem | [`M19FullPublishPerformanceGate`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/M19FullPublishPerformanceGate.java)`#readingTheContentOfALargeSnapshotStaysWithinItsDeclaredBudget`, lane nocturne |
| R2 | Ordered values keep their order and their owner | persistance, classes | idem | [`SnapshotBusinessContentPersistenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SnapshotBusinessContentPersistenceTest.java)`#orderedListsScenarioRequirementAndVerificationEvidenceArePreserved` et `#memoryAndSqliteProduceSameCanonicalProjection` ; [`SqliteSnapshotOrderedValuePersistenceTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteSnapshotOrderedValuePersistenceTest.java)`#orderedChangeAndScenarioListsSurviveARoundTripInWrittenOrder` ; valeur orpheline : `SqliteSnapshotBusinessContentReadCostTest#aChildRowWithoutAParentIsReadAndNeverUsed` |
| R2 | An owner without values gets an empty list | séquence | idem | `SqliteSnapshotBusinessContentReadCostTest#anOwnerWithoutChildValuesReadsBackEmptyBetweenTwoThatHaveSome` (changement seul) |
| R2 | A snapshot without content is still absent | séquence | idem | [`SqliteSnapshotBusinessContentProjectionTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteSnapshotBusinessContentProjectionTest.java)`#completeProjectionRoundTripsThroughExtractedReaderAndWriter` (vide avant l'écriture) ; `SnapshotBusinessContentPersistenceTest#sqliteReopenPreservesExactProjection` (snapshot inconnu) ; absence de lecture des tables filles : **preuve manquante** |
| R3 | The archive grows and the current content does not | séquence | `2026-12-30-read-current-work-without-loading-the-archive` | `SqliteSnapshotBusinessContentReadCostTest#aReadOfTheCurrentContentCostsTheSameWithOneArchivedChangeAndWithAHundred` ; plans : [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyStatementOfAReadThatLeavesTheArchiveOutSearchesTheSnapshotByItsKey` |
| R3 | Evidence shared with a current element | activité | idem | `SnapshotBusinessContentPersistenceTest#theCurrentContentOfBothStoresIsTheWholeOneWithoutItsArchivedChanges` |
| R3 | A snapshot without archive | — | idem | `SqliteSnapshotBusinessContentReadCostTest#aSnapshotWithoutArchiveReadsItsCurrentContentAsItsWholeOne` |
| R4 | A trace in a snapshot with a large archive | classes | idem | [`CompactQueryViewContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CompactQueryViewContractTest.java)`#aTraceAsksTheStoreForTheEvidenceItCitesAndNeverForTheContentOfTheSnapshot` ; lignes lues : `SqliteSnapshotBusinessContentReadCostTest#theEvidenceAskedForByIdentityIsTheOnlyOneRead` |
| R4 | The context of an archived change | classes | idem | `CompactQueryViewContractTest#theContextOfAnArchivedChangeCarriesItsEvidenceFromBothStores` |
| R4 | A cited evidence the snapshot does not hold | classes | idem | `CompactQueryViewContractTest`, avertissement `EVIDENCE_NOT_FOUND` ; `SnapshotBusinessContentPersistenceTest#theEvidenceOfASnapshotIsReadByIdentityAlikeFromBothStores` |

## Sources

- Archive OpenSpec : `openspec/changes/archive/2026-11-04-read-a-snapshot-content-in-a-fixed-number-of-statements/`
  (proposition, conception, tâches).
- Budget : [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md), section 4 bis.
- Pages liées : [`traceability-link-read-cost.md`](traceability-link-read-cost.md),
  [`performance-budget-coverage.md`](performance-budget-coverage.md), [`sqlite-index-coverage.md`](sqlite-index-coverage.md).
