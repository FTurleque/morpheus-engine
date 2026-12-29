# Tâches : relancer une fois une lane nocturne tombée sur une panne d'infrastructure

## Précisions de réalisation

- `nightly-retry.yml` emploie `checkout` épinglé, sans `setup-java` : adapter la liste de `D2RepositoryHardeningArchitectureTest` à ce cas sans l'affaiblir pour les autres.
- `macos-smoke` lit le cache sans l'écrire.
- Lire tôt les journaux des exécutions citées en 2.1 : GitHub les efface.
- Suppression du cache Linux incomplet et relances réelles : vérifications d'après fusion.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. L'archive Maven partagée

- [x] 1.1 Étendre `MavenArtifactIntegrityContractTest` : table des écrivains par système, tout autre job avec `cache: maven` en lecture seule, violations plantées (lecteur devenu écrivain, deux écrivains) — exigence : `maven-artifact-integrity` › Seul un job qui résout tout le réacteur écrit l'archive Maven partagée ; vérification : rouge sur les workflows actuels, chaque job nommé
- [x] 1.2 Ajouter `cache-read-only: true` aux jobs lecteurs de `ci.yml`, `codeql.yml`, `security.yml` et `nightly.yml` — vérification : 1.1 vert

## 2. Le classement

- [x] 2.1 Écrire `scripts/tests/test_classify_nightly_failure.py` avec des extraits courts et neutres des exécutions du relevé : 429 du dépôt, runner perdu, test en échec, 429 rendu par le produit, `HttpConnectTimeoutException`, budget M19, limite de temps, journal illisible, exécution mêlée, tentative 2, job macOS en échec — exigences : `nightly-infrastructure-retry` › Un verdict ou une cause inconnue n'est jamais relancé, Une panne d'infrastructure est reconnue à une signature observée ; vérification : rouge avant 2.2
- [x] 2.2 Écrire `scripts/classify-nightly-failure.py`, chaque signature portant son exécution de preuve — vérification : 2.1 vert ; `test_script_inventory.py` vert avec le script lancé et testé
  - Preuve : le 2026-12-28, le script appliqué aux journaux des 40 premières tentatives en échec du relevé rend 16 reprises, 26 refus 429, 8 runners perdus, 33 verdicts et 1 cause inconnue, les décomptes de `design.md` ; tous ces journaux étaient encore lisibles.

## 3. Le workflow de reprise

- [x] 3.1 Écrire `NightlyRetryWorkflowContractTest` : déclencheur, condition sur la conclusion et la tentative, permissions exactes, aucun secret, aucun code du commit jugé, aucune expression de journal dans un `run:`, une seule demande de relance ; chaque violation plantée — exigences : `nightly-infrastructure-retry` › Une nocturne tombée sur la seule infrastructure est relancée une fois, La décision de reprise est publiée et ne peut rien publier d'autre ; vérification : rouge avant 3.2
- [x] 3.2 Créer `.github/workflows/nightly-retry.yml` : actions épinglées par SHA, `timeout-minutes`, groupe par `workflow_run.id`, résumé — vérification : 3.1 vert ; `AuditHardeningWorkflowContractTest` vert
- [x] 3.3 Ajouter le workflow à la liste de `D2RepositoryHardeningArchitectureTest#activeWorkflowsUsePinnedNode24GenerationActions` et aux pages qui énumèrent les workflows — vérification : la suite d'architecture est verte
- [x] 3.4 Faire extraire `github.sha` par les checkouts de `nightly.yml` et tenir ce choix dans `NightlyRetryWorkflowContractTest`, violations plantées — exigence : `nightly-infrastructure-retry` › Une nocturne tombée sur la seule infrastructure est relancée une fois ; vérification : le contrat échoue sur les sept checkouts en `github.ref`, puis passe ; chaque script de la lane accepte une tête détachée

## 4. Documentation durable

- [x] 4.1 Créer et indexer `docs/developer/specifications/nightly-infrastructure-retry.md` avec la vue d'activité, le tableau des causes et la traçabilité — vérification : `RepositoryDocumentationCoherenceTest` ; le rendu des diagrammes est la tâche 4.4
- [x] 4.2 Reporter la vue de composants et l'exigence dans `docs/developer/specifications/maven-artifact-integrity.md` — vérification : la même ; le rendu est la tâche 4.4
- [x] 4.3 Mettre à jour `BUILD_AND_TEST.md`, `RELEASE_QUALIFICATION.md` (une tentative suivante ne vaut que si chaque échec précédent était une panne d'infrastructure, le relevé nomme la tentative et la cause ; une panne non reconnue se relance à la main), `ROADMAP.md` et `.claude/rules/build.md` — vérification : relecture, `AiConfigurationLoadingTest`
- [x] 4.4 Rendre les trois vues ajoutées aux deux pages durables — vérification : rendu Mermaid sans erreur, par la campagne : le poste de réalisation n'a pas de moteur
  - Preuve : le 2026-12-28, rendu sans erreur dans Mermaid Chart, vue de composants de `design.md` comprise.
- [x] 4.5 Rendre les deux vues d'activité reprises après la relecture (page durable et `design.md`) — vérification : rendu Mermaid sans erreur, par la campagne
  - Preuve : le 2026-12-29, les deux vues rendues sans erreur dans Mermaid Chart.

## 5. Vérification d'ensemble

- [x] 5.1 `openspec validate retry-a-nightly-lane-that-failed-on-infrastructure --strict` — vérification : aucun avertissement
- [x] 5.2 Relire la matrice de traçabilité des deux pages durables — vérification : chaque scénario a sa preuve ou sa limite
- [x] 5.3 `python -m unittest discover -s scripts/tests` — vérification : vert
  - Preuve : le 2026-12-28, Windows, `python -B -m unittest discover -s scripts/tests`, 705 tests, 0 échec, 1 sauté.
- [x] 5.6 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
  - Preuve : le 2026-12-28, arbre de ce changement sur `1ec85cced`, Windows, `BUILD SUCCESS`, 6 254 exécutions, 0 échec, 23 sautées, dont 1 344 dans `morpheus-architecture-tests`, aucune sautée. Commande : celle de `docs/project/fury.md` pour tous les modules, qui écarte `CoverageQualityGateTest` et `ProviderPluginPlatformContractTest`, prouvés par `clean verify` seulement.

## Workflow follow-up

- Justifier dans la pull request la permission `actions: write` et les tests d'architecture modifiés.
- Archiver le changement après la revue, sur demande explicite.
