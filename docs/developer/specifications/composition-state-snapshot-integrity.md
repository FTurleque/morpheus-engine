# Un état de composition pour un snapshot existant (`composition-state-snapshot-integrity`)

Spec de référence : [`spec.md`](../../../openspec/specs/composition-state-snapshot-integrity/spec.md) · Relevé du 2026-12-16, à partir de `179fcdc2` · Vues relevées le 2026-12-24 sur `9edf499a`, celle des composants le 2026-12-30.

## Objet et périmètre

L'état de composition d'un snapshot (fournisseurs participants, conflits explicites et leurs candidats) n'existe que
pour un snapshot stocké, sur le store mémoire et sur le store SQLite.

- **Acteurs** : la publication composée ([`composed-snapshot-publication`](composed-snapshot-publication.md)), seul écrivain de
  production ; `composition status` et ses jumeaux HTTP et MCP,
  lecteurs ; l'opérateur d'une base existante, qui subit la migration `V025`.
- **Inclus** : le refus nommé d'un snapshot inconnu, la clé étrangère du schéma et sa cascade, la migration et ce
  qu'elle retire.
- **Exclus** : les identités d'entités et les références externes (elles portent déjà leur clé étrangère) ; l'existence
  des fournisseurs nommés par un état, qui sont des identifiants de configuration.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A composition state SHALL be saved only for a snapshot that exists | refus `snapshot not found for composition state: <id>`, avant toute écriture, sur les deux stores | `[EXIGENCE]` |
| R2 | Reading the composition state of an unknown snapshot SHALL answer empty | une lecture ne refuse rien | `[EXIGENCE]` |
| R3 | The SQLite schema SHALL tie every composition state to its snapshot | clé étrangère vers `knowledge_snapshots(id)`, `ON DELETE CASCADE` | `[EXIGENCE]` |
| R4 | The migration SHALL keep the composition state of every existing snapshot | fournisseurs, conflits, candidats et identifiants de conflit inchangés | `[EXIGENCE]` |
| R5 | The migration SHALL remove only the composition state that has no snapshot | l'ouverture réussit, la copie de pré-migration garde les lignes retirées | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Le port est `CompositionStateStore`
([source](../../../morpheus-application/src/main/java/com/morpheus/application/composition/CompositionStateStore.java)) ;
ses signatures ne portent pas la règle, chaque store la tient.

- **SQLite** (`SqliteCompositionStateStore.save`) : la lecture d'existence a lieu dans la transaction, avant la
  suppression de l'état précédent. La clé étrangère tient la règle pour un écrivain qui contourne le store.
- **Mémoire** (`MemoryCompositionStateStore`) : le constructeur reçoit le `SpecificationKnowledgeStore` qui porte les
  snapshots, comme `MemoryExternalReferenceStore` et `MemoryTraceabilityStore`.
- **Lecture** : `find` rend un résultat vide pour un snapshot sans état, stocké ou non. `[DÉCISION]` La composition d'un
  projet jamais synchronisé en multi-provider est lue ainsi, sans refus.
- **Migration** `V025__composition_state_snapshot_key.sql` : SQLite n'ajoute pas de clé étrangère à une table
  existante. Elle crée les quatre tables sous un nom provisoire, recopie les lignes dont le parent est recopié, supprime
  les anciennes tables **filles d'abord** (supprimer le parent avec les clés étrangères actives cascaderait), renomme et
  recrée l'index unique des conflits.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Qui écrit et qui lit un état de composition ? | CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Socle applicatif ; Persistance | R1, R2 | ci-dessous |
| Séquence | sequenceDiagram | Dans quel ordre `save` contrôle-t-il et écrit-il ? | CLI et câblage ; Persistance | R1 | ci-dessous |
| Classes | classDiagram | De quoi un état de composition est-il fait ? | Socle applicatif | R1, R2, R4 | ci-dessous |
| Persistance | erDiagram | Que rattache le schéma ? | Persistance | R3 | ci-dessous |
| Activité | flowchart | Que garde et que retire la migration V025 ? | Persistance | R4, R5 | ci-dessous |

Non applicables : états (un état de composition est remplacé en entier, sans cycle de vie ; celui du snapshot est montré par
[`interrupted-publication-recovery`](interrupted-publication-recovery.md)) ; paquets (aucune frontière de module n'est
déplacée) ; cas d'utilisation, contexte et déploiement (aucun acteur externe ni nœud propre à cette règle).

### Qui écrit et qui lit un état de composition ?

