# Tâches : ordonner les résultats d'une recherche d'exigences par pertinence

## 1. Mesure de départ

- [x] 1.1 Rejouer les budgets M19 de la recherche (première page et page profonde) et consigner — vérification : `scripts/validate.cmd m19`, relevé daté
  - Preuve : 25 décembre 2026, code inchangé depuis `0073e171` : validateurs 249, 361 et 222 ms (Windows), 290, 327 et 300 ms (Linux) ; gate seul rejoué trois fois à `feca943a`, relevé dans `docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md`.

## 2. Rang

- [x] 2.1 Écrire les tests du rang dans `RequirementPageCriteria` et le test de contrat de store (titre avant énoncé, termes répartis, égalité de rang, sans terme) — exigence : `requirement-page-reads` › Une recherche avec termes ordonne ses résultats par rang de pertinence ; vérification : tests à écrire, exécutés sur `store-memory` et `store-sqlite`, rouges avant 2.2
  - Preuve : `RequirementSearchRelevanceContractTest`, cinq tests sur les deux stores, trois échecs avant 2.2 (les deux autres décrivent ce qui ne change pas) ; rang : `RequirementPagePortTest`, écrit contre `#rank`, qui n'existait pas.
- [x] 2.2 Définir le rang, ajouter la valeur d'ordre, la demander dans `RequirementQueryService`, l'appliquer dans les deux stores — vérification : 2.1 passe ; le scénario existant « The pages of a read partition its matches » reste vert
  - Preuve : 2.1 vert ; `RequirementPagePersistenceParityTest`, qui porte « The pages of a read partition its matches », vert sur les trois ordres ; `SqliteQueryPlanGuardTest` tient le tri unique des rangs, vu en échec sur un second tri planté.
- [x] 2.3 Rejouer les budgets M19 — vérification : mesures consignées à côté de 1.1, dans les budgets ; sinon réduire le coût, sans relever un budget
  - Preuve : gate seul, trois exécutions : au plus 208 ms (première page), 304 (dernière), 314 (dernière d'un terme des scénarios), 224 (sans résultat) ; borne 1,000 ms inchangée ; relevé à côté de 1.1.
- [x] 2.4 Ajuster les descriptions (outil MCP, OpenAPI, `docs/user/CLI.md`, `QUERY_PLATFORM.md`), écrire la note de version, reporter les deux vues dans la page durable — vérification : gates de convergence et `RepositoryDocumentationCoherenceTest` verts
  - Preuve : descriptions et pages écrites, deux vues reportées et rendues, `RepositoryDocumentationCoherenceTest` et gates de convergence verts. Aucune note de version : le POM porte 1.2.4, déjà publiée ; la rupture d'ordre est écrite dans `design.md` (Compatibilité) et dans le commit `328a7ce7`, à reprendre à l'ouverture de la prochaine version.

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate order-requirement-search-results-by-relevance --strict` — vérification : aucun avertissement
  - Preuve : valide, sans avertissement.
- [x] 3.2 Compléter la matrice de traçabilité — vérification : l'exigence a sa preuve
  - Preuve : lignes R12 de la page durable.
- [x] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
  - Preuve : 25 décembre 2026, `d3c995e1`, arbre propre, étape des validateurs M19 : 6037 tests, 0 échec, 0 erreur sous Windows (22 ignorés) et sous Linux (8 ignorés).
- [x] 3.4 Lancer `archgate check` — vérification : verdict consigné
  - Preuve : 25 décembre 2026, clone LF à `d3c995e1` : 40 règles sur 40.
- [x] 3.5 Lancer `scripts/validate.cmd m19` (Windows) — vérification : relevé lu
  - Preuve : 25 décembre 2026, `d3c995e1` : PASS (`scripts/validate-m19.ps1`, que `validate.cmd` appelle).
- [x] 3.6 Lancer `bash scripts/validate-m19.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu
  - Preuve : 26 décembre 2026, `b5d10a89`, version 1.2.4 : PASS, 6037 tests, 0 échec, 8 ignorés ; recherche d'exigences 159, 223, 150 et 134 ms. Un premier passage, à `d3c995e1`, a échoué sur une autre lecture, `quality_report_p95_ms` : 1000 ms pour une borne de 1,000 ms, contre 458 ms au second.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
