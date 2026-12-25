# Tâches : exécuter une voie courte pour les pull requests de documentation seule

## 1. Relevés et décisions

- [ ] 1.1 Relever les chemins de documentation que lisent `validate-m28`, `validate-r2`, `validate-m27` et les scripts qu'ils appellent — vérification : liste écrite dans `design.md` ; ces chemins sont absents de la liste documentaire
- [ ] 1.2 Vérifier par la documentation de GitHub Actions ce que `github.event.pull_request.base.sha` donne au job — vérification : fait et source écrits dans `design.md`
- [ ] 1.3 Relire les réponses du mainteneur (liste, couverture différentielle) — vérification : `design.md`, Questions ouvertes

## 2. Liste, classement, workflow

- [ ] 2.1 Écrire le test de contrat de la liste (non vide, aucun chemin exécutable) et la liste — exigence : `documentation-only-change-lane` › La liste des chemins documentaires est déclarée une fois et gardée ; vérification : test à écrire dans `morpheus-architecture-tests` ; violation plantée vue en échec puis retirée
- [ ] 2.2 Écrire le classement et ses tests (page seule, fichier Java parmi des pages, workflow seul, liste indisponible, événement push) — exigence : `documentation-only-change-lane` › Le classement d'une pull request échoue fermé ; vérification : tests à écrire sous `scripts/tests/`, rouges avant le script
- [ ] 2.3 Conditionner l'étape M28 de `ci.yml` et ajouter l'étape `./mvnw clean verify` de la voie courte sur Windows — exigence : `documentation-only-change-lane` › Une pull request de documentation seule exécute la voie courte ; vérification : contrat de workflow à écrire (chaque voie a ses étapes, violation plantée) ; `gate-reachability` et `workflow-job-time-limit` verts
- [ ] 2.4 Rejouer le classement sur des plages de commits réelles de `main` : une fusion documentaire, une fusion de code, une fusion mixte — vérification : voie retenue et premier fichier hors liste consignés dans la page durable
- [ ] 2.5 Créer la page durable, y reporter la vue d'activité ; mettre à jour `docs/developer/BUILD_AND_TEST.md` et `scripts/README.md` — vérification : `RepositoryDocumentationCoherenceTest` vert

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer `openspec validate run-a-short-lane-for-documentation-only-pull-requests --strict` — vérification : aucun avertissement
- [ ] 3.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve ou est marquée manuelle
- [ ] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 3.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 3.5 Lancer les tests des scripts sur Linux — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; verts
- [ ] 3.6 Lancer les tests des scripts sur Windows — vérification : verts

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
