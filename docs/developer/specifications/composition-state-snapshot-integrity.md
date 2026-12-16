# Un état de composition pour un snapshot existant (`composition-state-snapshot-integrity`)

Spec de référence : [`spec.md` du changement](../../../openspec/changes/require-a-snapshot-for-every-composition-state/specs/composition-state-snapshot-integrity/spec.md)
(changement en cours, spec principale à l'archivage) · Relevé du 2026-12-16, à partir de `179fcdc2`.

## Objet et périmètre

L'état de composition d'un snapshot (fournisseurs participants, conflits explicites et leurs candidats) n'existe que
pour un snapshot stocké, sur le store mémoire et sur le store SQLite.

- **Acteurs** : `composition sync`, seul écrivain de production ; `composition status` et ses jumeaux HTTP et MCP,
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

### Dans quel ordre `save` contrôle-t-il et écrit-il ?

Existant. Exigences R1, R2.

```mermaid
sequenceDiagram
    participant A as "appelant (composition sync)"
    participant S as "store (mémoire ou SQLite)"
    participant K as "snapshots"
    A->>S: "save(state)"
    S->>S: "refuser un état null"
    S->>K: "le snapshot de l'état existe-t-il ?"
    alt "snapshot absent"
        S-->>A: "KnowledgeStoreException : snapshot not found for composition state"
    else "snapshot présent"
        S->>S: "remplacer l'état (une transaction en SQLite)"
        S-->>A: "succès"
    end
```

### Que rattache le schéma ?

Existant. Exigence R3.

```mermaid
erDiagram
    knowledge_snapshots ||--o| composition_snapshot_state : "snapshot_id, cascade"
    composition_snapshot_state ||--o{ composition_provider_state : "snapshot_id, cascade"
    composition_snapshot_state ||--o{ composition_conflict : "snapshot_id, cascade"
    composition_conflict ||--o{ composition_conflict_candidate : "conflict_id, cascade"
```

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
| R2 | snapshot sans état ou inconnu | D4 | 1.4 | `CompositionStatePersistenceParityTest#aSnapshotWithoutStateAndAnUnknownSnapshotBothReadEmpty` |
| R3 | insertion directe refusée | D1, schéma | 2.3 | [`SqliteSchemaMigrationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteSchemaMigrationTest.java)`#theSchemaTiesEveryCompositionStateToItsSnapshot` |
| R3 | suppression d'un snapshot | schéma | 2.3 | `SqliteCompositionStatePersistenceTest#deletingASnapshotRemovesItsWholeCompositionStateAndNoOther` |
| R4 | base du dernier niveau publié, écriture après mise à niveau | D1 | 2.4 | [`ReleasedSchemaUpgradeTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/ReleasedSchemaUpgradeTest.java) et `PublishedDatabaseUpgrade#assertCompositionIsStillWritable` |
| R5 | état sans snapshot retiré, copie de pré-migration | D2 | 1.5, 2.1 | [`SqliteCompositionStateSnapshotKeyMigrationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteCompositionStateSnapshotKeyMigrationTest.java)`#theStateWithoutASnapshotIsRemovedAndTheCopyKeepsIt` |
| R5 | base sans orphelin inchangée | D1 | 1.5 | `SqliteCompositionStateSnapshotKeyMigrationTest#aDatabaseWithoutOrphanIsMigratedUnchanged` |

## Sources

- Changement [`require-a-snapshot-for-every-composition-state`](../../../openspec/changes/require-a-snapshot-for-every-composition-state/proposal.md) :
  proposition, conception (décisions D1 à D7) et tâches.
- [`sqlite-schema-history`](sqlite-schema-history.md) pour la copie de pré-migration et l'épinglage des migrations.
