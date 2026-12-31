# Conception : un projet, un changement ou une exigence absents reçoivent la même réponse partout

**Profil :** complet — des codes de sortie, des statuts HTTP et des résultats MCP changent, et un résolveur commun remplace des
contrôles recopiés dans trois adaptateurs.

## Contexte

- [EXISTANT VÉRIFIÉ] `CliProjectSelection#in` rend l'identifiant explicite sans chercher le projet. Chaque famille décide
  ensuite seule : `CliFailure.notFound` (3), `IllegalStateException` (4) ou rien (0).
- [EXISTANT VÉRIFIÉ] `CliCommandRun#refuse` ne connaît pas `EntityNotFoundException` ni `EntityStateException` : elles y sont des
  `IllegalArgumentException`, donc 2. Quatre familles les rattrapent elles-mêmes (`MorpheusPolicyCli`, `MorpheusPortfolioCli`,
  `MorpheusQueryCli`, `MorpheusServerCli`), comme le veut ADR-0186, point 5.
- [EXISTANT VÉRIFIÉ] Plusieurs familles attrapent `IllegalArgumentException` avant `CliCommandRun#refuse` et sortent en 2 :
  `MorpheusAcceptanceCriteriaCli`, `MorpheusAugmentedContextCli`, `MorpheusCompositionCli`, `MorpheusConstraintSemanticsCli`,
  `MorpheusControlledLifecycleCli`, `MorpheusExternalIntegrationCli`, `MorpheusJarvisOrchestrationCli`.
- [EXISTANT VÉRIFIÉ] Un service applicatif qui ne trouve pas son changement lève `KnowledgeStoreException`
  (`ChangeOrchestrationStateService`, `SnapshotTransitionEvaluations`, `AugmentedContextService`) : 4 et 409.
- [EXISTANT VÉRIFIÉ] En HTTP, `EntityNotFoundException` d'un policy pack, d'un portefeuille ou d'une vue est un 400, que les
  documents OpenAPI M23 à M25 déclarent.

### Inventaire de la CLI

| Commande | Projet absent | Sans snapshot `ACTIVE` | Changement, exigence ou référence absents |
|---|---|---|---|
| `sync` | 3 | publie | — |
| `sync-status` | 0 → **3** | 0, `UNKNOWN` | — |
| `requirements find` | 3, message faux | 3 → **4** | — |
| `trace-requirement` | 3, message mêlé | 3 → **4** | 3, message mêlé |
| `changes list`, `quality` | 3, message faux | 3 → **4** | — |
| `changes get`, `change-context` | 3, message faux | 3 → **4** | 3 |
| `constraints list`, `decisions list`, `tasks list` | 3, message faux | 3 → **4** | 0 → **3** |
| `analyze-change` | 3 | 3 → **4** | 3 |
| `constraints evaluate` | 4 → **3** | 4 | 0 → **3** |
| `acceptance-criteria list` | 4 → **3** | 4 | 0 → **3** |
| `change-orchestration state`, `transition-check` | 4 → **3** | 4 | 4 → **3** |
| `lifecycle apply` | 4 → **3** | 4, refus JSON inchangé | 4 → **3** |
| `augmented-context requirement`, `change` | 4 → **3** | 4 | 4 → **3** |
| `external-references list`, `resolve` | 4 → **3** | 4 | `resolve` : 4 → **3** |
| `composition sync` | 4 → **3** | publie | — |
| `composition status`, `conflicts` | 4 → **3** | 4 | — |
| `query execute`, `views execute`, `export query`, `export view`, portée projet | 0 → **3** | 0 → **4** | — |
| `policy evaluate`, `policy dry-run`, portée projet | 0 ou 4 selon la décision → **3** | rapport, règles du snapshot `UNKNOWN` | — |

« Message faux » : la commande dit « no ACTIVE snapshot » pour un projet qui n'existe pas.

### Inventaire de HTTP et de MCP

