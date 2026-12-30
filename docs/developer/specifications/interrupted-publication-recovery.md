# Reprise des publications interrompues (`interrupted-publication-recovery`)

Spec de référence : [`spec.md`](../../../openspec/specs/interrupted-publication-recovery/spec.md) · Relevé du 2026-12-18 sur `d9ea81f1` · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Avant de servir, chaque commande CLI qui travaille sur des snapshots publiés, le serveur MCP et le serveur HTTP local
reprennent les publications qu'un processus précédent a laissées en cours : un snapshot `BUILDING` ou `VALIDATING`
créé avant un seuil passe à `FAILED`. La reprise ne lit que ces snapshots inachevés, jamais l'historique publié, retiré
ou échoué du projet, dont aucun snapshot n'est supprimé (`PublishedHistoryRetentionPolicy.KEEP_ALL_PUBLISHED`).

- **Acteurs** : `RuntimeSnapshotRecovery` (liste les projets, dans l'ordre des identités), `SnapshotRecoveryService`
  (un projet : candidats, seuil, transitions, compte rendu) ; les stores `MemorySpecificationKnowledgeStore` et
  `SqliteSpecificationKnowledgeStore` ; les trois sites qui lancent la reprise (`CliRuntime.recovering`,
  `MorpheusMcpRuntime.recoverInterruptedPublications`, `MorpheusLocalHttpServerBootstrap`).
- **Inclus** : la lecture `listUnfinishedSnapshots` du port `SpecificationKnowledgeStore`, son implémentation dans les
  deux stores livrés, la garde de plan de requête, la parité des deux stores.
- **Exclus** : la fréquence de la reprise (une fois par commande, une fois au démarrage des serveurs) ; une requête unique
  tous projets confondus (aucun index ne commence par l'état) ; le filtre de date en SQL (voir D3) ; `listSnapshots`, qui
  garde son sens et son ordre.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | La reprise ne lit que les snapshots inachevés de chaque projet | le port offre la lecture des `BUILDING` et `VALIDATING` d'un projet, la reprise la consomme, l'index de l'état la sert | `[EXIGENCE]` |
| R2 | La reprise fait échouer les seuls snapshots inachevés créés au plus tard au seuil | seuil gardé par le service ; une course est signalée, jamais écrasée | `[EXIGENCE]` |
| R3 | Chaque store livré fournit lui-même la lecture des snapshots inachevés | les deux stores redéfinissent la lecture et rendent la même suite | `[EXIGENCE]` |

## Comportement détaillé

- `[EXISTANT VÉRIFIÉ]` `SpecificationKnowledgeStore.listUnfinishedSnapshots(projectId)` rend les snapshots du projet aux
  états `BUILDING` ou `VALIDATING`, triés par instant de création puis identité. Son implémentation par défaut filtre
  `listSnapshots` : repli correct pour un store tiers ou un double de test, comme la méthode par défaut de
  `VersionedRequirementStore`. Les deux stores livrés la redéfinissent, et un test le refuse à celui qui l'oublierait.
- `[EXISTANT VÉRIFIÉ]` `SnapshotRecoveryService.recoverStaleCandidates` lit ses candidats par cette méthode et ne garde
  que ceux dont `createdAt` n'est pas postérieur au seuil. Chacun passe à `FAILED` par un CAS sur l'état lu
  (`transitionSnapshotState`) ; un `SnapshotConflictException` compte une course (`snapshot.recovery.race`) et laisse le
  snapshot tel que l'autre écrivain l'a posé. Les événements `RECOVERY_STARTED`, `RECOVERY_COMPLETED`,
  `RECOVERY_FAILED` et les métriques sont inchangés, un jeu par projet.
- **Requête SQLite** : `WHERE project_id = ? AND state IN ('BUILDING', 'VALIDATING')`, servie par
  `idx_knowledge_snapshots_project_state (project_id, state)` ; aucune migration. Le nombre de requêtes reste
  1 + P pour P projets, chacune bornée par les candidats du projet.
- **Ordre** : la requête ne trie pas ; le store trie les candidats par `createdAt` (`Instant`) puis identité, comme le
  store mémoire. `created_at` est le texte d'`Instant.toString()`, dont l'ordre textuel diffère de l'ordre du temps quand la
  fraction de seconde varie en longueur (raison de `policy_audit.at_key`, `V021`).
- **Aucune surface ne change** : ni commande, ni outil MCP, ni route, ni réponse.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Qui lance la reprise, et par quel port lit-elle ? | CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Ingestion et publication ; Persistance | R1, R3 | ci-dessous |
| Séquence | sequenceDiagram | Quelles lectures la reprise fait-elle pour un projet, avant et après ? | Ingestion et publication ; Persistance | R1, R2 | ci-dessous |
| États | stateDiagram-v2 | Quelles transitions d'un snapshot reviennent à la reprise ? | Ingestion et publication | R2 | ci-dessous |
| Classes | classDiagram | Quels types portent le seuil, la lecture et le compte rendu ? | Socle applicatif ; Persistance | R1, R2, R3 | ci-dessous |

Non applicables : activité (aucun gate ni script propre ; la garde de plan est décrite par
[`sqlite-index-coverage`](sqlite-index-coverage.md)) ; persistance (aucune table ni migration : la lecture emploie
`knowledge_snapshots` et un index existant) ; paquets (aucune frontière de module n'est déplacée) ; cas d'utilisation,
contexte et déploiement (la reprise est interne au démarrage, sans acteur externe ni nœud).

### Qui lance la reprise, et par quel port lit-elle ?

Type : diagramme de composants (flowchart) · Existant vérifié dans les trois sites d'appel, `RuntimeSnapshotRecovery` et les
deux stores · Exigences R1, R3.

```mermaid
flowchart LR
    subgraph entrees["Transports, avant de servir"]
        cli["CliRuntime.recovering"]
        mcp["MorpheusMcpRuntime.recoverInterruptedPublications"]
        http["MorpheusLocalHttpServerBootstrap"]
    end
    subgraph application["Application"]
        runtime["RuntimeSnapshotRecovery"]
        policy["SnapshotRecoveryPolicy"]
        service["SnapshotRecoveryService"]
        port{{"port SpecificationKnowledgeStore"}}
    end
    subgraph persistance["Persistance"]
        sqlite["SqliteSpecificationKnowledgeStore"]
        memory["MemorySpecificationKnowledgeStore"]
    end
    cli --> runtime
    mcp --> runtime
    http --> runtime
    runtime -->|"seuil"| policy
    runtime -->|"un appel par projet"| service
    runtime -->|"listProjects"| port
    service -->|"listUnfinishedSnapshots, transitionSnapshotState"| port
    sqlite -->|"implémente"| port
    memory -->|"implémente"| port
```

Les trois transports partagent la même reprise et la même politique. Une simple lecture de store ne la déclenche jamais.

### Quelles lectures la reprise fait-elle pour un projet, avant et après ?

Type : diagramme de séquence · Existant vérifié dans `SnapshotRecoveryService` et `SqliteSpecificationKnowledgeStore` ; la
partie « Avant » est l'état antérieur au changement · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant R as SnapshotRecoveryService
    participant S as SpecificationKnowledgeStore
    participant DB as SQLite
    Note over R,DB: Avant
    R->>S: listSnapshots(projectId)
    S->>DB: WHERE project_id = ? ORDER BY created_at, id
    DB-->>S: tout l'historique du projet
    S-->>R: tous les snapshots
    R->>R: filtre état et date
    Note over R,DB: Après
    R->>S: listUnfinishedSnapshots(projectId)
    S->>DB: WHERE project_id = ? AND state IN ('BUILDING','VALIDATING')
    DB-->>S: candidats seulement (idx_knowledge_snapshots_project_state)
    S->>S: tri par createdAt (Instant) puis id
    S-->>R: candidats
    R->>R: filtre date (seuil de la politique)
    loop chaque candidat ancien
        R->>S: transitionSnapshotState(id, état lu, FAILED)
        alt état changé entre-temps
            S-->>R: SnapshotConflictException
            R->>R: course comptée, snapshot laissé
        end
    end
```

Le coût suit les candidats, non l'historique. Le seuil est appliqué par le service, sur des instants et non sur leur texte.

### Quelles transitions d'un snapshot reviennent à la reprise ?

Type : machine à états · Existant vérifié dans `KnowledgeSnapshotState`, `SnapshotLifecycleService`,
`ProjectSnapshotImportService` et `SnapshotRecoveryService` · Exigence R2.

```mermaid
stateDiagram-v2
    [*] --> BUILDING
    BUILDING --> VALIDATING: validation commencée
    VALIDATING --> READY: contenu valide
    VALIDATING --> FAILED: contenu refusé ou échec
    BUILDING --> FAILED: import en échec
    READY --> ACTIVE: activation
    ACTIVE --> RETIRED: snapshot suivant activé
    BUILDING --> FAILED: reprise, créé au plus tard au seuil
    VALIDATING --> FAILED: reprise, créé au plus tard au seuil
    FAILED --> [*]
    RETIRED --> [*]
```

La reprise n'ajoute aucun état : elle mène à `FAILED` ce que le processus interrompu n'a pas pu y mener. La transition est
conditionnée à l'état lu ; si un autre écrivain l'a changé, elle est comptée comme course. Un snapshot `READY` n'est pas un
candidat.

### Quels types portent le seuil, la lecture et le compte rendu ?

Type : diagramme de classes · Existant vérifié dans `com.morpheus.application.snapshot` et
`com.morpheus.application.store` ; membres utiles seulement · Exigences R1, R2, R3.

```mermaid
classDiagram
    class SpecificationKnowledgeStore {
        <<interface>>
        +listProjects() List
        +listUnfinishedSnapshots(ProjectSpecificationId) List~KnowledgeSnapshotMetadata~
        +transitionSnapshotState(KnowledgeSnapshotId, KnowledgeSnapshotState, KnowledgeSnapshotState) KnowledgeSnapshotMetadata
    }
    class RuntimeSnapshotRecovery {
        +recoverAll(Instant) Map~ProjectSpecificationId, RecoveryReport~
    }
    class SnapshotRecoveryPolicy {
        <<record>>
        Duration staleAfter
        +safeDefaults()$ SnapshotRecoveryPolicy
        +cutoffAt(Instant) Instant
    }
    class SnapshotRecoveryService {
        +recoverStaleCandidates(ProjectSpecificationId, Instant) RecoveryReport
    }
    class RecoveryReport {
        <<record>>
        recoveredCandidates
        racedCandidates
    }
    class SqliteSpecificationKnowledgeStore
    class MemorySpecificationKnowledgeStore
    RuntimeSnapshotRecovery --> SnapshotRecoveryPolicy
    RuntimeSnapshotRecovery --> SnapshotRecoveryService
    RuntimeSnapshotRecovery --> SpecificationKnowledgeStore
    SnapshotRecoveryService --> SpecificationKnowledgeStore
    SnapshotRecoveryService ..> RecoveryReport
    SpecificationKnowledgeStore <|.. SqliteSpecificationKnowledgeStore
    SpecificationKnowledgeStore <|.. MemorySpecificationKnowledgeStore
```

La lecture a une implémentation par défaut sur le port, correcte mais coûteuse ; les deux stores livrés la redéfinissent, ce
que le test de parité exige.

## Écarts et questions ouvertes

- Écart avec l'audit : l'action de `AUD-PRF-29` propose `created_at <= ?` en SQL. Elle est écartée (D3) : l'ordre textuel
  de `created_at` n'est pas celui du temps, la comparaison ferait reprendre ou épargner à tort un snapshot proche du seuil.
  Les inachevés récents sont lus puis écartés par le service ; ils sont rares (une publication en cours par projet).
- `[EXISTANT VÉRIFIÉ]` `listSnapshots` ne trie pas de la même façon dans les deux stores : par `Instant` en mémoire, par
  le texte de l'instant en SQLite. Hors périmètre ; `SqliteEveryReadStatementPlanGuardTest.EXCUSED` garde cette lecture
  comme lacune reconnue. La lecture ajoutée est alignée sur le store mémoire.
- Question ouverte : cet écart d'ordre de `listSnapshots` mérite-t-il son propre changement ? Il n'affecte ni les
  exigences ni les tâches de celui-ci.
- `[EXISTANT VÉRIFIÉ]` Un snapshot `READY` n'est pas repris : la spec ne vise que `BUILDING` et `VALIDATING`, et ne dit pas ce
  qu'il devient. Il vient d'un arrêt entre la validation et l'activation, d'une activation refusée, ou de la garde qui écarte une
  synchronisation simple devant une composition ([`project-synchronization`](project-synchronization.md), R6). Il n'est jamais lu.
- Preuve manquante : aucun budget M19 ne fixe le coût de la reprise (`docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md`) ;
  la preuve est structurelle (garde de plan, double de store qui refuse l'historique).

## Traçabilité

Tests d'architecture sous `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/`.

| Exigence | Scénario | Conception ou diagramme | Tâche | Preuve |
|---|---|---|---|---|
| R1 | Un long historique publié ne s'ajoute pas au coût de la reprise | D1, D2, séquence, composants | 1.1, 2.2 | [`SnapshotRecoveryServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/snapshot/SnapshotRecoveryServiceTest.java)`#aLongPublishedHistoryIsNeverReadByTheRecovery` |
| R1 | Le plan de la lecture SQLite cherche l'index de l'état | D2 | 2.4 | [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (entrée `knowledge-snapshots.unfinished-of-a-project`) |
| R1 | Un projet sans snapshot inachevé | séquence | 1.3 | [`RuntimeSnapshotRecoveryContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/RuntimeSnapshotRecoveryContractTest.java)`#aProjectWithoutAnUnfinishedSnapshotIsReportedAsRecoveringNothing` |
| R2 | Un candidat ancien et un candidat récent | D3, séquence, états | existant | `SnapshotRecoveryServiceTest#onlyTechnicalCandidatesAtOrBeforeTheCutoffAreFailed` ; [`SnapshotRecoveryContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/SnapshotRecoveryContractTest.java) |
| R2 | Un candidat publié pendant la reprise | séquence, états | existant | `SnapshotRecoveryServiceTest#aCandidateThatMovedUnderTheRecoveryIsReportedAsARaceAndLeftAsItIs` |
| R2 | L'ordre des projets et des candidats est inchangé | D4 | existant | `RuntimeSnapshotRecoveryContractTest#recoversStaleTechnicalCandidatesAcrossProjectsInDeterministicProjectOrder` |
| R3 | Parité des deux stores | D1, D4 | 1.2, 2.3 | [`UnfinishedSnapshotReadParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/UnfinishedSnapshotReadParityTest.java)`#bothStoresRenderTheSameUnfinishedSnapshotsInTheSameOrder`, `#aProjectWithoutAnUnfinishedSnapshotGetsAnEmptyListFromBothStores` |
| R3 | Un store livré qui hérite de la lecture par défaut | D1, classes | 1.2 | `UnfinishedSnapshotReadParityTest#everyShippedStoreDeclaresTheReadItself` |

## Sources

- Changement OpenSpec archivé : `openspec/changes/archive/2026-12-18-read-only-unfinished-snapshots-to-recover-publications/` (constat `AUD-PRF-29` de l'audit du 17/11/2026).
- Index et garde de plan : [`sqlite-index-coverage.md`](sqlite-index-coverage.md).
- Précédent d'une lecture par défaut correcte sur un port : `VersionedRequirementStore.listCurrentRequirementVersions`.
