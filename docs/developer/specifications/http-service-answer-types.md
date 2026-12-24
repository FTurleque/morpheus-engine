# Réponses typées des services de l'adaptateur HTTP (`http-service-answer-types`)

Spec de référence : [`openspec/specs/http-service-answer-types/spec.md`](../../../openspec/specs/http-service-answer-types/spec.md),
issue de l'archive `2026-12-18-type-the-answers-of-the-http-adapter-services` · Relevé du 2026-12-17 sur `6a3250d6` et ce
changement.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Les services `*ApiService` de `com.morpheus.api` rendaient leurs réponses sous le type `Object` : 91 méthodes publiques,
dans 15 des 19 services. Le type réel existait à chaque site (carte de `PayloadMap`, vue publique, page, record de
résultat) et il était effacé au retour : le compilateur ne voyait ni un changement de forme ni une façade
`MorpheusApiService` qui déléguerait à une méthode d'une autre forme. Cette capacité fixe que chaque méthode publique
d'un service déclare ce qu'elle rend, et que ce typage ne change aucune réponse HTTP.

- **Acteurs** : le contributeur qui modifie un service ou un routeur HTTP. Le client HTTP n'observe aucun changement.
- **Inclus** : les méthodes publiques des classes `*ApiService` du paquet `com.morpheus.api`, leurs appelants dans
  `com.morpheus.api.routes`, une règle d'architecture.
- **Exclus** : l'enveloppe `ApiSuccess`, dont le champ `data` reste un `Object` parce qu'elle porte toutes les
  réponses ; les projections des types partagés, déjà écrites une fois par `PublicPayloads`
  ([`public-surface-convergence`](public-surface-convergence.md)) ; les types de réponse de la CLI et du MCP.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A public method of an HTTP adapter service SHALL declare the type of the answer it returns | aucune méthode publique d'un `*ApiService` ne déclare `Object` ; la suite d'architecture échoue en nommant la classe et la méthode | `[DÉCISION]` |
| R2 | Typing the answer of an HTTP adapter service SHALL change no HTTP response | ni statut, ni en-tête, ni corps ; le contenu comparé entre HTTP, MCP et CLI reste convergent | `[EXISTANT VÉRIFIÉ]` |

## Comportement détaillé

Le type déclaré est le type statique de ce que la méthode rend déjà `[DÉCISION]` (D2) : `Map<String, Object>` pour une
carte de `PayloadMap` ou une page de `PagedEnvelope`, la vue publique de l'application (`PolicyPublicViews`,
`QueryPublicViews`, `PortfolioPublicViews`), `List<...>` d'une vue, un record de résultat (`MutationView`,
`AugmentedContextResult`, `ChangeOrchestrationState`). Aucun objet de réponse nouveau n'est construit.

Quatre sites n'avaient pas de type à déclarer, parce que l'expression rendue était elle-même un `Object` ; ils portent
désormais le type que le code savait déjà :

- **Portfolio** : les onze méthodes passaient par `PortfolioPublicViews.project(Object)`, un répartiteur qui rend
  `Object`. Chacune appelle maintenant la projection de son type (`portfolio`, `membership`, `freshness`, `reference`,
  `overview`, `conflict`, `traversal`), la même que le répartiteur choisissait ; une liste se projette élément par
  élément, comme le répartiteur le faisait.
- **Vues d'une policy** : `evaluate` rend soit le rapport d'un pack, soit le rapport de gouvernance. Les deux records
  implémentent `PolicyPublicViews.EvaluationView`, une interface scellée sans membre.
- **Vues d'une vue enregistrée** : `QueryPublicViews.savedView(SavedViewEntry)` rend soit la vue lisible, soit la vue
  dégradée qui dit pourquoi elle est illisible. Les deux records implémentent `QueryPublicViews.SavedViewEntryView`, et
  `savedViews` rend `List<SavedViewEntryView>`.
