# Synchronisation d'un projet (`project-synchronization`)

Spec de référence : [`openspec/specs/project-synchronization/spec.md`](../../../openspec/specs/project-synchronization/spec.md)
· Changement archivé `2026-12-26-synchronize-a-project-through-one-application-use-case`
· R4 ajoutée par le changement `2026-12-29-attach-a-source-revision-only-to-a-published-snapshot`
· R5 ajoutée par le changement `2026-12-30-classify-named-synchronization-refusals-once`
· R6 ajoutée par le changement `2026-12-30-publish-a-composed-snapshot-through-an-application-use-case`
· Relevé du 2026-12-26 sur `2e8f0ffca` ; R4 et ses deux vues : relevé du 2026-12-29 ; R5, R6, leurs vues et le tableau des refus :
relevé du 2026-12-30.

## Objet et périmètre

Qui exécute la synchronisation d'un projet, ce que son reçu affirme, et l'état laissé après un refus, quelle que soit la
surface qui la déclenche.

- **Acteurs** : `sync` de la CLI (`MorpheusProjectCli`), `POST /api/v1/projects/{projectId}/sync`
  (`MorpheusProjectSyncApiService`) et l'outil MCP `sync_project` (`MorpheusProjectMcpTools`,
  [`mcp-project-bootstrap.md`](mcp-project-bootstrap.md)), qui appellent
  `com.morpheus.application.sync.ProjectSynchronization`.
- **Inclus** : l'enchaînement scan, plan, lecture, publication, clôture ; le reçu ; le refus d'un scan incomplet ; la
  règle qui réserve cet enchaînement au cas d'usage ; la révision que l'état enregistre ; le refus de remplacer une composition.
