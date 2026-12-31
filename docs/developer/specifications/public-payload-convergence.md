# Convergence du contenu des réponses publiques (`public-payload-convergence`)

Spec de référence : [`openspec/specs/public-payload-convergence/spec.md`](../../../openspec/specs/public-payload-convergence/spec.md)
· Relevé du 2026-12-24 sur `9edf499a`.
· Vues relevées le 2026-12-24 sur `9edf499a`.
· Résultats de l'application (R5, R6) : changement `2026-12-30-project-sync-and-change-status-once`, relevé du 2026-12-30.

## Objet et périmètre

À quoi ressemble une valeur du domaine, ou un résultat calculé par l'application, quand un transport le montre, à qui
appartient cette forme, et ce qui prouve que deux transports montrent la même.

- **Acteurs** : client qui lit une réponse HTTP, MCP ou CLI ; mainteneur qui ajoute une clé à une forme.
- **Inclus** : les types du domaine que plusieurs transports montrent, leur projection unique, la comparaison des
  réponses, l'interdit d'une projection privée ; la fraîcheur d'un projet, l'état et les conditions bloquantes d'un
  changement, que HTTP et MCP montrent avec la même forme.
- **Exclus** : l'enveloppe de chaque transport (page, membre de détail, contenu MCP, membre HTTP `data`) ; un type montré
  par un seul transport ; la comparaison des routes, commandes et outils (voir
  [`public-surface-convergence`](public-surface-convergence.md)) ; la construction de la carte (voir
  [`payload-map-construction`](payload-map-construction.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A domain type shown on more than one transport SHALL have one public shape | clés et valeurs définies une fois ; liste explicite des types et de leurs transports | `[EXIGENCE]` — écart pour la CLI |
| R2 | The transports SHALL be compared on the content of their answers | une fixture publiée, chaque type lu par chaque transport ; un écart nomme le type, la clé et les deux transports | `[EXIGENCE]` |
| R3 | A transport adapter SHALL NOT declare its own projection of a shared domain type | une méthode d'adaptateur qui projette un type partagé est refusée, quel que soit son nom | `[EXIGENCE]` — écart pour la CLI |
| R4 | Sharing the shapes SHALL NOT change a public answer | aucune réponse, ligne du manifeste ni opération OpenAPI ne change | `[EXIGENCE]` — libellé de migration |
| R5 | Un résultat de l'application montré par deux transports a une seule projection | clés, valeurs et écriture d'une absence définies dans `morpheus-application` ; liste explicite des résultats | `[EXIGENCE]` |
| R6 | L'état d'un changement et son snapshot viennent d'une seule lecture | la réponse porte le snapshot sur lequel ses constats ont été calculés | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Propriétaire** : `PublicPayloads` (`morpheus-application/src/main/java/com/morpheus/application/payload/`), une
  méthode statique par type, écrite avec `PayloadMap`. Un identifiant est son texte canonique, un état son nom ; une clé
  ou un identifiant optionnel absent s'écrit comme la chaîne vide. Le paquet ne dépend que du domaine et de
  `com.morpheus.application.foundation`.
- **Types partagés** (`SharedDomainProjectionArchitectureTest.SHARED_TYPES`, liste qui fait foi) : HTTP et MCP montrent
  spécification, exigence et scénario ; HTTP, MCP et CLI montrent changement, contrainte, critère d'acceptation, décision
  et tâche. `PublicPayloads.requirementVersion` enveloppe en plus une version d'exigence.
- **Appelants** : dans `morpheus-api`, les services de lecture des spécifications, des exigences, de l'historique et des
  changements ; dans `morpheus-mcp`, `MorpheusSpecificationMcpTools`, `MorpheusRequirementMcpTools` et
  `MorpheusChangeMcpTools`. La CLI n'appelle pas `PublicPayloads`.
- **Formes propres à la CLI** : ses commandes écrivent leurs propres records. Les écarts sont nommés, pas égalisés :

  | Type | Écart de la CLI | Constante de `PublicPayloadConvergenceTest` |
  |---|---|---|
  | changement | pas de clé `projectId` | `CLI_OMITTED_KEYS` |
  | changement, tâche | `key` absente écrite `null` au lieu de `""` | `CLI_ABSENT_AS_NULL_KEYS` |
  | critère d'acceptation | `requirementId` ou `changeId` absent écrit `null` au lieu de `""` | `CLI_ABSENT_AS_NULL_KEYS` |

- **Comparaison** (`PublicPayloadConvergenceTest`) : `openspec-basic` est enregistrée et publiée par la CLI dans une base
  temporaire ; `synthetic-basic`, qui porte des critères d'acceptation, y est publiée par le service d'import. Le serveur
  HTTP local, les outils MCP et la CLI répondent ensuite depuis cette base. Chaque question nomme l'enveloppe à retirer,
  puis les formes sont rapprochées par `id` et comparées clé par clé.

### Résultats de l'application

`[EXISTANT VÉRIFIÉ]` :

| Résultat | Route HTTP et outil MCP | Propriétaire de la forme |
|---|---|---|
| fraîcheur (`SyncFreshness`) | `GET …/sync-status`, `get_sync_status` | `SyncFreshnessPublicView`, paquet `com.morpheus.application.sync` |
| état d'un changement (`ActiveChangeCompleteness`) | `GET …/changes/{changeId}/status`, `get_change_status` | `ChangeCompletenessPublicView.status`, paquet `com.morpheus.application.quality` |
| conditions bloquantes, faits de cycle de vie, constats | `GET …/changes/{changeId}/blocking-conditions`, `get_blocking_conditions` | `ChangeCompletenessPublicView.blockingConditions` |

- **Valeur absente** : `unknown` pour ce qu'aucune synchronisation n'a établi, `none` pour l'absence de reconstruction en
  attente, chaîne vide pour la confiance d'un constat. `lifecycleState` vaut `UNAVAILABLE` : l'état n'est pas déduit.
- **Une vue à côté de son type** : `PublicPayloads` ne connaît que le domaine ; un résultat de l'application a sa classe
  `…PublicView` dans son propre paquet, comme `ProjectSynchronizationPublicView`.
- **Un seul snapshot** : `ChangeCompletenessService.assessActiveChange` lit le snapshot `ACTIVE` une fois, évalue le seul
  changement demandé sur son contenu en cours et rend l'identifiant avec la complétude. Un projet ou un
  snapshot absent, un changement absent ou archivé suivent [`named-entity-resolution`](named-entity-resolution.md).
- **Interdit** : une méthode de `morpheus-api`, `morpheus-mcp` ou `morpheus-cli` qui lit une composante d'un type de
  `SharedDomainProjectionArchitectureTest.SHARED_RESULTS` est refusée, par appel ou par référence de méthode, dans une
  lambda comme dans un gestionnaire. La règle lit le type qui déclare l'accès compilé : elle ne voit ni un record remis tel quel à un
  sérialiseur, ni une valeur lue par réflexion ou par un autre type de l'application qui en porte déjà la copie.
- **Forme propre à la CLI** : `sync-status --json` écrit une absence `null` et l'âge en nombre ; `MorpheusSyncStatusCli` est
  nommée pour cela dans `ADAPTER_SHAPES_DIFFERING_FROM_THE_SHARED_ONE`. Une entrée qui ne lit plus aucun type partagé est refusée.
- **Comparaison** : l'âge (`ageSeconds`) est la seule valeur qui peut différer entre deux lectures ;
  `PublicPayloadConvergenceTest.VALUES_OF_THE_INSTANT` la nomme, et un âge n'y égale jamais une absence.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Où la forme d'un type partagé est-elle écrite, et qui l'emploie ? | Socle applicatif, API HTTP locale et distante, Serveur MCP, CLI et câblage | R1, R3 | [ci-dessous](#où-la-forme-dun-type-partagé-est-elle-écrite-et-qui-lemploie-) |
| Séquence | sequenceDiagram (UML) | Comment la même exigence arrive-t-elle avec la même forme par HTTP et par MCP ? | API HTTP locale et distante, Serveur MCP, Requêtes et analyse, Socle applicatif | R1 | [ci-dessous](#comment-la-même-exigence-arrive-t-elle-avec-la-même-forme-par-http-et-par-mcp-) |
| Composants | flowchart (composants, adaptation UML) | Où la forme d'un résultat de l'application est-elle écrite ? | API HTTP locale et distante, Serveur MCP, CLI et câblage, Ingestion et publication, Requêtes et analyse | R5 | [ci-dessous](#où-la-forme-dun-résultat-de-lapplication-est-elle-écrite-) |
| Séquence | sequenceDiagram (UML) | D'où vient le snapshot nommé par la réponse ? | API HTTP locale et distante, Serveur MCP, Requêtes et analyse, Persistance | R6 | [ci-dessous](#doù-vient-le-snapshot-nommé-par-la-réponse-) |
| Domaine et ports | classDiagram (UML) | Quels types portent la forme partagée d'un résultat ? | Ingestion et publication, Requêtes et analyse | R5, R6 | [ci-dessous](#quels-types-portent-la-forme-partagée-dun-résultat-) |
| Activité | flowchart (activité, adaptation UML) | Comment le build compare-t-il les réponses, et que refuse-t-il ? | Gates et preuves | R2, R3, R5 | [ci-dessous](#comment-le-build-compare-t-il-les-réponses-et-que-refuse-t-il-) |

Non applicables : états et persistance (une projection ne garde rien) ; paquets (la vue de composants nomme
les paquets et le sens des dépendances) ; cas d'utilisation, déploiement et contexte (aucun acteur ni nœud nouveau).

### Où la forme d'un type partagé est-elle écrite, et qui l'emploie ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R3.

```mermaid
flowchart LR
    H["services de lecture<br/>com.morpheus.api"]
    M["outils de contenu<br/>com.morpheus.mcp"]
    C["commandes de contenu<br/>com.morpheus.cli.command"]
    CV["records de vue de la CLI"]
    P["PublicPayloads<br/>com.morpheus.application.payload"]
    B["PayloadMap<br/>com.morpheus.application.foundation"]
    D["types du domaine"]
    H --> P
    M --> P
    P --> B
    P --> D
    C --> CV
    CV --> D
    H -.->|"projection privée refusée"| D
    M -.->|"projection privée refusée"| D
```

Une clé ajoutée à `PublicPayloads` atteint HTTP et MCP sans toucher aux adaptateurs. Elle n'atteint pas la CLI, dont les
vues sont écrites à part. Les services lisent bien les types du domaine : ce qui est refusé est une méthode qui en projette
un.

### Comment la même exigence arrive-t-elle avec la même forme par HTTP et par MCP ?

Type : séquence UML · Existant vérifié (`MorpheusSpecificationQueryApiService`, `MorpheusSpecificationMcpTools`) ·
Exigence R1.

```mermaid
sequenceDiagram
    actor W as Client HTTP
    actor A as Client MCP
    participant H as Service HTTP
    participant T as Outil MCP
    participant Q as Service de lecture de l'application
    participant P as PublicPayloads
    W->>H: GET …/specifications/{id}/context
    H->>Q: lire le contexte publié
    alt lecture refusée
        Q-->>H: exception
        H-->>W: enveloppe d'erreur, aucune forme
    else contexte trouvé
        Q-->>H: types du domaine
        H->>P: requirement(exigence)
        P-->>H: id, specificationId, key, title, statement
        H-->>W: enveloppe data, page d'exigences
    end
    A->>T: get_specification_context
    T->>Q: lire le contexte publié
    Q-->>T: types du domaine
    T->>P: requirement(exigence)
    P-->>T: mêmes clés, mêmes valeurs
    T-->>A: contenu texte MCP, page d'exigences
```

Seule l'enveloppe diffère entre les deux réponses. Un refus ne passe pas par `PublicPayloads` : sa forme appartient à
chaque transport.

### Où la forme d'un résultat de l'application est-elle écrite ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigence R5.

```mermaid
flowchart LR
    http["MorpheusProjectSyncApiService et MorpheusDiagnosticsApiService"]
    mcp["MorpheusSyncStatusMcpTools et MorpheusChangeMcpTools"]
    cli["MorpheusSyncStatusCli"]
    clishape["record de vue de la CLI"]
    subgraph app["morpheus-application"]
        fresh["sync.SyncFreshnessPublicView"]
        comp["quality.ChangeCompletenessPublicView"]
        results["types de SHARED_RESULTS"]
    end
    http --> fresh
    http --> comp
    mcp --> fresh
    mcp --> comp
    fresh --> results
    comp --> results
    cli --> clishape
    cli -->|"lecture nommée, forme différente"| results
    http -.->|"lecture refusée"| results
    mcp -.->|"lecture refusée"| results
```

Un adaptateur demande le résultat et le remet à sa vue : il garde la lecture de ses arguments et son enveloppe.

### D'où vient le snapshot nommé par la réponse ?

Type : séquence UML · Existant vérifié · Exigence R6.

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as Client HTTP ou agent
    participant Surface as MorpheusDiagnosticsApiService ou MorpheusChangeMcpTools
    participant Service as ChangeCompletenessService
    participant Store as Ports de lecture du snapshot
    participant Vue as ChangeCompletenessPublicView
    Appelant->>Surface: état du changement C du projet P
    Surface->>Service: assessActiveChange(P, C)
    Service->>Store: projet P, puis snapshot ACTIVE
    alt projet ou snapshot absent
        Service-->>Surface: refus nommé
        Surface-->>Appelant: réponse de named-entity-resolution
    else S1 est ACTIVE
        Service->>Store: contenu en cours de S1
        alt C non trouvé dans ce contenu
            Service->>Store: rangement de C dans S1
            Store-->>Service: absent ou archivé
            Service-->>Surface: refus nommé, qui dit lequel des deux
            Surface-->>Appelant: réponse de named-entity-resolution
        else C présent
            Service->>Store: exigences CURRENT et liens AFFECTS de C dans S1
            Service-->>Surface: ActiveChangeCompleteness(S1, complétude)
            Surface->>Vue: status ou blockingConditions
            Vue-->>Surface: clés et valeurs
            Surface-->>Appelant: réponse sur S1
        end
    end
```

Une publication de S2 après la lecture du snapshot `ACTIVE` ne change ni l'identifiant ni les constats : S1 est immuable.

### Quels types portent la forme partagée d'un résultat ?

Type : classes UML · Existant vérifié · Exigences R5, R6.

```mermaid
classDiagram
    class ChangeCompletenessService {
        +assessActiveChange(ProjectSpecificationId, ChangeId) ActiveChangeCompleteness
    }
    class ActiveChangeCompleteness {
        <<record>>
        +snapshotId KnowledgeSnapshotId
        +assessment ChangeCompletenessAssessment
    }
    class ChangeCompletenessPublicView {
        +status(ActiveChangeCompleteness) Map
        +blockingConditions(ActiveChangeCompleteness) Map
    }
    class SyncFreshness {
        <<record>>
    }
    class SyncFreshnessPublicView {
        +of(SyncFreshness) Map
    }
    ChangeCompletenessService ..> ActiveChangeCompleteness : rend
    ChangeCompletenessPublicView ..> ActiveChangeCompleteness : projette
    SyncFreshnessPublicView ..> SyncFreshness : projette
```

### Comment le build compare-t-il les réponses, et que refuse-t-il ?

Type : activité (organigramme, adaptation UML) · Existant vérifié (`PublicPayloadConvergenceTest`,
`SharedDomainProjectionArchitectureTest`) · Exigences R2, R3, R5.

```mermaid
flowchart TD
    A["deux fixtures publiées et un projet jamais synchronisé<br/>dans une base temporaire"] --> B["chaque type partagé lu par HTTP, MCP et CLI,<br/>chaque résultat partagé par HTTP et MCP"]
    B --> C["enveloppe nommée retirée,<br/>formes rapprochées par ce qui les identifie"]
    C --> D{"HTTP et MCP :<br/>mêmes clés et valeurs ?"}
    D -- non --> X1["échec : type, clé, transports"]
    D -- "oui, type du domaine" --> E{"CLI : seuls les écarts<br/>nommés ?"}
    D -- "oui, résultat" --> F
    E -- non --> X1
    E -- oui --> F{"chaque type de SHARED_TYPES et de SHARED_RESULTS<br/>comparé sur une valeur ?"}
    F -- non --> X2["échec : types non exercés"]
    F -- oui --> OK["transports convergents"]
    G["méthodes des adaptateurs"] --> H{"seul paramètre : un type partagé,<br/>hors des formes listées ?"}
    H -- oui --> X3["échec : classe et méthode"]
    H -- non --> J{"lit une composante d'un résultat partagé,<br/>hors des formes listées ?"}
    J -- oui --> X3
    J -- non --> OK
```

Pour un type du domaine, la règle d'architecture voit une copie sous n'importe quel nom, mais pas une forme construite dans
une lambda : la comparaison des réponses la voit, si une fixture l'atteint. Pour un résultat, la règle porte sur la lecture
de ses composantes : elle voit aussi la lambda et la copie écrite dans un gestionnaire, mais pas un record remis tel quel à un
sérialiseur, que la comparaison voit. Aucun écart n'est corrigé par le test.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Écart avec R1.** La spec exige que chaque transport qui montre un type emploie la définition
  commune ; la CLI montre cinq types par ses propres records. `[QUESTION]` Aligner la sortie JSON de la CLI (ordre des
  clés, valeur absente `null` ou `""`) change un contrat public : la décision est laissée ouverte par la tâche 3.3 du
  changement d'origine.
- `[EXISTANT VÉRIFIÉ]` **Écart avec R3.** Deux méthodes de la CLI, `MorpheusChangeCli.changeView` et
  `MorpheusAcceptanceCriteriaCli.view`, sont admises par `ADAPTER_SHAPES_DIFFERING_FROM_THE_SHARED_ONE`, avec leur raison ;
  la spec ne prévoit pas d'exception. Les contraintes, décisions et tâches de la CLI sont construites dans des lambdas, que
  la règle ne voit pas.
- `[EXISTANT VÉRIFIÉ]` La règle retient une méthode dont le type partagé est le **seul** paramètre, sans regarder ce qu'elle
  rend. Une projection à deux paramètres lui échappe ; une méthode qui ne projette rien serait refusée.
- `[EXISTANT VÉRIFIÉ]` La spec demande « one published fixture » ; le test en publie deux, car `openspec-basic` ne porte
  aucun critère d'acceptation.
- `[EXISTANT VÉRIFIÉ]` R4 décrit le déplacement des projections, achevé. La règle permanente est tenue par les suites des
  adaptateurs, sans test dédié.
- `[EXISTANT VÉRIFIÉ]` Les formes ne sont pas comparées aux schémas OpenAPI : une clé absente du contrat documenté ne fait
  échouer aucun des deux tests cités ici.

## Traçabilité

Abréviations : `C` = `PublicPayloadConvergenceTest`, `S` = `SharedDomainProjectionArchitectureTest`. Archive =
`2026-11-05-project-shared-domain-types-to-one-public-shape`. Résultats = `2026-12-30-project-sync-and-change-status-once`.

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | A requirement on two transports | séquence | Archive, 2.1, 3.2 | [`C`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PublicPayloadConvergenceTest.java)`#httpAndMcpShowEverySharedTypeWithTheSameKeysAndValues` |
| R1 | A field is added to a shared shape | composants | Archive, 3.1 | par construction : [`S`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SharedDomainProjectionArchitectureTest.java)`#noMethodOfATransportAdapterProjectsASharedDomainTypeOfItsOwn` ; clés de chaque forme : [`PublicPayloadsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/payload/PublicPayloadsTest.java) ; ne vaut pas pour la CLI |
| R1 | (liste explicite des types) | composants | Archive, 1.3 | `S#theProjectionsProjectEverySharedType` |
| R2 | One transport alters a shape on its way out | activité | Archive, 2.2 | `C#httpAndMcpShowEverySharedTypeWithTheSameKeysAndValues`, `#theComparisonNamesTheTypeTheKeyAndTheTwoTransports`, `#theCliDiffersFromTheSharedShapeByTheNamedKeysOnly` |
| R2 | A shared type nobody compares | activité | Archive, 2.1 | mêmes méthodes (types exercés comparés à `SHARED_TYPES`) ; pas de fixture négative |
| R3 | A pasted projection | activité | Archive, 2.3, 3.4 | `S#noMethodOfATransportAdapterProjectsASharedDomainTypeOfItsOwn` ; violation plantée consignée en 3.4 |
| R3 | An adapter-only type | activité | Archive, 2.3 | `S#noMethodOfATransportAdapterProjectsASharedDomainTypeOfItsOwn`, par construction ; pas de test à rebours |
| R3 | (formes propres listées) | — | Archive, 3.3 | `S#everyListedAdapterShapeStillReadsASharedTypeAndSaysHowItDiffers` |
| R3 | (dépendances du propriétaire) | composants | Archive, 3.4 | `S#theProjectionsDependOnTheDomainAndThePayloadBuilderOnly` |
| R4 | The adapter suites and the contracts | — | Archive, 3.2, 4.1 | suites de `morpheus-api` et `morpheus-mcp` ; [`PublicHttpRouteConvergenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/api/PublicHttpRouteConvergenceTest.java) ; [`PublicSurfaceManifestCoversEveryServedToolTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/PublicSurfaceManifestCoversEveryServedToolTest.java) |
| R5 | Fraîcheur sur deux transports | composants des résultats | Résultats, 1.1, 2.2, 2.3 | `C#httpAndMcpShowEverySharedResultWithTheSameKeysAndValues`, `#theFreshnessIsComparedOnASynchronizedProjectAndOnOneThatNeverWas`, `#anAgeIsComparedWithAnAgeAndNotWithItsAbsence` ; clés et absences : [`SyncFreshnessPublicViewTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/SyncFreshnessPublicViewTest.java) |
| R5 | (état, conditions bloquantes, faits et constats) | composants des résultats | Résultats, 1.1, 2.2, 2.3 | `C#httpAndMcpShowEverySharedResultWithTheSameKeysAndValues` ; [`ChangeCompletenessPublicViewTest`](../../../morpheus-application/src/test/java/com/morpheus/application/quality/ChangeCompletenessPublicViewTest.java) |
| R5 | Un adaptateur projette lui-même un résultat partagé | activité | Résultats, 3.1 | `S#noMethodOfATransportAdapterReadsASharedResult` ; copies de référence refusées : `#theRuleSeesACallAReferenceAndALambdaAndNamesTheMethod` |
| R5 | Un résultat partagé que personne ne compare | activité | Résultats, 1.1, 3.1 | `C#httpAndMcpShowEverySharedResultWithTheSameKeysAndValues` (types exercés comparés à `SHARED_RESULTS`), `S#aPublicViewOfTheApplicationReadsEverySharedResult` ; pas de fixture négative |
| R5 | Les réponses ne changent pas | — | Résultats, 2.3 | suites de `morpheus-api` et `morpheus-mcp`, dont [`McpToolTranscriptTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolTranscriptTest.java) |
| R6 | Publication pendant la lecture | séquence des résultats | Résultats, 1.2, 2.1 | [`ActiveChangeCompletenessTest`](../../../morpheus-application/src/test/java/com/morpheus/application/quality/ActiveChangeCompletenessTest.java)`#aSnapshotPublishedAfterTheFirstReadChangesNeitherTheIdentifierNorTheFindings` |

## Sources

- Changement d'origine : [`2026-11-05-project-shared-domain-types-to-one-public-shape`](../../../openspec/changes/archive/2026-11-05-project-shared-domain-types-to-one-public-shape/proposal.md).
- Règle du dépôt : `.claude/rules/governance.md`, « Contenu, type par type ».
- Aucun ADR : la tâche 3.5 du changement d'origine consigne que le filtre de `.claude/rules/adr.md` n'est pas franchi.
- Page liée : [`http-service-answer-types`](http-service-answer-types.md).
