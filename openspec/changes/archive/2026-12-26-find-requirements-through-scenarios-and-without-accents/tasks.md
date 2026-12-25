# Tâches : trouver une exigence par ses scénarios et sans tenir compte des accents

## 1. Relevés préalables

- [x] 1.1 Vérifier qu'ADR-0192 est accepté et que la rubrique Persistance de `design.md` dit encore vrai (clé de `snapshot_scenarios`, absence d'index) — vérification : migrations relues, `AdrIndexCoherenceTest` vert
  - Preuve : 25 décembre 2026 : ADR-0192 accepté, clé `(snapshot_id, scenario_id)` (V007), aucun index sur l'exigence (V022), aucune migration ajoutée.
- [x] 1.2 Rejouer le budget M19 de la page profonde et consigner la mesure de départ — exigence : `requirement-page-reads` › The cost of a deep page SHALL be held by a performance budget that runs ; vérification : `scripts/validate.cmd m19`, relevé daté
  - Preuve : 25 décembre 2026, `206299c3`, Windows : 104 ; 65 ; 101 ms (première page), 201 ; 124 ; 133 (dernière), 133 ; 131 ; 220 (sans résultat), par `M19QueryPerformanceGate` seul ; `validate-m19.ps1` y échouait au réacteur, sur la citation d'ADR-0137 (archivé), alors non marquée.

## 2. Repli des diacritiques

- [x] 2.1 Écrire les tests de `RequirementPageCriteria#normalize` et de `RequirementSearchQuery` (requête sans accent, requête accentuée, deux termes confondus par le repli) — exigence : `requirement-page-reads` › Un terme correspond sans tenir compte des signes diacritiques ; vérification : tests à écrire dans `morpheus-application`, rouges avant 2.2
  - Preuve : `RequirementPagePortTest` et `RequirementQueryServiceTest`, quatre échecs avant 2.2.
- [x] 2.2 Replier les diacritiques dans `RequirementPageCriteria#normalize` — vérification : 2.1 passe ; le scénario existant « An accented upper-case term » reste vert sur les deux stores
  - Preuve : `RequirementPageCriteria#normalize` et `DiacriticFolding`, comparé à sa définition sur tous les points de code.
- [x] 2.3 Lister les appelants de `normalize` par une recherche et vérifier qu'aucun n'en attend l'ancien résultat — vérification : liste écrite ci-dessous et reprise dans la PR
  - Preuve : recherche du 25 décembre 2026 : constructeur de `RequirementSearchQuery`, constructeur et `corpus` de `RequirementPageCriteria`,
    `RequirementPagePersistenceParityTest`. Aucun n'attend l'ancien résultat.

## 3. Scénarios dans le corpus

- [x] 3.1 Écrire le test de contrat de store (terme seulement dans un scénario, deux termes répartis, scénario sans exigence, scénario d'un autre snapshot), exécuté sur `store-memory` et `store-sqlite` — exigence : `requirement-page-reads` › Le corpus de recherche d'une exigence inclut ses scénarios ; vérification : test à écrire, rouge avant 3.2 et 3.3
  - Preuve : `RequirementScenarioSearchContractTest`, sept tests sur les deux stores, quatre échecs et une erreur avant 3.2 et 3.3.
- [x] 3.2 Élargir `RequirementPageCriteria#corpus` et `#matches` aux textes de scénarios, puis `morpheus-store-memory` — vérification : 3.1 passe sur le store mémoire
  - Preuve : 3.1 vert sur le store mémoire.
- [x] 3.3 Élargir la fonction SQL et la lecture de `SqliteVersionedRequirementStore` — vérification : 3.1 passe sur SQLite ; les gates de `sqlite-read-shaping` et `sqlite-index-coverage` restent verts
  - Preuve : 3.1 vert sur SQLite ; `SqliteQueryPlanGuardTest` et `SqliteRequirementPageTest` verts.
- [x] 3.4 Étendre le test du scénario « A percent sign is a percent sign » à un `%` présent dans un seul scénario — exigence : `requirement-page-reads` › Moving the page SHALL NOT change what a paged read returns ; vérification : test nommé vert
  - Preuve : `RequirementPageReadsCharacterisationTest` vert, `%` dans un seul scénario.
- [x] 3.5 Rejouer le budget M19 sur la fixture enrichie de scénarios — vérification : mesure consignée à côté de 1.2, dans le budget ; sinon réduire le coût de lecture, sans relever le budget
  - Preuve : 30,000 scénarios ; 25 décembre 2026, `0073e171` : 249, 361 et 222 ms sous Windows, 290, 327 et 300 ms sous Linux, borne 1,000 ms ; relevé dans `docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md`.
- [x] 3.6 Ajuster la description de `find_requirements`, celle du paramètre `query` dans OpenAPI, `docs/user/CLI.md` et `docs/developer/QUERY_PLATFORM.md` — vérification : gates de convergence verts sans changement de schéma
  - Preuve : réacteur complet vert, aucun schéma modifié.
- [x] 3.7 Reporter les quatre vues dessinées dans `docs/developer/specifications/requirement-page-reads.md` — vérification : diagrammes rendus, `RepositoryDocumentationCoherenceTest` vert
  - Preuve : sept diagrammes rendus, `RepositoryDocumentationCoherenceTest` vert.

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate find-requirements-through-scenarios-and-without-accents --strict` — vérification : aucun avertissement
  - Preuve : valide, sans avertissement.
- [x] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque exigence a sa preuve
  - Preuve : lignes R10 et R11 de la page durable.
- [x] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests
  - Preuve : 25 décembre 2026, `0073e171`, arbre propre, étape du validateur M19 : 6029 tests, 0 échec, 0 erreur sous Windows (22 ignorés) et sous Linux (8 ignorés).
- [x] 4.4 Lancer `archgate check` — vérification : verdict consigné
  - Preuve : 25 décembre 2026, clone LF à `0073e171` : 14 règles sur 14.
- [x] 4.5 Lancer `scripts/validate.cmd m19` (Windows) — vérification : relevé lu
  - Preuve : 25 décembre 2026, `0073e171` : PASS (`scripts/validate-m19.ps1`, que `validate.cmd` appelle).
- [x] 4.6 Lancer `bash scripts/validate-m19.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu
  - Preuve : 25 décembre 2026, `0073e171` : PASS, clone WSL retiré.
- [x] 4.7 Rejouer sur le dépôt MORPHEUS `requirements find --query loopback` et `--query specification` — vérification : résultats non vides, consignés
  - Preuve : 25 décembre 2026, même base SQLite jetable, avant puis après : `loopback` 0 puis 1, `specification` 8 puis 15, `Spécification` 0 puis 15.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
