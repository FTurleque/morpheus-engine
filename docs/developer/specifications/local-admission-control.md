# Admission des requêtes du serveur local (`local-admission-control`)

Spec de référence : [`openspec/specs/local-admission-control/spec.md`](../../../openspec/specs/local-admission-control/spec.md)
· Relevé du 2026-12-24 sur `9edf499a`.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le serveur local ne laisse entrer dans la base qu'un nombre borné de requêtes à la fois. Cette capacité dit ce que devient
une requête de plus : elle attend, puis elle est servie ou refusée par un code nommé. Elle dit aussi ce qui reste servi
pendant ce temps.

- **Acteurs** : client du serveur local ; façade distante, qui relaie au serveur local ; sonde de supervision.
- **Inclus** : la file d'attente, sa borne de temps, le refus `LOCAL_SERVER_BUSY`, les routes servies hors de la file, le
  rapport entre le plafond local et celui de la façade.
- **Exclus** : le mécanisme des travailleurs et la sauvegarde distante
  ([`database-worker-admission`](database-worker-admission.md)) ; l'effet d'une attente SQLite sur l'ordonnanceur
  ([`scheduler-availability`](scheduler-availability.md)) ; les en-têtes du refus
  ([`http-response-headers`](http-response-headers.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The local server SHALL admit a bounded number of requests at once | plafond, attente bornée, puis `429` nommé avec `Retry-After` | `[EXIGENCE]` |
| R2 | The routes that need no database SHALL answer under saturation | `health`, `metrics` et `version` admises à part du plafond ; `readiness` attend un travailleur | `[EXIGENCE]` |
| R3 | The local ceiling SHALL follow the database and not the setting of the facade | le plafond est le nombre de travailleurs ; une requête relayée attend comme une autre et reçoit le même refus | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Le plafond est le nombre de travailleurs de base de données, `DatabaseCallWorkers.DATABASE_WORKERS`. Il n'y
a pas de second compteur : attendre une place et attendre un travailleur sont la même chose.

| Situation | Issue |
|---|---|
| un travailleur est libre | la requête est traitée aussitôt, tout entière, sur ce travailleur |
| tous sont pris, une place se libère avant `ADMISSION_WAIT` | la requête attend dans l'ordre d'arrivée, puis est traitée |
| tous restent pris pendant `ADMISSION_WAIT` | `429 LOCAL_SERVER_BUSY`, `Retry-After` ; le gestionnaire n'a pas été appelé |
| le gestionnaire échoue | la réponse d'erreur habituelle ; la place est rendue |

`[EXISTANT VÉRIFIÉ]` Une route entre dans la file par la façon dont elle est enregistrée. `MorpheusHttpServer` enregistre les
contextes sur `databaseWork`, le serveur décoré, sauf ceux de `MorpheusRootHttpRoutes.ANSWERED_WITHOUT_THE_DATABASE` (`health`,
`metrics`, `version`), enregistrés sur le serveur nu. `readiness` interroge la base : elle suit donc la file commune.

`[DÉCISION]` ([ADR-0159](../../architecture/adr/BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md)) Le plafond local ne suit pas celui de la façade. La façade admet jusqu'à
`MorpheusRemoteHttpServer.DEFAULT_MAX_CONCURRENT_REQUESTS` requêtes par défaut, plus que le nombre de travailleurs : une requête
relayée peut attendre un travailleur, et recevoir le `429` du serveur local.

`[EXISTANT VÉRIFIÉ]` Une lecture distante prend un créneau de réponse de la façade avant d'être relayée, une écriture après sa
réponse, et il y a autant de créneaux que de travailleurs. Des lectures seules sont donc refusées par la façade
([`remote-proxy-upstream-bounds`](remote-proxy-upstream-bounds.md)) avant de manquer de travailleur ; une requête relayée attend
quand des écritures tiennent les travailleurs, ou des lectures que la façade a abandonnées à leur échéance.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | `flowchart` (composants, adaptation UML) | Quelles routes passent par la file ? | API HTTP locale et distante ; Gates et preuves | R1, R2, R3 | [ci-dessous](#quelles-routes-passent-par-la-file-) |
| Séquence | `sequenceDiagram` (UML) | Que devient une requête de trop ? | API HTTP locale et distante | R1, R2 | [ci-dessous](#que-devient-une-requête-de-trop-) |
| Séquence relayée | `sequenceDiagram` (UML) | Que devient une requête relayée par la façade ? | API HTTP locale et distante | R3 | [ci-dessous](#que-devient-une-requête-relayée-par-la-façade-) |
| Classes | `classDiagram` (UML) | Comment un travail SQLite est-il nommé ? | API HTTP locale et distante | R1 | [admission du travail de base de données](database-worker-admission.md#comment-un-travail-sqlite-est-il-nommé-) |
| États | `stateDiagram-v2` (UML) | Quand la place d'un appel revient-elle ? | API HTTP locale et distante | R1 | [admission du travail de base de données](database-worker-admission.md#quand-la-place-dun-appel-revient-elle-) |

Non applicables : activité (la seule décision, une place à temps ou non, est dans la séquence) ; persistance (une requête refusée n'atteint pas la base) ; paquets (tout est dans `com.morpheus.api.local`) ; cas d'utilisation (l'acteur ne choisit rien) ; déploiement (mode serveur d'équipe, [arc42 §7.4](../../architecture/arc42/07-vue-deploiement.md#74-mode-serveur-déquipe)) ; contexte (aucun système externe).

### Quelles routes passent par la file ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart LR
    CL(["Client local"])
    subgraph api["API HTTP locale et distante"]
        F["MorpheusRemoteHttpServer<br/>plafond de la façade"]
        G1["Gardes d'origine<br/>et de capacité"]
        subgraph hors["Hors de la file"]
            P["health, metrics, version<br/>ANSWERED_WITHOUT_THE_DATABASE"]
        end
        subgraph file["Dans la file"]
            O["DatabaseWorkOffloadingHttpServer"]
            W["DatabaseCallWorkers<br/>DATABASE_WORKERS places"]
            R["Toutes les autres routes<br/>readiness comprise"]
        end
    end
    T["LocalHttpServerBootstrapArchitectureTest"]
    CL --> G1
    F -->|"requête relayée"| G1
    G1 --> P
    G1 --> O
    O --> W
    W --> R
    T -.->|"refuse un second enregistrement direct"| hors
```

Les deux gardes précèdent la file : une requête sans capacité ne prend jamais de place. La façade entre par la même porte qu'un
client local et suit la même file, ce que dit R3.

### Que devient une requête de trop ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    actor C as Client
    actor S as Sonde
    participant O as DatabaseWorkOffloadingHttpServer
    participant D as DatabaseCallWorkers
    participant H as Gestionnaire (sur un travailleur)
    Note over D: toutes les places sont prises
    C->>O: requête qui peut toucher la base
    O->>D: runToItsEnd(HandlerOnAWorker)
    S->>H: GET /api/v1/health, sans passer par la file
    H-->>S: 200, sur le fil de la requête
    alt une place se libère avant ADMISSION_WAIT
        D->>H: handle(exchange)
        H-->>C: réponse écrite par le gestionnaire
    else aucune place à temps
        D-->>O: RefusedCall NO_WORKER_IN_TIME
        O-->>C: 429 LOCAL_SERVER_BUSY et Retry-After
    end
```

Le refus est écrit sur le fil de la requête, puisqu'aucun travailleur n'est libre pour le faire. Il est sûr à rejouer : le
gestionnaire n'a pas commencé. La sonde `health` est le seul échange de cette vue qui ne dépend pas d'une place.

### Que devient une requête relayée par la façade ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R3.

```mermaid
sequenceDiagram
    actor C as Client distant
    participant F as MorpheusRemoteHttpServer
    participant L as DatabaseWorkOffloadingHttpServer
    participant D as DatabaseCallWorkers
    C->>F: requête
    F->>L: relais, une place de la façade prise
    L->>D: demande d'un travailleur
    alt un travailleur revient avant ADMISSION_WAIT
        D-->>L: gestionnaire exécuté
        L-->>F: réponse
        F-->>C: réponse
    else aucun à temps
        D-->>L: NO_WORKER_IN_TIME
        L-->>F: 429 LOCAL_SERVER_BUSY et Retry-After
        F-->>C: 429 LOCAL_SERVER_BUSY et Retry-After
    end
```

La façade tient sa place pendant l'attente et relaie le refus avec son code et son `Retry-After`. Son échéance amont est plus longue que
`ADMISSION_WAIT` : c'est le serveur local qui conclut.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` « A peak does not become contention failures » n'est vérifié par aucun test : le changement archivé n'en
  donne qu'une mesure. Preuve manquante.
- `[EXISTANT VÉRIFIÉ]` Parmi les opérations des documents OpenAPI du serveur local, seule `analyzeChange` déclare la réponse
  `429 LOCAL_SERVER_BUSY`, que toute route de la file commune peut rendre.
- `[EXISTANT VÉRIFIÉ]` Les refus locaux ne sont comptés par aucune métrique, ce que `OPERABILITY.md` dit.
- `[EXISTANT VÉRIFIÉ]` `LocalAdmissionTest` place ses propres gestionnaires derrière le serveur décoré. Que le serveur réel
  enregistre ses contextes à travers lui est tenu par les tests d'architecture.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | A burst queues | séquence, 1re alternative | archive `2026-11-05-admit-local-requests-before-they-meet-the-database` | [`LocalAdmissionTest`](../../../morpheus-api/src/test/java/com/morpheus/api/local/LocalAdmissionTest.java)`#aBurstBeyondTheWorkersIsAnsweredInFullAndNeverMoreThanTheWorkersAreInsideAtOnce` |
| R1 | A request that waited too long is refused by name | séquence, 2e alternative | idem | `LocalAdmissionTest#aRequestThatWaitedItsBoundWithoutAWorkerIsRefusedByNameWithARetryAfter` |
| R1 | A peak does not become contention failures | composants | idem | **preuve manquante** : mesure consignée dans le changement archivé seulement |
| R1 | (un gestionnaire qui échoue rend sa place) | tableau ci-dessus | idem | `LocalAdmissionTest#aHandlerThatFailsGivesItsPlaceBack` |
| R2 | Health under a saturated ceiling | séquence, `health` | idem | [`SchedulerAvailabilityUnderSqliteWaitTest`](../../../morpheus-api/src/test/java/com/morpheus/api/SchedulerAvailabilityUnderSqliteWaitTest.java)`#healthIsAnsweredWhileMoreReadsThanCarriersWaitOnABusyDatabase` ; [`LocalHttpServerBootstrapArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/LocalHttpServerBootstrapArchitectureTest.java)`#localServerKeepsDispatchWhileBootstrapOwnsRuntimeStartup` |
| R2 | Readiness finds no worker in time | séquence, 2e alternative | archive `2026-12-24-hold-the-unmet-admission-search-and-base-requirements` | [`RemoteRequestWaitsForALocalWorkerTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteRequestWaitsForALocalWorkerTest.java)`#anAdmittedRemoteRequestWaitsForAWorkerThenIsServedOrRefusedByName` |
| R3 | A relayed request waits and is served | séquence relayée, 1re alternative | idem | même test |
| R3 | A relayed request finds no worker in time | séquence relayée, 2e alternative | idem, et archive `2026-12-24-relay-the-retry-delay-of-a-local-refusal` | même test |

## Sources

- Décision : [ADR-0159](../../architecture/adr/BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md).
- Page développeur : [`../OPERABILITY.md`](../OPERABILITY.md), section « Une base qui fait attendre ne fait pas taire le
  serveur ».
- Changements archivés : `2026-11-05-admit-local-requests-before-they-meet-the-database`,
  `2026-12-24-hold-the-unmet-admission-search-and-base-requirements`,
  `2026-12-24-relay-the-retry-delay-of-a-local-refusal`.
