# Admission du travail de base de données (`database-worker-admission`)

Spec de référence : [`openspec/specs/database-worker-admission/spec.md`](../../../openspec/specs/database-worker-admission/spec.md)
· Relevé du 2026-12-24 sur `9edf499a`.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

L'adaptateur HTTP n'exécute pas de travail SQLite sur le fil d'une requête : il le confie à un nombre fixe de travailleurs.
Cette capacité dit comment une place est prise, combien de temps un appelant l'attend, comment il est refusé, et quand la
place revient.

- **Acteurs** : client du serveur local ; administrateur distant qui demande une sauvegarde ; contributeur qui ajoute un
  appel SQLite à `morpheus-api`.
- **Inclus** : `DatabaseCallWorkers`, son usage par le serveur local et par la sauvegarde distante, les deux refus nommés, la
  règle qui réserve le travail SQLite aux travailleurs.
- **Exclus** : ce qu'une rafale devient pour un client local
  ([`local-admission-control`](local-admission-control.md)) ; pourquoi l'attente ne doit pas tenir un porteur
  ([`scheduler-availability`](scheduler-availability.md)) ; les requêtes relayées, bornées par
  [`remote-proxy-upstream-bounds`](remote-proxy-upstream-bounds.md).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Database work SHALL wait for a worker only within a bounded admission | nombre fixe de travailleurs, ordre d'arrivée, refus nommé avant tout travail | `[EXIGENCE]` |
| R2 | The remote backup SHALL run on a worker after authorization and within its own deadline | place prise après l'autorisation ; `504 BACKUP_TIMEOUT` à l'échéance ; place gardée jusqu'au retour | `[EXIGENCE]` |
| R3 | Only the workers SHALL run the SQLite work of the HTTP adapter | unité de travail nommée, un seul exécutant, un seul constructeur de pool | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` [`DatabaseCallWorkers`](../../../morpheus-api/src/main/java/com/morpheus/api/local/DatabaseCallWorkers.java) réunit un pool fixe de fils de plateforme
et un sémaphore équitable de même taille. Un appel prend sa place dans le sémaphore avant d'être remis au pool : le pool n'a
donc jamais de file d'attente cachée.

| Borne | Constante | Effet |
|---|---|---|
| nombre de travailleurs | `DatabaseCallWorkers.DATABASE_WORKERS` | la même sur toute machine : un travailleur attend un fichier, il ne calcule pas |
| attente d'une place | `DatabaseCallWorkers.ADMISSION_WAIT` | au-delà, `RefusedCall` avec `NO_WORKER_IN_TIME` ; rien n'a été exécuté |
| durée d'une sauvegarde | `MorpheusRemoteHttpServer.BACKUP_DEADLINE`, celle des écritures relayées | au-delà, `RefusedCall` avec `DEADLINE_PASSED` ; le résultat est inconnu |

`[EXISTANT VÉRIFIÉ]` Deux façons d'attendre un appel admis :

- `runToItsEnd(call)` attend sans échéance. Le serveur local l'emploie, parce que le gestionnaire écrit sa propre réponse sur
  le travailleur et que l'appelant n'a rien à répondre à sa place ;
- `call(call, deadline)` attend au plus l'échéance. La sauvegarde distante l'emploie, parce que la façade répond elle-même.

`[EXISTANT VÉRIFIÉ]` La place est rendue par le travailleur, dans son `finally`, jamais par l'appelant. Un appelant interrompu
ou dont l'échéance passe interrompt le travailleur et s'en va ; la place reste prise tant que l'appel n'est pas revenu. Rendue
plus tôt, elle admettrait un appel qu'aucun travailleur ne peut exécuter.

| Transport | Refus faute de place | Refus à l'échéance |
|---|---|---|
| serveur local | `429 LOCAL_SERVER_BUSY`, `Retry-After` | aucun : l'appel va à son terme |
| sauvegarde distante | `429 DATABASE_WORKERS_BUSY`, compté parmi les requêtes privilégiées refusées | `504 BACKUP_TIMEOUT`, « it may still complete » |

`[EXISTANT VÉRIFIÉ]` Le serveur local et la façade distante ont chacun leur pool : une rafale de lectures ne prend pas la place
d'une sauvegarde, et les deux tailles s'additionnent dans un même processus.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | `flowchart` (composants, adaptation UML) | Qui remet un travail aux travailleurs ? | API HTTP locale et distante ; Persistance ; Gates et preuves | R1, R3 | [ci-dessous](#qui-remet-un-travail-aux-travailleurs-) |
| Séquence | `sequenceDiagram` (UML) | Que reçoit un administrateur qui demande une sauvegarde distante ? | API HTTP locale et distante ; Persistance | R1, R2 | [ci-dessous](#que-reçoit-un-administrateur-qui-demande-une-sauvegarde-distante-) |
| États | `stateDiagram-v2` (UML) | Quand la place d'un appel revient-elle ? | API HTTP locale et distante | R1, R2 | [ci-dessous](#quand-la-place-dun-appel-revient-elle-) |
| Classes | `classDiagram` (UML) | Comment un travail SQLite est-il nommé ? | API HTTP locale et distante | R1, R2, R3 | [ci-dessous](#comment-un-travail-sqlite-est-il-nommé-) |

Non applicables : activité (les décisions d'admission sont les alternatives de la séquence) ; persistance (aucune table : la sauvegarde copie la base entière) ; paquets (`com.morpheus.api.remote` appelle `com.morpheus.api.local` dans l'ordre d'ADR-0155) ; cas d'utilisation (l'acteur n'a qu'une demande, la sauvegarde) ; déploiement (mode serveur d'équipe, [arc42 §7.4](../../architecture/arc42/07-vue-deploiement.md#74-mode-serveur-déquipe)) ; contexte (aucun système externe).

### Qui remet un travail aux travailleurs ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R3.

```mermaid
flowchart LR
    subgraph api["API HTTP locale et distante"]
        subgraph local["serveur local"]
            O["DatabaseWorkOffloadingHttpServer"]
            HW["HandlerOnAWorker"]
            WL["DatabaseCallWorkers<br/>pool du serveur local"]
        end
        subgraph remote["serveur distant"]
            S["MorpheusRemoteHttpServer<br/>backupOnADatabaseWorker"]
            BC["BackupCall"]
            WR["DatabaseCallWorkers<br/>pool de la façade"]
        end
        H["Routeurs et services"]
    end
    subgraph store["Persistance"]
        M["SqliteServerMaintenance"]
        R["SqliteOperationRuntime"]
    end
    DB[("Base SQLite")]
    G["DatabaseWorkArchitectureTest"]
    O --> HW --> WL
    S --> BC --> WR
    WL -->|"exécute"| H
    H --> R
    WR -->|"exécute"| M
    M --> DB
    R --> DB
    G -.->|"un seul exécutant, un seul pool"| api
