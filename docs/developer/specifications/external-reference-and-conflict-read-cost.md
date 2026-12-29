# Coût de la lecture des références externes et de l'état de composition (`external-reference-and-conflict-read-cost`)

Spec de référence : [`spec.md`](../../../openspec/specs/external-reference-and-conflict-read-cost/spec.md) · Relevé du 2026-12-17 sur `39885c8a`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Lire les références externes d'un propriétaire dans un snapshot (`ExternalReferenceStore.findByOwner`) et l'état de
composition d'un snapshot (`CompositionStateStore.find`) coûte un nombre d'énoncés préparés qui ne dépend ni du nombre de
références, de références résolues ou d'événements d'historique, ni du nombre de conflits ou de candidats, et retourne les
valeurs écrites.

- **Acteurs** : l'état d'orchestration d'un changement (`ChangeOrchestrationStateService`), la résolution vivante des
  références (`LiveExternalReferenceResolutionService`), les règles de couverture de la gouvernance
  (`DefaultPolicyFactResolver`) et les surfaces de composition ; les stores `SqliteExternalReferenceStore` et
  `SqliteCompositionStateStore`.
- **Inclus** : les deux lectures SQLite, leur parité avec les stores mémoire.
- **Exclus** : `findReference` (une référence, coût déjà constant) ; la mémoïsation de l'état de composition entre règles
  de gouvernance (`AUD-PRF-22`) ; la lecture du contenu métier et l'écriture de traçabilité ; le budget et la fixture du
  gate M19 de composition.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Reading the external references of an owner SHALL cost a number of statements that does not depend on them | quatre énoncés : snapshot, références, attributs, historique | `[EXIGENCE]` |
| R2 | Reading the composition state of a snapshot SHALL cost a number of statements that does not depend on its conflicts | quatre énoncés pour un état stocké, un seul pour un snapshot sans état | `[EXIGENCE]` |
| R3 | The references and composition state read SHALL be the values that were stored | chaque valeur fille sous son parent, ordre de l'historique et des candidats conservé, mêmes valeurs sur les deux stores | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]`
  ([store](../../../morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteExternalReferenceStore.java)) :
  `findByOwner` vérifie le snapshot (`snapshot not found for external reference: <id>`), lit les références du
  propriétaire ordonnées par `reference_id`, puis, pendant que ce curseur est ouvert, les attributs
  (`READ_ATTRIBUTES_OF_OWNER_SQL`, ordre `reference_id, attribute_key`) et l'historique
  (`READ_HISTORY_OF_OWNER_SQL`, ordre `reference_id, event_index`) de toutes ses références, chacun par un seul énoncé
  filtré par les références du propriétaire. Les lignes sont regroupées en mémoire par référence ; une référence sans
  attribut ni événement reçoit une table et une liste vides. Un propriétaire sans référence coûte les mêmes quatre
  énoncés. `findReference` garde ses lectures par référence.
- **R2** `[EXISTANT VÉRIFIÉ]`
  ([store](../../../morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteCompositionStateStore.java)) :
  `find` lit l'en-tête ; un snapshot sans état s'arrête là (un énoncé). Sinon il lit les fournisseurs, les candidats de
  tous les conflits du snapshot (`READ_CANDIDATES_SQL`, joint à `composition_conflict`, ordonné comme les conflicts puis
  par `candidate_order`) puis les conflits (ordre `entity_type, logical_key, field_name`), et attache à chaque conflit ses
  candidats par son identifiant.
- **R3** `[EXISTANT VÉRIFIÉ]` : l'attribut d'une référence ne se lit que si elle est résolue (les attributs ne sont écrits
  que pour une cible résolue) ; l'ordre des attributs n'est pas observable (table sans ordre), celui de l'historique et des
  candidats l'est et suit `event_index` et `candidate_order`. Le store mémoire rend les mêmes valeurs ; il vérifie le
  snapshot avant toute lecture de références.
- **Cohérence** `[EXISTANT VÉRIFIÉ]` : les lectures enfants s'exécutent pendant que le curseur de l'énoncé parent (références,
  en-tête de composition) est ouvert, comme les lectures par ligne qu'elles remplacent, donc sur la même vue de la base
  qu'une lecture du parent.
