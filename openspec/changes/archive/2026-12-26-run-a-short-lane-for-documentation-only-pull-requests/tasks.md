# Tâches : exécuter une voie courte pour les pull requests de documentation seule

## 1. Relevés et décisions

- [x] 1.1 Relever les chemins de documentation que lisent `validate-m28`, `validate-r2`, `validate-m27` et les scripts qu'ils appellent — vérification : liste écrite dans `design.md` ; ces chemins sont absents de la liste documentaire — preuve : relevé : `design.md`, Contexte ; refait à chaque build par `DocumentationOnlyLaneContractTest#theListAdmitsDocumentationOnly`
- [x] 1.2 Vérifier par la documentation de GitHub Actions ce que `github.event.pull_request.base.sha` donne au job — vérification : fait et source écrits dans `design.md` — preuve : `design.md`, Contexte : documentation GitHub et valeurs lues par l'API sur les PR 720 et 721
- [x] 1.3 Relire les réponses du mainteneur (liste, couverture différentielle) — vérification : `design.md`, Questions ouvertes — preuve : `design.md`, Questions ouvertes ; la liste les applique et retire en plus `docs/architecture/adr/*.rules.ts`

## 2. Liste, classement, workflow

- [x] 2.1 Écrire le test de contrat de la liste (non vide, aucun chemin exécutable) et la liste — exigence : `documentation-only-change-lane` › La liste des chemins documentaires est déclarée une fois et gardée ; vérification : test à écrire dans `morpheus-architecture-tests` ; violation plantée vue en échec puis retirée — preuve : `DocumentationOnlyLaneContractTest` ; `morpheus-cli/**` planté dans le fichier réel : refusé et nommé, puis retiré
- [x] 2.2 Écrire le classement et ses tests (page seule, fichier Java parmi des pages, workflow seul, liste indisponible, événement push) — exigence : `documentation-only-change-lane` › Le classement d'une pull request échoue fermé ; vérification : tests à écrire sous `scripts/tests/`, rouges avant le script — preuve : `test_classify_pull_request_lane.py`, 15 cas, tous rouges avant le script, verts ensuite
- [x] 2.3 Conditionner l'étape M28 de `ci.yml` et ajouter l'étape `./mvnw clean verify` de la voie courte sur Windows — exigence : `documentation-only-change-lane` › Une pull request de documentation seule exécute la voie courte ; vérification : contrat de workflow à écrire (chaque voie a ses étapes, violation plantée) ; `gate-reachability` et `workflow-job-time-limit` verts — preuve : `#eachLaneRunsItsSteps` et `#aLaneThatLosesOrGainsAStepIsRefused` ; condition M28 changée dans `ci.yml` : refusée, puis rétablie ; groupe `coherence` vert
- [x] 2.4 Rejouer le classement sur des plages de commits réelles de `main` : une fusion documentaire, une fusion de code, une fusion mixte — vérification : voie retenue et premier fichier hors liste consignés dans la page durable — preuve : trente fusions rejouées, trois consignées dans la page durable
- [x] 2.5 Créer la page durable, y reporter la vue d'activité ; mettre à jour `docs/developer/BUILD_AND_TEST.md` et `scripts/README.md` — vérification : `RepositoryDocumentationCoherenceTest` vert — preuve : groupe `coherence` vert, dont `RepositoryDocumentationCoherenceTest`

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate run-a-short-lane-for-documentation-only-pull-requests --strict` — vérification : aucun avertissement — preuve : `Change '…' is valid`, 2026-12-25
- [x] 3.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve ou est marquée manuelle — preuve : matrice de la page durable ; seule l'exécution réelle de la voie courte est manuelle, après la fusion
- [x] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes — preuve : `49b493177`, arbre propre, Windows, 2026-12-25 : BUILD SUCCESS, 6021 tests, 0 échec, 0 erreur, 22 sautés
- [x] 3.4 Lancer `archgate check` — vérification : verdict consigné — preuve : clone LF de `49b493177`, 2026-12-25 : `pass: true`, 11 sur 11, 0 violation
- [x] 3.5 Lancer les tests des scripts sur Linux — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; verts — preuve : clone LF de `49b493177` dans WSL Ubuntu, retiré ensuite : 381 tests, OK, 25 sautés (`jq` y est absent) ; les 15 cas du classement verts
- [x] 3.6 Lancer les tests des scripts sur Windows — vérification : verts — preuve : `49b493177`, 2026-12-25 : 681 tests, OK, 1 sauté

## Workflow follow-up

- Après la fusion : constater la voie courte, ses contrôles requis et sa durée sur la première pull request documentaire.
- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