| Surface | Écart | Cible |
|---|---|---|
| `composition`, `composition/conflicts`, `orchestration`, `transition-check`, `lifecycle-transitions` | projet absent : 409 | 404 |
| `orchestration`, `transition-check`, `augmented-context` | changement ou exigence absents : 409 | 404 |
| `lifecycle-transitions` | changement absent : 409, ou 200 `NOT_AUTHORIZED` sans fournisseur qui expose `WRITE_CHANGE` | 404 |
| `lifecycle-transitions` | sans `ACTIVE`, sans fournisseur qui expose `WRITE_CHANGE` : 200 `NOT_AUTHORIZED` | inchangé |
| `external-references/{referenceId}/resolution` | référence absente : 409 | 404 |
| `queries/execute`, `saved-views/{id}/execute`, `exports`, `saved-views/{id}/export`, portée projet | projet absent ou sans `ACTIVE` : 200 vide | 404 ou 409 |
| `get_sync_status` | projet absent : `UNKNOWN`, `isError=false` | erreur « project not found » |
| `find_requirements`, `trace_requirement`, `get_current_specification`, `get_specification_context`, `list_changes`, `get_change`, `get_constraints`, `get_design_decisions`, `get_implementation_tasks`, `get_change_context`, `get_change_status`, `get_blocking_conditions`, `get_acceptance_criteria`, `get_composition_status`, `list_composition_conflicts` | projet absent : erreur « no ACTIVE snapshot » | erreur « project not found » |
| `execute_query`, `execute_saved_view`, `export_query`, `export_saved_view`, portée projet | résultat vide | erreur nommée |
| `policies/evaluate`, `policies/dry-run`, portée projet | projet absent : 200 avec une décision | 404 |
| `evaluate_policies`, `dry_run_policy_pack`, portée projet | projet absent : une décision | erreur « project not found » |
| `apply_change_lifecycle_transition` | changement absent : `NOT_AUTHORIZED` sans fournisseur qui expose `WRITE_CHANGE` | erreur « change not found » |

Les autres routes et outils répondent déjà la cible.

### Tests qui fixent l'écart

- Transcriptions de `CliCommandTranscriptTest` : `sync-status-absent-project`, `constraints-list-absent-change`,
  `decisions-list-absent-change`, `tasks-list-absent-change` (0) ; `changes-absent-project`, `constraints-list-absent-project`,
  `decisions-list-absent-project`, `tasks-list-absent-project`, `quality-absent-project`, `requirements-find-absent-project`,
  `trace-requirement-absent-project`, `trace-requirement-absent-requirement` (message).
- Transcriptions de `McpToolTranscriptTest` : les fichiers `*-absent-project` des quatorze outils du tableau qui en ont un, et
  `trace_requirement-absent-requirement`.
- `MorpheusAugmentedContextCliTest`, `MorpheusCliTest#missingEntitiesAndInvalidOptionsRemainDistinct`,
  `CliInternalErrorCountTest`, `AugmentedContextServiceTest`, `ControlledChangeLifecycleMutationServiceTest`,
  `ChangeOrchestrationStateServiceTest`, `ChangeOrchestrationStateCostTest`, `ProjectRegistryApiServiceArchitectureTest`
  (texte de source).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `named-entity-resolution` | Un projet absent reçoit la même réponse sur chaque surface | §Traitements, D1, D2 |
| `named-entity-resolution` | Un projet enregistré sans snapshot ACTIVE est un refus d'état | §Traitements, D1, D4, D5 |
| `named-entity-resolution` | Un changement, une exigence ou une référence absents ne se lisent jamais comme une page vide | §Traitements, D3 |
| `named-entity-resolution` | L'existence d'un projet est vérifiée par un seul point de l'application | §Composants, D1, D6 |
| `http-failure-status-mapping` | Every handler of the local HTTP adapter SHALL answer a failure of the common family with the same status and code | §Gestion des erreurs, D2 |
| `change-orchestration-state` | The orchestration state is a read-only observation of the active snapshot | D3 |
| `change-orchestration-state` | Building the orchestration state SHALL read the snapshot content once and assess the requested change only | D3 |

## Composants et frontières

- **Socle applicatif**, paquet `com.morpheus.application.store` : `RegisteredProjects` (à créer) porte `requireProject` et
  `requireActiveSnapshot` sur le port `SpecificationKnowledgeStore` ; `ProjectEntityNotFoundException` (à créer) étend
  `EntityNotFoundException`, qui cesse d'être `final`.
- **Requêtes et analyse**, paquet `com.morpheus.application.query` : `NamedChangePage` (à créer) est le résultat d'une lecture
  filtrée par changement. Il porte le snapshot, la position du changement et le nombre de changements archivés laissés de côté ;
  `requirePage()` rend la page ou lève l'absence.
