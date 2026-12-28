# Tâches : relancer une fois une lane nocturne tombée sur une panne d'infrastructure

## 1. L'archive Maven partagée

- [ ] 1.1 Étendre `MavenArtifactIntegrityContractTest` : table des écrivains par système, tout autre job avec `cache: maven` en lecture seule, violations plantées (lecteur devenu écrivain, deux écrivains) — exigence : `maven-artifact-integrity` › Seul un job qui résout tout le réacteur écrit l'archive Maven partagée ; vérification : rouge sur les workflows actuels, chaque job nommé
- [ ] 1.2 Ajouter `cache-read-only: true` aux jobs lecteurs de `ci.yml`, `codeql.yml`, `security.yml` et `nightly.yml` — vérification : 1.1 vert
- [ ] 1.3 Mainteneur, après la fusion : supprimer l'archive Linux incomplète de la clé courante (`gh cache list`, puis `gh cache delete`) — vérification : `verify` écrit la nouvelle, visible dans son journal
- [ ] 1.4 Lire la nocturne qui suit — vérification : les jobs Linux restaurent l'archive et ne téléchargent plus `maven-enforcer-plugin`

## 2. Le classement

- [ ] 2.1 Écrire `scripts/tests/test_classify_nightly_failure.py` avec des extraits courts et neutres des exécutions du relevé : 429 du dépôt, runner perdu, test en échec, 429 rendu par le produit, `HttpConnectTimeoutException`, budget M19, limite de temps, journal illisible, exécution mêlée, tentative 2, job macOS en échec — exigences : `nightly-infrastructure-retry` › Un verdict ou une cause inconnue n'est jamais relancé, Une panne d'infrastructure est reconnue à une signature observée ; vérification : rouge avant 2.2
- [ ] 2.2 Écrire `scripts/classify-nightly-failure.py`, chaque signature portant son exécution de preuve — vérification : 2.1 vert ; `test_script_inventory.py` vert avec le script lancé et testé

## 3. Le workflow de reprise

- [ ] 3.1 Écrire `NightlyRetryWorkflowContractTest` : déclencheur, condition sur la conclusion et la tentative, permissions exactes, aucun secret, aucun code du commit jugé, aucune expression de journal dans un `run:`, une seule demande de relance ; chaque violation plantée — exigences : `nightly-infrastructure-retry` › Une nocturne tombée sur la seule infrastructure est relancée une fois, La décision de reprise est publiée et ne peut rien publier d'autre ; vérification : rouge avant 3.2
- [ ] 3.2 Créer `.github/workflows/nightly-retry.yml` : actions épinglées par SHA, `timeout-minutes`, groupe par `workflow_run.id`, résumé — vérification : 3.1 vert ; `AuditHardeningWorkflowContractTest` vert
- [ ] 3.3 Ajouter le workflow à la liste de `D2RepositoryHardeningArchitectureTest#activeWorkflowsUsePinnedNode24GenerationActions` et aux pages qui énumèrent les workflows — vérification : la suite d'architecture est verte
- [ ] 3.4 Mainteneur, après la fusion : prouver la relance sur la première nocturne tombée sur la seule infrastructure — vérification : tentative 2 créée par le workflow, résumé lu ; en cas de refus de droit, le job échoue et le motif est relevé
- [ ] 3.5 Mainteneur : lire la décision sur une nocturne tombée sur un verdict — vérification : aucune tentative 2, raison écrite

## 4. Documentation durable

- [ ] 4.1 Créer et indexer `docs/developer/specifications/nightly-infrastructure-retry.md` avec la vue d'activité, le tableau des causes et la traçabilité — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus
- [ ] 4.2 Reporter la vue de composants et l'exigence dans `docs/developer/specifications/maven-artifact-integrity.md` — vérification : la même
- [ ] 4.3 Mettre à jour `BUILD_AND_TEST.md`, `RELEASE_QUALIFICATION.md` (une répétition verte à la tentative 2 vaut, le relevé nomme la tentative ; une panne non reconnue se relance à la main), `ROADMAP.md` et `.claude/rules/build.md` — vérification : relecture, `AiConfigurationLoadingTest`

## 5. Vérification d'ensemble

- [ ] 5.1 `openspec validate retry-a-nightly-lane-that-failed-on-infrastructure --strict` — vérification : aucun avertissement
- [ ] 5.2 Relire la matrice de traçabilité des deux pages durables — vérification : chaque scénario a sa preuve ou sa limite
- [ ] 5.3 `python -m unittest discover -s scripts/tests` — vérification : vert
- [ ] 5.4 `./mvnw clean verify` — vérification : décomptes relevés
- [ ] 5.5 `archgate check` — vérification : aucun avertissement

## Workflow follow-up

- Justifier dans la pull request la permission `actions: write` et les tests d'architecture modifiés.
- Archiver le changement après la revue, sur demande explicite.
