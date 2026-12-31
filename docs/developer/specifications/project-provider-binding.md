# Provider d'un projet enregistré (`project-provider-binding`)

Spec de référence : [`openspec/specs/project-provider-binding/spec.md`](../../../openspec/specs/project-provider-binding/spec.md)
· Relevé du 2026-12-18.
· Vues relevées le 2026-12-24 sur `9edf499a` ; les deux vues de composants, la séquence de la capacité d'écriture et
celle de la synchronisation refusée, le 2026-12-28.

## Objet et périmètre

Un projet enregistré garde le provider avec lequel il a été enregistré ; l'enregistrement le détermine en sondant le
répertoire avec chaque provider embarqué, et la publication, l'analyse d'un changement et la résolution de
`WRITE_CHANGE` ne lisent que celui-là.

- **Acteurs** : l'enregistrement unique `ProjectRegistration` (`com.morpheus.application.provider`), appelé par
  `projects add` (`MorpheusProjectCli`) et par `POST /api/v1/projects` (`MorpheusProjectRegistryApiService`) ; le
  catalogue `PublishableProviderCatalog` que le câblage du processus (`PackagedProviders`, `MorpheusMain`) construit et
  remet aux commandes et aux serveurs ; `ProjectStoreEntry.providerId` ; `RegisteredProjectWriteCapabilityResolver`.
- **Inclus** : le provider sur l'entrée persistée (stores mémoire et SQLite, migration V028), le choix à l'enregistrement,
  le rapport de ce choix, la résolution de `WRITE_CHANGE` depuis le provider inscrit.
- **Exclus** : la lecture et la publication d'un projet ([`project-ingestion-port.md`](project-ingestion-port.md)) ; la
  décision d'autoriser l'écriture (SEC-0187 garde la capacité distincte) ; les capacités
  qu'un provider déclare à la sonde (ADR-0191), qui n'entrent pas dans le choix.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A registered project SHALL keep the provider it was registered with | `ProjectStoreEntry.providerId`, relu à l'identique des deux stores ; une racine réinscrite garde son provider | `[EXIGENCE]` |
| R2 | Registration SHALL refuse a workspace that no packaged provider supports | refus `NO_PROVIDER_FOUND`, rien n'est persisté | `[EXIGENCE]` |
| R3 | Registration SHALL report the provider it retains among several supporting ones | la plus haute priorité du catalogue l'emporte, la réponse nomme le provider retenu et les autres ; à priorité égale, refus `MULTIPLE_PROVIDER_MATCHES` | `[EXIGENCE]` |
| R4 | A project registered before its provider was recorded SHALL read back with the OpenSpec provider | la migration V028 écrit `openspec` pour tout projet existant | `[EXIGENCE]` |
| R5 | The write capability of a project SHALL be resolved from its registered provider | seul le provider inscrit est sondé ; le refus le nomme | `[EXIGENCE]` |
| R6 | A refusal of a provider the launcher does not package SHALL name the packaged providers | le refus nomme le provider enregistré, puis les providers embarqués dans l'ordre de leurs identifiants, ou `none` ; jamais le répertoire | `[EXIGENCE]` |

## Comportement détaillé

### Ce que l'enregistrement décide (R1, R2, R3)

`[EXISTANT VÉRIFIÉ]` `ProjectRegistration.register(workspace)` cherche d'abord un projet de même racine
(`SourceLocator.file`). S'il existe, il est rendu tel quel, avec son provider enregistré, et jamais refusé : seule la liste
`otherProviders` est recalculée par le catalogue d'aujourd'hui. Sinon, chaque provider du catalogue sonde le répertoire :

| Providers qui supportent le répertoire | Effet |
|---|---|
| aucun | refus `NO_PROVIDER_FOUND`, qui joint le refus de chaque provider qui a reconnu des sources (message de sa sonde) |
| un seul | enregistré avec lui, `otherProviders` vide |
| plusieurs, une priorité la plus haute | enregistré avec celui-là, les autres nommés dans `otherProviders` |
| plusieurs, la plus haute priorité partagée | refus `MULTIPLE_PROVIDER_MATCHES`, qui nomme les providers à égalité |