- **Persistance** : `SqliteOperationRuntime` expose un `RegisteredProjects`. Les runtimes des trois transports en héritent : un
  seul point d'accès, sans racine de composition nouvelle (ADR-0162).
- **CLI** : `CliProjectSelection#in` rend un projet vérifié ; `lifecycle apply` et `composition sync`, qui lisent `--project`
  eux-mêmes, passent par le même `RegisteredProjects`. `CliCommandRun#refuse` classe les deux exceptions d'entité.
- **HTTP** : les méthodes privées `requireProject` et `activeSnapshot` des services disparaissent ;
  `MorpheusHttpFailureResponses` reconnaît `ProjectEntityNotFoundException`.
- **MCP** : `McpCatalogTool#requireChange`, `McpProjectWorkspace#requireProject` et les cinq contrôles recopiés des classes
  d'outils disparaissent : chaque outil appelle le `RegisteredProjects` de son runtime.

Cherché avant de créer un type : `com.morpheus.application.foundation` (textes et empreintes), `SqliteOperationRuntime` (stores
seuls), `ProjectRegistration` (enregistrement), `BusinessContentQueryService` (rend `Optional` sans dire lequel des deux manque).
Aucun ne porte la question « ce projet existe-t-il, et a-t-il publié ? ».

## Modèle de domaine et invariants

`ProjectEntityNotFoundException` désigne une entité **d'un projet** : projet, changement, exigence, référence externe. Elle porte un
message `<nature> not found: <id>` et, pour un changement, le nombre de changements archivés laissés de côté. `UnknownChangeException` l'étend, pour que l'analyse d'un changement absent du
workspace suive la même classification sur chaque surface. L'absence de snapshot `ACTIVE` reste une `KnowledgeStoreException`, que
les trois transports classent déjà comme état.

## Traitements et interactions

Ordre d'un traitement : arguments lus, base ouverte, projet vérifié, snapshot `ACTIVE` vérifié, entité nommée vérifiée, lecture.

- **Lecture filtrée par changement** : `BusinessContentQueryService` cherche le changement dans le contenu qu'il a déjà chargé,
  archives comprises, et rend un `NamedChangePage` qui dit sa position. Conformément à ADR-0192, l'absence se lit dans le
  résultat : la page d'un changement absent est vide, avec `totalMatches` à zéro, et la lecture ne lève pas. La surface appelle
  `requirePage()`, qui lève `ProjectEntityNotFoundException` ; l'accès sans contrôle porte un autre nom,
  `pageWhateverTheStanding()`, interdit aux transports (D6).
- **`constraints evaluate`** lit la valeur `ABSENT` de `NamedChangeStanding`, que le change
  `answer-unknown-when-a-guarded-change-is-absent-or-archived` joint à la page.
- **`acceptance-criteria list --requirement`** vérifie l'exigence par le port `VersionedRequirementStore`.
- **Évaluation, mutation, observation externe** : `ChangeOrchestrationStateService`, `SnapshotTransitionEvaluations`,
  `ChangeLifecycleQualityService`, `AugmentedContextService` et `LiveExternalReferenceResolutionService` lèvent directement. Ils
  calculent un verdict, écrivent, ou interrogent un pair : aucun ne rend une page qui se confondrait avec un résultat vide.
- **Mutation de cycle de vie** : le changement est vérifié après le rejeu idempotent et avant l'autorisation. Un appelant sans
  `WRITE_CHANGE` reçoit donc « change not found » pour un changement absent ; un rejeu garde sa réponse enregistrée. Un changement
  archivé existe : il rencontre les gardes, puis l'évaluation, qui ne porte que sur le travail en cours, dit « change not found ».
  Sans snapshot `ACTIVE`, la mutation rend son propre état de résultat, qui dit déjà pourquoi rien n'est appliqué.
- **Valeur malformée** : chaque valeur est lue avant la recherche du projet.

## États et transitions

Sans objet : aucune machine à états ne change.

## Contrats d'interface

- Codes de `CliExitCode` : valeurs inchangées ; seule la classe d'un refus change.
- OpenAPI : `morpheus-v1.yaml` déclare 404 et 409 sur les routes de projet qui ne les déclarent pas (dont `sync` et
  `sync-status`, qui rendent déjà 404) ; `morpheus-v1-query-m24.yaml` déclare 404 sur les quatre exécutions. `sync-status` ne
  déclare pas 409. Les trois opérations `versions` déclarent 409 : un snapshot publié sans version de spécification est un conflit.
  `morpheus-v1-policy-m25.yaml` déclare 404 sur `policies/evaluate` et `policies/dry-run`.
