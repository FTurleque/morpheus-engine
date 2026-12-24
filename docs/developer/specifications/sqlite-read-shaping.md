# Filtre et ordre des lectures SQLite (`sqlite-read-shaping`)

Spec de référence : [`openspec/specs/sqlite-read-shaping/spec.md`](../../../openspec/specs/sqlite-read-shaping/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

La spec dit ce que les stores SQLite demandent à la base (filtrer, ordonner) et ce qu'ils font eux-mêmes, pour deux
lectures : les liens de traçabilité d'une extrémité, et le listing des archives de sources d'un projet.

- **Acteurs** : `SqliteTraceabilityStore`, `SqliteSyncStateStore`, leurs jumeaux mémoire `MemoryTraceabilityStore` et
  `MemorySyncStateStore`.
- **Inclus** : le filtre par type de relation (paramètres liés, ensemble vide = tous les types), l'ordre par
  identifiant de lien, l'ordre des archives (instant, chemin, raison), l'interdit d'un `ORDER BY` que le store
  remplace.
- **Exclus** : la pagination des journaux ([`BE-0151`](../../architecture/adr/BE-0151-pagination-des-collections-et-journaux.md)),
  les index qui servent ces lectures ([`sqlite-index-coverage.md`](sqlite-index-coverage.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The SQLite traceability store SHALL apply a relation filter in the database | `relation_type IN (…)` avec valeurs liées ; l'ensemble vide garde le sens « tous les types » | `[EXIGENCE]` |
| R2 | The source archives of a project SHALL be returned by instant, then path, then reason | ordre chronologique, puis chemin, puis raison, identique sur les deux stores et à chaque lecture | `[EXIGENCE]` |
| R3 | A store MUST NOT ask the database for an order it then replaces | une lecture que le store ordonne lui-même ne porte pas d'`ORDER BY` et dit pourquoi à côté | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` **Lecture d'une extrémité.** `SqliteTraceabilityStore.endpointSql(outgoing, relationTypeCount)`
construit `SELECT l.* FROM traceability_links l JOIN snapshot_traceability_links m ON m.link_id = l.link_id WHERE
m.snapshot_id = ? AND l.<kind> = ? AND l.<identity> = ?`, ajoute `AND l.relation_type IN (?, …)` si le nombre de
types est non nul, et termine par `ORDER BY l.link_id`. Le texte ne dépend que de la direction et du **nombre** de
types, jamais de leur valeur ; les types sont liés dans l'ordre de l'énumération (`sorted()`). Un type absent de
l'extrémité donne une liste vide sans échec.

`[EXISTANT VÉRIFIÉ]` **Listing des archives.** `SqliteSyncStateStore.LIST_ARCHIVES_SQL` lit
`… WHERE project_id = ? ORDER BY archived_key, source_path, reason, fingerprint_sha256 LIMIT ? OFFSET ?`.
`archived_key` est l'instant en texte à largeur fixe (migration V023 : treize chiffres de secondes d'époque, un point,
neuf chiffres de nanosecondes) ; `archived_at` garde `Instant.toString()`, dont l'ordre texte n'est pas l'ordre du
temps. `SqliteSyncStateStore.archivedKey` a le format de `SqlitePolicyPackStore.orderKey`. L'ordre est celui de
`SourceArchiveRecord` (instant, chemin, raison, empreinte) et les pages sont les mêmes que celles du store mémoire.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Quels ports et quels stores portent ces deux lectures ? | Socle applicatif ; Persistance | R1, R2 | ci-dessous |
| Séquence | sequenceDiagram | Quel texte SQL une lecture de liens exécute-t-elle, et qu'en tire la base ? | Persistance | R1 | ci-dessous |
| Séquence | sequenceDiagram | Comment une page d'archives est-elle lue ? | Persistance | R2, R3 | ci-dessous |
| Correspondance | flowchart | Comment les archives sont-elles ordonnées aujourd'hui ? | Persistance | R2, R3 | ci-dessous |
| Persistance | erDiagram | Quelles tables filtrent et ordonnent ces lectures ? | Persistance | R1, R2 | ci-dessous |

Non applicables : activité (aucun gate ni script propre ; la garde de plan est décrite par
[`sqlite-index-coverage`](sqlite-index-coverage.md)) ; classes (`SourceArchiveRecord` porte l'ordre des archives par sa
seule comparaison, déjà énoncée dans le comportement) ; états (une lecture n'a pas de cycle de vie) ; paquets, cas
d'utilisation, contexte et déploiement (aucune frontière de module, aucun acteur externe, aucun nœud en jeu).

### Quels ports et quels stores portent ces deux lectures ?

Type : diagramme de composants (flowchart) · Existant vérifié dans les deux ports et leurs quatre implémentations ·
Exigences R1, R2.

```mermaid
flowchart LR
    subgraph application["Socle applicatif : ports"]
        trace{{"port TraceabilityStore"}}
        sync{{"port SyncStateStore"}}
    end
    subgraph sqlite["Persistance : store-sqlite"]
        sqliteTrace["SqliteTraceabilityStore"]
        sqliteSync["SqliteSyncStateStore"]
    end
    subgraph memoire["Persistance : store-memory"]
        memoryTrace["MemoryTraceabilityStore"]
        memorySync["MemorySyncStateStore"]
    end
    db[("SQLite : filtre et ordre dans la requête")]
    sqliteTrace -->|"implémente"| trace
    memoryTrace -->|"implémente"| trace
    sqliteSync -->|"implémente"| sync
    memorySync -->|"implémente"| sync
    sqliteTrace --> db
    sqliteSync --> db
```

Les stores SQLite délèguent le filtre et l'ordre à la base ; les stores mémoire les appliquent en Java. Les tests de
parité tiennent les deux au même résultat.

### Quel texte SQL une lecture de liens exécute-t-elle, et qu'en tire la base ?

Type : diagramme de séquence · Existant vérifié dans `SqliteTraceabilityStore.endpointQuery` et
`SqliteQueryPlanGuardTest` · Exigence R1.

```mermaid
sequenceDiagram
    participant C as Appelant
    participant S as SqliteTraceabilityStore
    participant D as SQLite
    C->>S: outgoing(snapshot, source, ensemble de types)
    S->>S: trier le filtre, compter les types
    S->>D: endpointSql(direction, nombre), types en paramètres liés
    Note over D: SEARCH sur l'index d'extrémité avec relation_type=?
    D-->>S: liens des seuls types demandés, triés par link_id
    alt au moins un lien
        S->>D: endpointEvidenceSql(direction, nombre), mêmes valeurs
        D-->>S: preuves de ces liens
        S-->>C: liste immuable
    else aucun lien et snapshot connu
        S-->>C: liste vide
    else aucun lien et snapshot inconnu
        S-->>C: KnowledgeStoreException, snapshot not found for traceability link
    end
```

Le filtre est dans la requête : le store ne lit pas les liens des autres types pour les écarter. Un ensemble vide
donne un texte sans `IN`, donc tous les types. Le nombre d'énoncés est l'objet de
[`traceability-link-read-cost`](traceability-link-read-cost.md).

### Comment une page d'archives est-elle lue ?

Type : diagramme de séquence · Existant vérifié dans `SqliteSyncStateStore.listArchives` · Exigences R2, R3 ; la vue montre
l'état du code, qui diffère de R3 (voir Écarts).

```mermaid
sequenceDiagram
    participant C as Appelant
    participant S as SqliteSyncStateStore
    participant D as SQLite
    C->>S: listArchives(projet, demande de page)
    alt store fermé
        S-->>C: KnowledgeStoreException
    else store ouvert
        S->>D: COUNT_ARCHIVES_SQL
        D-->>S: total du projet
        S->>D: LIST_ARCHIVES_SQL avec limite et décalage
        Note over D: ordre fourni par l'index, aucun tri temporaire
        D-->>S: lignes dans l'ordre de archived_key, chemin, raison, empreinte
        S->>S: relire l'instant depuis archived_at
        S-->>C: SourceArchivePage, sans tri en Java
    end
```

La base ordonne par la clé à largeur fixe, le store rend l'instant tel qu'il a été écrit. Un projet sans archive donne une
page vide de total nul.

### Comment les archives sont-elles ordonnées aujourd'hui ?

Type : correspondance colonne-index-requête (flowchart) · Existant vérifié par `SqliteSyncStateStore.LIST_ARCHIVES_SQL`, la migration V023 et `SourceArchiveOrderParityTest`.
Exigences R2 et R3 ; le diagramme montre l'état du code, qui diffère de R3 (voir Écarts).

```mermaid
flowchart LR
    A["archived_at : Instant.toString(), ordre texte ≠ ordre du temps"]
    K["archived_key : texte à largeur fixe (V023)"]
    I["index project_id, archived_key, source_path, reason, fingerprint_sha256"]
    Q["LIST_ARCHIVES_SQL : ORDER BY archived_key, source_path, reason, fingerprint_sha256 LIMIT ? OFFSET ?"]
    A -->|"dérivé à la migration et à l'écriture"| K
    K --> I
    I -->|"fournit l'ordre, aucun tri"| Q
```

Le texte d'un instant dont la fraction varie en longueur ne se trie pas comme le temps ; la clé dérivée, si.

### Quelles tables filtrent et ordonnent ces lectures ?

Type : diagramme entité-association · Existant vérifié dans les migrations V005, V008 et V023 ; seules les colonnes utiles sont montrées · Exigences R1, R2.

```mermaid
erDiagram
    knowledge_snapshots ||--o{ snapshot_traceability_links : "snapshot_id, cascade"
    traceability_links ||--o{ snapshot_traceability_links : "link_id, cascade"
    traceability_links ||--o{ traceability_link_evidence : "link_id, cascade"
    projects ||--o{ sync_source_archives : "project_id, cascade"
    traceability_links {
        text link_id PK "ordre rendu"
        text source_kind "extrémité sortante"
        text source_identity_id "extrémité sortante"
        text relation_type "filtre"
        text target_kind "extrémité entrante"
        text target_identity_id "extrémité entrante"
    }
    snapshot_traceability_links {
        text snapshot_id PK,FK
        text link_id PK,FK
    }
    traceability_link_evidence {
        text link_id PK,FK
        text evidence_id PK
    }
    sync_source_archives {
        text project_id PK,FK "filtre"
        text source_path PK "deuxième critère"
        text fingerprint_sha256 PK "quatrième critère"
        text archived_at PK "Instant.toString()"
        text reason PK "troisième critère"
        text archived_key "premier critère, V023"
    }
```

Un lien est écrit une fois et rattaché à chaque snapshot par `snapshot_traceability_links` : un lien d'un autre snapshot
n'est donc jamais rendu.

## Écarts et questions ouvertes

- **R3 contredite par le code et par un test.** La spec impose que l'instruction du listing des archives ne
  contienne aucun `ORDER BY` et que le store trie lui-même. Le code lit `ORDER BY archived_key, source_path, reason,
  fingerprint_sha256` (`SqliteSyncStateStore.LIST_ARCHIVES_SQL`), et
  [`SqliteSourceArchiveListingTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteSourceArchiveListingTest.java)`#theArchiveListingStatementOrdersByTheKeyAndBoundsThePage`
  **exige** cette clause. Le commentaire au-dessus de l'instruction dit encore que le texte de l'instant « does not
  sort by time » (le test `#theReasonIsWrittenAboveTheStatement` le vérifie), mais la raison est désormais le choix
  d'une clé triable, non l'absence de tri SQL. Les trois scénarios de R3 (« The archive listing carries no SQL
  order », « The other statements of the store are not concerned », « Putting the clause back fails the build ») ne
  décrivent pas le comportement vérifié. Preuve manquante : aucun test n'interdit un `ORDER BY` remplacé par le
  store. Décision attendue du mainteneur : retirer ou reformuler R3 ; la spec n'est pas modifiée ici.
- **R2, scénario « An existing database keeps its archives »** : le texte dit « the stored format does not change ».
  La migration V023 ajoute la colonne `archived_key` et la remplit par `UPDATE` sur les lignes existantes ;
  `archived_at` reste intact (`SqliteSourceArchiveOrderKeyMigrationTest#anArchiveThatExistedBeforeTheMigrationGetsTheKeyAndIsReadInTimeOrder`).
  Les archives sont conservées et lues dans l'ordre chronologique, mais le format stocké a changé.
- **R2, critère de départage** : la spec nomme instant, chemin, raison ; le code et les tests ajoutent l'empreinte
  (`fingerprint_sha256`) en dernier critère.
- **R1, « both stores agree »** : `TraceabilityRelationFilterParityTest` compare, **dans chaque store**, la lecture
  filtrée au filtre appliqué à la lecture non filtrée du même store (les identifiants sont tirés à chaque exécution,
  donc deux stores ne se comparent pas lien à lien). L'accord des deux stores est établi par cette propriété commune,
  non par comparaison directe.
- **R1, « The statement does not depend on a value »** : `endpointSql` ne reçoit que le nombre de types, mais aucun
  test ne compare le texte de deux lectures. Preuve manquante comme test nommé.
- **Garde de plan** : l'instruction `traceability.outgoing-several-types` et l'`unfiltered` portent une excuse de tri
  dans `SqliteQueryPlanGuardTest` (« the endpoint index returns links grouped by relation type … ») : l'ordre par
  `link_id` d'un jeu de liens d'une extrémité est un tri temporaire accepté, non servi par l'index.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Only the links of the requested types are returned | séquence des liens | archive `2026-10-21-filter-and-order-a-store-read-once` | [`SqliteTraceabilityStorePersistenceTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityStorePersistenceTest.java)`#aRelationFilterNarrowsBothDirections` (un type) ; [`TraceabilityRelationFilterParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/TraceabilityRelationFilterParityTest.java)`#sqliteStoreAppliesEveryShapeOfFilterInBothDirections` (plusieurs types, ordre par identifiant) |
| R1 | The empty filter returns every link | idem | idem | `SqliteTraceabilityStorePersistenceTest#aRelationFilterNarrowsBothDirections`, `TraceabilityRelationFilterParityTest#sqliteStoreAppliesEveryShapeOfFilterInBothDirections` |
| R1 | A type the endpoint has no link of | idem | idem | mêmes tests (type `SUPERSEDES` absent) |
| R1 | Both directions and both stores agree | idem | idem | `TraceabilityRelationFilterParityTest#memoryStoreAppliesEveryShapeOfFilterInBothDirections`, `#sqliteStoreAppliesEveryShapeOfFilterInBothDirections` (propriété commune, voir Écarts) |
| R1 | A link of another snapshot is not returned | idem | idem | `TraceabilityRelationFilterParityTest#sqliteStoreAppliesEveryShapeOfFilterInBothDirections` ; `SqliteTraceabilityStorePersistenceTest#linksNeverLeakBetweenSnapshots` |
| R1 | The database searches on the relation type | idem | idem | [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (terme `relation_type=?` exigé pour les statements `traceability.*`) |
| R1 | The statement does not depend on a value | idem | idem | **Preuve manquante** comme test ; propriété portée par la signature `endpointSql(boolean, int)` |
| R2 | Timestamps whose text forms sort differently from time | séquence des archives, correspondance | idem | [`SourceArchiveOrderParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SourceArchiveOrderParityTest.java)`#bothStoresCutTheSamePagesAcrossInstantsWhoseTextSortsAgainstTime`, `#sqliteStoreReturnsTheArchivesByInstantThenPathThenReason` |
| R2 | Archives sharing one instant | idem | idem | `SourceArchiveOrderParityTest#memoryStoreReturnsTheArchivesByInstantThenPathThenReason`, `#sqliteStoreReturnsTheArchivesByInstantThenPathThenReason` |
| R2 | An existing database keeps its archives | idem | idem | [`SqliteSourceArchiveOrderKeyMigrationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteSourceArchiveOrderKeyMigrationTest.java)`#anArchiveThatExistedBeforeTheMigrationGetsTheKeyAndIsReadInTimeOrder` (écart sur « format inchangé ») |
| R3 | The archive listing carries no SQL order | séquence des archives (état du code) | idem | **Contredit** par `SqliteSourceArchiveListingTest#theArchiveListingStatementOrdersByTheKeyAndBoundsThePage` ; `#theReasonIsWrittenAboveTheStatement` ne vérifie que le commentaire |
| R3 | The other statements of the store are not concerned | — | idem | **Preuve manquante** ; `SqliteSourceArchiveListingTest#otherStatementsOfTheClassMayStillOrder` constate seulement qu'une autre instruction ordonne |
| R3 | Putting the clause back fails the build | — | idem | **Preuve manquante** : aucune assertion n'interdit un `ORDER BY` sur ce listing |

## Sources

- ADR : [BE-0151](../../architecture/adr/BE-0151-pagination-des-collections-et-journaux.md).
- Archives OpenSpec : `openspec/changes/archive/2026-10-21-filter-and-order-a-store-read-once/`,
  `openspec/changes/archive/2026-10-17-read-an-append-only-journal-one-page-at-a-time/`,
  `openspec/changes/archive/2026-10-30-page-the-two-remaining-journals/` (clé d'ordre `archived_key`).
- Migration : `morpheus-store-sqlite/src/main/resources/db/migration/V023__source_archive_order_key.sql`.