Les priorités sont celles que déclare le câblage du processus (`PackagedProviders` : OpenSpec 100, Structured Markdown
50), les mêmes que `composition sync`. L'ordre des identifiants ne décide jamais. Le refus est `IllegalStateException`
(`ProviderRegistrationRefusedException`) : HTTP `400`, CLI code de sortie `STATE_ERROR`. La fixture
`experiments/m0/fixtures/openspec-basic` porte à la fois `openspec/` et `morpheus/specification.md` : elle s'enregistre
avec `openspec` et rapporte `structured-markdown`.

### Le provider ne change pas après l'enregistrement (R1)

`[EXISTANT VÉRIFIÉ]` `putProject` des deux stores compare l'identité et la racine d'une entrée existante, jamais son
provider. `ProjectSnapshotImportService` ne réécrit plus l'entrée d'un projet enregistré : il vérifie la racine
(`project identity collision` sinon). Il n'insère une entrée que pour un projet absent, cas de la publication directe des
tests, avec le plus petit identifiant de provider que nomme la provenance des spécifications du contenu ; un contenu sans
spécification est refusé.

### La capacité d'écriture (R5, R6)

`[EXISTANT VÉRIFIÉ]` `RegisteredProjectWriteCapabilityResolver` lit le provider de l'entrée dans le catalogue, ne sonde
que lui, et refuse en nommant le provider : projet non enregistré, racine qui n'est pas un fichier, provider non embarqué
par ce launcher, provider qui ne supporte plus le répertoire, provider qui ne déclare pas `WRITE_CHANGE`. Pour un
provider non embarqué, la raison est `WRITE_CHANGE is unavailable:` suivi du message ci-dessous.

### Un provider non embarqué (R1, R6)

`[EXISTANT VÉRIFIÉ]` Un projet dont le provider n'est pas dans le catalogue du launcher en cours est refusé avant toute
lecture, à la synchronisation et à l'analyse d'un changement : HTTP `409`, CLI `STATE_ERROR`, résultat d'outil MCP
`isError: true`. Aucun autre provider ne le lit à sa place. Le message est le même partout :

```text
the provider of this project is not packaged by this launcher: <enregistré>; packaged providers: <liste ou none>
```

