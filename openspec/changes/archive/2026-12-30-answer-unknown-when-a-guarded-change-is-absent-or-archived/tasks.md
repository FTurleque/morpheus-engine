# Tâches : une garde de politique rend UNKNOWN quand son changement est absent ou archivé

Exigences de `historical-change-reading` citées par alias : **R-UNKNOWN** = « Une garde de politique dont le changement est absent
ou archivé rend UNKNOWN » ; **R-AUTRES** = « Une garde dont le changement manque n'arrête pas l'évaluation des autres règles ».
Constat servi par toutes les tâches : AUD-QUA-42.

## Précisions de réalisation

- Mettre aussi à jour `docs/user/CLI.md` §9.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Le rangement d'un changement nommé

- [x] 1.1 Écrire dans `BusinessContentQueryBackendParityTest` (`morpheus-architecture-tests`) le test à écrire qui lit `standingOf` pour un changement en cours, un archivé et un inconnu, sur les deux stores — exigence : R-UNKNOWN ; vérification : même réponse des deux stores, les trois valeurs observées
- [x] 1.2 Créer `NamedChangeStanding` et `SnapshotBusinessContentStore#standingOf` avec son implémentation par défaut (`morpheus-application`) — exigence : R-UNKNOWN ; vérification : 1.1 passe sur le store mémoire ; `ArchivedChangesReaderArchitectureTest` vert sans édition de sa liste
- [x] 1.3 Surcharger `standingOf` dans `SqliteSnapshotBusinessContentStore` par la lecture de la clé primaire de `snapshot_changes` (`morpheus-store-sqlite`) — exigence : R-UNKNOWN ; vérification : 1.1 passe sur SQLite ; un store fermé refuse la lecture par son refus existant (`SQLite snapshot business content store is closed`)

## 2. La garde de contraintes

- [x] 2.1 Écrire dans `DefaultPolicyFactResolverEvaluationTest` les tests à écrire : changement absent, changement archivé, changement en cours sans contrainte — exigence : R-UNKNOWN ; vérification : les deux premiers rouges avant 2.2 (`PASS` rendu), le troisième vert avant et après
- [x] 2.2 Rendre `ChangeConstraintEvaluations` depuis `ConstraintEvaluationQueryService#activeEvaluations`, avec son invariant, et traduire le rangement dans `DefaultPolicyFactResolver#constraint` — exigence : R-UNKNOWN ; vérification : 2.1 passe ; `ConstraintEvaluationPageTest` et `ConstraintGuardBudgetTest` verts après adaptation de l'accès à la page, mêmes assertions
- [x] 2.3 Adapter `MorpheusConstraintSemanticsCli` au nouveau résultat sans changer sa sortie (`morpheus-cli`) — vérification : transcriptions de `CliCommandTranscriptTest` inchangées

## 3. La garde de cycle de vie et l'évaluation complète

- [x] 3.1 Remplacer `aLifecycleGuardOnAChangeAbsentFromTheSnapshotIsRefusedByName` par deux tests à écrire (absent, archivé) qui attendent `UNKNOWN` et la raison, et garder dans un test l'assertion que `SnapshotTransitionEvaluations#evaluate` refuse toujours un changement absent — exigence : R-UNKNOWN ; vérification : les deux premiers rouges avant 3.2
- [x] 3.2 Ajouter `SnapshotTransitionEvaluations#standingOf`, gardé par changement, et le lire dans `lifecycleFact` avant l'évaluation — exigence : R-UNKNOWN ; vérification : 3.1 passe ; `ArchivedChangesStayOutOfCurrentWorkTest#aTransitionOfAnArchivedChangeIsRefusedAsThatOfAnUnknownChange` vert sans édition
- [x] 3.3 Écrire les tests à écrire « pack mixte » et « garde inconnue et règles tenues » — exigence : R-AUTRES ; vérification : trois résultats et agrégat `BLOCK`, puis agrégat `UNKNOWN`
- [x] 3.4 Compléter `PolicyEvaluationCostTest` : plusieurs gardes sur un même changement absent lisent le rangement une fois — exigence : R-UNKNOWN ; vérification : le compte est égal pour une et pour plusieurs gardes ; violation plantée (rangement non gardé) vue rouge puis retirée
- [x] 3.5 Écrire dans `PolicyEvaluationServiceTest` le test à écrire « override sur une garde inconnue » — exigence : R-UNKNOWN ; vérification : effectif `BLOCK`, origine `UNKNOWN`

## 4. Les surfaces et la documentation

- [x] 4.1 Écrire dans `MorpheusPolicyCliTest` le test à écrire : pack sur un changement en cours, archivage du répertoire, `sync`, `policy evaluate` — exigence : R-UNKNOWN ; vérification : code 4, décision `UNKNOWN` imprimée, aucune ligne d'audit ajoutée
- [x] 4.2 Écrire les tests à écrire de même décision dans `MorpheusPolicyApiContractTest` (`200`) et `MorpheusPolicyMcpToolsTest` (rapport, pas d'erreur d'outil) — exigence : R-UNKNOWN ; vérification : `UNKNOWN` et la même raison sur les deux surfaces
- [x] 4.3 Reporter les vues « Composants », « Séquence », « Activité » et « Domaine et ports » dans `docs/developer/specifications/historical-change-reading.md`, avec les exigences et la traçabilité ; mettre à jour la séquence de `docs/developer/specifications/policy-evaluation-cost.md` — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus
- [x] 4.4 Mettre à jour `docs/developer/POLICY_PLATFORM.md`, `docs/user/POLICY_PACKS.md` (que faire d'une garde dont le changement est archivé) et les notes de la version qui portera le changement (rupture) — vérification : pages relues, `RepositoryDocumentationCoherenceTest` vert

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate answer-unknown-when-a-guarded-change-is-absent-or-archived --strict` — vérification : aucun avertissement
- [x] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a une preuve existante ou est marqué « preuve manquante »
- [x] 5.3 Vérifier que chaque ligne dessinée de « Vues du changement » a atteint sa destination et se rend — vérification : pages relues, syntaxe Mermaid contrôlée
- [x] 5.8 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris ; relevé : `716c7b6d1`, arbre propre, Windows, 2026-12-29, 6 488 tests, 0 échec, 28 sautés, sans `CoverageQualityGateTest` ni `ProviderPluginPlatformContractTest`

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite, avant `say-that-a-named-change-is-archived`.
- Après l'archivage, relire la spec principale consolidée et la page durable.