- `contracts/public-surfaces.tsv` : aucune ligne ne change.
- Messages : `project not found: <id>`, `project has no ACTIVE snapshot: <id>`, `change not found: <id>`,
  `requirement not found: <id>`, `external reference not found: <id>`.

## Persistance et intégrité

Sans objet : aucune table ni colonne ; un refus n'écrit rien.

## Transactions, concurrence et idempotence

Lecture seule. Le projet et le snapshot sont lus par deux appels : une publication entre les deux donne le snapshot le plus
récent, jamais un refus faux, parce qu'un projet n'est pas supprimé par le produit.

## Sécurité et isolation

Le message ne porte que l'identifiant reçu de l'appelant, jamais une racine. Un client distant autorisé à lire distingue
désormais « absent » de « non synchronisé » sur quelques routes de plus ; les autres routes de projet le disaient déjà.

## Gestion des erreurs et reprise

| Refus applicatif | CLI | HTTP | MCP |
|---|---|---|---|
| `ProjectEntityNotFoundException` | 3 | 404 `NOT_FOUND` | résultat en erreur |
| `KnowledgeStoreException` (pas de snapshot `ACTIVE`) | 4 | 409 `STATE_CONFLICT` | résultat en erreur |
| `EntityNotFoundException` (pack, portefeuille, vue) | 3 | 400, inchangé | résultat en erreur |

En CLI, les blocs `catch (IllegalArgumentException)` des sept familles citées au contexte disparaissent au profit de
`CliCommandRun#refuse` : sans cela, `ProjectEntityNotFoundException`, qui en est une, sortirait en 2.

## Observabilité

Sans objet : un refus prévu n'est pas compté comme erreur interne, avant comme après.

## Performance et stratégie de mesure

Une lecture ponctuelle du projet par clé primaire s'ajoute aux commandes qui ne la faisaient pas. Aucun chargement de contenu n'est
ajouté aux lectures filtrées. `ChangeOrchestrationStateCostTest` garde ses comptes.

## Compatibilité, migration et retour arrière

Aucune donnée à migrer. La rupture porte sur des codes et des statuts : les notes de version reprennent l'inventaire, avec la
consigne « 3 : corriger l'identifiant ; 4 : lancer `sync` ». Retour arrière : revenir au code précédent.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui vérifie qu'un projet existe, avant et après ? | CLI, HTTP, MCP, Socle applicatif, Persistance | `named-entity-resolution` › L'existence d'un projet est vérifiée par un seul point de l'application | `docs/developer/specifications/named-entity-resolution.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que reçoit l'appelant d'une lecture filtrée par changement ? | Surface, Socle applicatif, Requêtes, Persistance | `named-entity-resolution` › les trois premières exigences | `docs/developer/specifications/named-entity-resolution.md` |
| Activité ou décision | flowchart (activité) | Quelle réponse pour quel manque ? | Socle applicatif | `named-entity-resolution` › les trois premières exigences | `docs/developer/specifications/named-entity-resolution.md` |
| Domaine et ports | classDiagram (UML) | Quel refus applicatif porte quelle réponse ? | Socle applicatif, Requêtes et analyse | `http-failure-status-mapping` › Every handler of the local HTTP adapter SHALL answer a failure of the common family with the same status and code | `docs/developer/specifications/named-entity-resolution.md` |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête nouvelle, tous les paquets appelants dépendent déjà de `application.store` | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun acteur ni commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui vérifie qu'un projet existe, avant et après ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant (traits pleins) et cible (pointillés) · Exigences : `named-entity-resolution` › L'existence d'un projet est vérifiée par un seul point de l'application

```mermaid
flowchart LR
    cli["morpheus-cli : sept familles et ProjectWorkspace"]
    sel["morpheus-cli : CliProjectSelection"]
    api["morpheus-api : services HTTP"]
    mcp["morpheus-mcp : classes d'outils"]
    reg["RegisteredProjects (à créer)"]
    app["morpheus-application : QueryExecutionService,<br/>PolicyEvaluationService (portée projet)"]
    port{{"port SpecificationKnowledgeStore"}}
    cli -->|"findProject recopié"| port
    api -->|"requireProject par service"| port
    mcp -->|"findProject recopié"| port
    cli -.-> sel
    sel -.-> reg
    api -.-> reg
    mcp -.-> reg
    app -.-> reg
    reg -.->|"findProject, activeSnapshot"| port
```