Type : diagramme de composants (flowchart) · Existant vérifié dans `ProjectCompositionSynchronization`, `CompositionQueryService` et les
deux stores · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph transports["Transports"]
        sync["MorpheusCompositionCli : composition sync"]
        reads["composition status, et ses jumeaux HTTP et MCP"]
    end
    subgraph application["Application"]
        usecase["ProjectCompositionSynchronization"]
        publisher["ProjectSnapshotImportService"]
        guard["ComposedSnapshotGuard : synchronisation simple"]
        query["CompositionQueryService"]
        states{{"port CompositionStateStore"}}
        snapshots{{"port SpecificationKnowledgeStore"}}
        content{{"port SnapshotBusinessContentStore"}}
    end
    subgraph persistance["Persistance"]
        sqlite["SqliteCompositionStateStore"]
        memory["MemoryCompositionStateStore"]
    end
    sync --> usecase
    usecase -->|"publie, avec une étape d'avant validation"| publisher
    publisher -->|"enregistre le candidat"| snapshots
    usecase -->|"save, dans cette étape"| states
    guard -->|"find"| states
    reads --> query
    query -->|"find"| states
    query -->|"findArchivedChangesLeftOut"| content
    sqlite -->|"implémente"| states
    memory -->|"implémente"| states
    memory -->|"vérifie l'existence"| snapshots
```

Le store SQLite vérifie l'existence du snapshot dans sa propre base ; le store mémoire la demande au store de snapshots
qu'il reçoit. L'unique écrivain de production enregistre l'état sur le candidat déjà stocké, avant de l'activer.
Pour un état présent, la requête lit aussi le décompte des changements archivés laissés de côté, dans le contenu du snapshot.

### Dans quel ordre `save` contrôle-t-il et écrit-il ?

Type : diagramme de séquence · Existant vérifié dans `SqliteCompositionStateStore.save` et `MemoryCompositionStateStore.save`
· Exigence R1.

```mermaid
sequenceDiagram
    participant A as Appelant (publication composée)
    participant S as Store (mémoire ou SQLite)
    participant K as Snapshots
    A->>S: save(state)
    S->>S: refuser un état null
    S->>K: le snapshot de l'état existe-t-il ?
    alt snapshot absent
        S-->>A: KnowledgeStoreException, snapshot not found for composition state
        Note over S,K: rien n'est écrit, les autres états sont inchangés
    else snapshot présent
        S->>S: remplacer l'état (une transaction en SQLite)
        S-->>A: succès
    end
```

En SQLite, le contrôle est dans la même transaction que la suppression de l'état précédent et l'écriture du nouveau : un
refus ne peut pas laisser un état à moitié remplacé.

### De quoi un état de composition est-il fait ?

Type : diagramme de classes · Existant vérifié dans `com.morpheus.application.composition` ; membres utiles seulement ·
Exigences R1, R2, R4.

```mermaid
classDiagram
    class CompositionStateStore {
        <<interface>>
        +save(CompositionSnapshotState) void
        +find(KnowledgeSnapshotId) Optional~CompositionSnapshotState~
    }
    class CompositionSnapshotState {
        <<record>>
        KnowledgeSnapshotId snapshotId
        primaryProviderId
        providers
        conflicts
    }
    class CompositionProviderState {
        <<record>>
        providerId
        priority
        required
        available
        diagnosticCount
    }
    class CompositionConflict {
        <<record>>
        entityType
        logicalKey
        field
        selectedProviderId
        reason
    }
    class CompositionCandidate {
        <<record>>
        providerId
        priority
        value
        source
        evidenceId
    }
    class CompositionResolution {
        <<enumeration>>
        IDENTICAL
        PRECEDENCE_RECORDED
        UNRESOLVED
    }
    CompositionStateStore ..> CompositionSnapshotState
    CompositionSnapshotState "1" *-- "1..*" CompositionProviderState
    CompositionSnapshotState "1" *-- "*" CompositionConflict
    CompositionConflict "1" *-- "2..*" CompositionCandidate
    CompositionConflict --> CompositionResolution