`PublishableProviderCatalog.packagedNames()` est seul à mettre cette liste en texte ; le refus d'un enregistrement
(`NO_PROVIDER_FOUND`) l'emploie aussi. Le message ne nomme ni la racine du projet ni aucun autre emplacement.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui construit un provider, et qui le reçoit ? | CLI et câblage ; API HTTP locale et distante ; Serveur MCP ; Ingestion et publication ; Gouvernance et portefeuille ; Providers et plugins ; Persistance | R1, R2, R3, R5 | [ci-dessous](#qui-construit-un-provider-et-qui-le-reçoit-) |
| Activité | flowchart (activité, adaptation UML) | Que devient un répertoire à l'enregistrement ? | Ingestion et publication | R1, R2, R3 | [ci-dessous](#que-devient-un-répertoire-à-lenregistrement-) |
| Séquence | sequenceDiagram | Dans quel ordre l'enregistrement lit-il, sonde-t-il et écrit-il ? | CLI et câblage ; API HTTP locale et distante ; Ingestion et publication ; Persistance | R1, R2, R3 | [ci-dessous](#dans-quel-ordre-lenregistrement-lit-il-sonde-t-il-et-écrit-il-) |
| Séquence | sequenceDiagram | Comment la capacité d'écriture d'un projet est-elle décidée ? | Gouvernance et portefeuille ; Ingestion et publication ; Providers et plugins ; Persistance | R5, R6 | [ci-dessous](#comment-la-capacité-décriture-dun-projet-est-elle-décidée-) |
| Classes | classDiagram | Quels types relient un projet à son provider ? | Ingestion et publication ; Socle applicatif ; Gouvernance et portefeuille | R1, R3, R5 | [ci-dessous](#quels-types-relient-un-projet-à-son-provider-) |
| Composants | flowchart (composants, adaptation UML) | Qui met la liste en texte, et qui la relaie ? | CLI et câblage ; API HTTP locale et distante ; Serveur MCP ; Ingestion et publication ; Gouvernance et portefeuille | R6 | [ci-dessous](#qui-met-la-liste-en-texte-et-qui-la-relaie-) |
| Séquence | sequenceDiagram | Que reçoit l'appelant d'une synchronisation refusée ? | CLI et câblage ; API HTTP locale et distante ; Serveur MCP ; Ingestion et publication | R1, R6 | [ci-dessous](#que-reçoit-lappelant-dune-synchronisation-refusée-) |
| Persistance | erDiagram | Où le provider d'un projet est-il écrit ? | Persistance | R1, R4 | [ci-dessous](#où-le-provider-dun-projet-est-il-écrit-) |

Non applicables : états (le provider est fixé à l'enregistrement et ne change plus) ; paquets (aucune frontière propre ; la règle
sur la construction d'un provider appartient à [`project-ingestion-port`](project-ingestion-port.md)) ; cas d'utilisation (les
commandes et les routes existaient) ; déploiement et contexte (aucun nœud ni système externe).

### Qui construit un provider, et qui le reçoit ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R3, R5.

```mermaid
flowchart LR
    subgraph CAB["CLI et câblage"]
        MM["MorpheusMain<br/>PackagedProviders.catalog"]
        CLI["commandes projects, sync,<br/>analyze-change, composition"]
        LCL["MorpheusControlledLifecycleCli"]
        CWR["CliProjectWriteCapabilityResolver"]
    end
    HTTP["MorpheusHttpServer et<br/>MorpheusRemoteHttpServer"]
    MCP["MorpheusMcpServer"]
    subgraph APP["Application"]
        CAT["PublishableProviderCatalog"]
        REG["ProjectRegistration"]
        WCR["RegisteredProjectWriteCapabilityResolver"]
        PPR(["port SpecificationProvider"])
        PST(["port SpecificationKnowledgeStore"])
    end
    PRO["OpenSpecSpecificationProvider<br/>StructuredMarkdownSpecificationProvider"]
    STO[("stores mémoire et SQLite")]
    MM -->|catalogue| CLI
    MM -->|catalogue| LCL
    MM -->|catalogue et résolveur| HTTP
    MM -->|catalogue et résolveur| MCP
    MM --> CWR
    CLI --> REG
    HTTP --> REG
    LCL --> WCR
    CWR --> WCR
    REG -->|probeAll| CAT
    WCR -->|providerOf| CAT
    CAT --> PPR
    REG -->|putProject| PST
    WCR -->|findProject| PST
    PRO -.->|implémente| PPR
    STO -.->|implémente| PST
```

- `PackagedProviders` est le seul à construire un provider ; les commandes et les serveurs reçoivent le catalogue.
- Le serveur MCP n'enregistre aucun projet. Il reçoit le catalogue, par lequel `sync_project` publie et
  `analyze_change` lit, et le résolveur de `WRITE_CHANGE`.
- Les deux chemins de l'écriture, la commande locale et les serveurs, finissent dans le même
  `RegisteredProjectWriteCapabilityResolver`.
- Les commandes `sync` et `analyze-change`, les routes HTTP de synchronisation et d'analyse, et les outils MCP `sync_project` et
  `analyze_change` lisent aussi le provider d'un projet dans le catalogue, par `providerOf` ; cette lecture est décrite
  par [`project-ingestion-port`](project-ingestion-port.md).

### Que devient un répertoire à l'enregistrement ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart TD
    W[workspace] --> P[chaque provider du catalogue sonde]
    P --> E{racine déjà enregistrée ?}
    E -->|oui| X[projet existant, provider inchangé, otherProviders recalculé]
    E -->|non| S{providers qui supportent}
    S -->|aucun| N[NO_PROVIDER_FOUND, rien persisté]
    S -->|un ou plusieurs| H{une seule plus haute priorité ?}
    H -->|non| M[MULTIPLE_PROVIDER_MATCHES, rien persisté]
    H -->|oui| R[enregistré avec ce provider, les autres nommés]
```

- La sonde a lieu dans tous les cas : pour une racine déjà enregistrée, elle ne sert qu'à recalculer `otherProviders`.
- Une racine déjà enregistrée n'est jamais refusée, même si plus aucun provider ne supporte le répertoire.

### Dans quel ordre l'enregistrement lit-il, sonde-t-il et écrit-il ?

Type : sequenceDiagram · Existant vérifié · Exigences R1, R2, R3.

```mermaid
sequenceDiagram
    participant T as projects add ou POST /api/v1/projects
    participant R as ProjectRegistration
    participant S as SpecificationKnowledgeStore
    participant C as PublishableProviderCatalog
    T->>R: register(workspace)
    R->>S: findProjectByRoot(root)
    S-->>R: entrée existante ou absente
    R->>C: probeAll(workspace)
    C-->>R: une réponse de sonde par provider
    alt racine déjà enregistrée
        R-->>T: Registered(projet existant, created faux, otherProviders)
    else aucun provider ne supporte
        R-->>T: ProviderRegistrationRefusedException NO_PROVIDER_FOUND
        Note over T: HTTP 400, CLI STATE_ERROR
    else plus haute priorité partagée
        R-->>T: ProviderRegistrationRefusedException MULTIPLE_PROVIDER_MATCHES
        Note over T: HTTP 400, CLI STATE_ERROR
    else un provider l'emporte
        R->>S: putProject(id, racine, providerId)
        R-->>T: Registered(nouveau projet, created vrai, otherProviders)
    end
```

- `putProject` n'est appelé que dans la dernière branche : un refus ne laisse aucune ligne.
- Les deux surfaces appellent la même classe et ne diffèrent que par la forme du refus et de la réponse.
- Sur HTTP, le texte du refus passe par `BoundaryFailureMessage.safe` avant d'être relayé.

### Comment la capacité d'écriture d'un projet est-elle décidée ?

Type : sequenceDiagram · Existant vérifié · Exigences R5, R6.

```mermaid
sequenceDiagram
    participant M as ControlledChangeLifecycleMutationService
    participant W as RegisteredProjectWriteCapabilityResolver
    participant S as SpecificationKnowledgeStore
    participant C as PublishableProviderCatalog
    participant P as provider enregistré du projet
    M->>W: resolve(projectId)
    W->>S: findProject(projectId)
    alt projet absent, ou racine qui n'est pas un fichier
        W-->>M: denied(raison)
    else projet lu
        W->>C: providerOf(projet)
        alt provider non embarqué
            W-->>M: denied, provider enregistré puis providers embarqués ou none
        else provider embarqué
            W->>P: probe(racine)
            alt répertoire non supporté, ou WRITE_CHANGE non déclaré
                W-->>M: denied, le provider est nommé
            else WRITE_CHANGE déclaré
                W-->>M: allowed(providerId, raison)
            end
        end
    end
    alt denied
        M-->>M: résultat NOT_AUTHORIZED, rien écrit
    else allowed
        M->>M: confirmation, révision attendue, puis transition
    end
```

- Seul le provider enregistré est sondé : la présence d'un autre provider sur la même racine ne change pas la réponse.
- Une capacité accordée n'écrit rien par elle-même : la confirmation et la révision attendue sont contrôlées ensuite.
- Une commande déjà appliquée sous la même clé d'idempotence est rendue avant toute résolution.

### Quels types relient un projet à son provider ?

Type : classDiagram · Existant vérifié · Exigences R1, R3, R5.

```mermaid
classDiagram
    class ProjectStoreEntry {
        <<record>>
        ProjectSpecificationId id
        SourceLocator rootLocator
        ProviderId providerId
    }
    class ProjectRegistration {
        +register(Path workspace) Registered
    }
    class Registered {
        <<record>>
        ProjectStoreEntry project
        boolean created
        List~ProviderId~ otherProviders
    }
    class PublishableProviderCatalog {
        +find(ProviderId) Optional~PublishableProvider~
        +providerOf(ProjectStoreEntry) PublishableProvider
        +probeAll(Path) List~ProviderProbeResult~
    }
    class PublishableProvider {
        <<record>>
        List~Path~ sourceDirectories
        int priority
    }
    class SpecificationProvider {
        <<interface>>
        +id() ProviderId
        +probe(Path) ProviderProbeResult
    }
    class SpecificationContentReader {
        <<interface>>
        +providerId() ProviderId
    }
    class ChangeWriteCapabilityResolver {
        <<interface>>
        +resolve(ProjectSpecificationId) ChangeWriteCapabilityObservation
    }
    class RegisteredProjectWriteCapabilityResolver
    ProjectRegistration ..> Registered : rend
    Registered *-- ProjectStoreEntry
    ProjectRegistration --> PublishableProviderCatalog
    PublishableProviderCatalog "1" o-- "0..*" PublishableProvider
    PublishableProvider *-- SpecificationProvider
    PublishableProvider *-- SpecificationContentReader
    ProjectStoreEntry ..> PublishableProvider : providerId, résolu par le catalogue
    ChangeWriteCapabilityResolver <|.. RegisteredProjectWriteCapabilityResolver
    RegisteredProjectWriteCapabilityResolver --> PublishableProviderCatalog
```

- L'entrée persistée ne garde qu'un identifiant : le catalogue du launcher en cours le résout, et `providerOf` lève
  `ProviderNotPackagedException` quand il ne l'embarque pas.
- `PublishableProvider` refuse un lecteur dont l'identifiant diffère de celui du provider, et une priorité négative.
- `PublishableProviderCatalog.none()` ne contient aucun provider : tout enregistrement y est refusé.

### Qui met la liste en texte, et qui la relaie ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R6.

```mermaid
flowchart LR
    subgraph transports["CLI, Serveur MCP, API HTTP"]
        relais["relais du message"]
    end
    subgraph ingestion["Ingestion et publication"]
        inscription["ProjectRegistration"]
        catalogue["PublishableProviderCatalog"]
        refus["ProviderNotPackagedException"]
    end
    subgraph gouvernance["Gouvernance et portefeuille"]
        ecriture["RegisteredProjectWriteCapabilityResolver"]
    end
    relais -->|providerOf| catalogue
    ecriture -->|providerOf| catalogue
    inscription -->|packagedNames| catalogue
    catalogue -.->|"lève, avec la liste"| refus
```

- Le catalogue est le seul propriétaire de la liste et de sa forme.
- La capacité d'écriture reprend le message du refus ; elle ne le recompose pas.

### Que reçoit l'appelant d'une synchronisation refusée ?

Type : sequenceDiagram · Existant vérifié · Exigences R1, R6.

```mermaid
sequenceDiagram
    autonumber
    actor A as CLI, MCP ou HTTP
    participant K as PublishableProviderCatalog
    participant P as PublishableProvider
    A->>K: providerOf(projet)
    alt provider embarqué
        K-->>A: le provider enregistré
        A->>P: lecture du workspace
    else provider non embarqué
        K-->>A: ProviderNotPackagedException, provider enregistré puis providers embarqués ou none
        Note over A,P: aucun autre provider ne lit le workspace
    end
```

- Le refus précède toute lecture : aucun provider de repli n'est choisi, et le snapshot `ACTIVE` reste en place.

### Où le provider d'un projet est-il écrit ?

Type : erDiagram · Existant vérifié · Exigences R1, R4.

```mermaid
erDiagram
    projects {
        TEXT id PK
        TEXT root_scheme UK "unique avec root_value"
        TEXT root_value UK "uq_projects_root"
        TEXT provider_id "NOT NULL DEFAULT 'openspec' (V028)"
    }
    knowledge_snapshots {
        TEXT id PK
        TEXT project_id FK
        TEXT state "un seul ACTIVE par projet"
    }
    projects ||--o{ knowledge_snapshots : "publie, ON DELETE CASCADE"
```

- La migration `V028__project_provider.sql` ajoute la colonne par `ALTER TABLE` : aucune table n'est reconstruite, donc
  l'identité, la racine et les snapshots d'un projet existant restent tels quels.
- La valeur par défaut ne sert qu'aux lignes antérieures ; `SqliteSpecificationKnowledgeStore.putProject` écrit toujours la
  colonne.
- D'autres tables référencent `projects(id)` ; elles ne sont pas dessinées, la colonne ne les touche pas.

## Écarts et questions ouvertes

- **Écart décidé : le provider non embarqué est refusé avant la lecture, sans état de synchronisation en échec.**
  Enregistrer l'échec d'une synchronisation (`syncService.fail`) exige un plan, qui exige l'inventaire scanné sous les
  répertoires du provider : il n'existe pas quand le provider est inconnu. Le refus est donc nommé et ne publie rien,
  mais n'écrit pas l'état de synchronisation.
- **Rejeu à la main** : `projects add` puis `sync` avec la CLI construite publient une copie d'`openspec-basic` et une
  copie réduite à `morpheus/`, et refusent un répertoire vide (24/12/2026, tâche 7.4 du changement).
- Le provider d'un projet ne se change pas : changer de provider suppose de réenregistrer le répertoire. Aucune
  sélection explicite à l'enregistrement n'existe (décision du mainteneur, Q3).

## Traçabilité

| Exigence | Scénario | Conception | Preuve |
|---|---|---|---|
| R1 | A Structured Markdown workspace is registered | D1, D2, D6 ; vue d'activité, séquence de l'enregistrement | [`ProjectRegistrationTest`](../../../morpheus-application/src/test/java/com/morpheus/application/provider/ProjectRegistrationTest.java)`#aWorkspaceOnlyOneProviderSupportsIsRegisteredWithThatProvider` ; [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#aStructuredMarkdownWorkspaceIsRegisteredAndSyncedThroughItsOwnProvider` ; [`MorpheusProjectProviderBindingApiServiceContractTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusProjectProviderBindingApiServiceContractTest.java)`#aStructuredMarkdownWorkspaceIsRegisteredAndPublishedThroughTheMarkdownProvider` |
| R1 | The two stores agree | D2, D4 ; vue de persistance | [`ProjectRegistrationPersistenceParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProjectRegistrationPersistenceParityTest.java)`#bothStoresKeepTheRegisteredProviderAndReadItBackByIdentityByRootAndInTheList` |
| R1 | The same root is registered again | D4 ; vue d'activité, séquence de l'enregistrement | `ProjectRegistrationTest#aRootThatIsAlreadyRegisteredAnswersItsProjectAndItsProviderWhateverTheCatalogSaysNow` ; `ProjectRegistrationPersistenceParityTest#bothStoresLeaveTheProviderAsItWasWhenTheSameProjectIsPutAgainWithAnother` ; [`ProjectSnapshotImportContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProjectSnapshotImportContractTest.java)`#aPublicationKeepsTheProviderAProjectWasRegisteredWithAndNamesTheOneOfAProjectItRegisters` |
| R2 | A directory without any specification source | D6 ; vue d'activité, séquence de l'enregistrement | `ProjectRegistrationTest#aWorkspaceNoProviderSupportsIsRefusedUnderItsCodeAndNothingIsPersisted` ; `MorpheusCliTest#aRegistrationRefusedForAnUnsupportedWorkspaceNamesTheCodeAndWhyAndPersistsNothing` ; `MorpheusProjectProviderBindingApiServiceContractTest#aDirectoryWithoutAnySpecificationSourceIsRefusedUnderItsCodeAndNothingIsPersisted` |
| R3 | A workspace with an OpenSpec tree and a Structured Markdown source | D6 ; vue d'activité, séquence de l'enregistrement | `ProjectRegistrationTest#severalSupportingProvidersRegisterTheOneOfHighestPriorityAndNameTheOthers` ; `MorpheusProjectProviderBindingApiServiceContractTest#aWorkspaceThatTwoProvidersSupportIsRegisteredWithTheOneOfHighestPriorityAndTheOtherIsNamed` |
| R3 | Two supporting providers with the same declared priority | D6 ; vue d'activité, séquence de l'enregistrement | `ProjectRegistrationTest#providersOfTheSameHighestPriorityAreRefusedNamedAndNothingIsPersisted` ; `#theHighestPriorityDecidesNotTheOrderOfTheIdentifiers` |
| R4 | A database written by the last released schema is upgraded | D3 ; vue de persistance | [`ReleasedSchemaUpgradeTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/ReleasedSchemaUpgradeTest.java) (provider relu `openspec` après la migration) |
| R5 | The registered provider does not declare the capability | D7 ; séquence de la capacité d'écriture | [`RegisteredProjectWriteCapabilityResolverTest`](../../../morpheus-application/src/test/java/com/morpheus/application/lifecycle/mutation/RegisteredProjectWriteCapabilityResolverTest.java)`#aRegisteredProviderThatDeclaresNoWriteCapabilityMeansNoWriteCapability` |
| R5 | Another provider supports the same root | D7 ; séquence de la capacité d'écriture | `RegisteredProjectWriteCapabilityResolverTest#anotherWriterPackagedBesideTheRegisteredProviderIsNeitherProbedNorAnAmbiguity` |
| R6 | A synchronization names what the launcher packages | séquence de la synchronisation refusée | [`PublishableProviderCatalogTest`](../../../morpheus-application/src/test/java/com/morpheus/application/provider/PublishableProviderCatalogTest.java)`#aProjectWhoseProviderTheCatalogDoesNotHoldIsRefusedByNameAndNeverReadByAnotherProvider` ; `MorpheusCliTest#aProjectWhoseProviderTheLauncherDoesNotPackageIsRefusedWithTheProvidersItPackages` ; [`MorpheusProjectMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusProjectMcpToolsTest.java)`#aProviderTheLauncherDoesNotPackageIsNamedWithThePackagedOnesAndNothingIsRead` ; `MorpheusProjectProviderBindingApiServiceContractTest#aProjectWhoseProviderTheServerDoesNotPackageIsRefusedByNameBeforeAnyRead` (snapshot `ACTIVE` inchangé) |
| R6 | A launcher that packages no provider | séquence de la synchronisation refusée | `PublishableProviderCatalogTest#aCatalogThatPackagesNoProviderSaysNoneBesideTheProviderOfTheProject` |
| R6 | The write capability is denied for the same cause | vue de composants de R6 ; séquence de la capacité d'écriture | `RegisteredProjectWriteCapabilityResolverTest#aProjectWhoseProviderTheLauncherDoesNotPackageIsDeniedByName` |
| R6 | The refusal is relayed without a location | vue de composants de R6 | [`MorpheusProjectSyncDisclosureTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusProjectSyncDisclosureTest.java)`#aProviderTheServerDoesNotPackageIsAnsweredWithThePackagedOnesAndWithoutTheWorkspace` ; [`MorpheusRemoteHttpServerTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteHttpServerTest.java)`#remoteFacadeRequiresBearerEnforcesRolesAndBoundsConcurrency` ; `MorpheusProjectMcpToolsTest#aProviderTheLauncherDoesNotPackageIsNamedWithThePackagedOnesAndNothingIsRead` |

## Sources

- Changement : `openspec/changes/archive/2026-12-24-publish-a-project-through-the-provider-it-was-registered-with/` (conception D1 à D8).
- Changement de R6 : `2026-12-28-name-the-embedded-providers-in-a-refusal` (conception D1).
- Décision : ADR-0178 ; ADR-0169 reste le choix du provider de référence.
- Pages liées : [`project-ingestion-port.md`](project-ingestion-port.md), [`../OPENSPEC_PROVIDER.md`](../OPENSPEC_PROVIDER.md).
