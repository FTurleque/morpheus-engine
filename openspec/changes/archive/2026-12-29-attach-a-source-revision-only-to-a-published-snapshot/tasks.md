# Tâches : n'attacher une révision de source qu'à un snapshot publié

Constat traité : AUD-QUA-44.

## Précisions de réalisation

- 2.1 couvre aussi `IncrementalSyncService#fail`. 2.2 nomme le test dans le relevé.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [x] 1.1 Écrire dans `morpheus-application` le test « révision B sans source modifiée » — exigence : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié ; vérification : `ProjectSynchronizationTest` rouge, l'état porte B

## 2. La règle (`morpheus-application`)

- [x] 2.1 Clore un plan sans publication avec la révision de l'`ACTIVE`, réessai et relecture d'un succès visible compris — exigence : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié ; vérification : 1.1 vert ; un test par ligne de la table des cas ; `SourceSynchronizationCoreTest` et `SyncReliabilityFallbackTest` verts sans édition
- [x] 2.2 Vérifier que le nombre de lectures de store ne croît pas — vérification : `ProjectSynchronizationTest#aSynchronizationWithoutChangeReadsTheSnapshotStoresFiveTimesAndWritesNothingToThem`, sans lecture due à ce changement
- [x] 2.3 Réaligner une base en écart, sur un store SQLite réel — exigence : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié ; vérification : `SyncReceiptSaysWhatRanOnEverySurfaceTest#aDatabaseWhoseStateNamesAnotherRevisionThanItsActiveSnapshotIsRealignedByASyncWithoutChange`

## 3. Le reçu et ses surfaces

- [x] 3.1 Ajouter `unattachedRevision` à `ProjectSynchronizationReceipt` ; vérifier ses constructeurs dans `morpheus-application` et ses tests — vérification : le constructeur refuse un reçu publié qui en porte un
- [x] 3.2 Le rendre par la CLI, MCP et HTTP, et l'ajouter à `SyncResult` — exigence : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié ; vérification : `ProjectSynchronizationPublicViewTest`, `SyncReceiptSaysWhatRanOnEverySurfaceTest`, `CliCommandTranscriptTest`
- [x] 3.3 Corriger la description de `sync_project` et la note `project.sync` du manifeste — vérification : `McpToolTranscriptTest`, relecture

## 4. Documentation

- [x] 4.1 Mettre à jour la page durable `project-synchronization` avec les vues Composants et Séquence, `mcp-project-bootstrap.md`, `docs/user/CLI.md` §6, `docs/user/QUICKSTART.md` et le guide de mise à niveau — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate attach-a-source-revision-only-to-a-published-snapshot --strict` — vérification : aucun avertissement
- [x] 5.2 Compléter la matrice de traçabilité et vérifier la destination de chaque vue — vérification : relecture de la page durable
- [x] 5.6 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris ; relevé du 2026-12-29 sur `8900d7055`, Windows, sans `CoverageQualityGateTest` ni `ProviderPluginPlatformContractTest`, que seul `verify` prouve : 6 452 tests, 28 sautés, aucun échec ; corrections de relecture : 167 tests ciblés et 317 de cohérence le 2026-12-29 sur `5d5c25522`, aucun échec

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite, après `give-the-archive-its-own-ingestion-budget`.
- Après l'archivage, relire la spec principale `project-synchronization` et sa page durable.
