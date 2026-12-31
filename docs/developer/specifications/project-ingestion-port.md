# Ingestion d'un projet par le port de fournisseur (`project-ingestion-port`)

Spec de référence : [`openspec/specs/project-ingestion-port/spec.md`](../../../openspec/specs/project-ingestion-port/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a` ; la séquence et la vue de composants, le 2026-12-28.

## Objet et périmètre

Le contenu d'un projet atteint un instantané publié par un seul chemin : le port `SpecificationContentReader`, enveloppé
par `ProjectContentIngestion`, celui du fournisseur avec lequel le projet a été enregistré
([`project-provider-binding.md`](project-provider-binding.md)). Ce chemin refuse par son nom une lecture incomplète,
publie telle quelle une lecture complète, et laisse au module du fournisseur les répertoires qu'il lit.

- **Acteurs** : la synchronisation (`ProjectSynchronization`, qu'appellent la route HTTP, la commande `sync` et l'outil
  MCP `sync_project` : [`project-synchronization.md`](project-synchronization.md)), l'analyse d'un changement
  (`WorkspaceChangeAnalysis`, qu'appellent `analyze-change`, la route `analysis` et l'outil MCP `analyze_change`), le catalogue
  `PublishableProviderCatalog` que le câblage du processus construit, les fournisseurs OpenSpec, Markdown structuré et synthétique.
- **Inclus** : `ProjectContentIngestion`, `IncompleteProjectReadException`, l'enregistrement de l'échec de synchronisation,
  les deux règles de la frontière des transports.
- **Exclus** : la publication d'un instantané (`ProjectSnapshotImportService`) ; la lecture du contenu d'OpenSpec
  ([`openspec-provider-reading.md`](openspec-provider-reading.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The publication path SHALL read a project through the provider port | tout lecteur de contenu de projet passe par `SpecificationContentReader` ; un transport ne dépend d'aucun type de fournisseur hors des deux ports | `[EXIGENCE]` |
| R2 | An incomplete read SHALL NOT be published | refus nommé d'une lecture sans contenu, avec catégorie en échec ou rejetée, synchronisation enregistrée en échec, instantané actif inchangé ; autres cas publiés avec un diagnostic | `[EXIGENCE]` |
| R3 | A complete read SHALL be published as the port returned it | lecture complète publiée avec exactement le contenu rendu ; un re-synchronisation identique ne montre aucune différence | `[EXIGENCE]` |
| R4 | The scanned directories SHALL be stated by the provider module | les répertoires scannés sont énoncés une fois, dans le module du fournisseur ; un transport ne les nomme pas | `[EXIGENCE]` |
| R5 | A refused read SHALL carry the error diagnostics of the provider | le refus porte chaque diagnostic `ERROR` distinct du fournisseur, avec son code, ses détails et sa source ; son texte ne relaie que les messages | `[EXIGENCE]` |
| R6 | A publication SHALL read a project through the reader of its registered provider | une synchronisation et l'analyse d'un changement lisent par le lecteur du provider du projet, de la CLI comme de HTTP ; un provider non embarqué est refusé par son nom avant toute lecture | `[EXIGENCE]` |
| R7 | A sync SHALL scan the directories its registered provider states | l'inventaire se scanne sous les répertoires du provider du projet, et sous aucun autre | `[EXIGENCE]` |
| R8 | No transport class SHALL construct a specification provider | aucune classe de `api`, `cli`, `mcp` ne construit un type de provider, hors le câblage nommé `PackagedProviders` | `[EXIGENCE]` |

## Comportement détaillé

### Ce que `ProjectContentIngestion.read` décide (R2)

`[EXISTANT VÉRIFIÉ]` L'ingestion demande au port les huit catégories de `PUBLISHED_CATEGORIES` (spécifications courantes,
exigences, scénarios, changements, deltas d'exigences, contraintes, décisions de conception, tâches d'implémentation).
Pour chacune, selon le rapport de catégorie :

| Rapport de la catégorie | Effet |
|---|---|
| absent | non lue : refus |
| `FAILED` | refus |
| `PARTIAL` avec le code `INVALID_SOURCE` | refus (une source a été rejetée) |
| `PARTIAL` pour une autre raison | publiée, avec les diagnostics du fournisseur |
| `UNSUPPORTED` | publiée ; un avertissement `OPTIONAL_CAPABILITY_UNAVAILABLE` nomme la catégorie si le fournisseur ne l'a pas déjà fait |
| `READ` ou `ABSENT` | publiée (une catégorie simplement absente ne bloque pas) |

Un résultat sans contenu est refusé même si toutes les catégories sont rapportées. Le refus est
`IncompleteProjectReadException` (sous-classe de `IllegalStateException`) : message
`project read is incomplete, nothing was published: provider <id> …` suivi des catégories non lues avec leur statut
(`CATEGORIE=STATUT`, `UNREPORTED` si le fournisseur n'a rien rapporté), puis au plus cinq erreurs distinctes du
fournisseur (`MAX_RELAYED_ERRORS`) et le compte du reste. Chaque surface la rend comme un échec d'état : HTTP `409`
`STATE_CONFLICT`, CLI code de sortie `STATE_ERROR`, résultat d'outil MCP `isError: true`.

`[EXISTANT VÉRIFIÉ]` Le refus porte aussi les diagnostics eux-mêmes (R5) : `providerErrors()` rend chaque diagnostic
`ERROR` distinct, dans l'ordre du fournisseur, sans borne propre. Le texte ne reçoit pas leurs détails : il est relayé
par HTTP, où un détail ne passe que par la projection à liste de clés de `BoundedDiagnostics.remote`. La CLI relaie
ces diagnostics sous sa ligne d'erreur par `BoundedDiagnostics.local` ([`cli-argument-base`](cli-argument-base.md)) ;
la réponse HTTP d'un refus ne porte que le texte.

### L'échec enregistré et l'instantané actif (R2)

`[EXISTANT VÉRIFIÉ]` Dans `ProjectSynchronization`, toute `RuntimeException` levée après la préparation du plan, donc un refus
de lecture, clôt le plan en échec (`IncrementalSyncService.fail`) puis est relancée. La publication n'a pas eu lieu :
l'instantané actif est celui d'avant. Côté HTTP, les diagnostics relayés passent par `BoundedDiagnostics.remote`.

### Les répertoires et le fournisseur inscrit (R1, R4, R6, R7, R8)

`[EXISTANT VÉRIFIÉ]` Chaque module de fournisseur déclare ses répertoires (`OpenSpecSpecificationProvider.SOURCE_DIRECTORIES`,
`StructuredMarkdownSpecificationProvider.SOURCE_DIRECTORIES`) ; le catalogue les remet avec le lecteur, et la
synchronisation passe ceux du fournisseur du projet au scanneur. Un transport ne construit aucun fournisseur ni lecteur : le câblage
du processus construit le catalogue une fois (`PackagedProviders`), et la règle sur le bytecode de R8 le tient.
`WorkspaceChangeAnalysis`, pour la commande `analyze-change`, la route HTTP `analysis` et l'outil MCP `analyze_change`, lit aussi par
l'ingestion, par le lecteur du fournisseur du projet, sans demander l'archive, et n'enregistre aucune synchronisation.

`[EXISTANT VÉRIFIÉ]` Un projet dont le fournisseur n'est pas dans le catalogue du launcher est refusé par son nom avant
toute lecture : HTTP `409`, CLI `STATE_ERROR`, résultat d'outil MCP `isError: true`. Le refus ne passe pas par la clôture d'un plan, qui exige l'inventaire
scanné sous les répertoires du fournisseur : l'état de synchronisation n'enregistre pas ce refus.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Que devient une lecture, catégorie par catégorie ? | Ingestion et publication, Providers et plugins | R2, R3 | [ci-dessous](#que-devient-une-lecture-catégorie-par-catégorie-) |
| Séquence | sequenceDiagram (UML) | Qui lit un projet, et par quel chemin ? | API HTTP locale et distante, CLI et câblage, Serveur MCP, Ingestion et publication, Providers et plugins | R1, R2, R4, R6 | [ci-dessous](#qui-lit-un-projet-et-par-quel-chemin-) |
| Composants | flowchart (composants, adaptation UML) | Quelle partie nomme un fournisseur, et lesquelles n'en connaissent que le port ? | CLI et câblage, API HTTP locale et distante, Serveur MCP, Ingestion et publication, Requêtes et analyse, Providers et plugins | R1, R4, R7, R8 | [ci-dessous](#quelle-partie-nomme-un-fournisseur-et-lesquelles-nen-connaissent-que-le-port-) |
| Classes | classDiagram (UML) | Que se transmettent le port, l'ingestion et le refus ? | Ingestion et publication | R1, R2, R5, R7 | [ci-dessous](#que-se-transmettent-le-port-lingestion-et-le-refus-) |

Non applicables : états (l'état de synchronisation appartient à une autre capacité) ; persistance (l'ingestion n'écrit rien, la publication
est ailleurs) ; paquets (la frontière des transports est dans les composants) ; cas d'utilisation (une seule intention,
publier un projet) ; déploiement et contexte (aucun système externe).

### Que devient une lecture, catégorie par catégorie ?

Type : flowchart (activité, adaptation UML).
Existant vérifié. Il répond à R2 et R3.

```mermaid
flowchart TD
    R["Port : SpecificationContentReader.read(huit catégories)"] --> C{"Contenu présent ?"}
    C -->|"non"| X["refus nommé : IncompleteProjectReadException"]
    C -->|"oui"| K{"Catégorie : absente du rapport,<br/>FAILED, ou PARTIAL avec INVALID_SOURCE ?"}
    K -->|"oui, au moins une"| X
    K -->|"non"| U{"Catégorie UNSUPPORTED ?"}
    U -->|"oui"| W["publiée + avertissement qui la nomme"]
    U -->|"non"| P["publiée telle que rendue par le port"]
    X --> F["IncrementalSyncService.fail : synchronisation enregistrée en échec<br/>instantané actif inchangé"]
```

### Qui lit un projet, et par quel chemin ?

Type : sequenceDiagram (UML).
Existant vérifié. Il répond à R1 et R4 : une synchronisation lit par l'ingestion, jamais par un type de fournisseur hors du
port. L'analyse d'un changement lit par la même ingestion, sans scan ni plan.

```mermaid
sequenceDiagram
    participant T as Transport (api, cli ou mcp)
    participant K as PublishableProviderCatalog
    participant U as ProjectSynchronization
    participant I as ProjectContentIngestion
    participant P as SpecificationContentReader (fournisseur)
    participant S as ProjectSnapshotImportService
    T->>K: providerOf(projet)
    K-->>T: lecteur et répertoires du fournisseur inscrit
    T->>U: synchronize(projet, fournisseur, workspace)
    U->>U: scanne ces répertoires
    U->>I: read(workspace, projectId, résolveur d'identités)
    I->>P: read(requête des huit catégories)
    P-->>I: ProviderReadResult
    alt lecture complète ou publiable
        I-->>U: NormalizedProjectContent
        U->>S: publishFull(contenu)
        U-->>T: reçu
    else lecture incomplète
        I-->>U: IncompleteProjectReadException
        U->>U: plan clos en échec
        U-->>T: IncompleteProjectReadException (409, STATE_ERROR ou isError)
    end
```

### Quelle partie nomme un fournisseur, et lesquelles n'en connaissent que le port ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R4, R7, R8.

```mermaid
flowchart LR
    subgraph cli["CLI et câblage"]
        packaged["launch.PackagedProviders"]
        project["MorpheusProjectCli"]
        change["MorpheusChangeCli"]
    end
    subgraph api["API HTTP locale et distante"]
        sync["MorpheusProjectSyncApiService"]
        analyzeApi["MorpheusChangeAnalysisApiService"]
    end
    subgraph mcp["Serveur MCP"]
        syncTool["MorpheusProjectMcpTools<br/>sync_project"]
        analyzeTool["MorpheusChangeAnalysisMcpTools<br/>analyze_change"]
    end
    subgraph app["Ingestion et publication"]
        catalog["PublishableProviderCatalog<br/>PublishableProvider"]
        synchronization["ProjectSynchronization"]
        ingestion["ProjectContentIngestion"]
        port{{"port SpecificationContentReader"}}
    end
    subgraph requetes["Requêtes et analyse"]
        analysis["WorkspaceChangeAnalysis"]
    end
    subgraph prov["Providers et plugins"]
        openspec["OpenSpecSpecificationContentReader"]
        markdown["StructuredMarkdownSpecificationContentReader"]
    end
    packaged -->|"construit"| catalog
    packaged -->|"construit"| openspec
    packaged -->|"construit"| markdown
    project -->|"providerOf(projet)"| catalog
    sync -->|"providerOf(projet)"| catalog
    analyzeApi -->|"providerOf(projet)"| catalog
    change -->|"providerOf(projet)"| catalog
    syncTool -->|"providerOf(projet)"| catalog
    analyzeTool -->|"providerOf(projet)"| catalog
    project --> synchronization
    sync --> synchronization
    syncTool --> synchronization
    change --> analysis
    analyzeTool --> analysis
    analyzeApi --> analysis
    synchronization --> ingestion
    analysis --> ingestion
    ingestion -->|"read"| port
    openspec -->|"implémente"| port
    markdown -->|"implémente"| port
```

`PackagedProviders` est le seul endroit des transports qui nomme un fournisseur. Les autres classes demandent au catalogue
le fournisseur inscrit du projet, puis reçoivent son lecteur et ses répertoires. Le lecteur synthétique et celui du plugin
de référence implémentent le même port sans être embarqués. Le serveur MCP lit un projet par les mêmes cas d'usage que
la CLI : `sync_project` par `ProjectSynchronization`, `analyze_change` par `WorkspaceChangeAnalysis`.

### Que se transmettent le port, l'ingestion et le refus ?

Type : classDiagram (UML) · Existant vérifié · Exigences R1, R2, R5, R7.

```mermaid
classDiagram
    direction LR
    class SpecificationContentReader {
        <<interface>>
        +providerId() ProviderId
        +read(ProviderReadRequest, EntityIdentityResolver) ProviderReadResult
    }
    class PublishableProvider {
        <<record>>
        +provider
        +reader
        +sourceDirectories
        +priority
    }
    class PublishableProviderCatalog {
        +providerOf(ProjectStoreEntry) PublishableProvider
        +supporting(Path) List
    }
    class ProjectContentIngestion {
        +PUBLISHED_CATEGORIES$
        +read(Path, ProjectSpecificationId, EntityIdentityResolver) NormalizedProjectContent
    }
    class ProviderReadResult {
        <<record>>
        +content
        +categoryReports
        +diagnostics
    }
    class IncompleteProjectReadException {
        +unreadCategories() List
        +providerErrors() List
    }
    PublishableProviderCatalog o-- PublishableProvider
    PublishableProvider --> SpecificationContentReader
    ProjectContentIngestion --> SpecificationContentReader : lit par le port
    SpecificationContentReader ..> ProviderReadResult : rend
    ProjectContentIngestion ..> IncompleteProjectReadException : lève
```

Le lecteur rend un rapport par catégorie ; l'ingestion seule décide s'il est publiable. Le refus garde les catégories non
lues et les diagnostics d'erreur du fournisseur, que son message ne relaie qu'en partie. `PublishableProvider` refuse un
lecteur dont l'identifiant n'est pas celui de son fournisseur.

## Écarts et questions ouvertes

- **Preuve manquante : refus par le serveur distant.** Le scénario « The refusal over HTTP discloses no server path »
  vise la requête passée par le serveur remote. Les tests asserts l'absence du chemin de l'espace de travail
  (`assertFalse(body.contains(workspace))`) sur le serveur **local**
  (`MorpheusHttpServer.start`) ; la route de synchronisation utilise la même projection `BoundedDiagnostics.remote`
  dans les deux cas, mais aucun test ne passe par `MorpheusRemoteHttpServer` pour ce refus.
- **Preuve manquante pour R3 (re-synchronisation).** Le scénario « A project is synced again without any source change »
  n'a pas de test durable qui compare les exigences, scénarios, changements et liens de traçabilité de deux
  synchronisations : le test d'équivalence des deux agrégateurs, écrit pour la tâche 1.1, a été supprimé avec
  l'agrégateur strict (tâche 3.5 archivée). Preuves voisines : la moitié « tel que rendu par le port » est tenue par
  `ProjectContentIngestionTest#aReadWhoseCategoriesAreReadOrAbsentIsPublishedAsTheProviderReturnedIt`, et une
  re-synchronisation sans changement de source ne republie rien
  (`MorpheusCliTest#firstSyncBootstrapsThenRepeatedSyncsStayIncrementalUntilForceIsRequested` : `published=false`) ; ce n'est pas la comparaison de deux publications complètes.
- `[EXISTANT VÉRIFIÉ]` Dans le code de production, les lecteurs OpenSpec et Markdown structuré sont construits par le seul
  câblage du processus ; le lecteur synthétique ne passe par l'ingestion que dans les tests.
- **Preuve manquante : « the sync state records the failure » pour un fournisseur non embarqué** (voir le comportement
  détaillé) : le refus est nommé et ne publie rien, l'état de synchronisation n'est pas écrit.
- La règle de dépendance (R1, scénario 2) vise `api`, `cli` et `mcp` : les outils MCP `sync_project` et `analyze_change`
  lisent un projet sans nommer un type de fournisseur.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A sync reads through the port | séquence | archive `2026-10-25-ingest-a-project-through-the-provider-port` | [`MorpheusApiProjectSyncIntegrationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusApiProjectSyncIntegrationTest.java)`#registersSyncsQueriesAndReopensEntireHeadlessSurface` ; [`ProjectContentIngestionTest`](../../../morpheus-application/src/test/java/com/morpheus/application/ingestion/ProjectContentIngestionTest.java)`#aReadWhoseCategoriesAreReadOrAbsentIsPublishedAsTheProviderReturnedIt` |
| R1 | A transport depends on a reader outside the port | séquence | idem | [`TransportsReadAProjectThroughTheProviderPortTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/TransportsReadAProjectThroughTheProviderPortTest.java)`#aTransportReachesAProviderOnlyThroughThePort` |
| R1 | The same path with another provider | séquence | idem | [`ProviderAntiLockInTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ProviderAntiLockInTest.java)`#oneProviderNeutralPublicationPublishesEachOfTheThreeFormats` |
| R2 | One group of sources cannot be read | organigramme | idem | `MorpheusApiProjectSyncIntegrationTest#aSyncWhoseChangesCannotBeReadIsRefusedByNameAndLeavesTheActiveSnapshot` ; CLI : [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#aSyncWhoseChangesCannotBeReadIsRefusedByNameAndLeavesTheActiveSnapshot` ; unitaire : `ProjectContentIngestionTest#aFailedCategoryRefusesThePublicationAndNamesIt` ; « enregistrée en échec » : [`ProjectSynchronizationTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/ProjectSynchronizationTest.java)`#aReadThatFailsClosesThePlanAndLeavesTheActiveSnapshot` |
| R2 | A category that is simply absent | organigramme | idem | `MorpheusApiProjectSyncIntegrationTest#aSyncOfAWorkspaceWithoutAnyChangePublishesItsSpecifications` |
| R2 | A requirement the provider could not normalize | organigramme | idem | `MorpheusApiProjectSyncIntegrationTest#aSyncNamesTheRequirementItSkippedWithoutNamingTheServerWorkspace` ; `MorpheusCliTest#aSyncNamesTheRequirementItSkippedAndTheFenceThatWasNeverClosed` ; `ProjectContentIngestionTest#aCategoryPartialForAnotherReasonIsPublishedWithItsDiagnostics` |
| R2 | A category the provider does not support | organigramme | idem | `ProjectContentIngestionTest#anUnsupportedCategoryIsPublishedAndNamedByAWarning` et `#anUnsupportedCategoryTheProviderAlreadyNamedIsNotNamedTwice` |
| R2 | The refusal over HTTP discloses no server path | séquence | idem | `MorpheusApiProjectSyncIntegrationTest#aSyncRefusedForInvalidContentIsTheDeclaredConflictThatNamesTheFileRelativeToTheWorkspace` (serveur local ; **preuve manquante** pour le serveur remote) |
| R3 | A project is synced again without any source change | organigramme | idem | **Preuve manquante** pour la comparaison de deux publications (voir Écarts) |
| R4 | A transport names the directory | séquence | idem | `TransportsReadAProjectThroughTheProviderPortTest#aTransportNamesNoDirectoryAProviderReads` |
| R5 | A refusal whose provider reported an error with details | classes | archive `2026-11-16-relay-provider-error-details-on-a-refused-read` | `ProjectContentIngestionTest#theRefusalCarriesTheErrorDiagnosticsOfTheProviderWithTheirDetailsAndNoWarning` |
| R5 | More errors than the text relays | — | idem | `ProjectContentIngestionTest#theRefusalRelaysAtMostFiveDistinctErrorsAndCountsTheRest` |
| R5 | A refusal without any provider error | — | idem | `ProjectContentIngestionTest#aRefusalWithoutAnyProviderErrorCarriesNoDiagnostic` |
| R6 | A Structured Markdown project is synced | séquence | archive `2026-12-24-publish-a-project-through-the-provider-it-was-registered-with` | `MorpheusCliTest#aStructuredMarkdownWorkspaceIsRegisteredAndSyncedThroughItsOwnProvider` ; `MorpheusProjectProviderBindingApiServiceContractTest#aStructuredMarkdownWorkspaceIsRegisteredAndPublishedThroughTheMarkdownProvider` |
| R6 | An OpenSpec project is synced as before | séquence | idem | `MorpheusApiProjectSyncIntegrationTest#registersSyncsQueriesAndReopensEntireHeadlessSurface` |
| R6 | A change of a Structured Markdown project is analysed | séquence | idem | **Preuve manquante** : `analyze-change` lit par le lecteur du provider inscrit, mais aucun test ne l'exerce sur un projet Markdown |
| R6 | The recorded provider is not packaged | séquence | idem | `MorpheusProjectProviderBindingApiServiceContractTest#aProjectWhoseProviderTheServerDoesNotPackageIsRefusedByNameBeforeAnyRead` ; `PublishableProviderCatalogTest#aProjectWhoseProviderTheCatalogDoesNotHoldIsRefusedByNameAndNeverReadByAnotherProvider` ; « l'état de synchronisation enregistre l'échec » : **écart décidé**, voir le comportement détaillé |
| R7 | An OpenSpec project keeps its scanned directory | séquence | idem | `MorpheusCliTest#firstSyncBootstrapsThenRepeatedSyncsStayIncrementalUntilForceIsRequested` |
| R7 | A Structured Markdown project changes its source | séquence | idem | `MorpheusCliTest#aStructuredMarkdownWorkspaceIsRegisteredAndSyncedThroughItsOwnProvider` (la source modifiée est rapportée et republiée) |
| R8 | A command constructs a reader | composants | idem | `TransportsReadAProjectThroughTheProviderPortTest#onlyTheNamedWiringConstructsAProviderTypeInATransport` (violation plantée vue rouge, puis retirée) |
| R8 | The process wiring builds the catalogue | composants | idem | `TransportsReadAProjectThroughTheProviderPortTest#theNamedWiringStillConstructsEveryPackagedProvider` |

Tests unitaires complémentaires de R2 : `ProjectContentIngestionTest` couvre aussi
`#aCategoryPartialBecauseASourceWasRejectedRefusesThePublicationAndRelaysTheProviderErrors`,
`#theRefusalRelaysAtMostFiveDistinctErrorsAndCountsTheRest`, `#aReadWithoutContentRefusesThePublicationEvenWhenEveryCategoryWasReported`,
`#aReadWithoutContentNamesTheCategoriesItFailed` et `#aCategoryTheProviderDidNotReportIsUnread`.

## Sources

- Changement archivé : `2026-10-25-ingest-a-project-through-the-provider-port` (tâches 1.1 à 1.3, 2.1 à 2.3, 3.1 à 3.5).
- Règle du dépôt : [`.claude/rules/architecture.md`](../../../.claude/rules/architecture.md), section ports et adaptateurs.
- Pages liées : [`openspec-provider-reading.md`](openspec-provider-reading.md), [`../OPENSPEC_PROVIDER.md`](../OPENSPEC_PROVIDER.md).
