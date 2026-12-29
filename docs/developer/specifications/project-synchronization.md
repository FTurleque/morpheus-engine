# Synchronisation d'un projet (`project-synchronization`)

Spec de référence : [`openspec/specs/project-synchronization/spec.md`](../../../openspec/specs/project-synchronization/spec.md)
· Changement archivé `2026-12-26-synchronize-a-project-through-one-application-use-case`
· R4 ajoutée par le changement `2026-12-29-attach-a-source-revision-only-to-a-published-snapshot`
· Relevé du 2026-12-26 sur `2e8f0ffca` ; R4 et ses deux vues : relevé du 2026-12-29.

## Objet et périmètre

Qui exécute la synchronisation d'un projet, ce que son reçu affirme, et l'état laissé après un refus, quelle que soit la
surface qui la déclenche.

- **Acteurs** : `sync` de la CLI (`MorpheusProjectCli`), `POST /api/v1/projects/{projectId}/sync`
  (`MorpheusProjectSyncApiService`) et l'outil MCP `sync_project` (`MorpheusProjectMcpTools`,
  [`mcp-project-bootstrap.md`](mcp-project-bootstrap.md)), qui appellent
  `com.morpheus.application.sync.ProjectSynchronization`.
- **Inclus** : l'enchaînement scan, plan, lecture, publication, clôture ; le reçu ; le refus d'un scan incomplet ; la
  règle qui réserve cet enchaînement au cas d'usage ; la révision que l'état enregistre.
- **Exclus** : ce qu'une lecture incomplète refuse ([`project-ingestion-port.md`](project-ingestion-port.md)) ; la
  frontière et le coût du scan ([`workspace-boundary-scan-cost.md`](workspace-boundary-scan-cost.md)) ; la composition de
  plusieurs providers (`composition sync`), qui n'emploie ni ce planificateur ni ce scan.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une synchronisation est exécutée par un seul cas d'usage applicatif | l'enchaînement est écrit une fois, dans l'application ; une classe de transport ne planifie pas | `[EXIGENCE]` |
| R2 | Un scan incomplet clôt le plan en échec sur toute surface | refus sans lecture ni publication, plan clos en échec, `ACTIVE` en place | `[EXIGENCE]` |
| R3 | Le reçu d'une synchronisation qui ne publie rien décrit le snapshot en vigueur | `published=false`, identifiant et décomptes du snapshot `ACTIVE` | `[EXIGENCE]` |
| R4 | Une révision de source n'est attachée qu'à un snapshot publié | l'état porte la révision de l'`ACTIVE` ; le reçu nomme la révision demandée qui en diffère | `[EXIGENCE]` |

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

