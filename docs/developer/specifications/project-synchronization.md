# Synchronisation d'un projet (`project-synchronization`)

Spec de référence : [`openspec/specs/project-synchronization/spec.md`](../../../openspec/specs/project-synchronization/spec.md)
· Changement archivé `2026-12-26-synchronize-a-project-through-one-application-use-case`
· Relevé du 2026-12-26 sur `2e8f0ffca`.

## Objet et périmètre

Qui exécute la synchronisation d'un projet, ce que son reçu affirme, et l'état laissé après un refus, quelle que soit la
surface qui la déclenche.

- **Acteurs** : `sync` de la CLI (`MorpheusProjectCli`), `POST /api/v1/projects/{projectId}/sync`
  (`MorpheusProjectSyncApiService`) et l'outil MCP `sync_project` (`MorpheusProjectMcpTools`,
  [`mcp-project-bootstrap.md`](mcp-project-bootstrap.md)), qui appellent
  `com.morpheus.application.sync.ProjectSynchronization`.
- **Inclus** : l'enchaînement scan, plan, lecture, publication, clôture ; le reçu ; le refus d'un scan incomplet ; la
  règle qui réserve cet enchaînement au cas d'usage.
- **Exclus** : ce qu'une lecture incomplète refuse ([`project-ingestion-port.md`](project-ingestion-port.md)) ; la
  frontière et le coût du scan ([`workspace-boundary-scan-cost.md`](workspace-boundary-scan-cost.md)) ; la composition de
  plusieurs providers (`composition sync`), qui n'emploie ni ce planificateur ni ce scan.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une synchronisation est exécutée par un seul cas d'usage applicatif | l'enchaînement est écrit une fois, dans l'application ; une classe de transport ne planifie pas | `[EXIGENCE]` |
| R2 | Un scan incomplet clôt le plan en échec sur toute surface | refus sans lecture ni publication, plan clos en échec, `ACTIVE` en place | `[EXIGENCE]` |
| R3 | Le reçu d'une synchronisation qui ne publie rien décrit le snapshot en vigueur | `published=false`, identifiant et décomptes du snapshot `ACTIVE` | `[EXIGENCE]` |

## Comportement détaillé

### Ce que l'appelant garde, ce que le cas d'usage fait (R1)

`[EXISTANT VÉRIFIÉ]` Un transport lit ses arguments, résout le projet, son provider et son workspace autorisé, choisit le
déclencheur, appelle `synchronize` et met en forme le reçu. Le cas d'usage reçoit ses ports, l'enregistreur opérationnel et
l'horloge ; il ne connaît aucun transport et ne garde rien entre deux appels.

| Surface | Déclencheur passé | Conséquence |
|---|---|---|
| CLI `sync` | forcé avec `--force` ou sans snapshot `ACTIVE`, sinon non forcé | ne publie rien quand aucune source n'a changé |
| HTTP | toujours forcé | publie à chaque appel |
| MCP `sync_project` | forcé sans snapshot `ACTIVE` seulement, sinon non forcé | ne publie rien quand aucune source n'a changé |

`[EXISTANT VÉRIFIÉ]` Aucun exécuteur incrémental n'existe : le cas d'usage le déclare lui-même au planificateur, donc une
publication se dit toujours `FULL_REBUILD`, avec sa raison (ADR-0194). Un déclencheur non forcé sur un projet sans snapshot
`ACTIVE` est refusé (`IllegalArgumentException`) avant toute écriture : il n'aurait rien à décrire sans publier.

### Le reçu (R3)

