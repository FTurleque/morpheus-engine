# Tâches : servir le rapport qualité et l'analyse d'un changement aux clients MCP

## 1. Préalables

- [ ] 1.1 Vérifier que `let-an-mcp-client-list-projects-and-synchronize-one` est livré — vérification : le serveur MCP reçoit le catalogue de providers
- [ ] 1.2 Écrire le test qui compare les liaisons d'identité avant et après `analyze-change` sur un changement qui ajoute une exigence — vérification : test à écrire dans `morpheus-cli`, rouge avant 2.2

## 2. Un assembleur par lecture

- [ ] 2.1 Écrire la fabrique du rapport et la faire appeler par `MorpheusQualityCli`, `MorpheusDiagnosticsApiService` et `PolicyRuntimeServices` — exigence : `mcp-quality-and-analysis` › Le rapport qualité et l'analyse ont chacun un seul assembleur ; vérification : transcriptions CLI et tests d'API et de policy verts sans édition
- [ ] 2.2 Écrire le résolveur en lecture seule (D5), le cas d'usage d'analyse et ses tests, le faire appeler par `MorpheusChangeCli#analyzeChange` — vérification : tests à écrire dans `morpheus-application` ; 1.2 passe ; transcriptions `analyze-change-*` inchangées
- [ ] 2.3 Ajouter la règle ArchUnit avec ses deux violations plantées, vues en échec puis retirées — vérification : test à écrire dans `morpheus-architecture-tests`

## 3. Les deux outils

- [ ] 3.1 Écrire les tests de `get_quality_report` et `analyze_change` — exigences : les deux premières de `mcp-quality-and-analysis` ; vérification : tests à écrire dans `morpheus-mcp`, rouges avant 3.2
- [ ] 3.2 Servir les deux outils, renseigner les lignes `quality.report` et `change.analysis` du manifeste et clarifier la note de `quality.report` — vérification : 3.1 passe ; `PublicSurfaceManifestCoversEveryServedToolTest` vert
- [ ] 3.3 Créer la page durable, y reporter les deux vues ; mettre à jour `docs/developer/MCP.md` et `CHANGE_ANALYSIS.md` — vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate serve-the-quality-report-and-change-analysis-to-mcp-clients --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 4.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 4.5 Lancer `scripts/validate.cmd m28` (Windows) — vérification : relevé lu
- [ ] 4.6 Lancer `bash scripts/validate-m28.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