Les trois flèches pleines disparaissent. La règle d'architecture interdit leur retour.

### Que reçoit l'appelant d'une lecture filtrée par changement ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `named-entity-resolution` › les trois premières exigences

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

Aucune branche n'écrit. Une page vide n'est atteinte que par la dernière branche.

### Quelle réponse pour quel manque ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `named-entity-resolution` › les trois premières exigences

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
    e -->|"oui, ou aucune entité nommée"| done
```

### Quel refus applicatif porte quelle réponse ?

Type : classDiagram (UML, classes) · Portée : existant et cible · Exigences : `http-failure-status-mapping` › Every handler of the local HTTP adapter SHALL answer a failure of the common family with the same status and code

```mermaid
classDiagram
    class IllegalArgumentException
    class EntityNotFoundException {
        existant, cesse d'être final
    }
    class ProjectEntityNotFoundException {
        <<à créer>>
    }
    class UnknownChangeException {
        existant, change de parent
    }
    class EntityStateException
    class RegisteredProjects {
        <<à créer>>
        +requireProject(ProjectSpecificationId) ProjectStoreEntry
        +requireActiveSnapshot(ProjectSpecificationId) KnowledgeSnapshotMetadata
    }
    class NamedChangePage {
        <<à créer>>
        +snapshot() KnowledgeSnapshotMetadata
        +standing() NamedChangeStanding
        +requirePage() SnapshotPage
        +pageWhateverTheStanding() SnapshotPage
    }
    class SpecificationKnowledgeStore {
        <<interface>>
    }
    class KnowledgeStoreException
    IllegalArgumentException <|-- EntityNotFoundException
    IllegalArgumentException <|-- EntityStateException
    EntityNotFoundException <|-- ProjectEntityNotFoundException
    ProjectEntityNotFoundException <|-- UnknownChangeException
    RegisteredProjects --> SpecificationKnowledgeStore
    RegisteredProjects ..> ProjectEntityNotFoundException : projet absent
    RegisteredProjects ..> KnowledgeStoreException : pas de snapshot ACTIVE
    NamedChangePage ..> ProjectEntityNotFoundException : requirePage, changement absent
