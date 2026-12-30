# Statut et code de chaque échec HTTP rendus par une seule table (`http-failure-status-mapping`)

Spec de référence : [`openspec/specs/http-failure-status-mapping/spec.md`](../../../openspec/specs/http-failure-status-mapping/spec.md)
· Relevé du 2026-12-17 sur `87bc7296` et le changement archivé `2026-12-24-map-every-http-failure-to-its-status-through-one-table`.

Vues relevées le 2026-12-24 sur `9edf499a`. L'entité de projet introuvable est relevée le 2026-12-30, avec le changement
`2026-12-30-answer-an-absent-project-or-change-the-same-way-everywhere`. R4, ses deux vues et la famille des refus d'état sont
relevées le 2026-12-30, avec le changement `2026-12-30-classify-named-synchronization-refusals-once`.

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
| R1 | Every handler of the local HTTP adapter SHALL answer a failure of the common family with the same status and code | refus nommé : son statut et son code (405 avec `Allow`) ; entité de projet introuvable : 404 `NOT_FOUND` ; entrée invalide : 400 `BAD_REQUEST` ; conflit de stockage, d'historique publié ou d'état : 409 `STATE_CONFLICT` ; tout autre échec : 500 `INTERNAL_ERROR` sans texte de l'échec, compté une fois | `[EXIGENCE]` |
| R2 | A router SHALL name its own failures before the common family, and only there | un routeur déclare ses correspondances propres (code, statut), examinées avant la famille commune ; une correspondance ne change pas la réponse d'un échec qu'elle ne nomme pas | `[EXIGENCE]` |
| R3 | The build SHALL refuse a handler of the HTTP adapter that maps a failure to a status by itself | la suite d'architecture échoue, en nommant la classe, quand un gestionnaire attrape un échec de la famille commune ou trace un échec imprévu hors de la table ; l'exemption du serveur distant est nommée avec sa raison | `[EXIGENCE]` |
| R4 | Un refus nommé par l'application appartient à une famille que les transports classent déjà | une exception de `morpheus-application` est une entrée invalide, un refus d'état ou une panne du store, hors d'une liste nommée avec ses raisons ; aucun transport n'énumère des refus pour leur donner la réponse de leur famille | `[EXIGENCE]` |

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
| 3 | `ProjectEntityNotFoundException` | 404 | `NOT_FOUND` | filtré ; il nomme la nature de l'entité et l'identifiant reçu |
| 4 | `IllegalArgumentException` | 400 | `BAD_REQUEST` | filtré |
| 5 | `KnowledgeStoreException`, `IllegalStateException` et leurs sous-types | 409 | `STATE_CONFLICT` | filtré |
| 6 | tout autre `RuntimeException` | 500 | `INTERNAL_ERROR` | `internal MORPHEUS API error`, fixe |

`ProjectEntityNotFoundException` `[EXISTANT VÉRIFIÉ]` étend `EntityNotFoundException`, qui est une `IllegalArgumentException` : elle est
examinée avant elle. Seule une entité d'un projet (projet, changement, exigence, référence externe) est un 404. Un policy pack, un
portefeuille ou une vue inconnus gardent le 400 que leur document OpenAPI déclare ; sous les mêmes routes, le projet absent d'une portée
évaluée est un 404, et l'existence d'un portefeuille évalué n'est pas vérifiée. Quel manque lève quel refus :
[`named-entity-resolution`](named-entity-resolution.md).

Les correspondances propres `[EXISTANT VÉRIFIÉ]` : policy et policy management, `PolicyConflictException` → 409
`REVISION_CONFLICT` ; query, `QueryValidationException` → 400 `QUERY_VALIDATION`, `QueryExportBudgetException` → 400
`QUERY_BUDGET_EXCEEDED`, `SavedViewConflictException` → 409 `REVISION_CONFLICT` ; reasoning, `IllegalArgumentException`
→ 400 `REASONING_VALIDATION`. Elles passent avant la famille commune parce que `PolicyConflictException`,
`QueryExportBudgetException` et `SavedViewConflictException` étendent `IllegalStateException` et `QueryValidationException`
étend `IllegalArgumentException`.

