# Découvrir et rafraîchir un projet par MCP (`mcp-project-bootstrap`)

Spec de référence : [`openspec/specs/mcp-project-bootstrap/spec.md`](../../../openspec/specs/mcp-project-bootstrap/spec.md)
· Changement archivé `2026-12-26-let-an-mcp-client-list-projects-and-synchronize-one`
· Relevé du 2026-12-26.

## Objet et périmètre

Ce qu'un client MCP fait seul avant sa première lecture : trouver l'identifiant d'un projet, puis publier un snapshot à
jour. Et ce qui lui reste refusé.

- **Acteurs** : client MCP (assistant, IDE) et le modèle qu'il sert ; l'utilisateur, qui enregistre les projets.
- **Inclus** : les outils `list_projects` et `sync_project` ; l'absence d'outil d'enregistrement.
- **Exclus** : l'enchaînement d'une synchronisation et le sens de son reçu
  ([`project-synchronization.md`](project-synchronization.md)) ; la forme commune d'un échec d'outil
  ([`mcp-tool-failure-contract.md`](mcp-tool-failure-contract.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Le serveur MCP liste les projets enregistrés | `list_projects`, une page dans l'ordre de `projects list --json`, sans écriture ni lecture d'un workspace | `[EXIGENCE]` |
| R2 | Le serveur MCP synchronise un projet enregistré sur demande explicite | `sync_project` prend un `projectId`, jamais un chemin ; même cas d'usage et même reçu que HTTP | `[EXIGENCE]` |
| R3 | Le serveur MCP n'enregistre aucun projet | aucun outil ; la ligne `project.register` du manifeste garde son sentinelle et sa raison | `[EXIGENCE]` |

## Comportement détaillé

### `list_projects` (R1)

`[EXISTANT VÉRIFIÉ]` `offset` et `limit` sont facultatifs. La page a les cinq champs communs ; chaque élément porte
`projectId`, `workspace` et `provider`, la forme de `PublicPayloads.project` que la CLI imprime aussi. HTTP montre le même
projet sans son chemin : le dernier nom du répertoire (`workspaceName`) et le snapshot publié à la place.

### `sync_project` (R2)

| Argument | Obligatoire | Sens |
|---|---|---|
| `projectId` | oui | le projet, tel que `list_projects` le rend |
| `revision` | non | la révision des sources, jamais vérifiée ; enregistrée avec le snapshot si l'appel publie, sinon rendue par `unattachedRevision` quand le snapshot `ACTIVE` en porte une autre |

`[EXISTANT VÉRIFIÉ]` L'outil relit le workspace enregistré par le provider enregistré. Il force la publication dans un seul
cas, un projet sans snapshot `ACTIVE` ; sinon un appel sans changement rend `published=false` et les décomptes du snapshot
en vigueur. Un client ne peut pas forcer : c'est un geste de la CLI (`sync --force`). Il ne peut pas non plus remplacer un snapshot
composé avec un autre provider : l'outil refuse, et sa description comme les instructions du serveur disent de ne pas réessayer et de
demander à l'utilisateur `morpheus composition sync` ([`project-synchronization`](project-synchronization.md), R6).

Le reçu a les clés de HTTP, écrites une fois par `ProjectSynchronizationPublicView` : `projectId`, `snapshotId`, `mode`,
`fullRebuildReason`, `unattachedRevision`, `sourceCount`, `requirementCount`, `traceabilityLinkCount`, `archivedChangesLeftOut`, `diagnosticCount`, `published`,
`diagnostics`. Les diagnostics sont ceux que la lecture a produits, sans filtre : le serveur MCP n'est servi qu'en STDIO, à
un client du même poste (ADR-0179).

`[EXISTANT VÉRIFIÉ]` Refus : chacun est un résultat d'outil `isError: true`, laisse la session ouverte et le snapshot
`ACTIVE` en place.

| Cas | Ce que dit le texte |
|---|---|
| projet inconnu | `project not found:` et l'identifiant |
| provider que le lanceur n'embarque pas | le provider enregistré et ceux qui sont disponibles |
| racine qui n'est pas un répertoire local | le projet et le schéma de sa racine |
| répertoire absent ou déplacé | le projet, et que `list_projects` rend son chemin |
| snapshot `ACTIVE` composé avec un autre provider | les providers, `morpheus composition sync --project <id>`, et que réessayer donne le même refus |
| scan incomplet | les échecs, sans chemin du serveur |
| lecture refusée par le provider | la raison et ses diagnostics d'erreur, sans chemin du serveur |
| état déplacé par une autre synchronisation, contenu ou identités refusés | la raison |

Un texte de refus ne nomme aucun chemin que l'appelant n'a pas fourni, comme pour tout outil du serveur ; un message qui
en nommerait un, ou trop long pour être relayé, est remplacé par le nom de l'échec
(`ServerLocationDisclosure.relayableText`), et les diagnostics le suivent. `list_projects` reste l'endroit où lire le chemin d'un workspace.

### Quand la synchronisation dépasse l'échéance (R2)

`[EXISTANT VÉRIFIÉ]` L'outil n'a pas de délai propre : `BoundedStdioServerTransportProvider.DEFAULT_HANDLER_DEADLINE` borne
tout gestionnaire. Passé ce délai, le transport annule l'appel, ferme la session et le processus sort en code 5
(`EXIT_TRANSPORT_FAILURE`).

- **Message au client** : aucun. La requête reste sans réponse et le flux se ferme ; la raison
  (`HandlerDeadlineExceededException`) est écrite sur la sortie d'erreur du serveur.
- **Snapshot `ACTIVE`** : l'ancien, tant que l'activation, atomique, n'est pas faite ; le nouveau si elle l'était déjà.
  Jamais un mélange.
- **État du plan** : la tentative est enregistrée, avec sa raison de reconstruction s'il y en a une. Si l'arrêt précède la
  clôture, rien ne garantit qu'elle s'écrive : `get_sync_status` rend alors `REBUILD_REQUIRED`, et le prochain
  `sync_project`, sans forçage, publie.
- **Candidat resté en construction** : le démarrage suivant du serveur le marque en échec
  (`MorpheusMcpRuntime.recoverInterruptedPublications`).

Aucun test ne joue cette échéance pendant une synchronisation : ces quatre points se déduisent du transport, du
planificateur et de la reprise, chacun testé de son côté.

### Aucun enregistrement (R3)

`[DÉCISION]` Quel répertoire du poste MORPHEUS lit est le choix d'une personne, pas du modèle (ADR-0194). Un projet absent
de `list_projects` s'enregistre par `morpheus projects add --workspace <répertoire>`, et les instructions du serveur le
disent.

### Session réelle

Relevé du 2026-12-26 sous Windows 10 : un script client lance `MorpheusMain --db <base jetable> mcp --stdio` depuis les
classes compilées, sur une base où ce dépôt vient d'être enregistré par la CLI. Durées vues du client, sans seuil.

| Appel | Durée | Réponse |
|---|---|---|
| `initialize` | 1,7 s | instructions, 1 690 caractères |
| `tools/list` | 47 ms | 60 outils, dont 15 avec `readOnlyHint=false` |
| `list_projects` | 112 ms | le projet, son répertoire, `openspec` |
| `get_sync_status` | 87 ms | `UNKNOWN`, aucune synchronisation |
| `sync_project` | 19,8 s | premier snapshot, douze diagnostics |
| `sync_project` | 3,3 s | `published=false`, 1 041 sources, 474 exigences, 1 981 liens |
| `find_requirements`, `tool failures` | 127 ms | `Tool failures are tool results` |
| `sync_project`, projet inconnu | 61 ms | `isError: true`, `project not found: …` |

Deux autres exécutions donnent 20,5 s et 20,9 s pour la première synchronisation ; l'échéance du
gestionnaire se compte en minutes.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Où est servi un projet, et qui remet les providers ? | Serveur MCP, CLI et câblage, Ingestion et publication, Persistance | R1, R2 | [ci-dessous](#où-est-servi-un-projet-et-qui-remet-les-providers-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que fait `sync_project` de l'appel au reçu, et sur un refus ? | Serveur MCP, cas d'usage | R2 | [ci-dessous](#que-fait-sync_project-de-lappel-au-reçu-et-sur-un-refus-) |
| Cas d'utilisation | flowchart (cas d'utilisation, adaptation UML) | Que fait un assistant seul, et que lui refuse-t-on ? | Serveur MCP | R1, R2, R3 | [arc42 §6.3](../../architecture/arc42/06-vue-execution.md#63-démarrage-mcp-natif) |

Non applicables : activité (aucune règle au-delà de l'`alt` de la séquence) ; classes, états et persistance (aucun type,
cycle de vie ni table) ; paquets (aucune dépendance de module nouvelle) ; déploiement et contexte (même processus STDIO,
aucun système externe).

### Où est servi un projet, et qui remet les providers ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart TB
    subgraph cablage["CLI et câblage"]
        main["MorpheusMain"]
        packaged["PackagedProviders"]
    end
    subgraph mcp["Serveur MCP"]
        server["MorpheusMcpServer"]
        tools["MorpheusProjectMcpTools"]
        runtime["MorpheusMcpRuntime"]
    end
    subgraph application["Application"]
        usecase["ProjectSynchronization"]
        view["PublicPayloads<br/>ProjectSynchronizationPublicView"]
        snapshots{{"port SpecificationKnowledgeStore"}}
    end
    subgraph persistance["Persistance"]
        sqlite["morpheus-store-sqlite"]
    end
    main --> packaged
    main -->|"remet le catalogue"| server
    server --> tools
    tools --> runtime
    tools -->|"sync_project"| usecase
    tools -->|"list_projects"| snapshots
    tools -->|"met en forme"| view
    runtime --> sqlite
    sqlite -.->|"implémente"| snapshots
```

La classe ne construit ni provider ni store : le câblage lui remet le premier, le runtime de l'appel lui rend le second.

### Que fait `sync_project` de l'appel au reçu, et sur un refus ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R2.

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client MCP
    participant Tools as MorpheusProjectMcpTools
    participant Frame as McpCatalogTool
    participant UC as ProjectSynchronization
    Client->>Tools: tools/call sync_project
    Tools->>Frame: answerOnceRead(arguments)
    alt argument refusé
        Frame-->>Client: échec d'outil, base non ouverte
    else projet, provider ou répertoire introuvable
        Tools-->>Client: échec d'outil qui le nomme
    else ACTIVE composé, scan incomplet ou lecture refusée
        Tools->>UC: synchronize
        UC-->>Tools: refus avec ses raisons
        Tools-->>Client: échec d'outil, ACTIVE inchangé
    else nominal
        Tools->>UC: synchronize, forcé seulement sans ACTIVE
        UC-->>Tools: reçu
        Tools-->>Client: reçu en JSON canonique
    end
```

Aucune de ces branches ne ferme la session.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` `get_sync_status` juge la fraîcheur à l'âge de la dernière synchronisation, pas en relisant les
  fichiers : il peut rendre `FRESH` juste après une modification. Les instructions du serveur invitent donc aussi à
  appeler `sync_project` quand les fichiers ont changé.
- `[EXISTANT VÉRIFIÉ]` Une synchronisation occupe le lecteur du transport : les appels suivants de la même session
  attendent sa fin.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Base avec deux projets | composants | `2026-12-26-let-an-mcp-client-list-projects-and-synchronize-one` | [`RegisteredProjectsAreListedAlikeByTheCliAndMcpTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/RegisteredProjectsAreListedAlikeByTheCliAndMcpTest.java) ; [`MorpheusProjectMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusProjectMcpToolsTest.java)`#theRegisteredProjectsAreListedInTheOrderOfTheStoreWithTheirWorkspaceAndProvider`, `#listingReadsNoWorkspaceAndWritesNothing` |
| R1 | Base sans projet | — | idem | `MorpheusProjectMcpToolsTest#aDatabaseWithoutAProjectAnswersAnEmptyPage` |
| R1 | Page suivante | — | idem | `MorpheusProjectMcpToolsTest#twoPagesOfThreeProjectsNameEachProjectOnce`, `#aPageOutOfBoundsIsRefusedBeforeTheDatabaseIsOpened` |
| R1 | Argument inconnu | séquence | idem | [`McpFailureContractTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpFailureContractTest.java)`#anUnknownArgumentIsRefusedBeforeAnyHandlerSeesIt` (tous les outils servis) |
| R2 | Synchronisation réussie | séquence | idem | `MorpheusProjectMcpToolsTest#theFirstSynchronizationPublishesTheRegisteredWorkspaceAndTheReadToolsSeeIt`, `#aChangedWorkspaceIsPublishedAndAnUnchangedOneIsNot` ; reçu égal à celui de HTTP : [`SyncReceiptSaysWhatRanOnEverySurfaceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/SyncReceiptSaysWhatRanOnEverySurfaceTest.java)`#theMcpServerPublishesAChangeAndNothingElseUnderTheKeysOfTheHttpReceipt` |
| R2 | Projet inconnu | séquence | idem | `MorpheusProjectMcpToolsTest#anUnknownProjectIsNamedAndNothingIsPublished` |
| R2 | Lecture refusée par le provider | séquence | idem | `MorpheusProjectMcpToolsTest#aReadTheProviderRefusesCarriesItsErrorsAndLeavesTheActiveSnapshot`, `#anIncompleteScanNamesItsFailuresWithoutThePathOfTheServer`, `#everyNamedFailureOfASynchronizationIsAToolResultThatNamesNoServerPath` |
| R3 | Un outil d'enregistrement est ajouté | cas d'utilisation | idem | [`PublicSurfaceManifestCoversEveryServedToolTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/PublicSurfaceManifestCoversEveryServedToolTest.java)`#noServedToolRegistersAProject` (violation plantée vue rouge, puis retirée) |
| R3 | Le sentinelle est en place | — | idem | même méthode, et `#aToolThatRegistersAProjectAMissingRowAndAMissingReasonAreEachNamed` |

## Sources

- Décisions : [DATA-0194](../../architecture/adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md) (points 8 et 10),
  [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md),
  [ARCH-0179](../../architecture/adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md), BE-0151 (page commune),
  BE-0106 (échéance).
- Page développeur : [`../MCP.md`](../MCP.md) ; guide : [`../../user/MCP_CLIENTS.md`](../../user/MCP_CLIENTS.md).
