# Écriture d'un lot de liens de traçabilité (`traceability-link-batch-write`)

Spec de référence : [`openspec/specs/traceability-link-batch-write/spec.md`](../../../openspec/specs/traceability-link-batch-write/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Stocker un lot de liens de traçabilité pour un snapshot est atomique et identique sur les deux stores, et son coût en
énoncés préparés ne dépend pas de sa taille.

- **Acteur** : la publication d'un snapshot (`ProjectSnapshotImportService`), seul appelant de production de `putLinks`.
- **Inclus** : le contrat du port `TraceabilityStore.putLinks`, les stores mémoire et SQLite, le comptage des énoncés.
- **Exclus** : la lecture des liens, l'écriture d'un lien isolé (`putLink`), le budget de publication au-delà de sa référence.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A batch of links SHALL be stored entirely or not at all | tout ou rien, mêmes règles sur les deux stores | `[EXIGENCE]` |
| R2 | Storing a batch SHALL cost a number of prepared statements that does not depend on its size | même nombre d'énoncés pour 3 ou beaucoup de liens, pas de recherche par lien | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Contrat du port ([source](../../../morpheus-application/src/main/java/com/morpheus/application/store/TraceabilityStore.java)) :
`putLinks` n'a pas d'implémentation par défaut ; un lien déjà défini à l'identique rejoint le snapshot sans être réécrit ; un
lien listé deux fois à l'identique est stocké une fois ; une définition différente sous une identité déjà utilisée (dans le
store ou plus tôt dans le lot) refuse tout le lot par une `KnowledgeStoreException` qui nomme l'identité
(`traceability link identity collision: <id>`) ; rien du lot n'est stocké.

| Cas | Store mémoire | Store SQLite |
|---|---|---|
| Collision au milieu d'un lot | tout le lot est validé avant d'être stocké | une transaction ; refus et retour arrière |
| Snapshot inconnu | `snapshot not found for traceability link: <id>` | message contenant `snapshot not found for traceability link` |
| Lot vide | ne cherche même pas le snapshot | n'écrit rien et n'échoue pas |