```

Un transport qui ne distingue pas l'absence, comme les routes de policy packs, continue de lire une `IllegalArgumentException`.

## Décisions

### D1 : un résolveur dans l'application, exposé par le runtime
- **Nature** : [PROPOSITION]
- **Exigences servies** : `named-entity-resolution` › L'existence d'un projet est vérifiée par un seul point de l'application
- **Choix** : `RegisteredProjects`, classe finale sans état, sur le port existant. Ports examinés : `SpecificationKnowledgeStore`
  suffit, aucun port nouveau.
- **Alternatives écartées** : un `requireProject` par transport (trois copies du message et de la décision) ; une méthode par
  défaut sur le port (elle mêlerait un refus d'usage au contrat de stockage, que chaque double de test hériterait).
- **Compromis** : les services applicatifs qui rendent `Optional` gardent leur forme ; l'appelant vérifie avant de les appeler.
- **ADR** : ADR-0186, appliqué.

### D2 : un sous-type pour les entités d'un projet
- **Nature** : [PROPOSITION]
- **Exigences servies** : `http-failure-status-mapping` › Every handler of the local HTTP adapter SHALL answer a failure of the common family with the same status and code
- **Choix** : HTTP rend 404 pour `ProjectEntityNotFoundException` seule ; la CLI rend 3 pour toute `EntityNotFoundException`.
- **Alternatives écartées** : 404 pour toute `EntityNotFoundException` (change trois contrats OpenAPI que la décision ne cite
  pas) ; `ApiFailure.notFound` dans chaque service (c'est la copie que ce change retire).
- **Compromis** : un pack inconnu reste un 400 en HTTP et un 3 en CLI.
- **ADR** : non concerné.

### D3 : l'absence d'une entité nommée est dite par le service qui la cherche
- **Nature** : [PROPOSITION]
- **Exigences servies** : `named-entity-resolution` › Un changement, une exigence ou une référence absents ne se lisent jamais comme une page vide ; les deux exigences de `change-orchestration-state`
- **Choix** : une lecture filtrée par changement rend `NamedChangePage`, qui dit la position du changement, et `requirePage()`
  lève l'absence : le résultat distingue « changement absent » de « pas d'`ACTIVE` », comme ADR-0192 le demande d'une lecture
  métier. Une évaluation, une mutation ou une observation externe lève `ProjectEntityNotFoundException` au lieu de
  `KnowledgeStoreException`. `ConstraintEvaluationQueryService` ne lève pas : les gardes de politique l'appellent, et une exception
  y arrêterait l'évaluation des autres règles.
- **Alternatives écartées** : contrôle dans chaque transport (oubliable, c'est le défaut constaté) ; exception levée par la lecture
  filtrée (contraire à ADR-0192) ; page publique à côté de la position (un appelant l'imprimerait sans regarder la position).
- **Compromis** : un appelant qui attrapait `KnowledgeStoreException` pour ce cas doit changer ; aucun n'existe hors transports.
- **ADR** : ADR-0192, appliqué.

### D4 : l'absence de snapshot ACTIVE est un état
- **Nature** : [DÉCISION] mainteneur, 2026-12-27
- **Exigences servies** : `named-entity-resolution` › Un projet enregistré sans snapshot ACTIVE est un refus d'état
- **Choix** : 4 sur toute la CLI, aligné sur le 409 de HTTP.
- **Alternatives écartées** : 3 partout (le projet existe : corriger l'identifiant ne servirait à rien).
- **Compromis** : rupture annoncée, listée commande par commande dans l'inventaire.
- **ADR** : ADR-0186, point 5, appliqué.

### D5 : requêtes et assertions de politique suivent la même règle
- **Nature** : [PROPOSITION]
- **Exigences servies** : `named-entity-resolution` › Un projet enregistré sans snapshot ACTIVE est un refus d'état
- **Choix** : `QueryExecutionService` vérifie le projet et son snapshot pour une portée projet ; `DefaultPolicyFactResolver`
  constate l'absence de snapshot avant d'exécuter la requête et rend `UNKNOWN`. `QueryExecutionService` lève au lieu de le dire dans
  son résultat : ADR-0092 veut une absence distincte du vide, une page de lignes n'a pas de place pour cette position, et la portée
  portefeuille levait déjà pour un portefeuille inconnu. `PolicyEvaluationService` vérifie qu'un projet nommé existe avant de lire
  les activations, pour `evaluate`, l'évaluation d'un pack et `dryRun`. Ni ADR-0093, qui vise une information absente, ni ADR-0186,
  point 5, ne demandent d'évaluer une portée qui ne désigne rien.
- **Alternatives écartées** : laisser zéro ligne (une assertion « zéro ligne attendue » rend `PASS` sur un projet jamais lu,
  contraire à ADR-0093) ; refuser aussi un membre non synchronisé d'un portefeuille (un seul membre bloquerait la vue) ; évaluer
  les politiques d'un projet absent (sans activation, une faute de frappe rend `PASS`).
- **Compromis** : une vue exécutée avant la première synchronisation échoue au lieu de rendre un tableau vide.
- **ADR** : ADR-0092 et ADR-0093, appliqués.

### D6 : règle ArchUnit et table d'inventaire
- **Nature** : [PROPOSITION]
- **Exigences servies** : `named-entity-resolution` › L'existence d'un projet est vérifiée par un seul point de l'application
- **Choix** : règle de dépendance (ArchUnit) : aucune classe de `com.morpheus.cli..`, `com.morpheus.api..`, `com.morpheus.mcp..`
  n'appelle `SpecificationKnowledgeStore#findProject`. Intention : un accès compilé, appel ou référence de méthode, sur le port ou
  sur un store qui l'implémente ; pas une mention. La table de la CLI est
  comparée à `CliCommandPaths`, avec ses exclusions nommées ; celles de HTTP et de MCP le sont aux contrats OpenAPI et au
  catalogue servi. Une seconde règle interdit aux mêmes classes
  `NamedChangePage#pageWhateverTheStanding`, qui rend la page d'un changement absent sans le dire.
- **Alternatives écartées** : assertion textuelle sur « project not found » (`ProjectRegistryApiServiceArchitectureTest` en a une,
  à remplacer).
