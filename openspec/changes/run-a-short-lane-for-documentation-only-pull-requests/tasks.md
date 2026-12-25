# Tâches : exécuter une voie courte pour les pull requests de documentation seule

## 1. Relevés et décisions

- [ ] 1.1 Chercher les tests hors de `morpheus-architecture-tests` qui lisent `docs/`, `openspec/` ou un `*.md` — vérification : liste écrite dans `design.md` ; un chemin lu par un test d'un autre module sort de la liste documentaire, ou ce module entre dans la voie courte
- [ ] 1.2 Relever les noms des contrôles requis par la protection de `main` et vérifier ce que l'événement `pull_request` donne comme base — vérification : faits écrits dans `design.md`
- [ ] 1.3 Trancher avec le mainteneur la liste, le sort de l'étape de couverture différentielle et le besoin d'un ADR — vérification : décisions écrites dans `design.md`

## 2. Liste, classement, workflow

- [ ] 2.1 Écrire le test de contrat de la liste (non vide, aucun chemin exécutable) et la liste — exigence : `documentation-only-change-lane` › La liste des chemins documentaires est déclarée une fois et gardée ; vérification : test à écrire dans `morpheus-architecture-tests` ; violation plantée vue en échec puis retirée
- [ ] 2.2 Écrire le classement et ses tests (page seule, fichier Java parmi des pages, workflow seul, liste indisponible, événement push) — exigence : `documentation-only-change-lane` › Le classement d'une pull request échoue fermé ; vérification : tests à écrire sous `scripts/tests/`, rouges avant le script
- [ ] 2.3 Conditionner les étapes de `ci.yml` et ajouter l'étape de la suite d'architecture de la voie courte — exigence : `documentation-only-change-lane` › Une pull request de documentation seule exécute la voie courte ; vérification : contrats de workflow existants verts (`gate-reachability`, `workflow-job-time-limit`)
- [ ] 2.4 Ouvrir trois PR d'essai (page conforme, page fautive, PR mixte) — vérification : exécutions et durées consignées par le mainteneur ; PR fermées sans fusion
- [ ] 2.5 Créer la page durable, y reporter la vue d'activité ; mettre à jour `docs/developer/BUILD_AND_TEST.md` et `scripts/README.md` — vérification : `RepositoryDocumentationCoherenceTest` vert

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer `openspec validate run-a-short-lane-for-documentation-only-pull-requests --strict` — vérification : aucun avertissement
- [ ] 3.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve ou est marquée manuelle
- [ ] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 3.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 3.5 Lancer les tests des scripts sur Linux — vérification : verts
- [ ] 3.6 Lancer les tests des scripts sur Windows — vérification : verts

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
