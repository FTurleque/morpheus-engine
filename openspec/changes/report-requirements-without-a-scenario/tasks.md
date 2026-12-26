# Tâches : signaler les exigences sans scénario dans le rapport qualité

## 1. Relevés

- [ ] 1.1 Vérifier que les faits de `design.md` D3 disent encore vrai (aucun store ne garde le rapport de catégories, le provider Markdown lit les scénarios) — vérification : sources relues

## 2. Le service et le rapport

- [ ] 2.1 Écrire les tests du service (une exigence sans scénario parmi trois, toutes couvertes, scénario d'un autre snapshot, aucune exigence, aucun scénario observé) — exigences : `requirement-scenario-coverage` › Une exigence courante sans scénario est un constat du rapport qualité ; La couverture par les scénarios est mesurée ou dite non mesurée ; vérification : tests à écrire dans `morpheus-application`, rouges avant 2.2
- [ ] 2.2 Écrire le service, ajouter `REQUIREMENT_WITHOUT_SCENARIO` et le champ de métrique, le composer dans `QualityReportService` — vérification : 2.1 passe ; recherche sur le constructeur de `QualityReportService` et de `QualityReportMetrics`, tests compris
- [ ] 2.3 Écrire le test « scénarios présents, aucun critère » — exigence : `requirement-scenario-coverage` › Un scénario n'est jamais compté comme critère d'acceptation ; vérification : test à écrire, vert
- [ ] 2.4 Étendre `QualityReportReadCostTest` à la lecture des scénarios — vérification : une lecture, pas une par exigence

## 3. Surfaces

- [ ] 3.1 Rendre le champ et le constat par `quality` (texte et JSON) et par la route de diagnostics ; compléter OpenAPI — vérification : tests de `MorpheusCliTest` et d'API à écrire ; gates de convergence verts ; transcription CLI mise à jour et justifiée
- [ ] 3.2 Créer la page durable, y reporter les deux vues dessinées ; mettre à jour `docs/user/CLI.md` et les notes de version — vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate report-requirements-without-a-scenario --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 4.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 4.5 Lancer `scripts/validate.cmd m19` (Windows) — vérification : relevé lu
- [ ] 4.6 Lancer `bash scripts/validate-m19.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