```

`HandlerOnAWorker` et `BackupCall` sont des classes nommées, pas des lambdas : une règle sur le bytecode peut alors dire quelle
classe contient l'appel SQLite. Les routeurs ignorent sur quel fil ils tournent.

### Que reçoit un administrateur qui demande une sauvegarde distante ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    actor O as Administrateur distant
    participant S as MorpheusRemoteHttpServer.serve
    participant D as DatabaseCallWorkers
    participant T as Travailleur
    participant M as SqliteServerMaintenance
    O->>S: POST /api/v1/server/backups
    Note over S: identité, rôle ADMIN, journal, voie privilégiée,<br/>place de requête, corps vide
    S->>D: call(BackupCall, BACKUP_DEADLINE)
    alt aucune place avant ADMISSION_WAIT
        D-->>S: RefusedCall NO_WORKER_IN_TIME
        S-->>O: 429 DATABASE_WORKERS_BUSY, rien n'a été exécuté
    else place obtenue
        D->>T: exécution
        T->>M: sauvegarde vérifiée
        alt terminée avant l'échéance
            M-->>T: BackupVerification
            T-->>S: résultat
            S-->>O: 201
        else encore en cours à l'échéance
            D->>T: interruption
            D-->>S: RefusedCall DEADLINE_PASSED
            S-->>O: 504 BACKUP_TIMEOUT, résultat inconnu
            Note over D,T: la place reste prise jusqu'au retour du travailleur
        end
    end
```