- **Plan** `[EXISTANT VÉRIFIÉ]` : les attributs et l'historique cherchent par `(snapshot_id, reference_id)` pour chaque
  référence du propriétaire, lues par l'index du propriétaire, sans parcourir de table ni trier ; les candidats cherchent
  par `snapshot_id` sur l'index unique des conflits puis par `conflict_id`. `SqliteQueryPlanGuardTest` le garde.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui demande ces deux lectures, et quel store y répond ? | Requêtes et analyse ; Ingestion et publication ; Gouvernance et portefeuille ; Persistance | R1, R2, R3 | [ci-dessous](#qui-demande-ces-deux-lectures-et-quel-store-y-répond-) |
| Activité | flowchart (activité, adaptation UML) | Quelles requêtes une lecture prépare-t-elle, avant et après ? | Persistance | R1, R2 | [ci-dessous](#quelles-requêtes-une-lecture-prépare-t-elle-avant-et-après-) |
| Séquence | sequenceDiagram | Que répond chaque lecture quand il n'y a rien à lire ? | Requêtes et analyse ; Ingestion et publication ; Persistance | R1, R2, R3 | [ci-dessous](#que-répond-chaque-lecture-quand-il-ny-a-rien-à-lire-) |
| Persistance | erDiagram | Quelles tables filles une lecture rassemble-t-elle ? | Persistance | R1, R2, R3 | [ci-dessous](#quelles-tables-filles-une-lecture-rassemble-t-elle-) |

Non applicables : classes (la règle porte sur la forme des requêtes, pas sur un type) ; états (la lecture ne change aucun état ;
celui d'une référence appartient au domaine) ; paquets (aucune frontière touchée) ; cas d'utilisation (aucun parcours
propre) ; déploiement et contexte (aucun nœud ni système externe appelé).

### Quelles requêtes une lecture prépare-t-elle, avant et après ?

Type : flowchart (activité, adaptation UML) · Existant vérifié pour la partie « Après » · Exigences R1, R2.

Avant : 2 + K énoncés, plus un par référence résolue, et 3 + N pour l'état de composition. Après : quatre énoncés dans les
deux cas.

```mermaid
flowchart TB
    subgraph Avant
        A1[findByOwner] --> A2[snapshot + références]
        A2 -->|par référence résolue| A3[attributs]
        A2 -->|par référence| A4[historique]
        B1[find composition] --> B2[en-tête + fournisseurs + conflits]
        B2 -->|par conflit| B3[candidats]
    end
    subgraph Après
        C1[findByOwner] --> C2[snapshot + références]
        C1 --> C3[attributs du propriétaire, ordre reference_id, attribute_key]
        C1 --> C4[historique du propriétaire, ordre reference_id, event_index]
        D1[find composition] --> D2[en-tête]
        D2 -->|état présent seulement| D3[fournisseurs + candidats + conflits du snapshot]
    end
```

### Qui demande ces deux lectures, et quel store y répond ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart LR
    SR["surfaces des références externes<br/>API, CLI, MCP"]
    SO["surfaces de l'état d'orchestration<br/>API, CLI, MCP"]
    SC["surfaces de la composition<br/>API, CLI, MCP"]
    subgraph application["Application : cas d'usage et ports"]
        LIVE["LiveExternalReferenceResolutionService"]
        ORCH["ChangeOrchestrationStateService"]
        CQ["CompositionQueryService"]
        POL["DefaultPolicyFactResolver"]
        PR{{"port ExternalReferenceStore.findByOwner"}}
        PC{{"port CompositionStateStore.find"}}
        PB{{"port SnapshotBusinessContentStore.findArchivedChangesLeftOut"}}
    end
    subgraph persistance["Persistance"]
        MEM["MemoryExternalReferenceStore<br/>MemoryCompositionStateStore<br/>MemorySnapshotBusinessContentStore"]
        SQL["SqliteExternalReferenceStore<br/>SqliteCompositionStateStore<br/>SqliteSnapshotBusinessContentStore"]
    end
    SR --> LIVE --> PR
    SO --> ORCH --> PR
    SC --> CQ --> PC
    CQ -->|"état présent seulement"| PB
    POL --> CQ
    MEM -->|"implémente"| PR
    MEM -->|"implémente"| PC
    SQL -->|"implémente"| PR
    SQL -->|"implémente"| PC
    MEM -->|"implémente"| PB
    SQL -->|"implémente"| PB
```

Le coût en énoncés ne concerne que les classes SQLite ; l'égalité des valeurs lues (R3) concerne les deux familles de
stores. Le résolveur de faits d'une policy relit l'état de composition pour savoir si une population est comptée deux fois.
Pour un état présent, `CompositionQueryService` prépare un énoncé de plus que les quatre de `find` : le décompte des
changements archivés laissés de côté, lu une fois, quel que soit le nombre de conflits.

### Que répond chaque lecture quand il n'y a rien à lire ?

Type : sequenceDiagram · Existant vérifié · Exigences R1, R2, R3.

```mermaid
sequenceDiagram
    participant A as Service appelant
    participant R as SqliteExternalReferenceStore
    participant K as SqliteCompositionStateStore
    participant DB as SQLite
    A->>R: findByOwner(snapshot, propriétaire)
    R->>DB: le snapshot existe-t-il ?
    alt snapshot inconnu
        R-->>A: KnowledgeStoreException « snapshot not found for external reference »
    else snapshot connu
        R->>DB: références du propriétaire, ordre reference_id
        R->>DB: attributs du propriétaire
        R->>DB: historique du propriétaire
        R-->>A: références complètes, ou liste vide
    end
    A->>K: find(snapshot)
    K->>DB: en-tête de l'état de composition
    alt aucun état stocké
        K-->>A: Optional.empty, aucune table fille lue
    else état stocké
        K->>DB: fournisseurs, candidats, conflits (trois énoncés)
        K-->>A: CompositionSnapshotState
    end
```

Les deux ports ne traitent pas l'absence de la même façon : un snapshot inconnu est refusé pour les références, alors que
l'état de composition absent est une réponse ordinaire. Un propriétaire sans référence coûte les mêmes énoncés qu'un autre.

### Quelles tables filles une lecture rassemble-t-elle ?

Type : erDiagram · Existant vérifié (migrations V006, V012, V025) · Exigences R1, R2, R3.

```mermaid
erDiagram
    snapshot_external_references ||--o{ snapshot_external_reference_attributes : "snapshot_id, reference_id"
    snapshot_external_references ||--o{ snapshot_external_reference_history : "snapshot_id, reference_id"
    composition_snapshot_state ||--o{ composition_provider_state : "snapshot_id"
    composition_snapshot_state ||--o{ composition_conflict : "snapshot_id"
    composition_conflict ||--|{ composition_conflict_candidate : "conflict_id"
    snapshot_external_references {
        TEXT snapshot_id PK
        TEXT reference_id PK
        TEXT owner_identity_id
        TEXT resolution_state
    }
    snapshot_external_reference_attributes {
        TEXT attribute_key PK
        TEXT attribute_value
    }
    snapshot_external_reference_history {
        INTEGER event_index PK
        TEXT previous_state
        TEXT new_state
    }
    composition_conflict {
        INTEGER conflict_id PK
        TEXT logical_key
        TEXT field_name
    }
    composition_conflict_candidate {
        INTEGER candidate_order PK
        TEXT provider_id
        TEXT candidate_value
    }
```

Chaque valeur fille se rattache à son parent par sa clé, et non par sa position dans la réponse. `event_index` et
`candidate_order` conservent l'ordre d'écriture de l'historique et des candidats.

## Écarts et questions ouvertes

- `[ÉCART]` La conception joignait les enfants à la table parente ; les deux lectures de références filtrent par une
  sous-requête (`reference_id IN (SELECT … owner_identity_id = ?)`). La jointure faisait choisir au planificateur le
  parcours des références du snapshot entier, ou un tri temporaire, que le garde de plan refuse ; la sous-requête cherche
  par référence du propriétaire et rend les lignes dans l'ordre sans tri.
- `[ÉCART]` La conception ordonnait les candidats par `(conflict_id, candidate_order)` ; la requête suit l'ordre de l'index
  unique des conflits (`entity_type, logical_key, field_name`), seul ordre servi sans tri, puis `candidate_order`.
  Les candidats sont retrouvés par `conflict_id`, l'ordre entre conflits n'est pas observable.
- `[ÉCART]` L'audit compte `2 + N` requêtes pour l'état de composition ; le code en préparait `3 + N` (fournisseurs
  comptés). Sans effet sur la correction.
- `[EXISTANT VÉRIFIÉ]` **Gate M19.** Le gate de composition (`M19CompositionPerformanceGate`, budget p95 de 1,000 ms sur
  10 000 observations et 1 000 conflits) garde son budget et sa fixture ; sa mesure après correction se lit à la prochaine
  exécution du gate, pas dans cette page.
- Pas d'ADR : forme de requête interne aux stores, retour arrière sans coût (`.claude/rules/adr.md`).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A few and many references prepare the same statements | activité, séquence, composants | `read-external-references-and-conflicts-in-a-fixed-number-of-statements` | [`SqliteExternalReferenceReadCostTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteExternalReferenceReadCostTest.java)`#fewAndManyReferencesPrepareTheSameStatements` (2 références contre 200, moitié résolues, historiques de trois événements, rien d'écrit) et `#anOwnerWithoutReferencesPreparesTheSameStatementsAsAnyOtherAndAnUnknownSnapshotIsRefused` |
| R1 | The count is checked on every build | activité | idem | les mêmes tests, suite ordinaire de `morpheus-store-sqlite` ; rouges quand l'historique de chaque référence est relu dans la boucle (`2 references=6 statements, 200 references=204 statements`, violation plantée, Javadoc du test) ; plan : [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` |
| R2 | Few and many conflicts prepare the same statements | activité, séquence | idem | [`SqliteCompositionStateReadCostTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteCompositionStateReadCostTest.java)`#fewAndManyConflictsPrepareTheSameStatements` (2 conflits de 2 candidats contre 300 de 3, rien d'écrit) ; rouge quand les candidats sont relus par conflit (`2 conflicts=6 statements, 300 conflicts=304 statements`, violation plantée) |
| R2 | A snapshot without composition state reads no child table | séquence | idem | `SqliteCompositionStateReadCostTest#aSnapshotWithoutCompositionStateReadsNoChildTable` (un énoncé compté) |
| R3 | Child values keep their parent and their order | persistance | idem | `SqliteExternalReferenceReadCostTest#everyChildValueComesBackUnderItsOwnReferenceInItsStoredOrder`, `SqliteCompositionStateReadCostTest#everyCandidateComesBackUnderItsOwnConflictInCandidateOrder` ; [`ExternalReferenceAndConflictReadParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ExternalReferenceAndConflictReadParityTest.java)`#everyChildValueOfAReferenceIsReadUnderItsOwnReferenceAndOwner` et `#everyCandidateIsReadUnderItsOwnConflictInCandidateOrder` |
| R3 | A reference without history between two that have some | persistance | idem | `SqliteExternalReferenceReadCostTest#everyChildValueComesBackUnderItsOwnReferenceInItsStoredOrder` ; `ExternalReferenceAndConflictReadParityTest#everyChildValueOfAReferenceIsReadUnderItsOwnReferenceAndOwner` |
| R3 | An unknown snapshot is still refused for references | séquence | idem | `SqliteExternalReferenceReadCostTest#anOwnerWithoutReferencesPreparesTheSameStatementsAsAnyOtherAndAnUnknownSnapshotIsRefused` ; `ExternalReferenceAndConflictReadParityTest#anUnknownSnapshotIsRefusedForReferencesWithTheSameMessage` ; [`MemoryExternalReferenceStoreTest`](../../../morpheus-store-memory/src/test/java/com/morpheus/store/memory/MemoryExternalReferenceStoreTest.java) |

## Sources

- Pages liées : [`traceability-link-read-cost.md`](traceability-link-read-cost.md) (même mécanisme de comptage),
  [`composition-state-snapshot-integrity.md`](composition-state-snapshot-integrity.md) (état de composition et snapshot),
  [`sqlite-index-coverage.md`](sqlite-index-coverage.md) (garde de plan).
- Budgets de coût : [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md).