- **Assistants privés** : les assistants `page` et `project`, qui rendaient `Object`, rendent `Map<String, Object>`.

La règle `HttpServiceAnswerTypesArchitectureTest` `[EXISTANT VÉRIFIÉ]` lit le bytecode : une méthode publique, déclarée
dans une classe du paquet `com.morpheus.api` dont le nom finit par `ApiService`, n'a pas `Object` pour type de retour
brut. Une méthode générique effacée en `Object` est refusée aussi ; une méthode non publique n'est pas jugée. Elle
n'a pas de jumelle textuelle : l'interdit ne porte sur aucune constante, et un texte `public Object` ne verrait pas
`<T> T`. Elle n'a aucune exception et aucun fichier de plafond.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | `flowchart` (composants, adaptation UML) | Où le type de la réponse est-il déclaré ? | Socle applicatif ; Gouvernance et portefeuille ; Requêtes et analyse ; API HTTP locale et distante ; Gates et preuves | R1, R2 | [ci-dessous](#où-le-type-de-la-réponse-est-il-déclaré-) |
| Classes | `classDiagram` (UML) | Comment un service rend-il deux formes sous un seul type ? | Gouvernance et portefeuille ; Requêtes et analyse | R1, R2 | [ci-dessous](#comment-un-service-rend-il-deux-formes-sous-un-seul-type-) |
| Activité | `flowchart` (activité, adaptation UML) | Que juge la règle, et quand échoue-t-elle ? | Gates et preuves | R1 | [ci-dessous](#que-juge-la-règle-et-quand-échoue-t-elle-) |

Non applicables : séquence (le typage est vérifié à la compilation et ne change aucun échange HTTP) ; états (une réponse n'a pas de cycle de vie) ; persistance (aucune donnée n'est écrite) ; paquets (la règle choisit le seul paquet des services, la frontière des paquets relève d'ADR-0155) ; cas d'utilisation (le client n'observe rien) ; déploiement et contexte (aucun processus ni système externe concerné).

### Où le type de la réponse est-il déclaré ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph app["Socle applicatif, Gouvernance et portefeuille, Requêtes et analyse"]
        V["Vues publiques<br/>PolicyPublicViews, QueryPublicViews, PortfolioPublicViews"]
        M["PayloadMap, PagedEnvelope"]
        J["CanonicalJsonSerializer"]
    end
    subgraph api["API HTTP locale et distante"]
        S["Services ApiService<br/>méthodes publiques typées"]
        F["MorpheusApiService<br/>façade typée"]
        R["Routeurs"]
        E["ApiSuccess (data : Object)"]
        W["MorpheusHttpResponseWriter"]
    end
    subgraph gates["Gates et preuves"]
        G["HttpServiceAnswerTypesArchitectureTest"]
    end
    V -->|"type statique"| S
    M -->|"type statique"| S
    S -->|"même type"| F
    S --> R
    F --> R
    R --> E
    E --> W
    W --> J
    G -.->|"refuse un retour Object"| S
```

Chaque flèche entre une vue, un service et un routeur porte un type vérifié par le compilateur. Le serveur sérialise par le
type dynamique : l'enveloppe garde un `Object` et le type déclaré en amont n'y change rien.

### Comment un service rend-il deux formes sous un seul type ?

Type : classDiagram (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
classDiagram
    class EvaluationView {
        <<sealed interface>>
    }
    class ReportView {
        <<record>>
        boolean dryRun
        String decision
        List~RuleResultView~ rules
    }
    class GovernanceReportView {
        <<record>>
        ScopeView scope
        String decision
        List~ReportView~ packs
    }
    class SavedViewEntryView {
        <<sealed interface>>
    }
    class SavedViewView {
        <<record>>
    }
    class UnreadableSavedViewView {
        <<record>>
        String unreadableReason
    }
    EvaluationView <|.. ReportView
    EvaluationView <|.. GovernanceReportView
    GovernanceReportView o-- ReportView : packs
    SavedViewEntryView <|.. SavedViewView
    SavedViewEntryView <|.. UnreadableSavedViewView
```

La première famille est imbriquée dans `PolicyPublicViews`, la seconde dans `QueryPublicViews` ; seuls les champs utiles à la
question sont montrés. Les deux interfaces n'ont aucun membre : elles nomment l'alternative pour le compilateur, et le JSON
rendu reste celui du record concret.

### Que juge la règle, et quand échoue-t-elle ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart TD
    A["Importer les classes de production<br/>de com.morpheus.api"] --> B{"Une méthode publique de service<br/>est-elle sélectionnée ?"}
    B -- non --> X1["Échec : la règle passerait sur rien"]
    B -- oui --> C["Pour chaque méthode d'une classe<br/>dont le nom finit par ApiService"]
    C --> D{"Méthode publique ?"}
    D -- non --> I["Non jugée"]
    D -- oui --> E{"Type de retour brut = Object ?"}
    E -- non --> OK["Conforme"]
    E -- oui --> X2["Échec : classe et méthode nommées,<br/>remède indiqué"]
```

Le type brut couvre aussi une méthode générique `<T> T`, effacée en `Object`. La règle ne réécrit aucun fichier et n'a aucune
liste d'exceptions.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Deux sites de routeur gardent un `Object` parce qu'ils portent deux types : la variable
  `response` de `MorpheusReasoningHttpRoutes` (liste d'adaptateurs ou résultat d'analyse) et l'interface privée
  `Handler` de `MorpheusPolicyManagementHttpRoutes`. Ce ne sont pas des méthodes de service.
- `[EXISTANT VÉRIFIÉ]` Les composantes de type `Object` des records `RegistrationResult` ne sont pas des types de
  retour de méthode : la règle ne les juge pas.
- `[DÉCISION]` D1, option A prise par défaut : typer les 91 méthodes dans ce changement, règle sans exception ni
  plafond, parce que le typage est mécanique et qu'un plafond demanderait une clé de gouvernance de plus.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Un service ajouté rend Object | activité ; D1, D3 | tâche 2.1 | [`HttpServiceAnswerTypesArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/HttpServiceAnswerTypesArchitectureTest.java)`#aServiceThatReturnsObjectIsRefusedByNameWithTheRemedy`, `#aPublicServiceMethodDeclaresTheTypeOfItsAnswer` |
| R1 | Une méthode non publique | activité ; D3 | tâche 2.1 | `HttpServiceAnswerTypesArchitectureTest#aMethodThatIsNotPublicIsNotJudged` |
| R1 | La règle a quelque chose à juger | activité ; D3 | tâche 2.1 | `HttpServiceAnswerTypesArchitectureTest#theRuleHasServicesToJudge` ; [`AnEmptyArchitectureRuleFailsTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AnEmptyArchitectureRuleFailsTest.java) |
| R2 | Les réponses figées restent identiques | composants, classes ; D2 | tâche 2.2 | [`ExtensionRoutesResponseWritingParityTest`](../../../morpheus-api/src/test/java/com/morpheus/api/routes/owncontext/ExtensionRoutesResponseWritingParityTest.java) ; les tests `MorpheusApi*IntegrationTest` et `Morpheus*ApiContractTest` de `morpheus-api`, valeurs attendues inchangées |
| R2 | Le contenu partagé reste convergent | D2 | tâche 2.2 | [`PublicPayloadConvergenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PublicPayloadConvergenceTest.java) ; `SharedDomainProjectionArchitectureTest` |

## Sources

- [`MorpheusApiService`](../../../morpheus-api/src/main/java/com/morpheus/api/MorpheusApiService.java),
  [ARCH-0155](../../architecture/adr/ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) (un rôle
  est un paquet ; aucun service n'est un type d'entrée), [`../API.md`](../API.md).