- **Exclus** : ce qu'une lecture incomplète refuse ([`project-ingestion-port.md`](project-ingestion-port.md)) ; la
  frontière et le coût du scan ([`workspace-boundary-scan-cost.md`](workspace-boundary-scan-cost.md)) ; la publication de
  plusieurs providers par `composition sync`, un cas d'usage voisin
  ([`composed-snapshot-publication.md`](composed-snapshot-publication.md)) ; l'enregistrement des identités attribuées par
  la lecture, en un lot avant la publication ([`entity-identity-persistence.md`](entity-identity-persistence.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une synchronisation est exécutée par un seul cas d'usage applicatif | l'enchaînement est écrit une fois, dans l'application ; une classe de transport ne planifie pas | `[EXIGENCE]` |
| R2 | Un scan incomplet clôt le plan en échec sur toute surface | refus sans lecture ni publication, plan clos en échec, `ACTIVE` en place | `[EXIGENCE]` |
| R3 | Le reçu d'une synchronisation qui ne publie rien décrit le snapshot en vigueur | `published=false`, identifiant et décomptes du snapshot `ACTIVE` | `[EXIGENCE]` |
| R4 | Une révision de source n'est attachée qu'à un snapshot publié | l'état porte la révision de l'`ACTIVE` ; le reçu nomme la révision demandée qui en diffère | `[EXIGENCE]` |
| R5 | Un refus nommé d'une synchronisation est un refus d'état sur chaque surface | code 4 par la CLI, `409 STATE_CONFLICT` par HTTP, échec d'outil par MCP, avec le message du refus ; jamais compté comme erreur interne ; avant la publication il laisse l'`ACTIVE` en place, après elle il ne la défait pas | `[EXIGENCE]` |
| R6 | Une synchronisation simple ne remplace pas une composition sans demande explicite | refus sur toute surface quand un autre provider a contribué à l'`ACTIVE` ; seule la CLI remplace, par `--replace-composition` | `[EXIGENCE]` |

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
sienne quand il est publié, et n'en change plus. Après une synchronisation réussie, simple ou composée, l'état porte celle du
snapshot `ACTIVE`. Quand rien n'est publié,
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
- Les trois lignes où l'`ACTIVE` porte C viennent d'une base où 1.2.5 ou avant a exécuté `composition sync --revision C`, sans écrire
  l'état de synchronisation. Elles ne valent que pour une composition du seul provider du projet : quand un autre a contribué,
  `sync` refuse (R6). `composition sync` écrit maintenant l'état avec sa révision, et la première ligne s'applique.
- Une révision seule ne déclenche aucune publication. Pour attacher B sans changement : `sync --force --revision B`. HTTP publie à
  chaque appel, donc attache toujours la sienne.
- Après B demandée sans effet, une source modifiée puis synchronisée avec A donne `REVISION_INCONSISTENCY` : les octets ont changé
  sous une même révision.
- Le réessai de la clôture, la reconnaissance d'un succès déjà écrit et la clôture en échec lisent le même plan, donc la révision de
  l'`ACTIVE`. Une autre `sync` qui déplace l'état entre la lecture de l'`ACTIVE` et la clôture fait refuser celle-ci.

La CLI écrit `unattachedRevision=none` quand il n'y a rien à dire, et `null` en JSON ; HTTP et MCP écrivent `none`. Limite
acceptée : une révision nommée littéralement `none` ne se distingue pas de l'absence, sauf dans le JSON de la CLI.

### Une composition n'est pas remplacée (R6)

`[EXISTANT VÉRIFIÉ]` `ComposedSnapshotGuard` protège l'`ACTIVE` quand son état de composition nomme un provider disponible autre que
celui du projet : une synchronisation simple en retirerait le contenu. Une composition du seul provider du projet n'est pas protégée.

- **Avant le scan** : `sync`, `sync --force`, `sync_project` et la route HTTP refusent, même quand aucune source n'a changé. Le refus
  coûte la lecture de l'`ACTIVE` et de son état ; rien n'est écrit, pas même une tentative.
- **Sur l'`ACTIVE` du moment** : la garde est relue avant de décrire un snapshot sans publier, et juste avant l'activation. Une
  composition activée pendant la synchronisation reste `ACTIVE`. Entre cette relecture et l'activation, celle-ci exige encore
  l'`ACTIVE` que la publication a lu. Le plan est clos en échec, et le candidat écarté par la garde reste `READY`, jamais actif.
- **Remplacer** : `sync --replace-composition`, sur la CLI seule, publie le contenu du seul provider du projet, même sans source
  modifiée. Le snapshot composé reste dans l'historique avec son état. Sur un `ACTIVE` non protégé, l'option force seulement la
  publication. `--force` ne suffit pas.

Le message nomme les providers et `morpheus composition sync --project <id>`, dit de lancer cette commande sur la machine qui tient la
base, et que réessayer donne le même refus. Il est le même
en HTTP et en MCP, sans chemin ni option de remplacement ; la CLI y ajoute `--replace-composition`.

### Refus et état laissé (R2, R5, R6)

`[EXISTANT VÉRIFIÉ]` Toute exception levée après la préparation du plan le clôt en échec, puis est relancée. Si la clôture
échoue à son tour, l'appelant reçoit toujours l'échec d'origine, qui porte l'autre en exception supprimée.

| Cas | Exception | CLI | HTTP | MCP | État enregistré |
|---|---|---|---|---|---|
| scan incomplet | `IncompleteSourceScanException` | `STATE_ERROR`, échecs locaux | `409 STATE_CONFLICT`, échecs publics | échec d'outil, échecs publics | `SCAN_INCOMPLETE` |
| lecture incomplète | `IncompleteProjectReadException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | `BASELINE_INCONSISTENT` |
| état déplacé par une autre synchronisation | `SyncStateConflictException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | celui de l'autre synchronisation, intact |
| clé externe déjà liée à une autre identité | `IdentityCollisionException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | `BASELINE_INCONSISTENT` |
| continuité demandée depuis une clé inconnue | `IdentityContinuityException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | `BASELINE_INCONSISTENT` |
| validation du snapshot qui échoue | `SnapshotValidationException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | `BASELINE_INCONSISTENT` |
| snapshot peut-être publié, état non écrit | `SyncBaselineInconsistentException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | `BASELINE_INCONSISTENT` |
| `ACTIVE` composé avec un autre provider | `ComposedSnapshotException` | `STATE_ERROR`, avec l'option de remplacement | `409 STATE_CONFLICT` | échec d'outil | aucun : refusé avant le plan ; `BASELINE_INCONSISTENT` si la composition apparaît pendant l'appel |
| provider du projet non embarqué | `ProviderNotPackagedException` | `STATE_ERROR` | `409 STATE_CONFLICT` | échec d'outil | aucun : refusé avant le plan |
| répertoire du projet disparu, ou racine non locale ([`registered-workspace-resolution`](registered-workspace-resolution.md)) | `RegisteredWorkspaceUnavailableException` | `STATE_ERROR`, avec la racine | `409 STATE_CONFLICT` | échec d'outil | aucun : refusé avant le plan |

`[EXISTANT VÉRIFIÉ]` Tous ces types étendent `IllegalStateException` : chaque surface les rend par leur famille, sans les énumérer, et
un refus d'état ajouté à l'application reçoit la même réponse
([`http-failure-status-mapping`](http-failure-status-mapping.md#à-quelle-famille-appartient-chaque-refus-)). HTTP et MCP
remplacent par le nom du type un message qui nomme un emplacement du serveur ou dépasse 512 caractères ; la CLI, locale, écrit le
message entier. Un échec que l'application ne nomme pas reste une erreur interne : code 10 par la CLI, 500 par HTTP, compté.

`[EXISTANT VÉRIFIÉ]` Deux refus du tableau naissent après la publication, quand l'état s'écrit : `SyncStateConflictException` et
`SyncBaselineInconsistentException`. Le snapshot de l'appel est alors déjà `ACTIVE` et le reste ; le client relit `sync-status`
avant de relancer. Les autres précèdent la publication et laissent l'`ACTIVE` en place. Si le store ne peut pas non plus enregistrer
l'incohérence, sa propre panne sort à la place, une `KnowledgeStoreException`, rendue par les mêmes codes.

`[EXISTANT VÉRIFIÉ]` Une continuité non établie ne naît que d'un provider qui demande la continuité d'une identité
(`EntityIdentityResolver#continueIdentity`), ce qu'aucun provider embarqué ne fait. Une collision naît de la même demande, ou
d'une course perdue deux fois contre un autre écrivain à l'enregistrement du lot
([`entity-identity-persistence`](entity-identity-persistence.md), R3). Un refus d'identité né pendant la lecture d'un fichier OpenSpec garde son type et n'accuse pas ce fichier :
`OpenSpecSourceAttribution` le laisse passer.

`IncompleteSourceScanException` expose deux projections, `failures()` et `publicFailures()`, et n'en choisit aucune ; son
message ne nomme aucune source. Chaque transport compose le sien : un chemin du serveur n'atteint pas un client HTTP, ni
le texte d'un échec d'outil MCP.

L'état d'un scan incomplet reçoit deux écritures, la tentative puis sa clôture : sa révision avance de deux, sur toute
surface.

### La règle (R1)

`[EXISTANT VÉRIFIÉ]` Aucune classe de `com.morpheus.cli..`, `com.morpheus.api..` ou `com.morpheus.mcp..` ne dépend
d'`IncrementalSyncService`, ni des services de publication `ProjectSnapshotImportService` et `ObservedProjectSnapshotPublisher`. La
règle n'a aucune exception : `MorpheusCompositionCli` appelle lui aussi un cas d'usage. Seul `MorpheusProjectCli` appelle
`replaceComposition`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui enchaîne la synchronisation ? | CLI et câblage, API HTTP locale et distante, Serveur MCP, Ingestion et publication | R1 | [ci-dessous](#qui-enchaîne-la-synchronisation-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il du déclenchement au reçu, et sur un scan incomplet ? | surface, cas d'usage, planificateur, publication | R1, R2, R3 | [ci-dessous](#que-se-passe-t-il-du-déclenchement-au-reçu-et-sur-un-scan-incomplet-) |
| Composants | flowchart (composants, adaptation UML) | Qui décide de la révision enregistrée ? | surfaces, Ingestion et publication | R4 | [ci-dessous](#qui-décide-de-la-révision-enregistrée-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que devient la révision demandée quand rien n'a changé ? | appelant, cas d'usage, planificateur, stores | R4 | [ci-dessous](#que-devient-la-révision-demandée-quand-rien-na-changé-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que devient une collision d'identité pendant une synchronisation ? | surface, cas d'usage, identités, classement du refus | R5 | [ci-dessous](#que-devient-une-collision-didentité-pendant-une-synchronisation-) |
| Activité | flowchart (activité, adaptation UML) | Une synchronisation simple peut-elle s'exécuter ? | Ingestion et publication | R6 | [ci-dessous](#une-synchronisation-simple-peut-elle-sexécuter-) |
| Cas d'utilisation | flowchart (cas d'utilisation, adaptation UML) | Qui peut rafraîchir ou remplacer une composition ? | acteurs, CLI, MCP, HTTP | R6 | [ci-dessous](#qui-peut-rafraîchir-ou-remplacer-une-composition-) |

Non applicables : classes (un record de reçu sans relation) ; états et persistance (ceux du plan, que cette capacité ne définit
pas) ; paquets (montrés par [`composed-snapshot-publication`](composed-snapshot-publication.md)) ; déploiement et contexte (aucun
processus ni système externe).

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

### Que devient une collision d'identité pendant une synchronisation ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R5.

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client HTTP, script ou agent
    participant Surface as Surface : HTTP, CLI ou MCP
    participant UC as ProjectSynchronization
    participant Ident as PersistentEntityIdentityResolver
    participant Store as EntityIdentityStore et SyncStateStore
    participant Classe as MorpheusHttpFailureResponses, CliCommandRun ou McpToolFailure
    Client->>Surface: synchroniser P
    Surface->>UC: synchronize
    UC->>Ident: identités des entités lues
    Ident->>Store: chercher chaque clé, puis enregistrer le lot des neuves
    alt clé déjà liée à une autre identité
        Ident-->>UC: IdentityCollisionException
        UC->>Store: plan clos en échec
        UC-->>Surface: IdentityCollisionException, une IllegalStateException
        Surface->>Classe: refus
        Classe-->>Client: 409, code 4 ou échec d'outil, ACTIVE inchangé
    else identités résolues
        UC-->>Surface: reçu
        Surface-->>Client: reçu
    end
```

La vue suppose un provider qui demande la continuité d'une identité, ce que ne fait aucun provider embarqué, ou une course
perdue deux fois. Une validation de snapshot en
échec suit le même chemin, levée par la publication. En MCP, l'outil attrape la famille et
`McpToolFailure` écrit le refus ; en HTTP et en CLI, la table et le cadre partagés la reconnaissent.

### Une synchronisation simple peut-elle s'exécuter ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R6.

```mermaid
flowchart TD
    a(["sync demandé"]) --> b{"L'ACTIVE a un état de composition ?"}
    b -->|non| ok(["Synchronisation du provider du projet"])
    b -->|oui| c{"Un autre provider que celui du projet y a contribué ?"}
    c -->|non| ok
    c -->|oui| d{"Option --replace-composition ?"}
    d -->|non| r(["Refus nommé : composition sync"])
    d -->|oui| f(["Publication forcée du seul provider du projet"])
```

La même question est posée de nouveau sur l'`ACTIVE` du moment, avant de le décrire ou de le remplacer.

### Qui peut rafraîchir ou remplacer une composition ?

Type : flowchart (cas d'utilisation, adaptation UML) · Existant vérifié · Exigence R6.

```mermaid
flowchart LR
    user(["Utilisateur de la CLI"]) --> refresh(["composition sync : rafraîchir"])
    user --> replace(["sync --replace-composition : remplacer"])
    agent(["Client MCP"]) --> refused(["Refus qui renvoie à la CLI"])
    http(["Client HTTP local ou distant"]) --> refused
```

Retirer le contenu d'un provider est le choix d'une personne : aucun argument MCP ni champ HTTP ne lève le refus (ADR-0194).

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le décompte des liens d'un reçu sans changement charge tous les liens du snapshot `ACTIVE`, le port
  `TraceabilityStore` n'ayant pas de lecture qui compte. `[PROPOSITION]` Ajouter ce décompte au port, comme
  `VersionedRequirementStore.countCurrentRequirementVersions`. Aucun budget de performance ne porte la synchronisation.
- `[EXISTANT VÉRIFIÉ]` Un échec après la publication, ou une lecture refusée, s'enregistre `BASELINE_INCONSISTENT` : sans
  preuve que la publication n'a pas eu lieu, le planificateur ne conclut pas à un simple échec d'exécution.
- `[EXISTANT VÉRIFIÉ]` Écart à R4 : l'activation et l'état de synchronisation sont deux transactions. Une publication, simple ou
  composée, peut activer son snapshot entre la lecture de l'`ACTIVE` et la clôture d'une autre synchronisation, sans publication,
  dont la tentative est plus récente. La publication est alors refusée comme conflit d'état, son snapshot reste `ACTIVE`, et l'état
  garde la révision du précédent jusqu'à la publication suivante.
- `[EXISTANT VÉRIFIÉ]` `SnapshotLifecycleService#validate` range tout échec de la validation, un défaut du code compris, sous
  `SnapshotValidationException` : il est rendu comme un refus d'état et n'est pas compté. L'événement `SNAPSHOT_PUBLISH_FAILED` du
  journal opérationnel en dit la cause par son type, `causeType` ([`OPERABILITY.md`](../OPERABILITY.md)).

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
| R5 | Collision d'identité par HTTP | séquence de la collision | `2026-12-30-classify-named-synchronization-refusals-once` | `MorpheusApiProjectSyncIntegrationTest#aSyncRefusedForAnIdentityCollisionIsTheDeclaredConflictAndLeavesTheActiveSnapshot` |
| R5 | Chaque refus sur les trois surfaces | tableau des refus, séquence de la collision | idem | [`SynchronizationRefusalOnEverySurfaceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/SynchronizationRefusalOnEverySurfaceTest.java)`#everyNamedRefusalOfASynchronizationIsARefusalOfStateOnTheThreeSurfaces` ; refus d'identité sans fichier accusé : [`OpenSpecSpecificationContentReaderTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecSpecificationContentReaderTest.java)`#aRefusalOfTheIdentityStoreAccusesNoFileOfTheWorkspace` |
| R5 | Refus après la publication | tableau des refus | idem | `SynchronizationRefusalOnEverySurfaceTest#aRefusalThatComesAfterThePublicationDoesNotUndoIt` |
| R5 | Échec imprévu | tableau des refus | idem | `SynchronizationRefusalOnEverySurfaceTest#aFailureTheApplicationDoesNotNameStaysAnInternalError` |
| R6 | Refus sur les trois surfaces ; aucune source modifiée | activité, cas d'utilisation | `2026-12-30-publish-a-composed-snapshot-through-an-application-use-case` | [`ComposedSnapshotRefusalOnEverySurfaceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/ComposedSnapshotRefusalOnEverySurfaceTest.java)`#everySurfaceRefusesToReplaceTheCompositionAndWritesNothing` ; serveur distant : `RemoteSynchronizationOfAComposedProjectTest#theRemoteServerRefusesToReplaceACompositionAndWritesNothing` ; coût et écritures : `ProjectSynchronizationTest#aCompositionOfAnotherProviderIsRefusedBeforeAnythingIsScannedReadOrWritten` |
| R6 | Remplacement volontaire | activité | idem | `ComposedSnapshotRefusalOnEverySurfaceTest#theOptionReplacesTheCompositionByTheContentOfTheProjectProviderAndTheHistoryKeepsIt`, `#theOptionOnASnapshotThatIsNotComposedOnlyForcesThePublication` ; réservé à la CLI : `SynchronizationHasOneUseCaseArchitectureTest#onlyTheCommandLineReplacesAComposition` (violation plantée vue rouge, puis retirée) |
| R6 | Composition du seul provider du projet | activité | idem | `ComposedSnapshotRefusalOnEverySurfaceTest#aCompositionOfTheProjectProviderAloneIsSynchronizedOnEverySurface` ; révision reprise : `ProjectCompositionSynchronizationTest#theRevisionOfACompositionOfOneProviderIsKnownToTheNextSynchronization` |
| R6 | Composition activée pendant une synchronisation simple | activité | idem | `ProjectSynchronizationTest#aCompositionActivatedDuringTheReadIsKept`, `#aCompositionActivatedDuringThePublicationIsKept`, `#aCompositionActivatedAfterTheGuardIsKeptByTheActivation`, `#aCompositionActivatedWhileNothingChangedIsNotDescribed` |

Chaque issue du cas d'usage a son test unitaire dans
[`ProjectSynchronizationTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/ProjectSynchronizationTest.java).

## Sources

- ADR : [DATA-0194](../../architecture/adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md) (un cas d'usage, sens du reçu), DATA-0143 (publication
  conservatrice), ARCH-0149 (une classe de capacité par famille), SEC-0157 (contenu du workspace non fiable).
- Pages liées : [`project-ingestion-port.md`](project-ingestion-port.md),
  [`project-provider-binding.md`](project-provider-binding.md), [`http-failure-disclosure.md`](http-failure-disclosure.md).
