# Réponse à un projet, un changement ou une exigence absents (`named-entity-resolution`)

Spec de référence : [`openspec/specs/named-entity-resolution/spec.md`](../../../openspec/specs/named-entity-resolution/spec.md) · Changement
`2026-12-30-answer-an-absent-project-or-change-the-same-way-everywhere` · Relevé du 2026-12-30.

## Objet et périmètre

Un identifiant donné par l'appelant peut ne rien désigner, ou désigner un projet qui n'a rien publié. Cette capacité dit ce que la
CLI, HTTP et MCP répondent dans chaque cas, et qui en décide.

- **Acteurs** : un script qui lit un code de sortie, un client HTTP, un agent MCP ; le contributeur qui ajoute une commande, une
  route ou un outil.
- **Inclus** : projet, changement, exigence et référence externe nommés par l'appelant ; absence de snapshot `ACTIVE`.
- **Exclus** : policy pack, portefeuille et vue enregistrée, qui gardent la réponse de leur propre contrat ; les membres d'un
  portefeuille, qui peuvent ne pas être enregistrés ici ; une portée seulement déclarée (activation, override, définition d'une vue) ;
  ce que répond une garde de politique
  ([`historical-change-reading`](historical-change-reading.md#une-garde-qui-nomme-un-changement-absent-ou-archivé-r6-r7)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Un projet absent reçoit la même réponse sur chaque surface | 3, 404 ou erreur d'outil, qui nomme l'identifiant ; avant toute autre lecture, sans effet persisté | `[EXIGENCE]` |
| R2 | Un projet enregistré sans snapshot ACTIVE est un refus d'état | 4, 409 ou erreur d'outil ; la fraîcheur reste `UNKNOWN` en succès ; une évaluation de politiques n'est pas refusée ; une mutation de cycle de vie rend son propre état de résultat | `[EXIGENCE]` |
| R3 | Un changement, une exigence ou une référence absents ne se lisent jamais comme une page vide | refus nommé ; une page vide veut dire que l'entité existe et ne porte rien | `[EXIGENCE]` |
| R4 | L'existence d'un projet est vérifiée par un seul point de l'application | `RegisteredProjects` ; aucun transport n'appelle `findProject` | `[EXIGENCE]` |

## Comportement détaillé

| Manque | Refus applicatif | CLI | HTTP | MCP | Message |
|---|---|---|---|---|---|
| le projet | `ProjectEntityNotFoundException` | 3 | 404 `NOT_FOUND` | `isError: true` | `project not found: <id>` |
| le snapshot `ACTIVE` | `KnowledgeStoreException` | 4 | 409 `STATE_CONFLICT` | `isError: true` | `project has no ACTIVE snapshot: <id>` |
| le changement | `ProjectEntityNotFoundException` | 3 | 404 `NOT_FOUND` | `isError: true` | `change not found: <id>` |
| l'exigence | idem | 3 | 404 `NOT_FOUND` | `isError: true` | `requirement not found: <id>` |
| la référence externe | idem | 3 | 404 `NOT_FOUND` | `isError: true` | `external reference not found: <id>` |
| rien : le changement est archivé, et la lecture n'évalue que le travail en cours | `ArchivedChangeException` | 4 | 409 `STATE_CONFLICT` | `isError: true` | `change is archived: <id>; only changes in progress are assessed` |
| le changement, dans le workspace (`analyze-change`, `analysis`, `analyze_change`) | `UnknownChangeException` | 3 | 404 `NOT_FOUND` | `isError: true` | `change not found in the workspace: <id>` |

- **Ordre** `[EXISTANT VÉRIFIÉ]` : arguments lus, projet vérifié, snapshot `ACTIVE` vérifié, entité vérifiée, lecture. Un
  argument malformé reste un refus d'usage (2, 400), même pour un projet absent : la CLI lit chaque valeur avant de chercher le projet. Un
  refus n'écrit aucune ligne.
- **Un seul point (R4)** : `SqliteOperationRuntime#projects` donne aux trois transports le même `RegisteredProjects`, qui porte
  `requireProject`, `requireActiveSnapshot` et les deux messages.
- **Lecture filtrée par changement (R3)** : `BusinessContentQueryService` rend un `NamedChangePage`. Conformément à ADR-0192, la lecture ne
  lève pas : la page d'un changement absent est vide et le résultat dit `ABSENT`. La surface appelle `requirePage()`, qui rend la page
  ou lève le refus. `pageWhateverTheStanding()` rend la page sans contrôle ; aucun transport ne peut l'appeler.
- **Évaluation, mutation, observation externe (R3)** : état d'orchestration, transition, contexte augmenté et résolution d'une référence
  lèvent directement, parce qu'ils ne rendent pas de page.
- **Requête (R1, R2)** : `QueryExecutionService` lève pour une portée projet, comme pour un portefeuille inconnu. ADR-0092 veut une
  absence distincte du vide, et une page de lignes ne dit pas laquelle des deux elle est.
- **Changement archivé** : une surface qui lit l'archive l'admet, et la page n'est pas refusée. Six lectures ne portent
  que sur le travail en cours. L'orchestration, l'évaluation d'une transition et l'analyse le refusent comme un changement absent.
  L'évaluation des contraintes, l'état et les conditions bloquantes disent qu'il est archivé
  ([`historical-change-reading`](historical-change-reading.md#une-lecture-du-travail-en-cours-qui-désigne-un-changement-archivé-r8)).
- **Historique tronqué** : le message d'un changement introuvable finit par `; archived changes left out of this snapshot: <n>` quand la
  publication a laissé des changements archivés de côté.
- **Mutation de cycle de vie** : le changement est vérifié après le rejeu idempotent et avant l'autorisation. Sans fournisseur qui expose
  `WRITE_CHANGE`, un changement absent est « introuvable » et non `NOT_AUTHORIZED` ; aucun audit n'est écrit. Un changement archivé
  existe : il passe cette vérification, rencontre les gardes (`NOT_AUTHORIZED`, `REQUIRES_CONFIRMATION`, `CONFLICT`), puis l'évaluation
  le refuse par « change not found ». Sans snapshot `ACTIVE`, la mutation rend son état de résultat : `NOT_AUTHORIZED` ou un autre refus.
- **Politiques (R1)** : `PolicyEvaluationService` vérifie le projet d'une portée projet avant de lire les activations. Sans activation,
  la décision serait `PASS` : une faute de frappe passerait pour un succès.
- **Politiques (R2)** : une règle `QUERY_ASSERTION` sur un projet sans snapshot `ACTIVE` rend `UNKNOWN`, comme les autres règles de projet.
  « Zéro ligne attendue » ne réussit pas sur un projet jamais lu (ADR-0093).

### Commandes de la CLI

Une commande qui nomme un projet est dans ce tableau, ou dans les exclusions nommées de `NamedEntityExitCodeTableTest`. Un projet absent
y sort toujours en 3.

| Commande | Sans snapshot `ACTIVE` | Entité absente |
|---|---|---|
| `sync`, `composition sync` | 0, publie | — |
| `sync-status` | 0, `UNKNOWN` | — |
| `requirements find`, `changes list`, `quality`, `composition status`, `composition conflicts` | 4 | — |
| `query execute`, `views execute`, `export query`, `export view`, portée projet | 4 | — |
| `trace-requirement`, `augmented-context requirement`, `acceptance-criteria list --requirement` | 4 | exigence : 3 |
| `changes get`, `change-context`, `analyze-change`, `augmented-context change` | 4 | changement : 3 |
| `constraints list`, `constraints evaluate`, `decisions list`, `tasks list`, `acceptance-criteria list --change` | 4 | changement : 3 |
| `change-orchestration state`, `change-orchestration transition-check` | 4 | changement : 3 |
| `lifecycle apply` | 4, refus JSON sur la sortie standard | changement : 3 |
| `external-references resolve` | 4 | référence : 3 |
| `external-references list` | 4 | 0, liste vide : l'identité n'a pas de type |
| `policy evaluate`, `policy dry-run`, portée projet | code de la décision ; les règles qui lisent le snapshot rendent `UNKNOWN` | — |

### Routes HTTP et outils MCP

- **Routes** : un projet absent est un 404 sur chaque route de projet et sur chaque route qui lit une portée projet : `queries/execute`,
  `exports`, vues exécutées, `policies/evaluate` et `policies/dry-run`. Sans snapshot `ACTIVE`, une lecture de ce snapshot est un 409.
  Quatre familles n'en rendent pas pour cela : le projet lui-même, `sync`, `sync-status` et `versions`. `lifecycle-transitions` répond
  200 `NOT_AUTHORIZED` quand aucun fournisseur n'expose `WRITE_CHANGE`. Chaque statut est déclaré par sa route dans
  l'[OpenAPI](../reference/openapi/morpheus-v1.yaml).
- **Outils** : un outil qui prend `projectId`, ou une portée projet, rend `isError: true` avec les messages ci-dessus. `get_sync_status`
  rend `UNKNOWN` en succès pour un projet enregistré, et une erreur pour un projet absent.
- **Serveur distant** : l'authentification et les rôles sont vérifiés avant, et le message ne porte que l'identifiant reçu.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui vérifie qu'un projet existe ? | CLI ; HTTP ; MCP ; Socle applicatif ; Persistance | R4 | [ci-dessous](#qui-vérifie-quun-projet-existe-) |
| Séquence | sequenceDiagram | Que reçoit l'appelant d'une lecture filtrée par changement ? | surface ; Socle applicatif ; Requêtes ; Persistance | R1, R2, R3 | [ci-dessous](#que-reçoit-lappelant-dune-lecture-filtrée-par-changement-) |
| Activité | flowchart (activité, adaptation UML) | Quelle réponse pour quel manque ? | Socle applicatif | R1, R2, R3 | [ci-dessous](#quelle-réponse-pour-quel-manque-) |
| Classes | classDiagram | Quel refus applicatif porte quelle réponse ? | Socle applicatif ; Requêtes et analyse | R1, R2, R3 | [ci-dessous](#quel-refus-applicatif-porte-quelle-réponse-) |

Non applicables : états (aucun cycle de vie) ; persistance (aucun schéma) ; paquets (aucune arête propre) ; cas d'utilisation (aucun
acteur ni commande propres) ; déploiement et contexte (aucun processus ni système externe).

### Qui vérifie qu'un projet existe ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R4.

```mermaid
flowchart LR
    subgraph transports["Transports"]
        cli["morpheus-cli :<br/>CliProjectSelection, ProjectWorkspace,<br/>lifecycle apply, composition sync"]
        api["morpheus-api :<br/>services HTTP"]
        mcp["morpheus-mcp :<br/>classes d'outils"]
    end
    run["SqliteOperationRuntime"]
    qry["QueryExecutionService, PolicyEvaluationService<br/>(portée projet)"]
    reg["RegisteredProjects"]
    port{{"port SpecificationKnowledgeStore"}}
    cli --> reg
    api --> reg
    mcp --> reg
    qry --> reg
    run -->|"projects()"| reg
    reg -->|"findProject, activeSnapshot"| port
```

- Aucun trait ne va d'un transport à `findProject` : `ProjectExistenceHasOneResolverArchitectureTest` le refuse.
- La règle voit un appel et une référence de méthode, sur le port ou sur un store qui l'implémente. Elle ne voit pas une lecture directe d'`activeSnapshot` ;
  les tables de chaque surface la couvrent par le comportement.

### Que reçoit l'appelant d'une lecture filtrée par changement ?

Type : sequenceDiagram · Existant vérifié · Exigences R1, R2, R3.

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as Script, client HTTP ou agent
    participant Surface as MorpheusChangeCli, MorpheusChangeQueryApiService ou MorpheusChangeMcpTools
    participant Projets as RegisteredProjects
    participant Lecture as BusinessContentQueryService
    participant Store as SpecificationKnowledgeStore et SnapshotBusinessContentStore
    Appelant->>Surface: contraintes du changement C du projet P
    Surface->>Projets: requireActiveSnapshot(P)
    Projets->>Store: findProject(P)
    alt P absent
        Projets-->>Surface: ProjectEntityNotFoundException
        Surface-->>Appelant: 3, 404 ou erreur d'outil, project not found
    else P sans snapshot ACTIVE
        Projets->>Store: activeSnapshot(P), vide
        Projets-->>Surface: KnowledgeStoreException
        Surface-->>Appelant: 4, 409 ou erreur d'outil, no ACTIVE snapshot
    else snapshot en vigueur
        Surface->>Lecture: activeConstraints(P, C, page)
        Lecture->>Store: findSnapshotContent, archives comprises
        Lecture-->>Surface: NamedChangePage, avec la position de C
        Surface->>Surface: requirePage()
        alt C absent du contenu
            Note over Surface: ProjectEntityNotFoundException
            Surface-->>Appelant: 3, 404 ou erreur d'outil, change not found
        else C présent, archivé ou non
            Surface-->>Appelant: succès, page vide si C ne porte rien
        end
    end
```

Aucune branche n'écrit. Une page vide n'est atteinte que par la dernière branche. La position de C est lue dans le contenu déjà
chargé : elle n'ajoute aucune lecture.

### Quelle réponse pour quel manque ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart TD
    start(["identifiants reçus"]) --> p{"le projet existe ?"}
    p -->|"non"| nf["introuvable : 3, 404, erreur nommée"]
    p -->|"oui"| kind{"l'opération lit le snapshot ACTIVE ?"}
    kind -->|"non : sync, sync-status"| done(["exécution"])
    kind -->|"oui"| a{"un snapshot ACTIVE existe ?"}
    a -->|"non"| st["refus d'état : 4, 409, erreur nommée"]
    a -->|"non, règle de politique"| unk["fait UNKNOWN"]
    a -->|"non, mutation de cycle de vie"| own["état de résultat de la mutation"]
    a -->|"oui"| e{"l'entité nommée est dans le snapshot ?"}
    e -->|"non"| nf
    e -->|"changement archivé, lecture qui n'évalue que le travail en cours<br/>et le dit"| st
    e -->|"oui, ou aucune entité nommée"| done
```

### Quel refus applicatif porte quelle réponse ?

Type : classDiagram · Existant vérifié · Exigences R1, R2, R3.

```mermaid
classDiagram
    class IllegalArgumentException
    class EntityNotFoundException {
        CLI 3, HTTP 400
    }
    class ProjectEntityNotFoundException {
        CLI 3, HTTP 404
    }
    class UnknownChangeException {
        workspace, CLI 3
    }
    class EntityStateException {
        CLI 4, HTTP 400
    }
    class KnowledgeStoreException {
        CLI 4, HTTP 409
    }
    class ArchivedChangeException {
        CLI 4, HTTP 409
    }
    class RegisteredProjects {
        +requireProject(ProjectSpecificationId) ProjectStoreEntry
        +requireActiveSnapshot(ProjectSpecificationId) KnowledgeSnapshotMetadata
    }
    class NamedChangePage {
        +snapshot() KnowledgeSnapshotMetadata
        +standing() NamedChangeStanding
        +requirePage() SnapshotPage
        +pageWhateverTheStanding() SnapshotPage
    }
    IllegalArgumentException <|-- EntityNotFoundException
    IllegalArgumentException <|-- EntityStateException
    EntityNotFoundException <|-- ProjectEntityNotFoundException
    ProjectEntityNotFoundException <|-- UnknownChangeException
    KnowledgeStoreException <|-- ArchivedChangeException
    RegisteredProjects ..> ProjectEntityNotFoundException : projet absent
    RegisteredProjects ..> KnowledgeStoreException : pas de snapshot ACTIVE
    NamedChangePage ..> ProjectEntityNotFoundException : requirePage, changement absent
```

Un transport qui ne distingue pas l'absence, comme les routes de policy packs, lit toujours une `IllegalArgumentException`. Les statuts
HTTP sont décidés par [`http-failure-status-mapping`](http-failure-status-mapping.md), les codes de la CLI par
[`cli-argument-base`](cli-argument-base.md).

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` `external-references list --owner` rend une liste vide pour une identité inconnue : l'identité n'a pas de type, rien
  ne dit où la chercher.
- `[EXISTANT VÉRIFIÉ]` L'orchestration, l'évaluation d'une transition et la mutation qui a passé ses gardes disent « change not found »
  d'un changement archivé, sans dire qu'il est archivé.
- `[EXISTANT VÉRIFIÉ]` Le contexte d'une spécification absente est refusé par une `KnowledgeStoreException` dans
  `SpecificationContextQueryService` ; HTTP rend 404 parce que sa surface cherche la spécification avant.

## Traçabilité

| Exigence | Scénario | Diagramme | Preuve |
|---|---|---|---|
| R1 | Chaque commande de la CLI | activité | [`NamedEntityExitCodeTableTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/NamedEntityExitCodeTableTest.java)`#anAbsentProjectIsNotFoundAndNothingIsWritten` |
| R1 | Routes HTTP qui répondaient 409 | activité | [`NamedEntityStatusTableTest`](../../../morpheus-api/src/test/java/com/morpheus/api/NamedEntityStatusTableTest.java)`#anAbsentProjectIsNotFoundAndNothingIsWritten`, `#theContractDeclaresEveryStatusOfTheTable` |
| R1 | Fraîcheur d'un projet absent | activité | les deux tables ; [`NamedEntityToolTableTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/NamedEntityToolTableTest.java)`#anAbsentProjectIsNotFoundByEveryToolAndNothingIsWritten` ; transcription `get_sync_status-absent-project` |
| R1 | Requête à portée projet | composants | [`QueryExecutionContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m24/QueryExecutionContractTest.java)`#aProjectScopeOnAnAbsentProjectIsRefusedByNameInsteadOfAnsweringNoRow` ; les trois tables |
| R1 | Évaluation de politiques d'un projet absent | activité | [`PolicyEvaluationServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/policy/PolicyEvaluationServiceTest.java)`#aScopeOnAnAbsentProjectIsRefusedByNameBeforeAnyRuleOrPackIsRead` ; les trois tables |
| R1 | Valeur malformée et projet absent | — | `NamedEntityExitCodeTableTest#aMalformedOrMissingValueIsAUsageErrorWhateverTheProject` |
| R2 | Lectures de la CLI sur un projet jamais synchronisé | séquence, activité | `NamedEntityExitCodeTableTest#aProjectThatPublishedNothingIsAStateRefusal` ; HTTP : `NamedEntityStatusTableTest#aProjectThatPublishedNothingIsAStateConflict` ; MCP : `NamedEntityToolTableTest#aProjectThatPublishedNothingIsToldSoByEveryToolThatReadsItsSnapshot` |
| R2 | Première synchronisation et fraîcheur | activité | `NamedEntityExitCodeTableTest#theFirstSynchronisationOfAProjectWhoseFreshnessIsUnknownPublishes` |
| R2 | Mutation de cycle de vie sur un projet jamais synchronisé | activité | `NamedEntityExitCodeTableTest#aProjectThatPublishedNothingIsAStateRefusal` ; `NamedEntityStatusTableTest#aProjectThatPublishedNothingIsAStateConflict` |
| R2 | Portée portefeuille | — | `QueryExecutionContractTest#aPortfolioScopeReadsItsPublishedMembersWhateverTheOthersPublished` |
| R2 | Assertion de politique sur un projet jamais synchronisé | activité | [`DefaultPolicyFactResolverEvaluationTest`](../../../morpheus-application/src/test/java/com/morpheus/application/policy/DefaultPolicyFactResolverEvaluationTest.java)`#aQueryAssertionOnAProjectWithoutAnActiveSnapshotIsUnknownAndLeavesTheOtherRulesTheirDecision` |
| R3 | Lectures filtrées par un changement absent | séquence | `NamedEntityExitCodeTableTest#anAbsentEntityOfAPublishedProjectIsNotFound` ; [`BusinessContentQueryServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/query/BusinessContentQueryServiceTest.java)`#aPageOfAnAbsentChangeSaysSoInItsResultAndIsRefusedByNameWhenItIsAskedFor` ; transcriptions de `CliCommandTranscriptTest` |
| R3 | Changement présent sans contrainte | séquence | `NamedEntityExitCodeTableTest#aChangeWithoutConstraintAnswersAnEmptyPage` ; `BusinessContentQueryServiceTest#aChangeTheSnapshotHoldsHasAnEmptyPageWhenItOwnsNothingArchivedOrNot` |
| R3 | Critères d'une exigence absente | activité | `NamedEntityExitCodeTableTest#anAbsentEntityOfAPublishedProjectIsNotFound` |
| R3 | Orchestration, contexte et transition d'un changement absent | classes | `NamedEntityExitCodeTableTest#anAbsentEntityOfAPublishedProjectIsNotFound` ; `NamedEntityStatusTableTest#anAbsentEntityOfAPublishedProjectIsNotFound` ; `NamedEntityToolTableTest#anAbsentEntityOfAPublishedProjectIsNotFoundByEveryToolThatNamesOne` ; [`ControlledChangeLifecycleMutationServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/lifecycle/mutation/ControlledChangeLifecycleMutationServiceTest.java)`#aChangeTheSnapshotDoesNotHoldIsNotFoundWhateverTheWriteCapabilitySays` |
| R3 | Trace d'une exigence absente | activité | `NamedEntityExitCodeTableTest#anAbsentEntityOfAPublishedProjectIsNotFound` ; transcription `trace-requirement-absent-requirement` |
| R4 | Un transport recopie le contrôle | composants | [`ProjectExistenceHasOneResolverArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProjectExistenceHasOneResolverArchitectureTest.java)`#noTransportLooksAProjectUpByItsIdentifier`, `#noTransportTakesThePageOfAChangeItDidNotCheck` ; les deux refus : [`RegisteredProjectsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/store/RegisteredProjectsTest.java) |
| R4 | Une commande ajoutée échappe à la table | — | `NamedEntityExitCodeTableTest#everyCommandPathIsARowOrANamedExclusion` ; HTTP : `NamedEntityStatusTableTest#everyPublishedOperationOnAProjectIsARowOrANamedExclusion` ; MCP : `NamedEntityToolTableTest#everyNamedExclusionIsAServedToolThatTakesAProjectOrAScope` |

## Sources

- Décisions : ADR-0186 (codes de sortie), ADR-0192 (résultat d'une lecture métier), ADR-0092 (absence distincte du vide),
  ADR-0093 (`UNKNOWN` n'est jamais un succès), ADR-0162 (racines de composition).
- Pages liées : [`change-orchestration-state`](change-orchestration-state.md), [`cli-project-resolution`](cli-project-resolution.md),
  [`mcp-project-bootstrap`](mcp-project-bootstrap.md) ; [`CLI.md`](../../user/CLI.md#19-codes-de-sortie), [`API.md`](../API.md),
  [`MCP.md`](../MCP.md).
