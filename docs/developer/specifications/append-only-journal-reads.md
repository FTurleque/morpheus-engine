# Lecture des journaux en ajout seul (`append-only-journal-reads`)

Spec de référence : [`openspec/specs/append-only-journal-reads/spec.md`](../../../openspec/specs/append-only-journal-reads/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Trois tables ne font que croître : l'audit des policies (`policy_audit`), l'audit des mutations de cycle de vie
(`change_lifecycle_mutation_audit`) et les archives de synchronisation (`sync_source_archives`). Chacune est lue par pages,
dans un ordre total qu'un index suit, et le produit n'en supprime aucune ligne sans décision enregistrée.

- **Acteurs** : un client HTTP, CLI ou MCP (audit des policies seulement) ; les services qui lisent les deux autres journaux ;
  les stores mémoire et SQLite.
- **Inclus** : le port de chaque journal, les trois transports de l'audit des policies, l'interdiction d'une lecture entière
  et celle d'un `DELETE`.
- **Exclus** : l'ordre de l'audit des policies, décrit par [`policy-audit-order.md`](policy-audit-order.md) ; le journal
  d'accès du serveur distant ([`remote-access-journal.md`](remote-access-journal.md)), qui est un autre journal.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The policy audit SHALL be read from the store one page at a time | page + total, pas de lecture entière, SQLite ne construit que la page | `[EXIGENCE]` |
| R2 | Every transport SHALL page the policy audit with one vocabulary and one set of bounds | HTTP, CLI et MCP : `offset`, `limit`, page de l'ADR-0151 ; OpenAPI borné | `[EXIGENCE]` |
| R3 | A journal SHALL NOT be deleted from without a recorded decision | aucun `DELETE` sur les trois tables ; décision écrite | `[EXIGENCE]` |
| R4 | The lifecycle mutation audit and the source archives SHALL be read from the store one page at a time | page + total + `hasMore`, ordre total propre à chaque journal | `[EXIGENCE]` |
| R5 | No journal store port SHALL offer a whole journal | aucune méthode de port ou d'implémentation ne rend une collection d'enregistrements de journal | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Les ports et leurs pages :

| Journal | Port et lecture | Page | Ordre total | Index |
|---|---|---|---|---|
| audit des policies | `PolicyPackStore.listAudit(packId, PageRequest)` | `PolicyAuditPage` | instant (clé `at_key`), puis identité | `idx_policy_audit_pack_order` |
| audit de mutation | `ChangeLifecycleMutationStore.listAudit(projectId, changeId, PageRequest)` | `ChangeLifecycleMutationAuditPage` | révision d'arrivée, puis identité de mutation | `idx_change_lifecycle_audit_change` |
| archives de synchronisation | `SyncStateStore.listArchives(projectId, PageRequest)` | `SourceArchivePage` | instant (clé `archived_key`), chemin, raison, empreinte | `idx_sync_source_archives_project_order` |

- Une page porte `items`, la `PageRequest`, `totalMatches` et `hasMore` ; son constructeur refuse un total négatif, plus
  d'éléments que la limite et un `hasMore` incohérent. `PageRequest.MAX_LIMIT` est la borne maximale, la valeur par défaut
  de l'adaptateur HTTP est `MorpheusApiService.DEFAULT_LIMIT`.
- Le store SQLite lit le total par `COUNT(*)` et la page par `ORDER BY <clé> LIMIT ? OFFSET ?` ; il ne trie rien après la
  lecture. Le store mémoire trie la liste puis la coupe par `…Page.of`.
- **Trois transports pour l'audit des policies** : `GET /api/v1/policy-packs/{id}/audit` (paramètres `offset`, `limit` ; OpenAPI
  [`morpheus-v1-policy-m25.yaml`](../reference/openapi/morpheus-v1-policy-m25.yaml), `AuditOffsetQuery` et `AuditLimitQuery`
  avec bornes et défaut), `policy audit --id ID [--offset N] [--limit N]` et l'outil MCP `get_policy_audit`. Une limite
  hors bornes, un paramètre inconnu ou un décalage négatif est refusé avant la lecture ; un pack inconnu garde son refus
  (HTTP 400 « unknown policy pack », CLI code `NOT_FOUND`). Ligne du manifeste : `policy.audit`
  ([`contracts/public-surfaces.tsv`](../../../contracts/public-surfaces.tsv)).
