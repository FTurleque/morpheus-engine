# Tâches : exiger un snapshot existant pour tout état de composition

Prérequis : la dernière migration présente est relue sur l'arbre d'application (`SqliteSchemaManager.MIGRATIONS` et
`SUPPORTED_SCHEMA_VERSION`) ; ce changement ne s'applique pas en parallèle d'un autre qui modifie `SqliteSchemaManager`
(`drop-the-policy-audit-index-no-statement-reads`, `page-portfolio-references-in-the-store`). Les tâches 2 à 4 ne
modifient aucun test d'architecture existant ni aucun ratchet.

## 1. Inventaire et tests de reproduction

- [ ] 1.1 Inventorier les tests qui sauvent un état de composition ou construisent `MemoryCompositionStateStore` sans
  créer le snapshot : `MemoryCompositionStateStoreTest`, `MorpheusCompositionApiContractTest`,
  `MorpheusCompositionMcpToolsTest`, `DuplicatedCompositionPolicyContractTest`, `MultiProviderCompositionContractTest`,
  `EmptyPopulationQualityPolicyContractTest`, `SqliteConnectionScopeTest`, `SqliteClosedStoreRefusalTest`,
  `SqliteLocalSecurityContractTest`, `SqliteCompositionResolutionMigrationTest`, et le compte exact des sites
  `new MemoryCompositionStateStore()` — exigence : `composition-state-snapshot-integrity` › A composition state SHALL be
  saved only for a snapshot that exists ; vérification : la liste jointe à design.md (Écarts), chaque test classé « crée
  déjà son snapshot » ou « à corriger »