```

L'état porte l'identité de son snapshot mais ne sait pas s'il existe : seul un store peut le dire, d'où un contrôle tenu par
chaque implémentation. Le fournisseur principal est l'un des fournisseurs de l'état.

### Que rattache le schéma ?

Type : diagramme entité-association · Existant vérifié dans `V025__composition_state_snapshot_key.sql` ; colonnes utiles
seulement · Exigence R3.

```mermaid
erDiagram
    knowledge_snapshots ||--o| composition_snapshot_state : "snapshot_id, cascade"
    composition_snapshot_state ||--o{ composition_provider_state : "snapshot_id, cascade"
    composition_snapshot_state ||--o{ composition_conflict : "snapshot_id, cascade"
    composition_conflict ||--o{ composition_conflict_candidate : "conflict_id, cascade"
    composition_snapshot_state {
        text snapshot_id PK,FK
        text primary_provider_id
    }
    composition_provider_state {
        text snapshot_id PK,FK
        text provider_id PK
        integer priority
    }
    composition_conflict {
        integer conflict_id PK
        text snapshot_id FK "unique avec les trois suivantes"
        text entity_type
        text logical_key
        text field_name
    }
    composition_conflict_candidate {
        integer conflict_id PK,FK
        integer candidate_order PK
        text provider_id
    }
```

La seule clé vers `knowledge_snapshots` suffit : les trois autres tables descendent de `composition_snapshot_state`, donc la
cascade emporte l'état entier d'un snapshot supprimé.

### Que garde et que retire la migration V025 ?

Type : diagramme d'activité (flowchart) · Existant vérifié dans `V025__composition_state_snapshot_key.sql` et
`SqlitePreMigrationCopy` · Exigences R4, R5.

```mermaid
flowchart TD
    A["Ouverture d'une base antérieure à V025"] --> B["Copie de pré-migration : garde toutes les lignes"]
    B --> C["Créer les quatre tables sous un nom provisoire, avec leurs clés étrangères"]
    C --> D{"Le snapshot de l'état existe-t-il ?"}
    D -->|"oui"| E["Recopier l'état, ses fournisseurs, ses conflits au même identifiant et leurs candidats"]
    D -->|"non"| F["Ne rien recopier : état, fournisseurs, conflits et candidats retirés"]
    E --> G["Supprimer les anciennes tables, filles d'abord"]
    F --> G
    G --> H["Renommer les tables et recréer l'index unique des conflits"]
    H --> I["Suite des migrations dans la même transaction"]
```

Un état orphelin ne fait pas échouer l'ouverture : il n'est pas recopié, et la copie le conserve. Supprimer le parent
d'abord ferait cascader la suppression sur les lignes à garder.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Les stores de références externes et de traçabilité refusent aussi la **lecture** d'un snapshot
  inconnu ; celui-ci rend un résultat vide (R2).
- `[EXISTANT VÉRIFIÉ]` Aucun code de production ne supprime un snapshot : la cascade de R3 n'est qu'une garantie du
  schéma.
- Le nombre de lignes retirées par la migration n'est journalisé nulle part ; la copie de pré-migration les conserve.

## Traçabilité

| Exigence | Scénario | Décision ou diagramme | Tâche | Preuve |
|---|---|---|---|---|
| R1 | refus sur le store SQLite | D3, D4, séquence | 1.2, 3.1 | [`SqliteCompositionStatePersistenceTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteCompositionStatePersistenceTest.java)`#aStateForAnUnknownSnapshotIsRefusedByNameAndWritesNothing` |
| R1 | refus sur le store mémoire | D3, séquence | 1.3, 3.2 | [`MemoryCompositionStateStoreTest`](../../../morpheus-store-memory/src/test/java/com/morpheus/store/memory/MemoryCompositionStateStoreTest.java)`#aStateForAnUnknownSnapshotIsRefusedByNameAndNotKept` |
| R1 | même message, remplacement d'un état | D5 | 1.4 | [`CompositionStatePersistenceParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CompositionStatePersistenceParityTest.java) |
| R2 | snapshot sans état ou inconnu | D4, composants | 1.4 | `CompositionStatePersistenceParityTest#aSnapshotWithoutStateAndAnUnknownSnapshotBothReadEmpty` |
| R3 | insertion directe refusée | D1, schéma | 2.3 | [`SqliteSchemaMigrationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteSchemaMigrationTest.java)`#theSchemaTiesEveryCompositionStateToItsSnapshot` |
| R3 | suppression d'un snapshot | schéma | 2.3 | `SqliteCompositionStatePersistenceTest#deletingASnapshotRemovesItsWholeCompositionStateAndNoOther` |
| R4 | base du dernier niveau publié, écriture après mise à niveau | D1, activité | 2.4 | [`ReleasedSchemaUpgradeTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/ReleasedSchemaUpgradeTest.java) et `PublishedDatabaseUpgrade#assertCompositionIsStillWritable` |
| R5 | état sans snapshot retiré, copie de pré-migration | D2, activité | 1.5, 2.1 | [`SqliteCompositionStateSnapshotKeyMigrationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteCompositionStateSnapshotKeyMigrationTest.java)`#theStateWithoutASnapshotIsRemovedAndTheCopyKeepsIt` |
| R5 | base sans orphelin inchangée | D1, activité | 1.5 | `SqliteCompositionStateSnapshotKeyMigrationTest#aDatabaseWithoutOrphanIsMigratedUnchanged` |

## Sources

- Changement [`require-a-snapshot-for-every-composition-state`](../../../openspec/changes/archive/2026-12-16-require-a-snapshot-for-every-composition-state/proposal.md) :
  proposition, conception (décisions D1 à D7) et tâches.
- [`sqlite-schema-history`](sqlite-schema-history.md) pour la copie de pré-migration et l'épinglage des migrations.
