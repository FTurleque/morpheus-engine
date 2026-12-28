# Tâches : n'attacher une révision de source qu'à un snapshot publié

Constat traité : AUD-QUA-44.

## 1. Reproduire

- [ ] 1.1 Écrire dans `morpheus-application` le test « révision B sans source modifiée » — exigence : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié ; vérification : `ProjectSynchronizationTest` rouge, l'état porte B

## 2. La règle (`morpheus-application`)

- [ ] 2.1 Clore un plan sans publication avec la révision de l'`ACTIVE`, réessai et relecture d'un succès visible compris — exigence : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié ; vérification : 1.1 vert ; un test par ligne de la table des cas ; `SourceSynchronizationCoreTest` et `SyncReliabilityFallbackTest` verts sans édition
- [ ] 2.2 Vérifier que le nombre de lectures de store ne croît pas — vérification : `ProjectSynchronizationTest#aSynchronizationWithoutChangeReadsTheSnapshotStoresFourTimesAndWritesNothingToThem`, sans lecture due à ce changement
- [ ] 2.3 Réaligner une base en écart, sur un store SQLite réel — exigence : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié ; vérification : test à écrire dans `morpheus-architecture-tests`

## 3. Le reçu et ses surfaces

- [ ] 3.1 Ajouter `unattachedRevision` à `ProjectSynchronizationReceipt` ; vérifier ses constructeurs dans `morpheus-application` et ses tests — vérification : le constructeur refuse un reçu publié qui en porte un
- [ ] 3.2 Le rendre par la CLI, MCP et HTTP, et l'ajouter à `SyncResult` — exigence : `project-synchronization` › Une révision de source n'est attachée qu'à un snapshot publié ; vérification : `ProjectSynchronizationPublicViewTest`, `SyncReceiptSaysWhatRanOnEverySurfaceTest`, `CliCommandTranscriptTest`
- [ ] 3.3 Corriger la description de `sync_project` et la note `project.sync` du manifeste — vérification : `McpToolTranscriptTest`, relecture

## 4. Documentation

- [ ] 4.1 Mettre à jour la page durable `project-synchronization` avec les vues Composants et Séquence, `mcp-project-bootstrap.md`, `docs/user/CLI.md` §6, `docs/user/QUICKSTART.md` et le guide de mise à niveau — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate attach-a-source-revision-only-to-a-published-snapshot --strict` — vérification : aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité et vérifier la destination de chaque vue — vérification : relecture de la page durable
- [ ] 5.3 Lancer `./mvnw clean verify` sous Windows — vérification : arbre, date, décomptes de tests, sautés compris
- [ ] 5.4 Lancer `./mvnw clean verify` sous Linux — vérification : idem
- [ ] 5.5 Lancer `archgate check` dans un clone LF — vérification : nombre de règles et résultat

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite, après `give-the-archive-its-own-ingestion-budget`.
- Après l'archivage, relire la spec principale `project-synchronization` et sa page durable.
