# Statut et code de chaque échec HTTP rendus par une seule table (`http-failure-status-mapping`)

Spec de référence : `openspec/specs/http-failure-status-mapping/spec.md` après l'archivage du changement
`map-every-http-failure-to-its-status-through-one-table` (non archivé) · Relevé du 2026-12-17 sur `87bc7296` et ce
changement.

## Objet et périmètre

La décision « quel échec devient quel statut et quel code » était recopiée dans cinq gestionnaires de `morpheus-api` :
le serveur local et les quatre routeurs qui enregistrent leur propre contexte. Les copies divergeaient : un conflit
d'historique publié était un 409 sous le serveur local et aurait été un 500 sous un routeur, et le routeur de
raisonnement n'avait ni 409 ni le texte de 500 des autres. Cette capacité dit la réponse que l'adaptateur HTTP local
rend pour chaque échec, la même sur chaque gestionnaire, et la tient à un seul endroit.

- **Acteurs** : le client HTTP local (enveloppe d'erreur `v1`, statut, code) ; le contributeur qui ajoute une exception
  métier ou un routeur.
- **Inclus** : `MorpheusHttpServer` et les routeurs de `com.morpheus.api.routes.owncontext` (policy, policy
  management, query, reasoning), la table `MorpheusHttpFailureResponses` de `com.morpheus.api.transport`.
- **Exclus** : le serveur distant, dont le 500 est écrit par la façade (`MorpheusRemoteResponseWriter`), une autre
  frontière ; le texte d'un échec, tenu par [`http-failure-disclosure`](http-failure-disclosure.md) ; les routeurs
  `bodiless` et `shareddecoder`, portés par le serveur local et donc servis par sa table.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Every handler of the local HTTP adapter SHALL answer a failure of the common family with the same status and code | refus nommé : son statut et son code (405 avec `Allow`) ; entrée invalide : 400 `BAD_REQUEST` ; conflit de stockage, d'historique publié ou d'état : 409 `STATE_CONFLICT` ; tout autre échec : 500 `INTERNAL_ERROR` sans texte de l'échec, compté une fois | `[EXIGENCE]` (changement non archivé) |
| R2 | A router SHALL name its own failures before the common family, and only there | un routeur déclare ses correspondances propres (code, statut), examinées avant la famille commune ; une correspondance ne change pas la réponse d'un échec qu'elle ne nomme pas | `[EXIGENCE]` (changement non archivé) |
| R3 | The build SHALL refuse a handler of the HTTP adapter that maps a failure to a status by itself | la suite d'architecture échoue, en nommant la classe, quand un gestionnaire attrape un échec de la famille commune ou trace un échec imprévu hors de la table ; l'exemption du serveur distant est nommée avec sa raison | `[EXIGENCE]` (changement non archivé) |

## Comportement détaillé

`MorpheusHttpFailureResponses` `[EXISTANT VÉRIFIÉ]` décide, pour un `RuntimeException` et le chemin brut de la requête,
un statut, une enveloppe d'erreur et, pour un 405, l'en-tête `Allow` lu dans `MorpheusHttpRouteTable` par
`MorpheusHttpAllowedMethods`. Elle décide et n'écrit pas : le serveur local écrit par sa méthode `send`, les routeurs par
`MorpheusHttpResponseWriter`. Chaque gestionnaire garde un `try/catch (RuntimeException)` qui lui demande la réponse et
applique `Allow`.

| Ordre | Échec | Statut | Code | Texte |
|---|---|---|---|---|
| 1 | une correspondance propre du routeur (sous-type compris) | celui du routeur | celui du routeur | filtré par `BoundaryFailureMessage.safe` |
| 2 | `ApiFailure` | le sien | le sien | le sien, détails compris |
| 3 | `IllegalArgumentException` | 400 | `BAD_REQUEST` | filtré |
| 4 | `KnowledgeStoreException`, `PublishedHistoryException`, `IllegalStateException` | 409 | `STATE_CONFLICT` | filtré |
| 5 | tout autre `RuntimeException` | 500 | `INTERNAL_ERROR` | `internal MORPHEUS API error`, fixe |

Les correspondances propres `[EXISTANT VÉRIFIÉ]` : policy et policy management, `PolicyConflictException` → 409
`REVISION_CONFLICT` ; query, `QueryValidationException` → 400 `QUERY_VALIDATION`, `QueryExportBudgetException` → 400
`QUERY_BUDGET_EXCEEDED`, `SavedViewConflictException` → 409 `REVISION_CONFLICT` ; reasoning, `IllegalArgumentException`
→ 400 `REASONING_VALIDATION`. Elles passent avant la famille commune parce que `QueryExportBudgetException` et
`SavedViewConflictException` étendent `IllegalStateException` et `QueryValidationException` étend
`IllegalArgumentException`.

Deux branches qu'aucune requête n'atteignait changent de statut `[DÉCISION]` : une `PublishedHistoryException` levée
sous un routeur et un conflit d'état ou de stockage levé sous le routeur de raisonnement passent de 500 à 409. Le 500
du routeur de raisonnement prend le texte commun `internal MORPHEUS API error` (décision D3, option A) ; aucune requête
ne l'atteignait, et ce texte n'est pas dans l'OpenAPI. Aucun autre statut, code ni octet d'une requête servie ne change.

## Diagrammes

### Comment un échec levé sous un routeur devient-il une réponse ?

Cible, devenue l'existant avec ce changement. Séquence UML ; l'alternative montre l'ordre des branches. Exigences : R1,
R2.

```mermaid
sequenceDiagram
    participant C as Client HTTP local
    participant R as Routeur owncontext
    participant T as MorpheusHttpFailureResponses
    participant W as MorpheusHttpResponseWriter
    C->>R: requête
    R->>R: le service lève un RuntimeException
    R->>T: answer(failure, chemin brut)
    alt correspondance propre (REVISION_CONFLICT, QUERY_VALIDATION, ...)
        T-->>R: statut et code du routeur
    else ApiFailure
        T-->>R: statut de l'échec, Allow si 405
    else IllegalArgumentException
        T-->>R: 400 BAD_REQUEST
    else KnowledgeStore / PublishedHistory / IllegalState
        T-->>R: 409 STATE_CONFLICT
    else autre
        T->>T: UnforeseenFailureTrace.record
        T-->>R: 500 INTERNAL_ERROR
    end
    R->>W: send(statut, enveloppe)
    W-->>C: réponse
```

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Les branches 409 et 500 des routeurs ne sont atteignables par aucune requête : leurs services
  valident l'entrée avant qu'un conflit puisse naître, et un 500 demanderait une faute injectée sous le service. Elles
  sont exercées une fois, sur la table, par `MorpheusHttpFailureResponsesTest`, et la liste propre de chaque routeur est
  interrogée par `OwnContextFailureMappingTest`.
- `[EXISTANT VÉRIFIÉ]` Un `catch (RuntimeException)` qui écrirait un statut de son propre chef n'est pas vu par la règle
  d'architecture : elle refuse les trois familles que les échelles recopiaient et exige que chaque gestionnaire qui écrit
  une réponse dépende de la table.
- `[DÉCISION]` Le texte du 500 du routeur de raisonnement est celui des autres gestionnaires (D3, option A, prise par
  défaut : l'option B garderait une divergence que rien ne justifie).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Un conflit de stockage sous une route policy | D1, D2 | tâches 2.1, 2.2, 3.2 | [`MorpheusHttpFailureResponsesTest`](../../../morpheus-api/src/test/java/com/morpheus/api/transport/MorpheusHttpFailureResponsesTest.java)`#aStorageFailureIsAStateConflict` ; [`OwnContextFailureMappingTest`](../../../morpheus-api/src/test/java/com/morpheus/api/routes/owncontext/OwnContextFailureMappingTest.java)`#everyRouterAnswersAConflictOfStorageAndOfStateAsAStateConflict` |
| R1 | Un conflit d'historique publié sous un routeur | D2 | tâches 3.1, 3.2 | `MorpheusHttpFailureResponsesTest#aPublishedHistoryFailureIsAStateConflict` ; `OwnContextFailureMappingTest#everyRouterAnswersAConflictOfPublishedHistoryAsAStateConflict` |
| R1 | Un échec imprévu | D3 | tâches 2.1, 3.2 | `MorpheusHttpFailureResponsesTest#anUnforeseenFailureIsAnInternalErrorWithoutItsTextOrItsType`, `#anUnforeseenFailureIsCountedOnceAndNothingElseIs` ; [`UnforeseenFailureTraceTest`](../../../morpheus-api/src/test/java/com/morpheus/api/transport/UnforeseenFailureTraceTest.java) |
| R1 | Une méthode refusée | D1 | tâches 2.1, 3.2 | `MorpheusHttpFailureResponsesTest#aRefusedMethodAnnouncesTheMethodsOfTheRoute` ; [`ExtensionRoutesResponseWritingParityTest`](../../../morpheus-api/src/test/java/com/morpheus/api/routes/owncontext/ExtensionRoutesResponseWritingParityTest.java) |
| R2 | Un conflit de révision d'un policy pack | D1 | tâche 3.2 | `ExtensionRoutesResponseWritingParityTest#policyRoutesKeepTheirResponses` |
| R2 | Un dépassement du budget d'export, sous-type d'un conflit d'état | D1 | tâche 2.1 | `MorpheusHttpFailureResponsesTest#aCorrespondenceOfTheRouterIsExaminedBeforeTheCommonFamily` |
| R2 | Une entrée invalide de raisonnement | D2, D3 | tâche 3.2 | `ExtensionRoutesResponseWritingParityTest#reasoningRoutesKeepTheirResponses` |
| R3 | Un routeur ajouté avec sa propre échelle de catch | D4 | tâche 4.1 | [`HttpFailureStatusMappingArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/HttpFailureStatusMappingArchitectureTest.java)`#noHandlerOfTheLocalAdapterAnswersAFailureOfTheCommonFamilyByItself`, `#theRulesRefuseEveryFixtureThatAnswersAFailureItselfAndNoOther` |
| R3 | Une exemption devenue sans objet | D4 | tâches 4.1, 4.2 | `HttpFailureStatusMappingArchitectureTest#everyNamedFacadeAndTheTableStillTraceAnUnforeseenFailure` ; [`ProductionClassListsArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProductionClassListsArchitectureTest.java)`#everyListOfProductionClassesIsADebtCounterOrATableOfFacts` |

## Sources

- [`MorpheusHttpFailureResponses`](../../../morpheus-api/src/main/java/com/morpheus/api/transport/MorpheusHttpFailureResponses.java),
  [ARCH-0155](../../architecture/adr/ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) (un rôle
  est un paquet), [`../API.md`](../API.md), [OpenAPI](../reference/openapi/morpheus-v1.yaml).
