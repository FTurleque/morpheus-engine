# Tâches : signaler les exigences sans scénario dans le rapport qualité

## 1. Relevés

- [x] 1.1 Vérifier que les faits de `design.md` D3 disent encore vrai (aucun store ne garde le rapport de catégories, le provider Markdown lit les scénarios) — vérification : sources relues le 26/12/2026 (`ReadCategoryReport` absent des deux stores ; `StructuredMarkdownSpecificationContentReader#addScenario`)

## 2. Le service et le rapport

- [x] 2.1 Écrire les tests du service (une exigence sans scénario parmi trois, toutes couvertes, scénario d'un autre snapshot, aucune exigence, aucun scénario observé) — exigences : `requirement-scenario-coverage` › Une exigence courante sans scénario est un constat du rapport qualité ; La couverture par les scénarios est mesurée ou dite non mesurée ; vérification : `ScenarioQualityServiceTest`, 7 échecs sur 11 devant un service qui n'observe rien (les 4 autres cas n'attendent ni constat ni mesure)
- [x] 2.2 Écrire le service, ajouter `REQUIREMENT_WITHOUT_SCENARIO` et le champ de métrique, le composer dans `QualityReportService` — vérification : 2.1 passe, 11 sur 11 ; le constructeur de `QualityReportService` ne change pas, celui de `QualityReportMetrics` est suivi dans `QualityReportSnapshotCoherenceTest`
- [x] 2.3 Écrire le test « scénarios présents, aucun critère » — exigence : `requirement-scenario-coverage` › Un scénario n'est jamais compté comme critère d'acceptation ; vérification : `ScenarioQualityServiceTest#scenariosLeaveTheAcceptanceCoverageWithoutCriteria`, vert
- [x] 2.4 Étendre `QualityReportReadCostTest` à la lecture des scénarios — vérification : `#theScenarioCoverageOfManyRequirementsAddsNoRead`, une lecture du contenu pour vingt exigences

## 3. Surfaces

- [x] 3.1 Rendre le champ et le constat par `quality` (texte et JSON) et par la route de diagnostics ; compléter OpenAPI — vérification : `MorpheusCliTest`, `MorpheusApiProjectSyncIntegrationTest`, `QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest` et `PublicHttpRouteConvergenceTest` verts ; les deux transcriptions `quality-*` gagnent les seuls champs de cette couverture
- [x] 3.2 Créer la page durable, y reporter les deux vues dessinées ; mettre à jour `docs/user/CLI.md` et les notes de version — vérification : `RepositoryDocumentationCoherenceTest` vert, vues rendues ; aucune note de version n'est ouverte après la 1.2.4, le texte à y reprendre est dans `design.md`, « Compatibilité »

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate report-requirements-without-a-scenario --strict` — vérification : « is valid », aucun avertissement
- [x] 4.2 Compléter la matrice de traçabilité — vérification : chaque scénario a sa preuve nommée dans `design.md` et dans la page durable
- [x] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes — preuve : 2026-12-26, arbre propre sur `e06088f73`, lancé par le validateur M28 : 6230 tests sous Windows et 6230 sous Linux, 0 échec, 22 sautés sous Windows, 1344 d'architecture
- [x] 4.4 Lancer `archgate check` — vérification : `b3904a1c`, clone LF, 14 règles sur 14, aucun avertissement
- [x] 4.5 Lancer `scripts/validate.cmd m19` (Windows) — vérification : `b3904a1c`, 26/12/2026, PASS, 6 179 tests, `quality_report_p95_ms=771` pour 1 000
- [x] 4.6 Lancer `bash scripts/validate-m19.sh` avec la version courante (Linux) — vérification : `b3904a1c`, 26/12/2026, clone LF dans WSL retiré ensuite, PASS, 6 179 tests, `quality_report_p95_ms=538` pour 1 000 ; le script ne prend pas de version

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
