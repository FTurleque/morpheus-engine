# Tâches : classer une seule fois les refus nommés d'une synchronisation

Exigences citées par alias : **R-SYNC** = `project-synchronization` › Un refus nommé d'une synchronisation est un refus d'état sur chaque
surface ; **R-FAMILLE** = `http-failure-status-mapping` › Un refus nommé par l'application appartient à une famille que les transports
classent déjà. Constat servi : AUD-ARC-38.

## Précisions de réalisation

- La collision d'identité s'obtient par un provider de test qui demande la continuité d'une identité vers une clé déjà liée.
- `MorpheusProjectProviderBindingApiServiceContractTest` (ligne 90) assère l'ancien type : l'adapter en 2.3.
- Ne pas éditer `HttpFailureStatusMappingArchitectureTest` au-delà de sa liste de types.
- `OpenSpecSourceAttribution` attrape `IllegalStateException` autour de la résolution d'identités : tâche 2.5.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [x] 1.1 Écrire dans `MorpheusApiProjectSyncIntegrationTest` (`morpheus-api`) le test à écrire « collision d'identité » — exigence : R-SYNC ; vérification : rouge (500), puis 409, compteur d'erreurs internes inchangé, `ACTIVE` inchangé
- [x] 1.2 Écrire `SynchronizationRefusalOnEverySurfaceTest` (`morpheus-architecture-tests`), à écrire : une ligne par refus du scénario, trois colonnes de surface — exigence : R-SYNC ; vérification : rouge sur les trois cases HTTP du tableau de `design.md`, verte ailleurs

## 2. Une famille au lieu de trois listes

- [x] 2.1 Faire étendre `IllegalStateException` par les six exceptions nommées (`morpheus-application`) — exigence : R-FAMILLE ; vérification : 1.1 et 1.2 passent ; `SyncReliabilityFallbackTest`, `SyncStateRevisionContractTest` et `PolicyPersistenceParityTest` verts sans édition
- [x] 2.2 Retirer `CliCommandRun#isNamedApplicationRefusal` (`morpheus-cli`) — exigence : R-FAMILLE ; vérification : `CliInternalErrorCountTest#aRefusalTheApplicationNamesIsAStateErrorAndIsNotCounted` vert sans édition
- [x] 2.3 Retirer les interceptions devenues inutiles de `MorpheusProjectSyncApiService` et `PublishedHistoryException` de `MorpheusHttpFailureResponses` (`morpheus-api`) ; garder celle du scan incomplet — exigence : R-SYNC ; vérification : `MorpheusProjectSyncDisclosureTest` et `OwnContextFailureMappingTest` verts sans édition ; ajuster la liste des types de `HttpFailureStatusMappingArchitectureTest` et ses violations plantées
- [x] 2.4 Réduire aux familles les `catch` de `MorpheusProjectMcpTools` et `MorpheusPolicyMcpTools` (`morpheus-mcp`) et écrire dans `QualityAndChangeAnalysisMcpToolsTest` le test à écrire « collision pendant `analyze_change` », garde de famille qu'aucun provider embarqué ne provoque — exigence : R-FAMILLE ; vérification : `MorpheusProjectMcpToolsTest` vert sans édition, le nouveau test rouge avant 2.1
- [x] 2.5 Laisser passer `IdentityCollisionException` et `IdentityContinuityException` dans `OpenSpecSourceAttribution` (`morpheus-provider-openspec`) — exigence : R-SYNC ; vérification : `OpenSpecSpecificationContentReaderTest#aRefusalOfTheIdentityStoreAccusesNoFileOfTheWorkspace`, rouge après 2.1 seule, puis vert

- [x] 2.6 Ajouter `causeType` à l'événement `SNAPSHOT_PUBLISH_FAILED` (`ObservedProjectSnapshotPublisher`, `morpheus-application`) — exigence : R-SYNC ; vérification : `ObservedProjectSnapshotPublisherTest#aFailedValidationIsRecordedWithTheTypeOfItsCauseAndNeverItsMessage`, rouge puis vert ; `docs/developer/OPERABILITY.md` à jour
- [x] 2.7 Prouver le scénario « Refus après la publication » — exigence : R-SYNC ; vérification : `SynchronizationRefusalOnEverySurfaceTest#aRefusalThatComesAfterThePublicationDoesNotUndoIt`

## 3. La règle

- [x] 3.1 Écrire `ApplicationRefusalFamilyArchitectureTest` avec sa liste nommée exacte, une violation plantée vue rouge puis retirée et l'assertion que l'ensemble examiné n'est pas vide — exigence : R-FAMILLE ; vérification : le message nomme l'exception et les trois familles

## 4. Documentation

- [x] 4.1 Reporter la séquence dans `docs/developer/specifications/project-synchronization.md`, les vues « Composants » et « Domaine et ports » dans `docs/developer/specifications/http-failure-status-mapping.md`, avec exigences et traçabilité — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus
- [x] 4.2 Mettre à jour `docs/developer/API.md` §16 et les notes de la version qui portera le changement (500 devient 409) — exigence : R-SYNC ; vérification : pages relues

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate classify-named-synchronization-refusals-once --strict` — vérification : aucun avertissement
- [x] 5.2 Compléter la matrice de traçabilité des deux pages durables — vérification : chaque scénario a une preuve existante ou est marqué « preuve manquante »
- [x] 5.5 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver sur demande explicite, puis relire les deux specs principales consolidées et les pages durables.
