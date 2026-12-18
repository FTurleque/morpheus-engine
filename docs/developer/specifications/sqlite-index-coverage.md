# Couverture des index SQLite (`sqlite-index-coverage`)

Spec de référence : [`openspec/specs/sqlite-index-coverage/spec.md`](../../../openspec/specs/sqlite-index-coverage/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.

## Objet et périmètre

La spec fixe quels index le schéma migré peut contenir, quelles lectures du store doivent être servies par un index
dans l'ordre qu'elles rendent, et comment le build le prouve.

- **Acteurs** : les migrations `V001` à `V028` de `morpheus-store-sqlite`, les stores `SqliteVersionedRequirementStore`
  et `SqliteSavedViewStore`, deux gardes de plan de requête.
- **Inclus** : l'interdit d'un index qui répète les colonnes de tête d'un autre, la conservation du comportement après
  retrait, les lectures des exigences CURRENT et des vues enregistrées d'une portée, la garde de plan, le retrait de
  l'index du journal d'audit des policies que plus aucune lecture n'utilise.
- **Exclus** : le choix d'un index pour les lectures non gardées, la pagination des exigences
  (`SqliteRequirementPageTest`, page d'une autre capacité).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The migrated schema SHALL hold no index that repeats the leading columns of another | aucun `CREATE INDEX` non unique, non partiel, dont la liste de colonnes (noms, collations, sens) est le début d'un autre index non partiel de la même table | `[EXIGENCE]` |
| R2 | Removing a repeated index MUST NOT change what the store accepts, refuses or returns | contraintes, lignes et ordres inchangés après retrait | `[EXIGENCE]` |
| R3 | The CURRENT requirement reads SHALL be served in entity-version order by an index | lectures bornée et non bornée des versions CURRENT, sans tri temporaire | `[EXIGENCE]` |
| R4 | The saved-view listing of a scope SHALL be served in its order by an index | nom sans casse ASCII puis identifiant, ordre fourni par l'index de portée | `[EXIGENCE]` |
| R5 | A guarded read MUST fail the build when its plan gains a table scan or a temporary sort | `EXPLAIN QUERY PLAN` par le pilote du produit sur une base migrée, texte réellement exécuté, excuses motivées | `[EXIGENCE]` |
| R6 | Le journal d'audit des policies n'est indexé que par sa clé d'ordre | `idx_policy_audit_pack` absent, page et compte servis par `idx_policy_audit_pack_order`, enregistrements, ordre et comptes inchangés (ajoutée par le changement `drop-the-policy-audit-index-no-statement-reads`, non archivé) | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` **Détection (R1).** `SqliteIndexRepetitions.find(connection)` (module de test) dérive la
comparaison de la base ; aucun compte d'index n'est écrit dans le test.

`[EXISTANT VÉRIFIÉ]` **Retrait et création (migration V022).** Onze `DROP INDEX` sans `IF EXISTS`, puis
`idx_requirement_versions_current_order` (index partiel `requirement_versions(snapshot_id, entity_version_id) WHERE
temporal_state = 'CURRENT'`), puis `idx_saved_views_scope` recréé sur `(scope_kind, scope_id, name COLLATE NOCASE, id)`.

`[EXISTANT VÉRIFIÉ]` **Lectures CURRENT (R3).** `SqliteVersionedRequirementStore.LIST_CURRENT_SQL` et
`LIST_CURRENT_BOUNDED_SQL` lisent `WHERE snapshot_id = ? AND temporal_state = 'CURRENT' ORDER BY entity_version_id`
(la seconde avec `LIMIT ?`). **Listing des vues (R4).** `SqliteSavedViewStore.LIST_BY_SCOPE_SQL`.

`[EXISTANT VÉRIFIÉ]` **Garde (R5).** Deux contrôles. `SqliteEveryReadStatementPlanGuardTest` lit dans les sources
tout `SELECT` ou `WITH` écrit en littéral entier (bloc de texte ou ligne) et l'explique sur une base migrée ; ses
exceptions sont la table `EXCUSED`, un fragment nommant exactement une instruction. `SqliteQueryPlanGuardTest` garde
les instructions assemblées par un constructeur (`endpointSql`, `pageSql`) et les constantes `…_SQL` ; une entrée
`Guarded` sans raison est refusée à la construction. Le plan est jugé sur sa forme (ligne `SCAN` d'une table connue,
`USE TEMP B-TREE`), jamais comparé à un texte enregistré ; un terme de recherche peut être exigé sur une ligne
`SEARCH`.

`[EXISTANT VÉRIFIÉ]` **Journal d'audit des policies (R6, migration V027).** `V015` créait
`idx_policy_audit_pack (pack_id, at, id)` ; `V021` a ajouté `idx_policy_audit_pack_order (pack_id, at_key, id)` sans
retirer l'ancien. La page (`SqlitePolicyPackStore.AUDIT_PAGE_SQL`, `ORDER BY at_key, id`) et le compte
(`AUDIT_COUNT_SQL`, `WHERE pack_id = ?`) sont les seules lectures de `policy_audit` ; aucune ne lit `at`. `V027` retire
l'ancien index par un `DROP INDEX` sans `IF EXISTS`, sur le patron de `V023`. Les deux lectures entrent sous
`SqliteQueryPlanGuardTest` (`policy-audit.page`, `policy-audit.count`), chacune avec le terme de recherche
`idx_policy_audit_pack_order`. Aucune règle générale « index qu'aucune requête ne lit » n'est écrite : les instructions
de plusieurs stores sont construites à l'exécution et un index peut ne servir qu'une clé étrangère.

## Diagrammes

### Comment la garde décide-t-elle qu'une lecture est acceptable ?

Existant vérifié dans `SqliteQueryPlanGuardTest.problems`. Exigence R5.

```mermaid
flowchart TD
    S["Texte SQL réellement exécuté par le store"] --> E["EXPLAIN QUERY PLAN par le pilote du produit, base migrée"]
    E --> L{"Une ligne SCAN d'une table ou USE TEMP B-TREE ?"}
    L -->|"non"| P{"Une excuse est-elle déclarée ?"}
    P -->|"oui"| F3["Échec : excuse périmée, à retirer"]
    P -->|"non"| T{"Un terme de recherche est-il exigé ?"}
    T -->|"absent des lignes SEARCH"| F1["Échec : aucune ligne ne cherche sur ce terme"]
    T -->|"vu ou non exigé"| OK["Accepté"]
    L -->|"oui"| X{"Instruction excusée avec une raison ?"}
    X -->|"non"| F2["Échec : nom de l'instruction et ligne du plan"]
    X -->|"oui"| OK2["Accepté"]
```

Le terme de recherche est contrôlé avant l'excuse dans le code (`problems`) ; le diagramme regroupe les issues par
cause. La forme du plan, non son texte, décide.

### Quels index servent les lectures de la spec ?

Existant vérifié dans la migration V022 et les constantes SQL. Exigences R3 et R4.

```mermaid
flowchart LR
    C1["LIST_CURRENT_SQL, LIST_CURRENT_BOUNDED_SQL"] --> I1["idx_requirement_versions_current_order : snapshot_id, entity_version_id, partiel CURRENT"]
    V1["LIST_BY_SCOPE_SQL, comptage du budget par portée"] --> I2["idx_saved_views_scope : scope_kind, scope_id, name NOCASE, id"]
```

## Écarts et questions ouvertes

- **R2 sans comparaison avant/après** : le scénario « A read that used a repeated index is still served by an
  index » demande de lire le plan d'une instruction avant et après la migration. Aucun test ne conserve le plan
  d'avant ; `SqliteEveryReadStatementPlanGuardTest` et `SqliteQueryPlanGuardTest` jugent le plan d'après, sans
  scan ni tri non excusé, ce qui couvre la moitié « aucun scan complet ni tri » du scénario. Preuve partielle.
- **R2, « persistence parity tests need no edit »** : aucun test ne l'exprime ; c'est un constat de la suite
  complète. Preuve manquante comme test nommé.
- **R1, « The rule holds no count »** : respecté dans `SqliteIndexRedundancyTest` ; aucune assertion ne vérifie
  l'absence de compte. Les listes de tables et d'index de `SqliteIndexRemovalUpgradeTest` sont des fixtures du test
  de mise à niveau, pas la règle.
- **R4, budget** : le scénario « The budget check is still answered from the index » demande un index couvrant
  la portée. La garde marque `saved-views.insert-within-budget` comme servie (ni scan ni tri) sans exiger que l'index
  soit couvrant.
- **R3, base de comparaison** : l'ordre et les lignes de la lecture bornée sont comparés au store mémoire par
  `BoundedCurrentRequirementStoreTest` ; le nombre `n` et les états temporels autres que CURRENT y sont exercés.
- **Excuse reconnue comme lacune** : `SqliteEveryReadStatementPlanGuardTest.EXCUSED` garde pour
  `FROM knowledge_snapshots WHERE project_id = ? ORDER BY created_at, id` l'excuse « known gap, not an accepted
  cost » (tri sur un texte d'instant dont l'ordre n'est pas celui du temps), renvoyée à la question ouverte 2 de
  l'archive `2026-10-21-filter-and-order-a-store-read-once`. Une excuse qui nomme une dette est tolérée par R5 mais
  n'est pas une réponse à la spec.
- **Garde plus large que la spec** : la garde couvre aussi les pages d'exigences, les journaux d'audit, les archives
  de sources et les liens de traçabilité, qu'aucun scénario de R5 ne nomme.
- **Version publiée** : le scénario « An upgraded database loses… » cite 1.2.0 ; `SqliteIndexRemovalUpgradeTest`
  fixe `PUBLISHED_SCHEMA_VERSION = 15`, que `released-schema-levels.properties` associe à 1.2.0 (et 1.1.0).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A new database holds no repeated index | — | archive `2026-10-21-serve-ordered-store-reads-from-an-index` | [`SqliteIndexRedundancyTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteIndexRedundancyTest.java)`#aMigratedDatabaseHoldsNoRepeatedIndex` |
| R1 | An upgraded database loses the repeated indexes and nothing else | — | idem | [`SqliteIndexRemovalUpgradeTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteIndexRemovalUpgradeTest.java)`#aDatabaseAtThePublishedSchemaLosesTheRepeatedIndexesAndNothingElse` |
| R1 | A later migration that adds a repeated index fails the build | — | idem | `SqliteIndexRedundancyTest#aMigratedDatabaseHoldsNoRepeatedIndex` (échec de la base migrée) ; format du message : `#anIndexThatRepeatsThePrimaryKeyIsNamedWithItsTableAndTheIndexItRepeats`, `#anIndexThatRepeatsAUniqueConstraintExactlyIsNamed` |
| R1 | An index that shares its leading column with a partial index is not reported | — | idem | `SqliteIndexRedundancyTest#anIndexThatSharesItsLeadingColumnWithAPartialIndexOnlyIsNotReported` (table synthétique) ; `idx_requirement_versions_snapshot` conservé : `SqliteIndexRemovalUpgradeTest#aDatabaseAtThePublishedSchemaLosesTheRepeatedIndexesAndNothingElse` |
| R1 | The rule holds no count | — | idem | **Preuve manquante** comme assertion ; lecture de `SqliteIndexRedundancyTest` |
| R2 | Uniqueness is still refused | — | idem | `SqliteIndexRemovalUpgradeTest#uniquenessAndForeignKeysAreStillEnforcedOnATableThatLostAnIndex` |
| R2 | A child row without its parent is still refused | — | idem | même test (clé étrangère de `saved_view_versions`) |
| R2 | The persistence parity tests need no edit | — | idem | **Preuve manquante** comme test nommé (constat de la suite) |
| R2 | A read that used a repeated index is still served by an index | — | idem | preuve partielle : [`SqliteEveryReadStatementPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteEveryReadStatementPlanGuardTest.java)`#everyWholeLiteralSelectIsServedByAnIndexOrExcusedWithAReason` (plan d'après seulement) |
| R3 | The plan of the bounded read has no temporary sort | diagramme des index | idem | [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (`requirement-versions.current-bounded`) |
| R3 | The order and the rows are unchanged | idem | idem | [`BoundedCurrentRequirementStoreTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/BoundedCurrentRequirementStoreTest.java)`#sqliteStoreFiltersCurrentRowsBeforeApplyingLimit`, `#memoryStoreFiltersCurrentRowsBeforeApplyingLimit` |
| R3 | The unbounded read shares the index | idem | idem | `SqliteQueryPlanGuardTest#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (`requirement-versions.current`) |
| R4 | The plan of the listing has no temporary sort | idem | idem | `SqliteQueryPlanGuardTest#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (`saved-views.list-by-scope`) |
| R4 | The order is unchanged | idem | idem | [`SqliteSavedViewListingOrderTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteSavedViewListingOrderTest.java)`#viewsAreListedByNameWithoutRegardToCaseThenById` |
| R4 | The budget check is still answered from the index | idem | idem | preuve partielle : `SqliteQueryPlanGuardTest#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (`saved-views.insert-within-budget`, pas de scan) ; [`SqliteSavedViewStoreBudgetTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteSavedViewStoreBudgetTest.java) (comportement du budget) |
| R5 | The guard explains the statement the store runs | organigramme de la garde | idem | `SqliteEveryReadStatementPlanGuardTest#everyWholeLiteralSelectIsServedByAnIndexOrExcusedWithAReason`, `#theReaderFindsTheStatementsItIsMeantToGuard` (texte lu dans les sources) |
| R5 | Dropping a needed index fails the build | idem | idem | `SqliteQueryPlanGuardTest#aStatementThatScansATableIsReportedWithItsPlanLine`, `#aStatementThatSortsInATemporaryTreeIsReportedWithItsPlanLine` (base synthétique ; le retrait de l'index réel n'est pas simulé) |
| R5 | An excused sort carries its reason | idem | idem | `SqliteQueryPlanGuardTest#anExcuseWithoutAReasonIsRefused`, `#anExcusedSortCarriesItsReasonAndPasses` |
| R5 | A stale excuse fails the build | idem | idem | `SqliteQueryPlanGuardTest#anExcuseForAStatementThatNoLongerSortsIsReportedAsStale` |
| R5 | The guard does not compare plan texts | idem | idem | **Preuve manquante** : aucun test ne simule un libellé de plan reformulé ; propriété de construction de `problems` |
| R6 | Une base neuve ne porte pas l'index retiré | D1 | `drop-the-policy-audit-index-no-statement-reads` (non archivé), tâche 1.2 | `SqliteSchemaMigrationTest#migrationsCreateVersionedNormalizedFoundationWithoutGenericJsonPayload` (`idx_policy_audit_pack` absent, `idx_policy_audit_pack_order` présent) ; `#migrationReplayIsIdempotentAndLedgerContainsOneEntryPerSupportedMigration` (une ligne de registre par version supportée) ; [`SqliteMigrationChecksumGoldenTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteMigrationChecksumGoldenTest.java)`#aNewDatabaseRecordsTheCanonicalChecksumOfEveryMigration` (empreinte de `V027`) |
| R6 | Une base mise à niveau perd l'index et garde son journal | D1 | idem, tâches 1.3 et 2.1 | `SqlitePolicyAuditPageTest#anUpgradedDatabaseLosesTheUnreadIndexAndKeepsEveryPageAndCount` (base ramenée au niveau précédent, deux packs, pages et comptes comparés avant et après) ; `ReleasedSchemaUpgradeTest` (base publiée avec données) |
| R6 | La page et le compte restent servis par l'index de la clé d'ordre | D2 | idem, tâche 1.1 | `SqliteQueryPlanGuardTest#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (`policy-audit.page`, `policy-audit.count`) ; violation plantée : index d'ordre renommé dans `V021`, échec nommant les deux entrées, puis retrait |
| R6 | Un enregistrement sans pack reste refusé | D1 | idem, tâche 1.4 | `SqlitePolicyAuditPageTest#anAuditRecordOfAPackThatDoesNotExistIsStillRefused` |

## Sources

- Migrations : `morpheus-store-sqlite/src/main/resources/db/migration/V022__serve_ordered_reads_from_an_index.sql`, et
  `V027__drop_unread_policy_audit_index.sql` pour R6.
- Archive OpenSpec : `openspec/changes/archive/2026-10-21-serve-ordered-store-reads-from-an-index/`.
- Pages liées : [`sqlite-read-shaping.md`](sqlite-read-shaping.md), [`released-schema-upgrade.md`](released-schema-upgrade.md).
