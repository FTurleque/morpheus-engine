# Tâches : écrire une seule fois la fraîcheur et l'état d'un changement

Exigences de `public-payload-convergence` citées par alias : **R-FORME** = « Un résultat de l'application montré par deux transports a
une seule projection » ; **R-SNAPSHOT** = « L'état d'un changement et son snapshot viennent d'une seule lecture ». Constat servi :
AUD-ARC-39.

## Précisions de réalisation

- Accorder la Javadoc de `MorpheusSyncStatusCli`.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Fixer les réponses actuelles

- [ ] 1.1 Étendre `PublicPayloadConvergenceTest` (`morpheus-architecture-tests`) à la fraîcheur, à l'état et aux conditions bloquantes d'un changement, l'âge étant la seule valeur exclue et nommée — exigence : R-FORME ; vérification : vert avant tout déplacement ; rouge quand une clé est retirée à la main d'un adaptateur, puis rétablie
- [ ] 1.2 Écrire `ActiveChangeCompletenessTest` (`morpheus-application`), à écrire : un store qui publie S2 après la première lecture — exigence : R-SNAPSHOT ; vérification : rouge faute de méthode

## 2. Déplacer

- [ ] 2.1 Créer `ActiveChangeCompleteness` et `ChangeCompletenessService#assessActiveChange` (`morpheus-application`) — exigence : R-SNAPSHOT ; vérification : 1.2 passe ; test à écrire : même complétude que `assessActive` pour chaque changement du fixture
- [ ] 2.2 Créer `SyncFreshnessPublicView` et `ChangeCompletenessPublicView` — exigence : R-FORME ; vérification : tests unitaires à écrire sur chaque valeur absente (`unknown`, `none`, chaîne vide)
- [ ] 2.3 Faire employer ces vues par `MorpheusProjectSyncApiService`, `MorpheusDiagnosticsApiService`, `MorpheusSyncStatusMcpTools` et `MorpheusChangeMcpTools`, supprimer les copies de `morpheus-api` et de `morpheus-mcp` — exigence : R-FORME ; vérification : `McpToolTranscriptTest`, `MorpheusApiContractTest`, `CatalogueToolsAnswerTest` et 1.1 verts sans réponse attendue modifiée

## 3. La règle

- [ ] 3.1 Ajouter `SHARED_RESULTS` à `SharedDomainProjectionArchitectureTest`, étendre la règle et nommer la vue de `MorpheusSyncStatusCli` parmi les formes différentes, avec sa différence — exigence : R-FORME ; vérification : violation plantée vue rouge puis retirée ; un type de la liste non comparé fait échouer 1.1

## 4. Documentation

- [ ] 4.1 Reporter exigences, vues et traçabilité dans `docs/developer/specifications/public-payload-convergence.md` — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate project-sync-and-change-status-once --strict` — vérification : aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a une preuve existante ou est marqué « preuve manquante »
- [ ] 5.5 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Appliquer après `answer-an-absent-project-or-change-the-same-way-everywhere`, avant `say-that-a-named-change-is-archived`.
- Archiver sur demande explicite, puis relire la spec principale consolidée et la page durable.