Le 500 du routeur de raisonnement porte le texte commun `internal MORPHEUS API error` `[DÉCISION]` (D3, option A).

### La famille d'un refus de l'application (R4)

`[EXISTANT VÉRIFIÉ]` Une exception de `morpheus-application` dit par son ancêtre ce qu'elle est : l'appelant a mal demandé
(`IllegalArgumentException`), l'état refuse (`IllegalStateException`) ou le store a échoué ou refuse (`KnowledgeStoreException`).
La CLI, HTTP et MCP classent ces trois familles, donc un refus ajouté à l'application est rendu sans modifier un adaptateur. Deux
endroits font exception : `McpCatalogTool#answer`, commun aux lectures du catalogue MCP, n'attrape pas `IllegalStateException`, donc une
lecture refuse par `KnowledgeStoreException` ; `MorpheusServerCli`, les commandes `server` de la CLI, ne classe que
`EntityNotFoundException`, `EntityStateException` et `IllegalArgumentException`, et rend tout autre échec en erreur interne, code 10.
Un transport ne nomme un refus que pour lui donner une réponse propre : un code (`REVISION_CONFLICT`), une projection publique de ses
détails (`IncompleteSourceScanException`, `IncompleteProjectReadException`).

`ApplicationRefusalFamilyArchitectureTest.OUTSIDE_THE_FAMILIES` nomme les exceptions qui ne sont d'aucune famille, avec leur raison :
une panne de la machine, ou un signal interne que son composant intercepte. La liste est exacte dans les deux sens. La règle ne
prouve ni que la famille choisie est la bonne, ni qu'un transport n'énumère pas des refus : la revue le lit.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui demande la réponse d'un échec, et qui l'écrit ? | API HTTP locale et distante ; Socle applicatif ; Gates et preuves | R1, R2, R3 | [ci-dessous](#qui-demande-la-réponse-dun-échec-et-qui-lécrit-) |
| Séquence | sequenceDiagram | Comment un échec levé sous un routeur devient-il une réponse ? | API HTTP locale et distante | R1, R2 | [ci-dessous](#comment-un-échec-levé-sous-un-routeur-devient-il-une-réponse-) |
| Classes | classDiagram | Pourquoi les correspondances propres passent-elles avant la famille commune ? | API HTTP locale et distante ; Requêtes et analyse ; Gouvernance et portefeuille ; Socle applicatif | R1, R2 | [ci-dessous](#pourquoi-les-correspondances-propres-passent-elles-avant-la-famille-commune-) |
| Composants | flowchart (composants, adaptation UML) | Qui classe un refus de l'application ? | Socle applicatif ; CLI et câblage ; API HTTP locale et distante ; Serveur MCP | R4 | [ci-dessous](#qui-classe-un-refus-de-lapplication-) |
| Domaine et ports | classDiagram | À quelle famille appartient chaque refus ? | Socle applicatif ; Ingestion et publication ; Gouvernance et portefeuille | R4 | [ci-dessous](#à-quelle-famille-appartient-chaque-refus-) |
| Activité | flowchart (activité, adaptation UML) | Quand la suite d'architecture refuse-t-elle un gestionnaire ? | Gates et preuves ; API HTTP locale et distante | R3 | [ci-dessous](#quand-la-suite-darchitecture-refuse-t-elle-un-gestionnaire-) |

Non applicables : états (un échec reçoit une réponse, sans cycle de vie) ; persistance (la table ne lit ni n'écrit aucune
donnée) ; paquets (l'ordre des paquets de `morpheus-api` ne change pas, `ApiPackageCyclesArchitectureTest` le tient) ; cas
d'utilisation (aucun acteur ni route ajoutés) ; déploiement et contexte (aucun nœud ni système externe).

### Qui demande la réponse d'un échec, et qui l'écrit ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart LR
    subgraph API["API HTTP locale et distante (morpheus-api)"]
        SRV["MorpheusHttpServer<br/>(local, aucune correspondance propre)"]
        subgraph OWN["routes.owncontext, OWN_FAILURES"]
            POL["MorpheusPolicyHttpRoutes<br/>MorpheusPolicyManagementHttpRoutes"]
            QRY["MorpheusQueryHttpRoutes"]
            REA["MorpheusReasoningHttpRoutes"]
        end
        TAB["MorpheusHttpFailureResponses<br/>(transport)"]
        ALW["MorpheusHttpAllowedMethods"]
        TXT["BoundaryFailureMessage"]
        TRC["UnforeseenFailureTrace"]
        WRI["MorpheusHttpResponseWriter"]
        REM["MorpheusRemoteHttpServer<br/>(façade, exemptée)"]
    end
    REC["OperationalRecorder<br/>(Socle applicatif)"]
    SRV -->|"answer(failure, chemin brut)"| TAB
    POL -->|answer| TAB
    QRY -->|answer| TAB
    REA -->|answer| TAB
    POL -->|send| WRI
    QRY -->|send| WRI
    REA -->|send| WRI
    TAB -->|"Allow d'un 405"| ALW
    TAB -->|texte filtré| TXT
    TAB -->|échec imprévu| TRC
    REM -->|son propre 500| TRC
    TRC -->|suppressed| REC
```

- La table décide et n'écrit pas : aucun trait ne la relie à l'écriture de la réponse. Le serveur local écrit par sa
  méthode `send`, chaque routeur par le writer partagé.
- Le serveur local construit sa table avec une liste vide ; chaque routeur construit la sienne avec sa liste
  `OWN_FAILURES`.
- Les routeurs `bodiless` et `shareddecoder` n'apparaissent pas : leur échec remonte jusqu'à `MorpheusHttpServer.handle`.
- La façade distante trace elle-même son échec imprévu ; c'est la seule classe que nomme `TRACING_FACADES`.

### Comment un échec levé sous un routeur devient-il une réponse ?

Type : sequenceDiagram · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant C as Client HTTP local
    participant R as Routeur owncontext
    participant T as MorpheusHttpFailureResponses
    participant W as MorpheusHttpResponseWriter
    C->>R: requête
    alt le service répond
        R->>W: send(statut, ApiSuccess)
    else le service lève un RuntimeException
        R->>T: answer(failure, chemin brut)
        alt correspondance propre (REVISION_CONFLICT, QUERY_VALIDATION, ...)
            T-->>R: statut et code du routeur
        else ApiFailure
            T-->>R: statut de l'échec, Allow si 405
        else ProjectEntityNotFoundException
            T-->>R: 404 NOT_FOUND
        else IllegalArgumentException
            T-->>R: 400 BAD_REQUEST
        else KnowledgeStoreException / IllegalStateException
            T-->>R: 409 STATE_CONFLICT
        else autre
            T->>T: UnforeseenFailureTrace.record
            T-->>R: 500 INTERNAL_ERROR
        end
        R->>R: Answer.applyAllow(en-têtes)
        R->>W: send(statut, ApiErrorEnvelope)
    end
    W-->>C: réponse
```

- L'ordre des branches est celui du code : la première qui reconnaît l'échec répond, les suivantes ne sont pas examinées.
- Seule la dernière branche compte l'échec, une fois, et son texte est fixe.
- `Answer.applyAllow` ne pose l'en-tête `Allow` que pour un 405.
- Le serveur local suit la même séquence, sans la première branche et avec sa propre méthode `send`.

### Pourquoi les correspondances propres passent-elles avant la famille commune ?

Type : classDiagram · Existant vérifié · Exigences R1, R2.

```mermaid
classDiagram
    class MorpheusHttpFailureResponses {
        -List~Mapping~ own
        +answer(RuntimeException, String) Answer
    }
    class Mapping {
        <<record>>
        Class type
        int status
        String code
    }
    class Answer {
        <<record>>
        int status
        ApiErrorEnvelope body
        Optional~String~ allow
        +applyAllow(Headers)
    }
    class RuntimeException
    class IllegalArgumentException {
        400 BAD_REQUEST
    }
    class ProjectEntityNotFoundException {
        404 NOT_FOUND
    }
    class IllegalStateException {
        409 STATE_CONFLICT
    }
    class KnowledgeStoreException {
        409 STATE_CONFLICT
    }
    class ApiFailure {
        son statut et son code
    }
    class QueryValidationException {
        400 QUERY_VALIDATION
    }
    class QueryExportBudgetException {
        400 QUERY_BUDGET_EXCEEDED
    }
    class SavedViewConflictException {
        409 REVISION_CONFLICT
    }
    class PolicyConflictException {
        409 REVISION_CONFLICT
    }
    MorpheusHttpFailureResponses "1" o-- "0..*" Mapping : examinées en premier
    MorpheusHttpFailureResponses ..> Answer : rend
    RuntimeException <|-- IllegalArgumentException
    RuntimeException <|-- IllegalStateException
    RuntimeException <|-- KnowledgeStoreException
    RuntimeException <|-- ApiFailure
    IllegalArgumentException <|-- ProjectEntityNotFoundException : par EntityNotFoundException
    IllegalArgumentException <|-- QueryValidationException
    IllegalStateException <|-- QueryExportBudgetException
    IllegalStateException <|-- SavedViewConflictException
    IllegalStateException <|-- PolicyConflictException
    Mapping ..> QueryValidationException
    Mapping ..> QueryExportBudgetException
    Mapping ..> SavedViewConflictException
    Mapping ..> PolicyConflictException
```

- `ProjectEntityNotFoundException` spécialise aussi un type de la famille commune : la table l'examine avant lui.
- Quatre échecs propres spécialisent un type de la famille commune : examinés après elle, ils recevraient `BAD_REQUEST` ou
  `STATE_CONFLICT`.
- Le routeur de raisonnement déclare `IllegalArgumentException` elle-même, avec le code `REASONING_VALIDATION`.
- `Mapping` refuse à la construction un statut hors de l'intervalle 400 à 599.

### Qui classe un refus de l'application ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R4.

```mermaid
flowchart LR
    subgraph APP["morpheus-application"]
        REF["refus nommés<br/>de l'application"]
        FAM["IllegalArgumentException,<br/>IllegalStateException ou<br/>KnowledgeStoreException"]
    end
    CLI["CliCommandRun"]
    API["MorpheusHttpFailureResponses"]
    MCP["outils MCP<br/>et McpToolFailure"]
    REF -->|étendent| FAM
    FAM -->|"code 2 ou 4"| CLI
    FAM -->|"400 ou 409"| API
    FAM -->|"résultat d'outil en erreur"| MCP
```

Chaque transport lit la famille, pas le refus. Une entité absente a sa réponse propre, examinée avant sa famille : code 3 et 404.

### À quelle famille appartient chaque refus ?

Type : classDiagram · Existant vérifié · Exigence R4.

```mermaid
classDiagram
    class RuntimeException
    class IllegalStateException {
        état refusé : 4, 409, échec d'outil
    }
    class KnowledgeStoreException {
        store : 4, 409, échec d'outil
    }
    class SyncStateConflictException {
        +expectedRevision() long
        +currentRevision() long
    }
    class IdentityCollisionException
    class IdentityContinuityException
    class SnapshotValidationException
    class PublishedHistoryException
    class PolicyConflictException
    class IncompleteSourceScanException
    RuntimeException <|-- IllegalStateException
    RuntimeException <|-- KnowledgeStoreException
    IllegalStateException <|-- SyncStateConflictException
    IllegalStateException <|-- IdentityCollisionException
    IllegalStateException <|-- IdentityContinuityException
    IllegalStateException <|-- SnapshotValidationException
    IllegalStateException <|-- PublishedHistoryException
    IllegalStateException <|-- PolicyConflictException
    IllegalStateException <|-- IncompleteSourceScanException
```

`IncompleteSourceScanException` représente aussi `IncompleteProjectReadException`, `AmbiguousChangeProposalException`,
`ProviderNotPackagedException` et `SyncBaselineInconsistentException`. Les entrées invalides, sans refus d'état, ne sont pas dessinées.

### Quand la suite d'architecture refuse-t-elle un gestionnaire ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R3.

```mermaid
flowchart TD
    A["HttpFailureStatusMappingArchitectureTest<br/>lit le bytecode de com.morpheus"] --> B{"classe de local ou de routes qui attrape<br/>un échec de stockage, d'historique ou d'état ?"}
    B -- oui --> X1["échec : méthode, type attrapé et ligne nommés"]
    B -- non --> C{"classe de com.morpheus.api qui appelle<br/>UnforeseenFailureTrace.record ?"}
    C -- "oui, ni la table ni TRACING_FACADES" --> X2["échec : appel et ligne nommés"]
    C -- "non, ou classe admise" --> D{"serveur local ou routeur owncontext<br/>qui dépend du writer sans la table ?"}
    D -- oui --> X3["échec : classe nommée"]
    D -- non --> E{"façade exemptée absente,<br/>ou qui ne trace plus ?"}
    E -- oui --> X4["échec : retirer l'exemption"]
    E -- non --> OK["suite verte"]
```

- Les quatre décisions sont quatre tests indépendants ; le diagramme les met à la suite pour la lecture, et un même
  gestionnaire peut en faire échouer plusieurs.
- Un sous-type d'un échec de la famille commune est refusé comme le type lui-même, dans un multi-catch aussi.
- Un `catch (IllegalArgumentException)` n'est pas refusé par la première décision, qui ne porte que sur les trois familles
  nommées.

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
| R1 | Un conflit de stockage sous une route policy | D1, D2 ; séquence, vue de classes | tâches 2.1, 2.2, 3.2 | [`MorpheusHttpFailureResponsesTest`](../../../morpheus-api/src/test/java/com/morpheus/api/transport/MorpheusHttpFailureResponsesTest.java)`#aStorageFailureIsAStateConflict` ; [`OwnContextFailureMappingTest`](../../../morpheus-api/src/test/java/com/morpheus/api/routes/owncontext/OwnContextFailureMappingTest.java)`#everyRouterAnswersAConflictOfStorageAndOfStateAsAStateConflict` |
| R1 | Un conflit d'historique publié sous un routeur | D2 ; séquence, vue de classes | tâches 3.1, 3.2 | `MorpheusHttpFailureResponsesTest#aPublishedHistoryFailureIsAStateConflict` ; `OwnContextFailureMappingTest#everyRouterAnswersAConflictOfPublishedHistoryAsAStateConflict` |
| R1 | Un échec imprévu | D3 ; séquence | tâches 2.1, 3.2 | `MorpheusHttpFailureResponsesTest#anUnforeseenFailureIsAnInternalErrorWithoutItsTextOrItsType`, `#anUnforeseenFailureIsCountedOnceAndNothingElseIs` ; [`UnforeseenFailureTraceTest`](../../../morpheus-api/src/test/java/com/morpheus/api/transport/UnforeseenFailureTraceTest.java) |
| R1 | Une méthode refusée | D1 ; séquence | tâches 2.1, 3.2 | `MorpheusHttpFailureResponsesTest#aRefusedMethodAnnouncesTheMethodsOfTheRoute` ; [`ExtensionRoutesResponseWritingParityTest`](../../../morpheus-api/src/test/java/com/morpheus/api/routes/owncontext/ExtensionRoutesResponseWritingParityTest.java) |
| R1 | Une entité de projet introuvable | séquence, vue de classes | `2026-12-30-answer-an-absent-project-or-change-the-same-way-everywhere`, tâches 4.1, 4.2 | `MorpheusHttpFailureResponsesTest#anAbsentEntityOfAProjectIsNotFoundWithItsIdentifier` ; sur chaque route : [`NamedEntityStatusTableTest`](../../../morpheus-api/src/test/java/com/morpheus/api/NamedEntityStatusTableTest.java) |
| R1 | Un policy pack inconnu garde sa réponse | vue de classes | idem | `MorpheusHttpFailureResponsesTest#anAbsentPolicyPackKeepsItsBadRequest` ; [`MorpheusPolicyAuditPagingHttpTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusPolicyAuditPagingHttpTest.java)`#aPageOutsideTheBoundsAnUnknownParameterAndAnUnknownPackAreRefused` |
| R2 | Un conflit de révision d'un policy pack | D1 ; séquence, vue de classes | tâche 3.2 | `ExtensionRoutesResponseWritingParityTest#policyRoutesKeepTheirResponses` |
| R2 | Un dépassement du budget d'export, sous-type d'un conflit d'état | D1 ; séquence, vue de classes | tâche 2.1 | `MorpheusHttpFailureResponsesTest#aCorrespondenceOfTheRouterIsExaminedBeforeTheCommonFamily` |
| R2 | Une entrée invalide de raisonnement | D2, D3 ; séquence, vue de classes | tâche 3.2 | `ExtensionRoutesResponseWritingParityTest#reasoningRoutesKeepTheirResponses` |
| R3 | Un routeur ajouté avec sa propre échelle de catch | D4 ; vue d'activité | tâche 4.1 | [`HttpFailureStatusMappingArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/HttpFailureStatusMappingArchitectureTest.java)`#noHandlerOfTheLocalAdapterAnswersAFailureOfTheCommonFamilyByItself`, `#theRulesRefuseEveryFixtureThatAnswersAFailureItselfAndNoOther` |
| R3 | Une exemption devenue sans objet | D4 ; vue d'activité | tâches 4.1, 4.2 | `HttpFailureStatusMappingArchitectureTest#everyNamedFacadeAndTheTableStillTraceAnUnforeseenFailure` ; [`ProductionClassListsArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProductionClassListsArchitectureTest.java)`#everyListOfProductionClassesIsADebtCounterOrATableOfFacts` |
| R4 | Un refus ajouté hors famille | vue des familles | `2026-12-30-classify-named-synchronization-refusals-once` | [`ApplicationRefusalFamilyArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ApplicationRefusalFamilyArchitectureTest.java)`#everyExceptionOfTheApplicationDescendsFromAFamily` (violation plantée vue rouge, puis retirée), `#theRuleRefusesTheFixturesOutsideTheFamiliesAndNoOtherAndNamesTheFamilies`, `#everyExceptionNamedOutsideTheFamiliesIsStillOutsideThemAndSaysWhy` |
| R4 | Un refus ajouté dans sa famille | composants, vue des familles | idem | `MorpheusHttpFailureResponsesTest#aRefusalTheTableDoesNotKnowIsAnsweredByItsFamilyAndNotCounted` ; [`CliInternalErrorCountTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/command/CliInternalErrorCountTest.java)`#aRefusalTheFrameDoesNotKnowIsAStateErrorByItsFamilyAndIsNotCounted` ; les trois surfaces : [`SynchronizationRefusalOnEverySurfaceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/SynchronizationRefusalOnEverySurfaceTest.java) |
| R4 | Un code propre garde sa priorité | vue de classes | idem | `OwnContextFailureMappingTest#thePolicyRoutersKeepTheirOwnCodeForAStaleRevision` ; `ExtensionRoutesResponseWritingParityTest#policyRoutesKeepTheirResponses` |

## Sources

- [`MorpheusHttpFailureResponses`](../../../morpheus-api/src/main/java/com/morpheus/api/transport/MorpheusHttpFailureResponses.java),
  [ARCH-0155](../../architecture/adr/ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) (un rôle
  est un paquet), [`../API.md`](../API.md), [OpenAPI](../reference/openapi/morpheus-v1.yaml).