- **Conservation** : [ADR BE-0151](../../architecture/adr/BE-0151-pagination-des-collections-et-journaux.md), section 6 : aucune
  instruction du produit ne supprime des trois tables ; l'ADR dit aussi qu'aucune surface publique ne lit les deux journaux
  autres que l'audit des policies, et qu'une purge exige une taille mesurée ou une obligation écrite et une décision qui
  remplace l'ADR.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui lit chaque journal, et par quel port ? | Gouvernance et portefeuille ; Ingestion et publication ; Persistance ; CLI et câblage ; Serveur MCP ; API HTTP locale et distante | R1, R2, R4 | [ci-dessous](#qui-lit-chaque-journal-et-par-quel-port-) |
| Séquence | sequenceDiagram | Comment une page d'audit de policy traverse-t-elle les couches ? | Gouvernance et portefeuille ; Persistance ; transports | R1, R2 | [ci-dessous](#comment-une-page-daudit-de-policy-traverse-t-elle-les-couches-) |
| Classes | classDiagram | Quelle règle une page de journal porte-t-elle ? | Gouvernance et portefeuille ; Ingestion et publication ; Requêtes et analyse | R1, R4, R5 | [ci-dessous](#quelle-règle-une-page-de-journal-porte-t-elle-) |
| Persistance | erDiagram | Quelles tables tiennent les journaux, et quelle clé les ordonne ? | Persistance | R1, R3, R4 | [ci-dessous](#quelles-tables-tiennent-les-journaux-et-quelle-clé-les-ordonne-) |
| Activité | flowchart (activité, adaptation UML) | Quelles lectures et quelles suppressions sont refusées par le build ? | Gates et preuves ; Persistance | R3, R5 | [ci-dessous](#quelles-lectures-et-quelles-suppressions-sont-refusées-par-le-build-) |

Non applicables : états (un enregistrement de journal est écrit une fois et ne change plus) ; paquets (aucune frontière de
module nouvelle) ; cas d'utilisation (un seul besoin, lire une page) ; déploiement et contexte (aucun nœud ni système
externe propre).

### Comment une page d'audit de policy traverse-t-elle les couches ?

Type : sequenceDiagram · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant C as Client HTTP, CLI ou MCP
    participant T as Adaptateur (valide offset et limit)
    participant Svc as PolicyPackService
    participant St as PolicyPackStore (mémoire ou SQLite)
    C->>T: audit du pack, offset, limit
    alt limite hors bornes ou paramètre inconnu
        T-->>C: refus nommé (400 en HTTP, usage en CLI, erreur d'outil en MCP)
    else page valide
        T->>Svc: audit(packId, PageRequest)
        Svc->>St: findDefinition(packId)
        alt pack inconnu
            Svc-->>T: EntityNotFoundException « unknown policy pack »
            T-->>C: refus propre au transport, jamais une page vide
        else pack connu
            Svc->>St: listAudit(packId, PageRequest)
            St-->>Svc: PolicyAuditPage (items, totalMatches, hasMore)
            Svc-->>T: page
            T-->>C: offset, limit, totalMatches, hasMore, items
        end
    end
```

La borne de page est refusée avant l'appel du service. L'existence du pack est lue avant le journal : un pack inconnu et
un journal vide ne se confondent pas.

### Quelles lectures et quelles suppressions sont refusées par le build ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`AppendOnlyJournalReadsArchitectureTest`) · Exigences R3, R5.

```mermaid
flowchart TD
    M["méthode publique d'un port de journal<br/>ou d'une classe qui l'implémente"] --> Q{"rend des enregistrements<br/>de journal ?"}
    Q -- non --> OK1["hors règle"]
    Q -- oui --> P{"rend une page et prend<br/>une PageRequest ?"}
    P -- oui --> OK2["admis"]
    P -- non --> KO1["échec : nomme la méthode"]
    F["source principale du module store-sqlite"] --> D{"DELETE FROM ou DROP TABLE<br/>sur l'une des trois tables ?"}
    D -- oui --> KO2["échec : nomme le fichier et la table"]
    D -- non --> OK3["admis"]
```

### Qui lit chaque journal, et par quel port ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R4.

```mermaid
flowchart LR
    subgraph surfaces["Transports"]
        H["MorpheusPolicyHttpRoutes<br/>MorpheusPolicyApiService"]
        L["MorpheusPolicyCli"]
        M["MorpheusPolicyMcpTools"]
    end
    subgraph application["Application : cas d'usage et ports"]
        S["PolicyPackService"]
        P1{{"port PolicyPackStore.listAudit"}}
        P2{{"port ChangeLifecycleMutationStore.listAudit"}}
        P3{{"port SyncStateStore.listArchives"}}
    end
    subgraph persistance["Persistance"]
        MEM["store-memory : MemoryPolicyPackStore,<br/>MemoryChangeLifecycleMutationStore, MemorySyncStateStore"]
        SQL["store-sqlite : SqlitePolicyPackStore,<br/>SqliteChangeLifecycleMutationStore, SqliteSyncStateStore"]
    end
    H --> S
    L --> S
    M --> S
    S --> P1
    MEM -->|"implémente"| P1
    MEM -->|"implémente"| P2
    MEM -->|"implémente"| P3
    SQL -->|"implémente"| P1
    SQL -->|"implémente"| P2
    SQL -->|"implémente"| P3
```

Seul l'audit des policies a un lecteur de production, servi par les trois transports. Le journal des mutations de cycle
de vie et les archives de sources offrent une lecture paginée qu'aucun service n'appelle : elle existe au port et dans
les deux stores.

### Quelle règle une page de journal porte-t-elle ?

Type : classDiagram · Existant vérifié · Exigences R1, R4, R5.

```mermaid
classDiagram
    class PageRequest {
        <<record>>
        +int offset
        +int limit
    }
    class PolicyAuditPage {
        <<record>>
        +List~AuditRecord~ items
        +int totalMatches
        +boolean hasMore
        +of(ordered, pageRequest) PolicyAuditPage
    }
    class ChangeLifecycleMutationAuditPage {
        <<record>>
        +List~ChangeLifecycleMutationAuditRecord~ items
        +int totalMatches
        +boolean hasMore
    }
    class SourceArchivePage {
        <<record>>
        +List~SourceArchiveRecord~ items
        +int totalMatches
        +boolean hasMore
    }
    class PolicyPackStore {
        <<interface>>
        +listAudit(packId, pageRequest) PolicyAuditPage
    }
    class ChangeLifecycleMutationStore {
        <<interface>>
        +listAudit(projectId, changeId, pageRequest) ChangeLifecycleMutationAuditPage
    }
    class SyncStateStore {
        <<interface>>
        +listArchives(projectId, pageRequest) SourceArchivePage
    }
    PolicyPackStore ..> PolicyAuditPage
    ChangeLifecycleMutationStore ..> ChangeLifecycleMutationAuditPage
    SyncStateStore ..> SourceArchivePage
    PolicyAuditPage --> PageRequest
    ChangeLifecycleMutationAuditPage --> PageRequest
    SourceArchivePage --> PageRequest
```

`PageRequest` refuse un décalage négatif et une limite hors de `1..MAX_LIMIT`. Chaque page refuse à la construction un
total négatif, plus d'éléments que la limite et un `hasMore` incohérent avec le décalage et le total. Aucun port ne rend
une liste nue d'enregistrements (R5).

### Quelles tables tiennent les journaux, et quelle clé les ordonne ?

Type : erDiagram · Existant vérifié (migrations V008, V011, V015, V021, V023) · Exigences R1, R3, R4.

```mermaid
erDiagram
    policy_packs ||--o{ policy_audit : "pack_id, sans cascade"
    projects ||--o{ change_lifecycle_mutation_audit : "project_id, ON DELETE CASCADE"
    projects ||--o{ sync_source_archives : "project_id, ON DELETE CASCADE"
    policy_audit {
        TEXT id PK
        TEXT pack_id FK
        TEXT action
        TEXT at "instant ISO, inchangé"
        TEXT at_key "clé à largeur fixe"
    }
    change_lifecycle_mutation_audit {
        TEXT mutation_id PK
        TEXT project_id FK
        TEXT change_id
        INTEGER from_revision
        INTEGER to_revision
        TEXT applied_at
    }
    sync_source_archives {
        TEXT project_id PK, FK
        TEXT source_path PK
        TEXT fingerprint_sha256 PK
        TEXT archived_at PK
        TEXT reason PK
        TEXT archived_key "clé à largeur fixe"
    }
```

`at_key` et `archived_key` donnent l'ordre du temps là où le texte de l'instant ne le donne pas ; le texte d'origine reste
tel quel. L'audit des mutations se trie par révision puis par identité de mutation.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` L'interdit R3 est lu dans les sources de `morpheus-store-sqlite/src/main` (fichiers `.java` et `.sql`),
  pas dans tous les modules de production ; la spec dit « the product's sources ». Les stores mémoire n'ont pas de SQL.
- `[EXISTANT VÉRIFIÉ]` Le guide d'aide de la CLI imprime `policy audit --id ID` sans `[--offset N] [--limit N]`
  (`MorpheusMain`, bloc d'aide M25), alors que `MorpheusPolicyCli` accepte `id`, `offset` et `limit` pour `audit` et que
  [`docs/user/POLICY_PACKS.md`](../../user/POLICY_PACKS.md) les documente. Écart d'aide embarquée.
- `[EXISTANT VÉRIFIÉ]` Un pack inconnu est refusé de façon différente selon le transport : HTTP 400, CLI `NOT_FOUND`
  (les deux tests le fixent). La spec dit seulement « the refusal it was before ».
- Preuve manquante : R2 « The three transports agree » : aucun test ne demande la même page par HTTP, CLI et MCP et ne
  compare les trois réponses ; `PublicPayloadConvergenceTest` ne couvre pas l'audit des policies.
- Preuve manquante : R2 « A long journal stays readable through the remote server » : aucun test ne lit un journal dépassant
  `MorpheusRemoteHttpServer.MAX_PROXY_RESPONSE_BYTES` page par page ; les tests de budget de proxy ne portent pas sur ce journal.
- Preuve manquante : R2 « refused before the journal is read » : les tests vérifient le code 400 / `USAGE`, pas qu'aucune
  lecture n'a eu lieu.
- Preuve manquante : les bornes de l'OpenAPI (`maximum: 100`, `default: 50`) ne sont comparées par aucun test aux
  constantes `PageRequest.MAX_LIMIT` et `MorpheusApiService.DEFAULT_LIMIT`.
- Preuve partielle : R1 « has built no record beyond the page » : le test vérifie le nombre d'éléments rendus, et la limite
  est portée par le `LIMIT` de la requête ; aucun compteur de lignes construites.
- Preuve partielle : R4 « then mutation identity » : le test de parité du journal de mutation écrit une mutation par
  révision, donc le départage par identité n'est jamais exercé.
- `[QUESTION]` Les versions d'un pack de policies et les révisions d'une vue sont encore rendues entières sur HTTP et la CLI
  (ADR BE-0151, section 5) : décision ouverte hors périmètre de cette capacité.
- `[EXISTANT VÉRIFIÉ]` **Suppression indirecte non vue par R3.** `change_lifecycle_mutation_audit` et
  `sync_source_archives` portent `ON DELETE CASCADE` vers `projects`. La règle ne cherche que `DELETE FROM` et
  `DROP TABLE` sur les trois tables de journal : un `DELETE FROM projects` ajouté aux sources viderait deux journaux sans
  la faire échouer. Aucune source principale ne supprime de projet au relevé.
- `[EXISTANT VÉRIFIÉ]` Aucun service de production n'appelle `ChangeLifecycleMutationStore.listAudit` ni
  `SyncStateStore.listArchives` : R4 est tenue au port et dans les stores, sans surface publique.

## Traçabilité

Archives : `2026-10-17-read-an-append-only-journal-one-page-at-a-time` (R1, R2, R3, R5 pour l'audit des policies),
`2026-10-30-page-the-two-remaining-journals` (R4 et extension de R5).

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A page of a long journal | séquence, classes | archive 2026-10-17 | [`SqlitePolicyAuditPageTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqlitePolicyAuditPageTest.java)`#aPageHoldsOnlyItsRecordsAndSaysHowManyFollow` (partielle, voir Écarts) |
| R1 | Pages put end to end are the journal | séquence, persistance | idem | `SqlitePolicyAuditPageTest#pagesConcatenateToTheNaturalOrderAcrossEveryBoundary` ; [`PolicyAuditOrderTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m25/PolicyAuditOrderTest.java)`#bothStoresListTheAuditByInstantThenIdentity` |
| R1 | An offset past the end | séquence, classes | idem | `SqlitePolicyAuditPageTest#aPageHoldsOnlyItsRecordsAndSaysHowManyFollow` (offset 500) |
| R1 | An existing database is read in the same order | persistance | idem | [`SqlitePolicyAuditOrderKeyMigrationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqlitePolicyAuditOrderKeyMigrationTest.java)`#theKeyOfARecordThatExistedBeforeTheMigrationIsTheKeyThisVersionWouldHaveWritten` |
| R2 | HTTP answers with a page | séquence, composants | idem | [`MorpheusPolicyAuditPagingHttpTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusPolicyAuditPagingHttpTest.java)`#theAuditIsAPageThatSaysHowManyRecordsFollow` ; CLI : [`MorpheusPolicyAuditPagingCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/MorpheusPolicyAuditPagingCliTest.java)`#theAuditIsAPageWithTheDefaultTheNextPageAndTheLastOne` ; MCP : [`GrowingCollectionToolsPagingTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/GrowingCollectionToolsPagingTest.java)`#walkingThePagesReturnsTheWholeCollectionOnceInTheSameOrder` |
| R2 | The three transports agree | composants | idem | **Preuve manquante** |
| R2 | A limit out of range is refused before the journal is read | séquence | idem | `MorpheusPolicyAuditPagingHttpTest#aPageOutsideTheBoundsAnUnknownParameterAndAnUnknownPackAreRefused` ; `MorpheusPolicyAuditPagingCliTest#aPageOutsideTheBoundsAndAnUnknownPackAreRefused` ; `GrowingCollectionToolsPagingTest#thePageArgumentsAreRefusedBeforeTheCollectionIsRead`, `#theBoundsAreEnforcedByTheHandlerAndAnnouncedByTheSchemaAlike` ; [`PageBoundsAgreementTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/PageBoundsAgreementTest.java)`#theCatalogMaximumIsTheMaximumThePageRequestEnforces` |
| R2 | An unknown pack is still unknown | séquence | idem | les deux tests de refus ci-dessus |
| R2 | A long journal stays readable through the remote server | — | idem | **Preuve manquante** |
| R3 | A purge slipped into a store is refused | activité | idem | [`AppendOnlyJournalReadsArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AppendOnlyJournalReadsArchitectureTest.java)`#noStatementOfTheProductDeletesFromAJournal` |
| R3 | The decision can be read | — | idem | ADR BE-0151 section 6 ; aucun test ne lit l'ADR (tenue par la revue) |
| R4 | Each journal has a total order | persistance, classes | archive 2026-10-30 | `SqliteQueryPlanGuardTest#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` ([source](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java), lignes `change-lifecycle-audit.*` et `sync-source-archives.*`) ; [`SourceArchivePageTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/SourceArchivePageTest.java)`#archivesThatDifferOnlyByContentAreOrderedByFingerprint` |
| R4 | A page of a long journal | classes | idem | [`ControlledLifecycleMutationContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ControlledLifecycleMutationContractTest.java)`#bothStoresReturnTheAuditOfAChangeOnePageAtATimeInRevisionOrder` ; [`MemorySyncStateStoreTest`](../../../morpheus-store-memory/src/test/java/com/morpheus/store/memory/MemorySyncStateStoreTest.java)`#archivesAreReadOnePageAtATimeWithTheirTotal` ; [`ChangeLifecycleMutationAuditPageTest`](../../../morpheus-application/src/test/java/com/morpheus/application/lifecycle/mutation/ChangeLifecycleMutationAuditPageTest.java)`#aSliceOfAnOrderedJournalSaysItsTotalAndWhetherMoreFollows` |
| R4 | Archive pages put end to end are the journal in time order | persistance | idem | [`SourceArchiveOrderParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SourceArchiveOrderParityTest.java)`#bothStoresCutTheSamePagesAcrossInstantsWhoseTextSortsAgainstTime` |
| R4 | An offset past the end | classes | idem | `SourceArchivePageTest#aSliceOfAnOrderedJournalSaysItsTotalAndWhetherMoreFollows` |
| R4 | Existing archives are read in the same order | persistance | idem | [`SqliteSourceArchiveOrderKeyMigrationTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteSourceArchiveOrderKeyMigrationTest.java)`#anArchiveThatExistedBeforeTheMigrationGetsTheKeyAndIsReadInTimeOrder` |
| R5 | An unbounded journal read added to a port is refused | activité, classes | idem | `AppendOnlyJournalReadsArchitectureTest#noJournalStoreOffersAWholeJournal`, `#theRuleRefusesAPortThatOffersAWholeJournalOrAPageWithoutABound` |
| R5 | The rule sees what it judges | activité | idem | `AppendOnlyJournalReadsArchitectureTest#theRuleJudgesThePagedReadOfEachJournalOnItsPortAndOnBothStores` |

Mesure : `M19QueryPerformanceGate#aPageOfThePolicyAuditInAJournalOfOneHundredThousandStaysWithinBudget`
([source](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/M19QueryPerformanceGate.java), voie nocturne).

## Sources

- ADR : [BE-0151](../../architecture/adr/BE-0151-pagination-des-collections-et-journaux.md).
- Archives OpenSpec : `2026-10-17-read-an-append-only-journal-one-page-at-a-time`, `2026-10-30-page-the-two-remaining-journals`.
- Pages liées : [`policy-audit-order.md`](policy-audit-order.md), [`requirement-page-reads.md`](requirement-page-reads.md).