- [ ] 1.2 Écrire `SqliteCompositionStateStoreTest` (module `morpheus-store-sqlite`) : un état pour un snapshot inconnu est
  refusé par `snapshot not found for composition state: <id>`, les quatre tables sans ligne pour lui, l'état d'un autre
  snapshot intact — exigence : même exigence, scénario « A state for an unknown snapshot is refused by the SQLite store » ;
  vérification : le test échoue avant 3.1 (l'état est accepté), passe après
- [ ] 1.3 Écrire dans `MemoryCompositionStateStoreTest` le même refus et le remplacement d'un état existant, sur un store
  construit avec un `MemorySpecificationKnowledgeStore` qui porte le snapshot — exigence : même exigence, scénarios « …
  refused by the memory store » et « A second save for an existing snapshot still replaces its state » ; vérification :
  ne compile pas avant 3.2
- [ ] 1.4 Écrire `CompositionStatePersistenceParityTest` (`morpheus-architecture-tests`, patron
  `PolicyPersistenceParityTest`) : mêmes cas sur les deux stores — refus, rien d'écrit, remplacement, `find` vide
  d'un snapshot sans état et d'un snapshot inconnu — exigences : › A composition state SHALL be saved only for a snapshot
  that exists ; › Reading the composition state of an unknown snapshot SHALL answer empty ; vérification : rouge avant 3,
  vert après ; justification de PR (test d'architecture ajouté)
- [ ] 1.5 Écrire le test de migration avec orphelins (classe à écrire dans `morpheus-store-sqlite`, patron de
  `SqliteCompositionResolutionMigrationTest`) : une base au niveau précédant la migration, un état valide et un état sans
  snapshot, chacun avec fournisseur, conflit et candidats ; ouverture ; contrôle des quatre tables et de la copie de
  pré-migration — exigences : › The migration SHALL remove only the composition state that has no snapshot ;
  › The migration SHALL keep the composition state of every existing snapshot ; vérification : rouge avant 2.1 ; violation
  plantée : retirer le filtre de copie de l'orphelin dans le script et constater l'échec de l'ouverture
  (`FOREIGN KEY constraint failed`), trace dans la Javadoc de la méthode, puis revenir en arrière

## 2. Migration

- [ ] 2.1 Écrire la migration au numéro qui suit la dernière présente (D7) : quatre tables provisoires, copie filtrée,
  suppression des anciennes tables filles d'abord, renommage, recréation de `composition_conflict_unique` (design.md,
  Persistance) ; entrée de `SqliteSchemaManager.MIGRATIONS` et avancée de `SUPPORTED_SCHEMA_VERSION` — exigences :
  › The SQLite schema SHALL tie every composition state to its snapshot ; › The migration SHALL keep the composition state
  of every existing snapshot ; vérification : 1.5 vert, `PRAGMA foreign_key_check` vide sur la base migrée
- [ ] 2.2 Épingler l'empreinte canonique de la migration dans `SqliteMigrationChecksumGoldenTest` — exigence :
  `sqlite-schema-history` › Released migrations are pinned ; vérification : le test, rouge après 2.1, repasse
- [ ] 2.3 Ajouter à `SqliteSchemaMigrationTest` (méthode de rejeu) l'assertion que `composition_snapshot_state` référence
  `knowledge_snapshots` (`PRAGMA foreign_key_list`) et le cas d'insertion directe refusée ; ajouter à
  `SqliteCompositionStateStoreTest` la suppression d'un snapshot qui vide les quatre tables — exigence : › The SQLite
  schema SHALL tie every composition state to its snapshot ; vérification : rouges avant 2.1
- [ ] 2.4 Compléter `ReleasedSchemaUpgradeTest` et `PublishedDatabaseUpgrade` : l'ordre des fournisseurs et des
  candidats lus après mise à niveau, le refus d'un conflit en double, une écriture d'état pour un snapshot existant —
  exigences : › The migration SHALL keep the composition state of every existing snapshot ; `released-schema-upgrade` ›
  An upgraded database SHALL still accept the writes its family allows ; vérification : `./mvnw test -pl
  morpheus-store-sqlite`, aucune ligne nouvelle dans `released-schema-levels.properties` (la 1.2.2 n'est pas publiée)

## 3. Refus nommé dans les deux stores

- [ ] 3.1 Ajouter `requireSnapshot` à `SqliteCompositionStateStore.save`, dans la transaction et avant
  `deleteExisting` — exigence : › A composition state SHALL be saved only for a snapshot that exists ; vérification : 1.2
  vert, `SqliteStoreAdapterHoldsNoMonitorArchitectureTest` vert
- [ ] 3.2 Donner à `MemoryCompositionStateStore` un constructeur qui reçoit `SpecificationKnowledgeStore`, sans
  constructeur sans argument conservé, et contrôler avant `states.put` ; réécrire les sites de construction et les tests
  classés « à corriger » en 1.1 pour qu'ils créent leur snapshot — exigences : même exigence ; vérification : 1.3 et 1.4
  verts, `./mvnw test` des modules touchés
- [ ] 3.3 Vérifier que `composition sync`, `composition status` et leurs jumeaux HTTP et MCP ne changent pas de
  comportement : `MorpheusCompositionCli`, `MorpheusCompositionApiContractTest`, `MorpheusCompositionMcpToolsTest` — exigence :
  › Reading the composition state of an unknown snapshot SHALL answer empty ; vérification : ces tests verts sans changer
  une attente de sortie

## 4. Documentation durable

- [ ] 4.1 Mettre à jour `docs/user/UPGRADE_1_2_2.md` : migration listée, schéma atteint, retrait des états de
  composition sans snapshot et conservation par la sauvegarde — exigence : `schema-upgrade-guidance` › The latest upgrade
  guide SHALL state the schema version the code supports ; vérification : `UpgradeGuideCoherenceTest`,
  `UserDocumentationSpeaksOfTheInstalledProductTest`
- [ ] 4.2 Créer `docs/developer/specifications/composition-state-snapshot-integrity.md` (gabarit de
  `docs/developer/specifications/README.md`, diagrammes de design.md) et son entrée d'index — vérification :
  `RepositoryDocumentationCoherenceTest`, diagrammes rendus
- [ ] 4.3 Chercher `composition_snapshot_state` et `MemoryCompositionStateStore` dans `docs/developer/` et
  `docs/architecture/arc42/` et corriger toute description qui nie la clé étrangère — vérification : recherche sans
  occurrence périmée, tests de cohérence de la documentation verts

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate require-a-snapshot-for-every-composition-state --strict` — vérification : aucun
  avertissement
- [ ] 5.2 Compléter la matrice de traçabilité de la page durable (exigence → scénario → décision ou diagramme → tâche →
  preuve) — vérification : chaque exigence a une preuve existante ou est marquée « preuve manquante »
- [ ] 5.3 Lancer `./mvnw clean verify` (sans éditer de fichier pendant l'exécution) et `archgate check`, puis relire
  `config/m21-quality-ratchets.properties` : aucun ratchet ne baisse, le crédit emprunté (`BorrowedCoverageGateTest`) ne
  monte pas — vérification : verdict de chaque commande ; la description de PR contient la justification du test
  d'architecture ajouté

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
