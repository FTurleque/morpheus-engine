# Tâches : servir le rapport qualité et l'analyse d'un changement aux clients MCP

## 1. Préalables

- [x] 1.1 Vérifier que `let-an-mcp-client-list-projects-and-synchronize-one` est livré — vérification : le serveur MCP reçoit le catalogue de providers
  - Preuve : `MorpheusMcpServer.toolSpecifications` prend le `PublishableProviderCatalog` que `MorpheusMain` lui remet.
- [x] 1.2 Écrire le test qui compare les liaisons d'identité avant et après `analyze-change` sur un changement qui ajoute une exigence — vérification : test à écrire dans `morpheus-cli`, rouge avant 2.2
  - Preuve : `AnalyzeChangeWritesNothingTest`, 2 tests ; le premier vu rouge (des liaisons ajoutées par l'analyse), vert après 2.2. Le second tient les identités de la synchronisation qui suit, vert avant et après.

## 2. Un assembleur par lecture

- [x] 2.1 Écrire la fabrique du rapport et la faire appeler par `MorpheusQualityCli`, `MorpheusDiagnosticsApiService` et `PolicyRuntimeServices` — exigence : `mcp-quality-and-analysis` › Le rapport qualité et l'analyse ont chacun un seul assembleur ; vérification : transcriptions CLI et tests d'API et de policy verts sans édition
  - Preuve : `QualityReportService.fromStores` ; tests de `morpheus-application`, `morpheus-api` et transcriptions verts sans édition. Une assertion textuelle, `DiagnosticsApiServiceArchitectureTest`, nomme la fabrique au lieu du constructeur.
- [x] 2.2 Écrire le résolveur en lecture seule (D5), le cas d'usage d'analyse et ses tests, le faire appeler par `MorpheusChangeCli#analyzeChange` — vérification : tests à écrire dans `morpheus-application` ; 1.2 passe ; transcriptions `analyze-change-*` inchangées
  - Preuve : `ReadOnlyEntityIdentityResolverTest`, `WorkspaceChangeAnalysisTest` ; `CliCommandTranscriptTest` vert, aucune transcription éditée.
- [x] 2.3 Ajouter la règle ArchUnit avec ses deux violations plantées, vues en échec puis retirées — vérification : test à écrire dans `morpheus-architecture-tests`
  - Preuve : `QualityAndAnalysisHaveOneAssemblerArchitectureTest` ; constructions plantées dans `MorpheusQualityCli` et `MorpheusChangeAnalysisMcpTools`, nommées toutes deux par l'échec, puis retirées.

## 3. Les deux outils

- [x] 3.1 Écrire les tests de `get_quality_report` et `analyze_change` — exigences : les deux premières de `mcp-quality-and-analysis` ; vérification : tests à écrire dans `morpheus-mcp`, rouges avant 3.2
  - Preuve : `QualityAndChangeAnalysisMcpToolsTest`, 10 tests, tous rouges avant 3.2 (outil non servi).
- [x] 3.2 Servir les deux outils, renseigner les lignes `quality.report` et `change.analysis` du manifeste et clarifier la note de `quality.report` — vérification : 3.1 passe ; `PublicSurfaceManifestCoversEveryServedToolTest` vert
  - Preuve : 254 tests MCP et le test du manifeste verts ; `QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest` compare les deux surfaces sur une base.
- [x] 3.3 Créer la page durable, y reporter les deux vues ; mettre à jour `docs/developer/MCP.md` et `CHANGE_ANALYSIS.md` — vérification : `RepositoryDocumentationCoherenceTest` vert
  - Preuve : test vert ; diagrammes des pages touchées rendus par `mmdc` sans erreur.

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate serve-the-quality-report-and-change-analysis-to-mcp-clients --strict` — vérification : aucun avertissement
  - Preuve : « is valid », aucun avertissement (2026-12-26).
- [x] 4.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve
  - Preuve : section « Traçabilité » de `docs/developer/specifications/mcp-quality-and-analysis.md`.
- [x] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes — preuve : 2026-12-26, arbre propre sur `e06088f73`, lancé par le validateur M28 : 6230 tests sous Windows et 6230 sous Linux, 0 échec, 22 sautés sous Windows, 1344 d'architecture
- [x] 4.4 Lancer `archgate check` — vérification : verdict consigné
  - Preuve : 40 règles sur 40, aucune erreur (2026-12-26, clone en fins de ligne LF de `1a9678e2a`).
- [x] 4.5 Lancer `scripts/validate.cmd m28` (Windows) — vérification : relevé lu — preuve : 2026-12-26 sur `e06088f73` : `M28 VALIDATION PASS`, `installer=False`
- [x] 4.6 Lancer `bash scripts/validate-m28.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu — preuve : 2026-12-26 sur `e06088f73` : `M28 VALIDATION PASS`, clone LF dans WSL, retiré ensuite

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
