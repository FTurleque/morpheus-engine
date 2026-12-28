# Tâches : dire qu'un changement désigné est archivé

Exigence citée par alias : **R-ARCHIVE** = `historical-change-reading` › Une lecture du travail en cours qui désigne un changement
archivé dit qu'il est archivé. Constat servi : AUD-ARC-37. Préalable : `NamedChangeStanding` et
`SnapshotBusinessContentStore#standingOf` du change `answer-unknown-when-a-guarded-change-is-absent-or-archived` sont livrés, ainsi que
`answer-an-absent-project-or-change-the-same-way-everywhere` et `project-sync-and-change-status-once`.

## Précisions de réalisation

- L'état d'orchestration et la transition gardent la réponse « introuvable ».
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [ ] 1.1 Écrire `ArchivedChangeRefusalCliTest` (`morpheus-cli`), à écrire : `constraints evaluate` sur un changement archivé, absent, et en cours sans contrainte, en texte et avec `--json` — exigence : R-ARCHIVE ; vérification : rouge sur l'archivé (0 au lieu de 4), vert sur les deux autres
- [ ] 1.2 Écrire `ArchivedChangeRefusalHttpTest` (`morpheus-api`), à écrire, pour les routes `status` et `blocking-conditions` — exigence : R-ARCHIVE ; vérification : rouge sur l'archivé (404 au lieu de 409)
- [ ] 1.3 Ajouter à `McpToolTranscriptTest` (`morpheus-mcp`) une transcription à écrire par outil pour un changement archivé — exigence : R-ARCHIVE ; vérification : la réponse actuelle dit « change not found »

## 2. Dire l'archive

- [ ] 2.1 Créer `ArchivedChangeException` et `NamedChangeStanding#requireUnarchived` (`morpheus-application`), avec un test à écrire par valeur — exigence : R-ARCHIVE ; vérification : type et message assertés
- [ ] 2.2 Appeler `standingOf` puis `requireUnarchived` dans `ChangeCompletenessService#assessActiveChange` quand le contenu en cours ne porte pas le changement — exigence : R-ARCHIVE ; vérification : 1.2 et 1.3 passent ; aucune lecture de plus pour un changement en cours, assertée par un store qui compte
- [ ] 2.3 Appeler `requireUnarchived` sur le rangement de la page dans `MorpheusConstraintSemanticsCli` (`morpheus-cli`) — exigence : R-ARCHIVE ; vérification : 1.1 passe ; `DefaultPolicyFactResolverEvaluationTest` vert sans édition
- [ ] 2.4 Compléter les deux descriptions de `MorpheusMcpToolCatalog` (`morpheus-mcp`) — exigence : R-ARCHIVE ; vérification : assertion à écrire dans `MorpheusMcpServerContractTest`
- [ ] 2.5 Vérifier que le refus d'une transition n'a pas changé — vérification : `ArchivedChangesStayOutOfCurrentWorkTest#aTransitionOfAnArchivedChangeIsRefusedAsThatOfAnUnknownChange` vert

## 3. Documentation

- [ ] 3.1 Mettre à jour `docs/user/CLI.md` §9 et §19, `docs/developer/API.md`, `docs/developer/MCP.md` et les notes de la version qui portera le changement — exigence : R-ARCHIVE ; vérification : §9 cite `constraints evaluate` et dit que l'identifiant change à l'archivage
- [ ] 3.2 Reporter exigence, vues et traçabilité dans `docs/developer/specifications/historical-change-reading.md` — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate say-that-a-named-change-is-archived --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a une preuve existante ou est marqué « preuve manquante »
- [ ] 4.5 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver sur demande explicite, après les trois changes préalables, puis relire la spec principale consolidée et la page durable.
