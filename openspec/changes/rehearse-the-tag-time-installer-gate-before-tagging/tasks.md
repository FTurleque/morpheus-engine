# Tâches : répéter avant le tag le gate d'installeur que le tag exécute

## 1. Relevés

- [ ] 1.1 Lire dans `scripts/validate-m28.ps1` ce que change `-BaseRef`, et si un commit de `main` non tagué l'exerce à l'identique — vérification : fait écrit dans `design.md` ; si ce n'est pas le cas, s'arrêter et porter la question au mainteneur
- [ ] 1.2 Trancher avec le mainteneur : gate chaque nuit, ou sur `workflow_dispatch` seulement — vérification : décision écrite dans `design.md`

## 2. Contrat puis workflow

- [ ] 2.1 Écrire le test de contrat qui compare l'invocation du gate dans `release.yml` et dans la répétition, avec l'assertion positive que chacune est trouvée — exigence : `release-gate-rehearsal` › L'invocation du gate ne diverge pas entre la répétition et la release ; vérification : test à écrire dans `morpheus-architecture-tests` (même nature que `ReleaseQualificationContractTest`), rouge avant 2.2 ; violation plantée vue en échec puis retirée
- [ ] 2.2 Ajouter l'étape du gate au job `release-rehearsal` de `nightly.yml`, relevé téléversé ; corriger le commentaire de `release.yml` — exigence : `release-gate-rehearsal` › La répétition de release exécute le gate d'installeur du tag ; vérification : 2.1 passe ; gates de `workflow-job-time-limit` et de `gate-reachability` verts
- [ ] 2.3 Lancer la répétition par `workflow_dispatch` sur la branche du changement — vérification : exécution verte et relevé consignés par le mainteneur
- [ ] 2.4 Écrire l'ordre « répétition puis tag » dans `RELEASE_QUALIFICATION.md`, créer la page durable et y reporter les deux vues, mettre à jour `BUILD_AND_TEST.md` — exigence : `release-gate-rehearsal` › Un tag de release suit une répétition verte du même commit ; vérification : `RepositoryDocumentationCoherenceTest` vert

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer `openspec validate rehearse-the-tag-time-installer-gate-before-tagging --strict` — vérification : aucun avertissement
- [ ] 3.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve ou est marquée manuelle
- [ ] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 3.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 3.5 Lancer les tests des scripts (`scripts/tests/`) — vérification : verts sur Linux
- [ ] 3.6 Lancer les tests des scripts sur Windows — vérification : verts

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
