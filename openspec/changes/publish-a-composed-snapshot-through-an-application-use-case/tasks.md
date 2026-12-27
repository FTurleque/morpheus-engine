# Tâches : publier un snapshot composé par un cas d'usage de l'application

Constat traité : AUD-ARC-36.

## 1. Reproduire

- [ ] 1.1 Écrire le test « refus sur les trois surfaces » après une composition de deux providers — exigence : `project-synchronization` › Une synchronisation simple ne remplace pas une composition sans demande explicite ; vérification : `ComposedSnapshotRefusalOnEverySurfaceTest` (à écrire) rouge, composition absente après `sync`
- [ ] 1.2 Écrire le test « `sync-status` après composition » — exigence : `composed-snapshot-publication` › Une publication composée est exécutée par un seul cas d'usage applicatif ; vérification : rouge, `UNKNOWN` au lieu de `FRESH`

## 2. Décision

- [ ] 2.1 Rédiger l'ADR consolidé qui remplace DATA-0193 et le faire accepter par le mainteneur avant le lot 4 — vérification : `AdrIndexCoherenceTest`, `AdrBriefingBudgetTest`

## 3. Le cas d'usage (`morpheus-application`)

- [ ] 3.1 Ajouter à `ProjectSnapshotImportService#publishFull` l'étape facultative d'avant activation — exigence : `composed-snapshot-publication` › Un snapshot composé n'est jamais ACTIVE sans son état de composition ; vérification : `ProjectSnapshotImportServiceFailureOrderingTest` complété, étape en échec, candidat `FAILED`, `ACTIVE` précédent
- [ ] 3.2 Extraire de `ProjectContentIngestion` le jugement d'une lecture publiable, sans changer son résultat — exigence : `composed-snapshot-publication` › Une composition ne publie que des lectures complètes ; vérification : tests existants de l'ingestion verts sans édition
- [ ] 3.3 Écrire `ProjectCompositionSynchronization` dans le paquet `sync` : sonde, scan de l'union, plan, lectures jugées, publication, clôture — exigence : `composed-snapshot-publication` › Une publication composée est exécutée par un seul cas d'usage applicatif ; vérification : `ProjectCompositionSynchronizationTest` (à écrire) : nominal, scan incomplet, source rejetée, écriture d'état refusée, clôture manquée, conflit d'état
- [ ] 3.4 Vérifier l'absence de cycle de paquets — vérification : test d'`application-package-cycles`

## 4. Le refus

- [ ] 4.1 Écrire `ComposedSnapshotGuard` et l'appeler avant le scan et avant l'activation dans `ProjectSynchronization` ; vérifier ses constructeurs dans `morpheus-cli`, `morpheus-mcp`, `morpheus-api` et leurs tests — exigence : `project-synchronization` › Une synchronisation simple ne remplace pas une composition sans demande explicite ; vérification : `ProjectSynchronizationTest` complété : aucun appel d'écriture au refus, composition du seul provider du projet acceptée, composition concurrente gardée
- [ ] 4.2 Brancher les trois surfaces et l'option `sync --replace-composition`, aide embarquée comprise — exigence : `project-synchronization` › Une synchronisation simple ne remplace pas une composition sans demande explicite ; vérification : 1.1 vert ; `CliCommandTranscriptTest` ; message HTTP sans chemin
- [ ] 4.3 Mettre à jour la description de `sync_project` et les instructions du serveur MCP — vérification : `McpToolTranscriptTest`, relecture : un agent sait qui lance `composition sync`
- [ ] 4.4 Faire appeler le cas d'usage par `MorpheusCompositionCli` et retirer son enchaînement — exigence : `composed-snapshot-publication` › Une publication composée est exécutée par un seul cas d'usage applicatif ; vérification : 1.2 vert ; `MorpheusCompositionCliTest` vert, ses assertions existantes non éditées

## 5. La règle et les contrats

- [ ] 5.1 Étendre `SynchronizationHasOneUseCaseArchitectureTest` à `ProjectSnapshotImportService` et `ObservedProjectSnapshotPublisher` — exigence : `composed-snapshot-publication` › Une publication composée est exécutée par un seul cas d'usage applicatif ; vérification : violation plantée vue rouge puis retirée, ensemble examiné non vide, `MorpheusCompositionCli` parmi les classes qui synchronisent
- [ ] 5.2 Mettre à jour ensemble les notes `project.sync` et `composition.sync` du manifeste et la description de la route dans l'OpenAPI — vérification : `PublicSurfaceManifestCoversEveryServedCliCommandTest`, `PublicHttpRouteConvergenceTest`

## 6. Documentation

- [ ] 6.1 Créer et indexer la page durable `composed-snapshot-publication`, y reporter composants, séquence et paquets — vérification : `RepositoryDocumentationCoherenceTest`
- [ ] 6.2 Mettre à jour `docs/developer/specifications/project-synchronization.md` (activité, cas d'utilisation), `mcp-project-bootstrap.md`, arc42 §6.1, `docs/user/CLI.md`, `QUICKSTART.md`, `MCP_CLIENTS.md` et le guide de mise à niveau (deux ruptures) — vérification : diagrammes rendus, relecture contre 4.2

## 7. Vérification d'ensemble

- [ ] 7.1 Lancer `openspec validate publish-a-composed-snapshot-through-an-application-use-case --strict` — vérification : aucun avertissement
- [ ] 7.2 Compléter la matrice de traçabilité des deux pages durables et vérifier la destination de chaque vue — vérification : relecture
- [ ] 7.3 Lancer `./mvnw clean verify` sous Windows — vérification : arbre, date, décomptes de tests, sautés compris
- [ ] 7.4 Lancer `./mvnw clean verify` sous Linux — vérification : idem
- [ ] 7.5 Lancer `archgate check` dans un clone LF — vérification : nombre de règles et résultat

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite, après `give-the-archive-its-own-ingestion-budget`.
- Après l'archivage, relire les deux specs principales et leurs pages durables.