Un appelant sans le rôle `ADMIN` n'atteint jamais les travailleurs. Les étapes qui précèdent l'appel sont détaillées dans la
[séquence de la façade distante](remote-access-journal.md#séquence-de-la-façade-distante). Les deux refus n'ont pas le même
sens : le premier peut être rejoué sans risque, le second demande de vérifier d'abord.

### Quand la place d'un appel revient-elle ?

Type : stateDiagram-v2 (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
stateDiagram-v2
    state "En attente d'une place" as Attente
    state "Place prise, en cours" as Cours
    state "Abandonné par son appelant, en cours" as Abandon
    state "Place rendue" as Rendue
    [*] --> Attente
    Attente --> Refuse: ADMISSION_WAIT dépassé, NO_WORKER_IN_TIME
    Attente --> Interrompu: appelant interrompu, aucune place prise
    Attente --> Cours: place obtenue dans l'ordre d'arrivée
    Cours --> Rendue: retour ou exception de l'appel
    Cours --> Abandon: échéance passée ou appelant interrompu
    Abandon --> Rendue: retour effectif du travailleur
    Refuse --> [*]
    Interrompu --> [*]
    Rendue --> [*]
```

`Abandonné` garde sa place : c'est ce qui empêche le nombre d'appels actifs de dépasser le nombre de travailleurs. Le
travailleur efface l'interruption avant de rendre sa place, pour qu'elle n'atteigne pas l'appel suivant.

### Comment un travail SQLite est-il nommé ?

Type : classDiagram (UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
classDiagram
    class DatabaseCallWorkers {
        +int DATABASE_WORKERS$
        +Duration ADMISSION_WAIT$
        +runToItsEnd(DatabaseCall) T
        +call(DatabaseCall, Duration) T
        +close() void
    }
    class DatabaseCall~T~ {
        <<interface>>
        +run() T
    }
    class RefusedCall {
        <<exception>>
        +refusal() Refusal
    }
    class Refusal {
        <<enumeration>>
        NO_WORKER_IN_TIME
        DEADLINE_PASSED
    }
    class HandlerOnAWorker {
        <<record>>
        HttpHandler handler
        HttpExchange exchange
    }
    class BackupCall {
        maintenance
        databasePath
        backupDirectory
    }
    DatabaseCall <|.. HandlerOnAWorker
    DatabaseCall <|.. BackupCall
    DatabaseCallWorkers ..> DatabaseCall : exécute
    DatabaseCallWorkers ..> RefusedCall : lève
    RefusedCall --> Refusal
```

`Refusal` sépare « jamais commencé » de « peut encore aboutir ». Chaque transport traduit cette raison dans son propre code ;
`DatabaseCallWorkers` ne connaît pas HTTP.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Aucun test ne lit les codes `DATABASE_WORKERS_BUSY` et `BACKUP_TIMEOUT` sur une façade démarrée. Les
  refus sont prouvés sur `DatabaseCallWorkers` ; leur traduction en `429` et `504` n'est lue que dans le code et dans
  [`morpheus-v1-remote-m26.yaml`](../reference/openapi/morpheus-v1-remote-m26.yaml). Preuve partielle.
- `[EXISTANT VÉRIFIÉ]` Le scénario « The server keeps answering while backups wait on the database » nomme vingt sauvegardes ;
  le test en lance un nombre tiré du nombre de processeurs, pour dépasser toujours celui des porteurs.
- `[EXISTANT VÉRIFIÉ]` Le nombre de travailleurs vaut par serveur. La spec parle d'un nombre fixe sans dire que le mode serveur
  d'équipe en a deux pools.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Every worker stays taken | séquence, 1re alternative ; états | archive `2026-11-04-record-the-sprint-15-medium-decisions` | [`DatabaseCallWorkersTest`](../../../morpheus-api/src/test/java/com/morpheus/api/local/DatabaseCallWorkersTest.java)`#aCallBeyondTheWorkersIsRefusedByNameOnceTheAdmissionWaitHasPassed` ; **preuve partielle** pour le code `DATABASE_WORKERS_BUSY` |
| R1 | A local request without a worker is refused by name | états | scénario ajouté sur un refus déjà énoncé par R1 | [`LocalAdmissionTest`](../../../morpheus-api/src/test/java/com/morpheus/api/local/LocalAdmissionTest.java)`#aRequestThatWaitedItsBoundWithoutAWorkerIsRefusedByNameWithARetryAfter` |
| R1 | (appelant interrompu avant d'avoir une place) | états | — | [`DatabaseWorkOffloadingHttpServerTest`](../../../morpheus-api/src/test/java/com/morpheus/api/local/DatabaseWorkOffloadingHttpServerTest.java)`#aCallerInterruptedWhileItWaitsForAPlaceGivesUpWithoutTakingOne` |
| R2 | A backup outlives its deadline | séquence, dernière alternative ; états | idem | `DatabaseCallWorkersTest#aCallStillRunningAtItsDeadlineIsRefusedByNameAndItsWorkerKeepsItsPlaceUntilItReturns` ; **preuve partielle** pour le code `BACKUP_TIMEOUT` |
| R2 | The server keeps answering while backups wait on the database | séquence | idem | [`RemoteSchedulerAvailabilityUnderSqliteWaitTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteSchedulerAvailabilityUnderSqliteWaitTest.java)`#statusIsAnsweredWhileMoreBackupsThanCarriersWaitOnABusyDatabase` |
| R3 | A backup called on the request's thread | composants, classes | idem | [`DatabaseWorkArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/DatabaseWorkArchitectureTest.java)`#theSqliteMaintenanceOfTheHttpAdapterIsCalledOnlyFromADatabaseCall` et `#onlyTheDatabaseWorkersRunADatabaseCall` |
| R3 | A second pool of platform threads is refused | composants | scénario ajouté sur un interdit déjà énoncé par R3 | `DatabaseWorkArchitectureTest#theDatabaseWorkersAreBuiltByOneClass` |
| R3 | (les gestionnaires locaux passent par les travailleurs) | composants | — | `DatabaseWorkArchitectureTest#theLocalServerHandsItsHandlersToTheDatabaseWorkers` |

## Sources

- Décision : [ADR-0159](../../architecture/adr/BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md), qui remplace
  [ADR-0114](../../project/history/adr/0114-database-work-runs-on-a-bounded-pool-of-platform-threads.md), archivé.
- Pages développeur : [`../OPERABILITY.md`](../OPERABILITY.md), section « Une base qui fait attendre ne fait pas taire le
  serveur » ; [`../REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md).
- Changement archivé : `2026-11-04-record-the-sprint-15-medium-decisions`.