- **Compromis** : la règle ne voit pas une lecture directe d'`activeSnapshot` ; la table la couvre par le comportement.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| L'audit compte sept classes CLI, six commandes à 0 et cinq routes ; l'inventaire en trouve davantage : requêtes, vues et exports à 0 | AUD-ARC-35 | `QueryExecutionService#projectRows` | D5 |
| Un changement absent rend 4 et 409 dans l'orchestration, la transition et le contexte augmenté, ce que l'audit ne relève pas | AUD-ARC-35 | `ChangeOrchestrationStateService`, `AugmentedContextService` | D3 |
| La spec `change-orchestration-state` exige ce refus « as a store failure » | spec principale | décision du mainteneur | exigence modifiée |
| `CliCommandRun#refuse` ne connaît pas les deux exceptions d'ADR-0186, point 5 | ADR-0186 | `CliCommandRun#refuse` | groupe 2 des tâches |
| `sync` et `sync-status` rendent 404 sans que l'OpenAPI le déclare | `MorpheusProjectSyncApiService` | `morpheus-v1.yaml` | §Contrats |
| `external-references list --owner` rend une liste vide pour une identité inconnue | `MorpheusExternalIntegrationCli#list` | règle proposée | conservé : l'identité n'a pas de type |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un projet absent reçoit la même réponse sur chaque surface | Chaque commande de la CLI | `NamedEntityExitCodeTableTest` (`morpheus-cli`) | existant |
| idem | Routes HTTP qui répondaient 409 | `NamedEntityStatusTableTest` (`morpheus-api`) | existant |
| idem | Fraîcheur d'un projet absent | les deux tables ; transcription `get_sync_status-absent-project` | existant |
| idem | Requête à portée projet | `QueryExecutionContractTest` et les tables | existant |
| idem | Évaluation de politiques d'un projet absent | `PolicyEvaluationServiceTest` et les trois tables | existant |
| idem | Valeur malformée et projet absent | `NamedEntityExitCodeTableTest` | existant |
| Un projet enregistré sans snapshot ACTIVE est un refus d'état | Lectures de la CLI ; Première synchronisation et fraîcheur | `NamedEntityExitCodeTableTest` | existant |
| idem | Portée portefeuille | `QueryExecutionContractTest` | existant |
| idem | Mutation de cycle de vie sur un projet jamais synchronisé | les tables de la CLI et de HTTP | existant |
| idem | Assertion de politique sur un projet jamais synchronisé | `DefaultPolicyFactResolverEvaluationTest` | existant |
| Un changement, une exigence ou une référence absents ne se lisent jamais comme une page vide | Lectures filtrées ; Critères d'une exigence absente ; Trace | transcriptions de `CliCommandTranscriptTest` et la table | existant |
| idem | Changement présent sans contrainte | `NamedEntityExitCodeTableTest` | existant |
| idem | Orchestration, contexte et transition | les deux tables ; `McpToolTranscriptTest` | existant |
| L'existence d'un projet est vérifiée par un seul point de l'application | Un transport recopie le contrôle | `ProjectExistenceHasOneResolverArchitectureTest`, violation plantée | existant |
| idem | Une commande ajoutée échappe à la table | `NamedEntityExitCodeTableTest`, comparée à `CliCommandPaths` | existant |
| Every handler of the local HTTP adapter … | Une entité de projet introuvable | `MorpheusHttpFailureResponsesTest` | existant |
| idem | Un policy pack inconnu garde sa réponse | `MorpheusPolicyAuditPagingHttpTest` | existant |
| The orchestration state is a read-only observation of the active snapshot | A change absent from the active snapshot | `ChangeOrchestrationStateServiceTest` | existant |
| Building the orchestration state SHALL read … | A change absent from the snapshot is still refused | `ChangeOrchestrationStateCostTest` | existant |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/named-entity-resolution.md` (à créer, à indexer) : les quatre vues et l'inventaire cible.
- `docs/developer/specifications/http-failure-status-mapping.md` et `docs/developer/specifications/change-orchestration-state.md`.
- `docs/user/CLI.md` §19 : la ligne 3 perd « snapshot », la ligne 4 et le paragraphe disent « projet sans snapshot `ACTIVE` ».
- `docs/developer/API.md` §16, `docs/developer/MCP.md`, notes de version.

## Questions ouvertes

Aucune.
