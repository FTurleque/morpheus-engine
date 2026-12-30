# Tâches : un projet, un changement ou une exigence absents reçoivent la même réponse partout

Exigences de `named-entity-resolution` citées par alias : **R-PROJET** = « Un projet absent reçoit la même réponse sur chaque
surface » ; **R-ACTIVE** = « Un projet enregistré sans snapshot ACTIVE est un refus d'état » ; **R-ENTITE** = « Un changement, une
exigence ou une référence absents ne se lisent jamais comme une page vide » ; **R-UNIQUE** = « L'existence d'un projet est vérifiée
par un seul point de l'application ». Constat servi : AUD-ARC-35. Les groupes 1 à 3, 4 et 5 peuvent être trois pull requests.

## Précisions de réalisation

- `policy evaluate` n'est pas refusée pour un projet enregistré : ses règles rendent `UNKNOWN`. Un projet absent est refusé.
- Tests existants à adapter en plus de ceux que nomment 1.3, 1.5, 2.5 et 4.2 : `ArchivedChangesStayOutOfCurrentWorkTest`, `ChangeLifecycleQualityContractTest`, `LiveExternalReferenceResolutionServiceTest`, `MorpheusQueryCliTest`, `MorpheusQueryApiContractTest`, `QueryCurrentRequirementBudgetTest`, `QueryExportMaterializationTest`, `QuerySourceBudgetTest` et les `Morpheus*ApiServiceContractTest`. Leur donner un projet publié ; ne relâcher aucune assertion.
- Le refus d'un changement introuvable garde le complément sur l'historique laissé de côté qu'ajoute `give-the-archive-its-own-ingestion-budget`.
- `KnowledgeStoreException` garde son traitement actuel.
- Les groupes se livrent en un seul commit.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. L'application dit ce qui manque

- [x] 1.1 Écrire dans `morpheus-application` le test à écrire `RegisteredProjectsTest` : projet absent, projet sans snapshot `ACTIVE`, projet publié — exigence : R-UNIQUE ; vérification : rouge faute de classe, puis type et message de chaque refus assertés
- [x] 1.2 Créer `RegisteredProjects` et `ProjectEntityNotFoundException`, ouvrir `EntityNotFoundException`, faire étendre la seconde par `UnknownChangeException`, exposer le résolveur par `SqliteOperationRuntime` (`morpheus-store-sqlite`) — exigence : R-UNIQUE ; vérification : 1.1 passe ; `UnreferencedPublicTypeArchitectureTest` vert une fois 2.2 fait
- [x] 1.3 Modifier d'abord les attentes d'`AugmentedContextServiceTest`, `ChangeOrchestrationStateServiceTest`, `ChangeOrchestrationStateCostTest`, `ControlledChangeLifecycleMutationServiceTest` et ajouter les cas des lectures filtrées de `BusinessContentQueryService` (page d'un changement absent : vide, `totalMatches` à zéro, position `ABSENT`, `requirePage()` refusé ; page d'un changement présent) et d'une référence absente — exigence : R-ENTITE, et `change-orchestration-state` › The orchestration state is a read-only observation of the active snapshot ; vérification : rouges avant 1.4
- [x] 1.4 Lever `ProjectEntityNotFoundException` dans `AugmentedContextService`, `ChangeOrchestrationStateService`, `SnapshotTransitionEvaluations`, `ChangeLifecycleQualityService` et `LiveExternalReferenceResolutionService`, qui évaluent, écrivent ou interrogent un pair ; faire rendre `NamedChangePage` aux lectures filtrées de `BusinessContentQueryService`, dont `requirePage()` lève l'absence (ADR-0192 : l'absence se lit dans le résultat d'une lecture métier) ; `ConstraintEvaluationQueryService` ne lève pas — exigence : R-ENTITE ; vérification : 1.3 passe ; un changement présent sans contrainte rend toujours une page vide
- [x] 1.5 Écrire les tests à écrire : requête à portée projet (absent, sans `ACTIVE`) et à portée portefeuille dans `QueryExecutionContractTest`, `QUERY_ASSERTION` sans `ACTIVE` dans `DefaultPolicyFactResolverEvaluationTest` — exigence : R-PROJET, R-ACTIVE ; vérification : les cas projet et l'assertion rouges avant 1.6, le cas portefeuille vert avant et après
- [x] 1.6 Vérifier projet et snapshot dans `QueryExecutionService` pour une portée projet, et rendre `UNKNOWN` dans `DefaultPolicyFactResolver#query` avant d'exécuter — exigence : R-ACTIVE ; vérification : 1.5 passe ; `PolicyEvaluationCostTest` vert

## 2. La CLI : un code par cas