`[EXISTANT VÉRIFIÉ]` `ProjectSynchronizationReceipt` porte le projet, le snapshot, le mode, sa raison, la révision demandée qui n'a pas
été attachée (`unattachedRevision`, [ci-dessous](#la-révision-enregistrée-r4)), le nombre de sources,
d'exigences et de liens, le nombre de changements archivés que le snapshot n'a pas (`archivedChangesLeftOut`,
[historique tronqué](historical-change-reading.md#un-historique-tronqué-le-dit-r4-r5)), les diagnostics de la lecture et
`published`. Son constructeur refuse un reçu publié qui ne serait
pas une reconstruction complète avec sa raison ou qui porterait une révision non attachée, et un reçu non publié qui porterait un diagnostic. HTTP et MCP le rendent
sous les mêmes clés, par `ProjectSynchronizationPublicView` ; seuls les diagnostics diffèrent, filtrés pour HTTP.

Quand rien n'a changé, `snapshotId`, `requirements`, `traceLinks` et `archivedChangesLeftOut` sont ceux du snapshot `ACTIVE` ; les diagnostics sont
vides, aucune source n'ayant été lue par le provider. Cette réponse coûte cinq lectures des stores de snapshot. Le
décompte des liens n'a pas de lecture propre : il charge les liens du snapshot (voir les écarts).

### La révision enregistrée (R4)

`[EXISTANT VÉRIFIÉ]` Une révision est opaque : MORPHEUS ne vérifie pas qu'elle correspond au workspace. Un snapshot reçoit la
sienne quand il est publié, et n'en change plus. Après une synchronisation réussie, l'état porte celle du snapshot
`ACTIVE`, sauf si une composition publie pendant qu'elle se clôt (voir plus bas). Quand rien n'est publié,
`ProjectSynchronization` lit l'`ACTIVE` avant de clore le plan, et `SyncPlan#withoutPublication` donne à l'inventaire enregistré la
révision de ce snapshot. `sync-status` rend alors la révision du snapshot que les autres commandes lisent.

| État / `ACTIVE` | Demandée | Sources | Issue |
|---|---|---|---|
| A / A | A | inchangées | rien publié, `unattachedRevision` vide |
| A / A | B | inchangées | rien publié, A gardée, `unattachedRevision=B` |
| A / A | aucune | inchangées | `REVISION_SIGNAL_LOST` : publie une fois, sans révision |
| aucune / aucune | B | inchangées | rien publié, aucune révision gardée, `unattachedRevision=B` |
| A / A | B | modifiées | publie avec B |
| A / A | B, publication forcée | inchangées | publie avec B |
| B / A | A, B ou C | inchangées | rien publié, l'état revient à A ; B et C sont dites non attachées |
| B / A | aucune | inchangées | `REVISION_SIGNAL_LOST` : publie une fois, sans révision |
| aucune / C | aucune | inchangées | rien publié, l'état prend C ; l'appel suivant sans révision publie (`REVISION_SIGNAL_LOST`) |
| A / C | aucune | inchangées | `REVISION_SIGNAL_LOST` : publie dès le premier appel, sans révision |
| jamais synchronisé / C | aucune ou C | sans relevé précédent | `NO_BASELINE` : publie dès le premier appel, avec la révision demandée |

- L'écart « B / A » vient d'une base écrite par 1.2.5 ou avant, qui enregistrait toute révision demandée. Aucune migration ne le
  répare : la première synchronisation le résorbe.
- Les trois lignes où l'`ACTIVE` porte C viennent de `composition sync --revision C`, qui publie sans écrire l'état de
  synchronisation. Une publication par `sync` remplace alors le snapshot composé.
- Une révision seule ne déclenche aucune publication. Pour attacher B sans changement : `sync --force --revision B`. HTTP publie à
  chaque appel, donc attache toujours la sienne.
- Après B demandée sans effet, une source modifiée puis synchronisée avec A donne `REVISION_INCONSISTENCY` : les octets ont changé
  sous une même révision.
- Le réessai de la clôture, la reconnaissance d'un succès déjà écrit et la clôture en échec lisent le même plan, donc la révision de
  l'`ACTIVE`. Une autre `sync` qui déplace l'état entre la lecture de l'`ACTIVE` et la clôture fait refuser celle-ci.
- Exception : `composition sync` publie sans toucher `SyncStateStore`, donc sans provoquer ce refus. Si elle active son snapshot
  entre cette lecture et la clôture, l'état garde la révision du snapshot précédent et le reçu décrit ce dernier. L'écart dure
  jusqu'à la `sync` suivante, qui le traite selon la table.

La CLI écrit `unattachedRevision=none` quand il n'y a rien à dire, et `null` en JSON ; HTTP et MCP écrivent `none`. Limite
acceptée : une révision nommée littéralement `none` ne se distingue pas de l'absence, sauf dans le JSON de la CLI.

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
| Composants | flowchart (composants, adaptation UML) | Qui décide de la révision enregistrée ? | surfaces, Ingestion et publication | R4 | [ci-dessous](#qui-décide-de-la-révision-enregistrée-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que devient la révision demandée quand rien n'a changé ? | appelant, cas d'usage, planificateur, stores | R4 | [ci-dessous](#que-devient-la-révision-demandée-quand-rien-na-changé-) |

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

### Qui décide de la révision enregistrée ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R4.

```mermaid
flowchart LR
    surfaces["CLI, serveur MCP, API HTTP"] -->|"révision demandée"| uc["ProjectSynchronization"]
    snapshots{{"port SpecificationKnowledgeStore"}} -.->|"révision de l'ACTIVE"| uc
    uc -->|"publication : révision demandée"| importer["ProjectSnapshotImportService"]
    uc -->|"publication : plan à la révision demandée"| planner["IncrementalSyncService"]
    uc -.->|"sans publication : plan à la révision de l'ACTIVE"| planner
    planner --> state{{"port SyncStateStore"}}
```

Trait plein : une publication. Trait pointillé : rien n'est publié. Le planificateur enregistre l'inventaire du plan qu'il
reçoit et ne choisit pas la révision.

### Que devient la révision demandée quand rien n'a changé ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R4.

```mermaid
sequenceDiagram
    autonumber
    actor A as Appelant
    participant S as ProjectSynchronization
    participant P as IncrementalSyncService
    participant K as SpecificationKnowledgeStore
    participant Y as SyncStateStore
    A->>S: sync, révision B
    S->>P: prepare
    P->>Y: tentative
    alt aucune source modifiée, déclencheur non forcé
        S->>K: snapshot ACTIVE
        K-->>S: révision A
        S->>P: complete, plan à la révision A
        P->>Y: inventaire et état à la révision A
        alt une autre synchronisation a déplacé l'état
            Y-->>P: SyncStateConflictException
            P-->>S: SyncStateConflictException
            S-->>A: conflit d'état, l'état de l'autre reste intact
        else
            S-->>A: published=false, unattachedRevision=B
        end
    else source modifiée ou publication forcée
        S->>K: publication à la révision B
        S->>P: complete, plan à la révision B
        P->>Y: inventaire et état à la révision B
        S-->>A: published=true, unattachedRevision vide
    end
```

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le décompte des liens d'un reçu sans changement charge tous les liens du snapshot `ACTIVE`, le port
  `TraceabilityStore` n'ayant pas de lecture qui compte. `[PROPOSITION]` Ajouter ce décompte au port, comme
  `VersionedRequirementStore.countCurrentRequirementVersions`. Aucun budget de performance ne porte la synchronisation.
- `[EXISTANT VÉRIFIÉ]` Un échec après la publication, ou une lecture refusée, s'enregistre `BASELINE_INCONSISTENT` : sans
  preuve que la publication n'a pas eu lieu, le planificateur ne conclut pas à un simple échec d'exécution.
- `[EXISTANT VÉRIFIÉ]` Écart à R4 : une `composition sync` qui active son snapshot pendant la clôture d'une synchronisation
  sans publication laisse l'état à l'ancienne révision, jusqu'à la `sync` suivante. `[PROPOSITION]` Le changement
  `publish-a-composed-snapshot-through-an-application-use-case` ferme cet écart.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Deux surfaces, un même reçu | composants, séquence | `2026-12-26-synchronize-a-project-through-one-application-use-case` | [`SyncReceiptSaysWhatRanOnEverySurfaceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/SyncReceiptSaysWhatRanOnEverySurfaceTest.java)`#theCliAndTheHttpReceiptsAgreeOnWhatWasExecuted`, `#aPublishedReceiptSaysFullRebuildAndAnUnpublishedOneSaysIncremental` et `#theMcpServerPublishesAChangeAndNothingElseUnderTheKeysOfTheHttpReceipt` |
| R1 | Une classe de transport enchaîne les étapes | composants | idem | [`SynchronizationHasOneUseCaseArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SynchronizationHasOneUseCaseArchitectureTest.java)`#noTransportDependsOnTheSynchronizationPlanner` (violation plantée vue rouge, puis retirée) et `#theRuleExaminesTheThreeTransportsAndTheClassOfEachThatSynchronizes` |
| R2 | Scan incomplet par la CLI | séquence | idem | [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#aSyncWhoseScanIsIncompleteClosesItsPlanInFailureAndLeavesTheActiveSnapshot` |
| R2 | Scan incomplet par HTTP | séquence | idem | [`MorpheusApiProjectSyncIntegrationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusApiProjectSyncIntegrationTest.java)`#aSyncWhoseScanIsIncompleteClosesItsPlanInFailureAndNamesNoServerLocation` ; fichier illisible, sur un système POSIX : [`MorpheusProjectSyncDisclosureTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusProjectSyncDisclosureTest.java) |
| R3 | Second appel sans changement | séquence | idem | `MorpheusCliTest#aSyncWithoutChangeReportsTheCountsOfTheActiveSnapshotInTextAndInJson` ; coût : `ProjectSynchronizationTest#aSynchronizationWithoutChangeReadsTheSnapshotStoresFiveTimesAndWritesNothingToThem` |
| R3 | Premier appel sur un projet sans snapshot | séquence | idem | `MorpheusCliTest#firstSyncBootstrapsThenRepeatedSyncsStayIncrementalUntilForceIsRequested` |
| R4 | Révision différente sans source modifiée | séquence | `2026-12-29-attach-a-source-revision-only-to-a-published-snapshot` | `ProjectSynchronizationTest#aDifferentRevisionWithoutAChangedSourceIsNotRecordedAndTheReceiptNamesIt` ; surfaces : `SyncReceiptSaysWhatRanOnEverySurfaceTest#aRevisionRequestedWithoutAChangeIsNamedByTheReceiptAndNotByTheSyncStatus` ; vue : `ProjectSynchronizationPublicViewTest#bothViewsNameTheRequestedRevisionThatNoSnapshotReceived` |
| R4 | Première révision donnée à un projet publié sans révision | table des cas | idem | `ProjectSynchronizationTest#aFirstRevisionGivenToAProjectPublishedWithoutOneIsNotAttached` |
| R4 | Même révision | table des cas | idem | `ProjectSynchronizationTest#theRevisionOfTheActiveSnapshotLeavesNothingToSay` |
| R4 | Révision différente avec une source modifiée | séquence | idem | `ProjectSynchronizationTest#aDifferentRevisionWithAChangedSourceIsPublished` |
| R4 | Publication forcée | séquence | idem | `ProjectSynchronizationTest#aForcedSynchronizationAttachesItsRevisionWithoutAChangedSource` ; HTTP : `SyncReceiptSaysWhatRanOnEverySurfaceTest#aRevisionRequestedWithoutAChangeIsNamedByTheReceiptAndNotByTheSyncStatus` |
| R4 | Base dont l'état est déjà en écart | table des cas | idem | `ProjectSynchronizationTest#aStateThatNamesAnotherRevisionThanTheActiveSnapshotIsRealignedWhateverRevisionIsRequested` ; sur SQLite : `SyncReceiptSaysWhatRanOnEverySurfaceTest#aDatabaseWhoseStateNamesAnotherRevisionThanItsActiveSnapshotIsRealignedByASyncWithoutChange` |

Chaque issue du cas d'usage a son test unitaire dans
[`ProjectSynchronizationTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/ProjectSynchronizationTest.java).

## Sources

- ADR : [DATA-0194](../../architecture/adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md) (un cas d'usage, sens du reçu), DATA-0143 (publication
  conservatrice), ARCH-0149 (une classe de capacité par famille), SEC-0157 (contenu du workspace non fiable).
- Pages liées : [`project-ingestion-port.md`](project-ingestion-port.md),
  [`project-provider-binding.md`](project-provider-binding.md), [`http-failure-disclosure.md`](http-failure-disclosure.md).
