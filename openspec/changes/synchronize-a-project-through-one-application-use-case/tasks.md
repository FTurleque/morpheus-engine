# Tâches : synchroniser un projet par un seul cas d'usage applicatif

## 1. Reproduire les deux écarts

- [ ] 1.1 Écrire dans `morpheus-cli` le test « scan incomplet par la CLI » qui lit l'état de synchronisation persisté — exigence : `project-synchronization` › Un scan incomplet clôt le plan en échec sur toute surface ; vérification : test à écrire, rouge avant 2.3 (même nature que `MorpheusCliTest`)
- [ ] 1.2 Écrire le test « second appel sans changement » sur le reçu texte et JSON — exigence : `project-synchronization` › Le reçu d'une synchronisation qui ne publie rien décrit le snapshot en vigueur ; vérification : test à écrire dans `MorpheusCliTest`, rouge avant 2.4
- [ ] 1.3 Relire la réponse du mainteneur sur le reçu sans changement — vérification : `design.md`, Questions ouvertes, et D3 concordent avant 2.4

## 2. Le cas d'usage et ses deux appelants

- [ ] 2.1 Écrire `ProjectSynchronization` et `ProjectSynchronizationReceipt` dans `morpheus-application`, avec leurs tests unitaires (publication, sans changement, scan incomplet, échec de lecture) — exigence : `project-synchronization` › Une synchronisation est exécutée par un seul cas d'usage applicatif ; vérification : tests à écrire dans `morpheus-application`, à côté de `SourceSynchronizationCoreTest`
- [ ] 2.2 Faire appeler le cas d'usage par `MorpheusProjectSyncApiService#sync` — vérification : `MorpheusApiProjectSyncIntegrationTest` et `SyncReceiptSaysWhatRanOnEverySurfaceTest` verts sans édition
- [ ] 2.3 Faire appeler le cas d'usage par `MorpheusProjectCli#sync` — vérification : 1.1 passe ; transcriptions de `CliCommandTranscriptTest` inchangées hors reçu sans changement
- [ ] 2.4 Rendre les décomptes du snapshot `ACTIVE` dans le reçu sans changement, selon 1.3 — vérification : 1.2 passe ; transcription mise à jour et justifiée dans la PR
- [ ] 2.5 Compléter `MorpheusApiProjectSyncIntegrationTest` par l'égalité de l'état persisté après un scan incomplet — exigence : `project-synchronization` › Un scan incomplet clôt le plan en échec sur toute surface ; vérification : test nommé vert
- [ ] 2.6 Créer `docs/developer/specifications/project-synchronization.md`, y reporter les vues « Composants » et « Séquence nominale et refus », l'indexer ; mettre à jour arc42 §6.1 et le reçu de `sync` dans `docs/user/CLI.md` — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus

## 3. La règle

- [ ] 3.1 Ajouter la règle ArchUnit « aucun transport ne dépend d'`IncrementalSyncService` », avec sa violation plantée vue en échec puis retirée, et l'assertion que l'ensemble examiné n'est pas vide — exigence : `project-synchronization` › Une synchronisation est exécutée par un seul cas d'usage applicatif ; vérification : test à écrire dans `morpheus-architecture-tests`
- [ ] 3.2 Vérifier `MorpheusCompositionCli` : s'il dépend du planificateur, l'inscrire dans une liste nommée avec sa raison — vérification : la règle 3.1 passe, la liste est citée dans la page durable

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate synchronize-a-project-through-one-application-use-case --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque exigence a une preuve existante ou est marquée « preuve manquante »
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests, sautés compris
- [ ] 4.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 4.5 Lancer `scripts/validate.cmd m21` avec la version courante (Windows) — vérification : relevé lu dans `validation-output/`
- [ ] 4.6 Lancer `bash scripts/validate-m21.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