`[EXISTANT VÉRIFIÉ]` Le store SQLite
([source](../../../morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityStore.java))
lit les définitions et les preuves déjà présentes pour tout le lot par deux énoncés préparés une fois, exécutés par tranches de
`LOOKUP_SLICE` identités, puis écrit définitions, preuves et appartenances par trois énoncés préparés une fois et exécutés par
tranches de `BATCH_SLICE` lignes, dans une transaction. Les deux tailles de tranche sont des constantes de la classe.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui écrit un lot de liens, et par quel port ? | Ingestion et publication ; Persistance | R1, R2 | [ci-dessous](#qui-écrit-un-lot-de-liens-et-par-quel-port-) |
| Activité | flowchart (activité, adaptation UML) | Quand un lot est-il accepté, joint ou refusé ? | Persistance | R1 | [ci-dessous](#quand-un-lot-est-il-accepté-joint-ou-refusé-) |
| Séquence | sequenceDiagram | Quels énoncés un lot prépare-t-il sur SQLite ? | Ingestion et publication ; Persistance | R1, R2 | [ci-dessous](#quels-énoncés-un-lot-prépare-t-il-sur-sqlite-) |
| Persistance | erDiagram | Quelles tables un lot écrit-il ? | Persistance | R1, R2 | [ci-dessous](#quelles-tables-un-lot-écrit-il-) |

Non applicables : classes (une seule méthode de port porte la règle, montrée dans les composants) ; états (le snapshot candidat a son
cycle de vie dans l'ingestion ; un lien n'en a pas) ; paquets (aucune frontière touchée) ; cas d'utilisation (écriture
interne à une publication) ; déploiement et contexte (aucun nœud ni système externe).

### Quand un lot est-il accepté, joint ou refusé ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart TD
    B["putLinks(snapshot, liens)"] --> S{"snapshot connu ?"}
    S -- non --> R0["refus nommé, rien de stocké"]
    S -- oui --> L{"un lien du lot a l'identité<br/>d'un lien défini autrement ?<br/>dans le store ou dans le lot"}
    L -- oui --> R1["refus : traceability link identity collision<br/>rien de stocké, même les liens précédents"]
    L -- non --> D{"lien déjà défini à l'identique ?"}
    D -- oui --> J["rejoint le snapshot sans être réécrit"]
    D -- non --> W["défini et rattaché au snapshot"]
    J --> OK["lot stocké en entier"]
    W --> OK
```

### Qui écrit un lot de liens, et par quel port ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph application["Application : cas d'usage et ports"]
        I["ProjectSnapshotImportService"]
        D["DeterministicTraceabilityDerivationService"]
        P{{"port TraceabilityStore.putLinks"}}
        L["SnapshotLifecycleService"]
    end
    subgraph persistance["Persistance"]
        M["MemoryTraceabilityStore"]
        S["SqliteTraceabilityStore"]
    end
    I -->|"1. dérive les liens"| D
    I -->|"2. écrit le lot"| P
    I -->|"3. valide puis active"| L
    M -->|"implémente"| P
    S -->|"implémente"| P
```

Le lot est écrit dans un snapshot candidat, avant sa validation. Un lot refusé fait échouer la publication : le candidat est
marqué en échec et le snapshot publié reste en place.

### Quels énoncés un lot prépare-t-il sur SQLite ?

Type : sequenceDiagram · Existant vérifié (`SqliteTraceabilityStore.putLinks`) · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant I as ProjectSnapshotImportService
    participant S as SqliteTraceabilityStore
    participant DB as SQLite
    I->>S: putLinks(snapshot, liens)
    alt lot vide
        S-->>I: rien à écrire
    else lot non vide
        S->>DB: le snapshot existe-t-il ?
        alt snapshot inconnu
            S-->>I: refus « snapshot not found for traceability link »
        else snapshot connu
            S->>DB: début de transaction
            loop par tranche de LOOKUP_SLICE identités
                S->>DB: définitions, puis preuves déjà stockées
            end
            alt une identité porte une autre définition
                S->>DB: retour arrière
                S-->>I: refus « traceability link identity collision »
            else lot cohérent
                loop par tranche de BATCH_SLICE lignes
                    S->>DB: nouvelles définitions, preuves, appartenances
                end
                S->>DB: validation de la transaction
                S-->>I: lot stocké en entier
            end
        end
    end
```

Une tranche réexécute un énoncé déjà préparé : la taille du lot change le nombre d'exécutions, jamais le nombre d'énoncés
préparés.

### Quelles tables un lot écrit-il ?

Type : erDiagram · Existant vérifié (migration V005) · Exigences R1, R2.

```mermaid
erDiagram
    knowledge_snapshots ||--o{ snapshot_traceability_links : "snapshot_id"
    traceability_links ||--o{ snapshot_traceability_links : "link_id"
    traceability_links ||--o{ traceability_link_evidence : "link_id"
    traceability_links {
        TEXT link_id PK
        TEXT source_kind
        TEXT source_identity_id
        TEXT relation_type
        TEXT target_kind
        TEXT target_identity_id
        TEXT resolution
    }
    traceability_link_evidence {
        TEXT link_id PK, FK
        TEXT evidence_id PK
    }
    snapshot_traceability_links {
        TEXT snapshot_id PK, FK
        TEXT link_id PK, FK
    }
```

La définition d'un lien est partagée entre les snapshots ; l'appartenance est propre à chacun. C'est pourquoi un lien déjà
défini à l'identique n'ajoute qu'une appartenance.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le scénario R2 compare un lot de trois liens à un lot de trois mille ; le test compare trois liens à 650
  (plus d'une tranche de recherche et d'écriture) et exige en plus au plus 8 énoncés. La propriété testée est la même
  (nombre indépendant de la taille), pas la taille citée.
- `[EXISTANT VÉRIFIÉ]` « A link already defined identically … readable with the evidence it was first stored with » : le test
  passe le même objet lien (mêmes preuves) ; il ne distingue pas une réécriture des preuves d'un rejoint sans réécriture.
- Preuve manquante : « An unknown snapshot refuses the batch … stores nothing » sur le store SQLite : le test de lot vérifie
  le type de l'exception, le message est vérifié pour le store mémoire (`putLinks`) et, côté SQLite, pour `putLink` et `findLink`.
- Preuve manquante : « The count is checked on every build … states the two counts it compared » : le message de
  `theNumberOfStatementsOfABatchDoesNotGrowWithItsLinks` nomme les deux comptes, mais aucun test ne prouve que l'échec se produit
  si l'on rétablit un énoncé par lien (preuve faite une fois à la main, tâche 2.2 de l'archive).
- Preuve manquante : le temps de publication avant/après figure dans la description de la PR (tâche 4.4), pas dans un test ;
  le gain mesuré était dans la dispersion de deux exécutions du même code.
- Le budget de publication est tenu par `M19FullPublishPerformanceGate`, exécuté par la voie nocturne et non par
  `clean verify`.

## Traçabilité

Archive : `2026-10-30-write-traceability-links-as-one-batch`.

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A collision in the middle stores nothing | activité, séquence | tâches 2.1, 3.1, 3.3 | [`TraceabilityPersistenceContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/TraceabilityPersistenceContractTest.java)`#memoryStoreWritesABatchAllOrNothing`, `#sqliteStoreWritesABatchAllOrNothing` ; [`MemoryTraceabilityStoreTest`](../../../morpheus-store-memory/src/test/java/com/morpheus/store/memory/MemoryTraceabilityStoreTest.java)`#aBatchWithAConflictLeavesNothingBehind` |
| R1 | A link already defined identically joins the snapshot | activité, persistance | tâche 3.3 | mêmes deux tests de contrat (lien lisible dans les deux snapshots) |
| R1 | A link listed twice is stored once | activité | tâche 2.1 | mêmes tests de contrat ; `MemoryTraceabilityStoreTest#aBatchThatContradictsItselfIsRefusedAndAConsistentRepeatIsAccepted` |
| R1 | An unknown snapshot refuses the batch | activité, séquence | — | `MemoryTraceabilityStoreTest#everyOperationOnAnUnknownSnapshotIsRefusedByName` ; [`SqliteTraceabilityStorePersistenceTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityStorePersistenceTest.java)`#anUnknownSnapshotCannotReceiveALink` (partielle) |
| R2 | A small and a large batch prepare the same statements | séquence | tâche 3.2 | [`SqliteTraceabilityBatchWriteCostTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityBatchWriteCostTest.java)`#theNumberOfStatementsOfABatchDoesNotGrowWithItsLinks`, `#aBatchOfLinksAlreadyDefinedCostsNoMoreThanABatchOfNewOnes` |
| R2 | The count is checked on every build | séquence | tâche 2.2 | même classe, suite ordinaire de `morpheus-store-sqlite` (voir Écarts) |
| R2 | The publication stays within its budget | composants | tâche 4.3 | [`M19FullPublishPerformanceGate`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/M19FullPublishPerformanceGate.java)`#fiveLargePublishedSnapshotsStayWithinFrozenPublicationRetentionAndReopenBudgets` (voie nocturne ; borne `PUBLISH_BUDGET_NANOS`) |

## Sources

- Archive OpenSpec : `2026-10-30-write-traceability-links-as-one-batch`.
- Budgets : [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md).
