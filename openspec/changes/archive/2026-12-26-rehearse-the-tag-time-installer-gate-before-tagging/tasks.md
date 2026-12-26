# Tâches : répéter avant le tag le gate d'installeur que le tag exécute

## 1. Relevés

- [x] 1.1 Vérifier que les faits de `design.md` sur `-BaseRef` et sur le `shell` disent encore vrai — vérification : scripts et `release.yml` relus — preuve : `-BaseRef` vaut `origin/main` par défaut et sert à `git diff --check` dans `validate-m27.ps1` ; `release.yml` : `shell: powershell` ; écart sur `r3` consigné dans `design.md`
- [x] 1.2 Relire la réponse du mainteneur sur la fréquence — vérification : `design.md`, Questions ouvertes — preuve : `design.md`, Questions ouvertes : chaque nuit et sur `workflow_dispatch`

## 2. Contrat puis workflow

- [x] 2.1 Écrire le test de contrat qui compare l'invocation du gate dans `release.yml` et dans la répétition, avec l'assertion positive que chacune est trouvée — exigence : `release-gate-rehearsal` › L'invocation du gate ne diverge pas entre la répétition et la release ; vérification : test à écrire dans `morpheus-architecture-tests` (même nature que `ReleaseQualificationContractTest`), rouge avant 2.2 ; violation plantée vue en échec puis retirée — preuve : `ReleaseGateRehearsalContractTest`, 5 méthodes rouges sur 6 avant 2.2 ; plantés dans les fichiers réels, refusés, puis retirés : `-SkipInstaller` dans `release.yml`, `pwsh` et `continue-on-error` dans `nightly.yml`, un relevé 1.2.5 sans répétition ; les autres violations sont plantées par le test lui-même
- [x] 2.2 Ajouter l'étape du gate au job `release-rehearsal` de `nightly.yml`, relevé téléversé ; corriger le commentaire de `release.yml` — exigence : `release-gate-rehearsal` › La répétition de release exécute le gate d'installeur du tag ; vérification : 2.1 passe ; gates de `workflow-job-time-limit` et de `gate-reachability` verts — preuve : contrat vert ; groupe `coherence` vert, 299 tests, dont `GateReachabilityArchitectureTest` (étendu à la chaîne du gate, `git push` planté dans `validate-r2.ps1` et refusé) et la règle des limites de durée ; limites portées à 150 minutes (répétition) et 90 (`windows-release`)
- [x] 2.3 Exécuter sur ce poste, sous Windows PowerShell 5.1, la commande de l'étape ajoutée avec `-SkipInstaller` en plus, sur le commit du changement : `verify-windows-setup-lifecycle.ps1` refuse un poste où MORPHEUS est installé. Est prouvé ici : lecture de la version, `-BaseRef origin/main`, réacteur, moteur de mise à jour, portable. Ne l'est pas : construction et exercice des deux installeurs, constatés après la fusion par la répétition — vérification : relevé vert lu dans `validation-output/m28/`, avec `installer=False` — preuve : 2026-12-26, `1a8e64dd3`, arbre propre : `M28 VALIDATION PASS`, `baseRef=origin/main`, `version=1.2.4`, `portable=True`, `installer=False`, 20 minutes ; `git status` vide après le gate, ce qu'exige `validate-m20.ps1` qui le suit
- [x] 2.4 Écrire l'ordre « répétition puis tag » dans `RELEASE_QUALIFICATION.md`, créer la page durable et y reporter les deux vues, mettre à jour `BUILD_AND_TEST.md` — exigence : `release-gate-rehearsal` › Un tag de release suit une répétition verte du même commit ; vérification : `RepositoryDocumentationCoherenceTest` vert — preuve : `RepositoryDocumentationCoherenceTest` vert dans le groupe `coherence`

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate rehearse-the-tag-time-installer-gate-before-tagging --strict` — vérification : aucun avertissement — preuve : valide, aucun avertissement
- [x] 3.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve ou est marquée manuelle — preuve : matrice de `release-gate-rehearsal.md` ; l'exécution sur un runner et le prochain relevé sont manuels
- [x] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes — preuve : 2026-12-26, `1a8e64dd3`, arbre propre, Windows, lancé par le gate de 2.3 : BUILD SUCCESS, 6028 tests, 0 échec, 0 erreur, 22 sautés, 1299 d'architecture ; seul ce fichier change ensuite
- [x] 3.4 Lancer `archgate check` — vérification : verdict consigné — preuve : clone LF de `1a8e64dd3` : `pass: true`, 11 sur 11, 0 avertissement
- [x] 3.5 Lancer les tests des scripts (`scripts/tests/`) sur Linux — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; verts — preuve : clone LF de `1a8e64dd3` dans WSL Ubuntu, retiré ensuite : 381 tests, OK, 25 sautés
- [x] 3.6 Lancer les tests des scripts sur Windows — vérification : verts — preuve : `1a8e64dd3` : 681 tests, OK, 1 sauté

## Workflow follow-up

- Après la fusion : lancer la répétition par `workflow_dispatch`, constater le gate complet (`installer=True`, `smokeSetupMcpSelected=True`) et la durée du job, puis remplacer l'estimation écrite au-dessus des deux limites.
- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