- [x] 2.1 Écrire le test à écrire `NamedEntityExitCodeTableTest` : une ligne par commande de l'inventaire de `design.md`, trois colonnes (projet absent, sans `ACTIVE`, entité absente), et la comparaison à `CliCommandPaths` avec exclusions nommées — exigence : R-PROJET, R-ACTIVE, R-ENTITE ; vérification : rouge sur chaque case marquée d'une flèche, verte sur les autres
- [x] 2.2 Faire vérifier le projet par `CliProjectSelection#in`, `lifecycle apply` et `composition sync` ; retirer les contrôles recopiés et `ProjectWorkspace` n'appelle plus `findProject` — exigence : R-UNIQUE ; vérification : première colonne de 2.1 verte
- [x] 2.3 Classer `EntityNotFoundException` (3) et `EntityStateException` (4) dans `CliCommandRun#refuse`, avant `IllegalArgumentException`, et y renvoyer les `catch` des sept familles — exigence : R-PROJET ; vérification : `MorpheusStateRefusalExitCodeTest`, `CliOptionRefusalTableTest` et `CliInternalErrorCountTest` verts, une option malformée sort toujours en 2
- [x] 2.4 Remplacer `CliFailure.notFound` par le refus d'état pour l'absence de snapshot `ACTIVE`, vérifier l'exigence d'`acceptance-criteria list --requirement`, lire `ABSENT` dans `constraints evaluate`, retirer `MorpheusChangeCli#refuseAChangeATruncatedHistoryLacks` et ses appels, que ces refus rendent redondants — exigence : R-ACTIVE, R-ENTITE ; vérification : 2.1 entièrement verte
- [x] 2.5 Mettre à jour les transcriptions citées par `design.md`, en ajouter une par commande qui n'en a pas pour un projet sans snapshot `ACTIVE`, et corriger `MorpheusAugmentedContextCliTest` et `MorpheusCliTest` — vérification : le diff des transcriptions ne contient que les cases de l'inventaire

## 3. La règle

- [x] 3.1 Écrire `ProjectExistenceHasOneResolverArchitectureTest` (`morpheus-architecture-tests`), avec sa violation plantée vue rouge puis retirée et l'assertion que l'ensemble examiné n'est pas vide ; remplacer l'assertion textuelle de `ProjectRegistryApiServiceArchitectureTest` — exigence : R-UNIQUE ; vérification : verte une fois les groupes 4 et 5 faits ; livrée avec le dernier des trois lots

## 4. HTTP

- [x] 4.1 Écrire le test à écrire `NamedEntityStatusTableTest` (`morpheus-api`) : une ligne par route de projet, mêmes trois colonnes, et le cas d'une entité introuvable dans `MorpheusHttpFailureResponsesTest` — exigence : `http-failure-status-mapping` › Every handler of the local HTTP adapter SHALL answer a failure of the common family with the same status and code ; vérification : rouge sur les routes de l'inventaire
- [x] 4.2 Reconnaître `ProjectEntityNotFoundException` dans `MorpheusHttpFailureResponses`, faire passer chaque service par `RegisteredProjects` et supprimer les copies de `requireProject` et `activeSnapshot` — exigence : R-PROJET, R-UNIQUE ; vérification : 4.1 passe ; `MorpheusPolicyAuditPagingHttpTest` et `HttpFailureStatusMappingArchitectureTest` verts sans édition
- [x] 4.3 Déclarer 404 et 409 dans `morpheus-v1.yaml` et `morpheus-v1-query-m24.yaml` — vérification : `PublicHttpRouteConvergenceTest` vert ; chaque statut de 4.1 est déclaré par sa route

## 5. MCP

- [x] 5.1 Mettre à jour les transcriptions de `McpToolTranscriptTest` citées par `design.md` et ajouter les cas des outils de composition et de requête — exigence : R-PROJET, R-ENTITE ; vérification : rouges avant 5.2
- [x] 5.2 Faire passer chaque outil par `RegisteredProjects`, `get_sync_status` compris — exigence : R-PROJET ; vérification : 5.1 passe ; `get_sync_status` rend toujours `UNKNOWN` pour un projet enregistré jamais synchronisé

## 6. Documentation

- [x] 6.1 Créer `docs/developer/specifications/named-entity-resolution.md` avec les quatre vues, l'inventaire cible et la traçabilité, l'indexer ; mettre à jour les pages durables `http-failure-status-mapping` et `change-orchestration-state` — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus
- [x] 6.2 Corriger `docs/user/CLI.md` §19, `docs/developer/API.md` §16 et `docs/developer/MCP.md` ; écrire la rupture dans les notes de la version qui portera le changement — exigence : R-ACTIVE ; vérification : règle Archgate `user-guide-exit-codes-match-the-enum` verte ; les notes listent chaque code changé

## 7. Vérification d'ensemble

- [x] 7.1 Lancer `openspec validate answer-an-absent-project-or-change-the-same-way-everywhere --strict` — vérification : aucun avertissement
- [x] 7.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a une preuve existante ou est marqué « preuve manquante »
- [x] 7.3 Vérifier que chaque vue dessinée a atteint sa destination — vérification : pages relues, syntaxe Mermaid contrôlée
- [x] 7.8 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Appliquer et archiver après `answer-unknown-when-a-guarded-change-is-absent-or-archived`, avant
  `say-that-a-named-change-is-archived`.
- Archiver sur demande explicite, puis relire les specs principales consolidées et les pages durables.