`[EXISTANT VÉRIFIÉ]` `ProjectSynchronizationReceipt` porte le projet, le snapshot, le mode, sa raison, le nombre de sources,
d'exigences et de liens, le nombre de changements archivés que le snapshot n'a pas (`archivedChangesLeftOut`,
[historique tronqué](historical-change-reading.md#un-historique-tronqué-le-dit-r4-r5)), les diagnostics de la lecture et
`published`. Son constructeur refuse un reçu publié qui ne serait
pas une reconstruction complète avec sa raison, et un reçu non publié qui porterait un diagnostic. HTTP et MCP le rendent
sous les mêmes clés, par `ProjectSynchronizationPublicView` ; seuls les diagnostics diffèrent, filtrés pour HTTP.

Quand rien n'a changé, `snapshotId`, `requirements`, `traceLinks` et `archivedChangesLeftOut` sont ceux du snapshot `ACTIVE` ; les diagnostics sont
vides, aucune source n'ayant été lue par le provider. Cette réponse coûte cinq lectures des stores de snapshot. Le
décompte des liens n'a pas de lecture propre : il charge les liens du snapshot (voir les écarts).

### Refus et état laissé (R2)

`[EXISTANT VÉRIFIÉ]` Toute exception levée après la préparation du plan le clôt en échec, puis est relancée. Si la clôture
échoue à son tour, l'appelant reçoit toujours l'échec d'origine, qui porte l'autre en exception supprimée.

| Cas | Exception | CLI | HTTP | MCP | État enregistré |
|---|---|---|---|---|---|
| scan incomplet | `IncompleteSourceScanException` | `STATE_ERROR`, échecs locaux | `409 STATE_CONFLICT`, échecs publics | échec d'outil, échecs publics | `SCAN_INCOMPLETE` |
| lecture incomplète | `IncompleteProjectReadException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | `BASELINE_INCONSISTENT` |
| état déplacé par une autre synchronisation | `SyncStateConflictException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | celui de l'autre synchronisation, intact |

`IncompleteSourceScanException` expose deux projections, `failures()` et `publicFailures()`, et n'en choisit aucune ; son
message ne nomme aucune source. Chaque transport compose le sien : un chemin du serveur n'atteint pas un client HTTP, ni
le texte d'un échec d'outil MCP.

L'état d'un scan incomplet reçoit deux écritures, la tentative puis sa clôture : sa révision avance de deux, sur toute
surface.

### La règle (R1)

`[EXISTANT VÉRIFIÉ]` Aucune classe de `com.morpheus.cli..`, `com.morpheus.api..` ou `com.morpheus.mcp..` ne dépend
d'`IncrementalSyncService`. La règle n'a aucune exception : `MorpheusCompositionCli` publie une composition sans ce
planificateur, donc aucune liste nommée n'existe.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui enchaîne la synchronisation ? | CLI et câblage, API HTTP locale et distante, Serveur MCP, Ingestion et publication | R1 | [ci-dessous](#qui-enchaîne-la-synchronisation-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il du déclenchement au reçu, et sur un scan incomplet ? | surface, cas d'usage, planificateur, publication | R1, R2, R3 | [ci-dessous](#que-se-passe-t-il-du-déclenchement-au-reçu-et-sur-un-scan-incomplet-) |

Non applicables : activité (la seule décision, publier ou non, est l'`alt` de la séquence) ; classes (un record de reçu sans
relation) ; états et persistance (ceux du plan, que cette capacité ne définit pas) ; paquets (aucune dépendance de module
propre) ; cas d'utilisation (une seule intention) ; déploiement et contexte (aucun processus ni système externe).

### Qui enchaîne la synchronisation ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        cli["MorpheusProjectCli"]
        api["MorpheusProjectSyncApiService"]
        mcp["MorpheusProjectMcpTools"]
    end
    subgraph application["Ingestion et publication"]
        usecase["ProjectSynchronization"]
        scanner["LocalSourceInventoryScanner"]
        planner["IncrementalSyncService"]
        ingestion["ProjectContentIngestion"]
        publisher["ObservedProjectSnapshotPublisher"]
        syncPort{{"port SyncStateStore"}}
    end
    cli -->|"synchronize"| usecase
    api -->|"synchronize"| usecase
    mcp -->|"synchronize"| usecase
    usecase -->|"scan"| scanner
    usecase -->|"prepare, complete, fail"| planner
    usecase -->|"read"| ingestion
    usecase -->|"publishFull"| publisher
    planner --> syncPort
```

Une surface n'a qu'une flèche, vers le cas d'usage. Une surface ajoutée appelle la même classe.

### Que se passe-t-il du déclenchement au reçu, et sur un scan incomplet ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as Utilisateur CLI, client HTTP ou MCP
    participant Surface as Surface : CLI, HTTP ou MCP
    participant UC as ProjectSynchronization
    participant Plan as IncrementalSyncService
    participant Pub as ObservedProjectSnapshotPublisher
    Appelant->>Surface: sync du projet
    Surface->>UC: synchronize(projet, provider, workspace, révision, déclencheur)
    UC->>UC: scan des répertoires du provider
    UC->>Plan: prepare(scan, déclencheur)
    alt scan incomplet
        UC->>Plan: fail(plan)
        UC-->>Surface: IncompleteSourceScanException, deux projections
        Surface-->>Appelant: STATE_ERROR, 409 ou échec d'outil, ACTIVE inchangé
    else aucune source changée, déclencheur non forcé
        UC->>Plan: complete(plan)
        UC-->>Surface: reçu published=false, décomptes de l'ACTIVE
        Surface-->>Appelant: reçu
    else publication
        UC->>UC: lecture par le provider du projet
        UC->>Pub: publishFull(contenu lu)
        UC->>Plan: complete(plan)
        UC-->>Surface: reçu published=true
        Surface-->>Appelant: reçu
    end
```

L'API, qui force, n'emprunte jamais la deuxième branche. Un échec de la lecture ou de la publication clôt le plan comme un
scan incomplet.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le décompte des liens d'un reçu sans changement charge tous les liens du snapshot `ACTIVE`, le port
  `TraceabilityStore` n'ayant pas de lecture qui compte. `[PROPOSITION]` Ajouter ce décompte au port, comme
  `VersionedRequirementStore.countCurrentRequirementVersions`. Aucun budget de performance ne porte la synchronisation.
- `[EXISTANT VÉRIFIÉ]` Un échec après la publication, ou une lecture refusée, s'enregistre `BASELINE_INCONSISTENT` : sans
  preuve que la publication n'a pas eu lieu, le planificateur ne conclut pas à un simple échec d'exécution.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Deux surfaces, un même reçu | composants, séquence | `2026-12-26-synchronize-a-project-through-one-application-use-case` | [`SyncReceiptSaysWhatRanOnEverySurfaceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/SyncReceiptSaysWhatRanOnEverySurfaceTest.java)`#theCliAndTheHttpReceiptsAgreeOnEveryFieldTheyShare`, `#aPublishedReceiptSaysFullRebuildAndAnUnpublishedOneSaysIncremental` et `#theMcpServerPublishesAChangeAndNothingElseUnderTheKeysOfTheHttpReceipt` |
| R1 | Une classe de transport enchaîne les étapes | composants | idem | [`SynchronizationHasOneUseCaseArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SynchronizationHasOneUseCaseArchitectureTest.java)`#noTransportDependsOnTheSynchronizationPlanner` (violation plantée vue rouge, puis retirée) et `#theRuleExaminesTheThreeTransportsAndTheClassOfEachThatSynchronizes` |
| R2 | Scan incomplet par la CLI | séquence | idem | [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#aSyncWhoseScanIsIncompleteClosesItsPlanInFailureAndLeavesTheActiveSnapshot` |
| R2 | Scan incomplet par HTTP | séquence | idem | [`MorpheusApiProjectSyncIntegrationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusApiProjectSyncIntegrationTest.java)`#aSyncWhoseScanIsIncompleteClosesItsPlanInFailureAndNamesNoServerLocation` ; fichier illisible, sur un système POSIX : [`MorpheusProjectSyncDisclosureTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusProjectSyncDisclosureTest.java) |
| R3 | Second appel sans changement | séquence | idem | `MorpheusCliTest#aSyncWithoutChangeReportsTheCountsOfTheActiveSnapshotInTextAndInJson` ; coût : `ProjectSynchronizationTest#aSynchronizationWithoutChangeReadsTheSnapshotStoresFiveTimesAndWritesNothingToThem` |
| R3 | Premier appel sur un projet sans snapshot | séquence | idem | `MorpheusCliTest#firstSyncBootstrapsThenRepeatedSyncsStayIncrementalUntilForceIsRequested` |

Chaque issue du cas d'usage a son test unitaire dans
[`ProjectSynchronizationTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/ProjectSynchronizationTest.java).

## Sources

- ADR : [DATA-0194](../../architecture/adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md) (un cas d'usage, sens du reçu), DATA-0143 (publication
  conservatrice), ARCH-0149 (une classe de capacité par famille), SEC-0157 (contenu du workspace non fiable).
- Pages liées : [`project-ingestion-port.md`](project-ingestion-port.md),
  [`project-provider-binding.md`](project-provider-binding.md), [`http-failure-disclosure.md`](http-failure-disclosure.md).
