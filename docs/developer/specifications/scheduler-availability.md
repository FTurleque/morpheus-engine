# Disponibilité de l'ordonnanceur pendant une attente SQLite (`scheduler-availability`)

Spec de référence : [`openspec/specs/scheduler-availability/spec.md`](../../../openspec/specs/scheduler-availability/spec.md)
· Relevé du 2026-12-24 sur `9edf499a`.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Les serveurs HTTP traitent chaque requête sur un fil virtuel. Le pilote SQLite attend une base occupée dans du code natif, où
un fil virtuel garde le fil porteur qui l'exécute. Sans précaution, quelques lectures en attente suffisent à prendre tous les
porteurs et à taire le serveur entier. Cette capacité dit ce qui doit rester servi pendant ce temps, et pourquoi un moniteur
sur un chemin de base doit se justifier.

- **Acteurs** : sonde de supervision ; client d'une route qui n'a pas besoin de la base ; contributeur qui modifie le store
  SQLite.
- **Inclus** : la réponse d'une route sans base pendant une attente SQLite, sur les deux serveurs ; la mesure qui fonde le
  remède ; les moniteurs de `morpheus-store-sqlite`.
- **Exclus** : l'attente d'une place et son refus ([`local-admission-control`](local-admission-control.md),
  [`database-worker-admission`](database-worker-admission.md)) ; le délai d'attente de SQLite lui-même
  ([`sqlite-connection-policy`](sqlite-connection-policy.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A waiting database SHALL NOT stop the server from answering what does not need it | une route sans base répond dans une borne, sur les deux serveurs | `[EXIGENCE]` |
| R2 | The remedy SHALL be chosen from a measurement and recorded | mesure avant et après, consignée dans la décision | `[EXIGENCE]`, tenue en partie `[ÉCART]` |
| R3 | A monitor on a database path SHALL say what it protects | chaque `synchronized` du store est nommé avec sa raison | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Une requête qui peut toucher la base se partage entre deux fils :

| Fil | Ce qu'il fait pendant l'attente SQLite | Ce qu'il coûte |
|---|---|---|
| fil virtuel de la requête | il se gare sur le résultat du travailleur (`CompletableFuture.get`) | rien : son porteur est libre |
| travailleur, fil de plateforme | il attend dans le code natif du pilote, au plus `SqliteDatabaseSecurity.DEFAULT_BUSY_TIMEOUT_MILLIS` par énoncé | un fil du système, en nombre borné |

`[EXISTANT VÉRIFIÉ]` Sur le serveur local, tout contexte passe par les travailleurs sauf `health`, `metrics` et `version`. Sur la
façade distante, la requête relayée attend sur le réseau, où un fil virtuel se gare ; seule la sauvegarde touche SQLite dans la
façade, et elle passe par les travailleurs de celle-ci.

`[EXISTANT VÉRIFIÉ]` Un store est confiné au fil de son opération. Un moniteur dans `com.morpheus.store.sqlite.adapter` ne
protégerait donc rien, et le paquet n'en prend aucun. Le paquet `runtime` ne prend que ceux de la table `RUNTIME_MONITORS` du
test d'architecture, une raison par site : `SqliteDatabaseLease#MONITOR`, `SqliteServerMaintenance.ServerLease#close()` et
`SqliteTransactionRunner#QUARANTINED`.

`[EXISTANT VÉRIFIÉ]` La base n'est pas la seule attente possible. Sur la façade distante, le fil virtuel d'une requête relit le
fichier d'identités et écrit le journal d'accès lui-même. Une seule requête à la fois le fait ; les autres l'attendent sur un
`ReentrantLock` (`MorpheusRemoteIdentitySnapshotCache`, `RotatingOperationalLogFile`), où un fil virtuel rend son porteur. Un
moniteur l'y laisserait monté : avec Java 21, autant d'attentes que de processeurs suffiraient à taire le serveur le temps d'une
écriture lente.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | `flowchart` (composants, adaptation UML) | Quels fils une attente SQLite occupe-t-elle ? | API HTTP locale et distante ; Persistance | R1 | [ci-dessous](#quels-fils-une-attente-sqlite-occupe-t-elle-) |
| Séquence | `sequenceDiagram` (UML) | Pourquoi une sonde répond-elle pendant qu'un écrivain tient la base ? | API HTTP locale et distante ; Persistance | R1 | [ci-dessous](#pourquoi-une-sonde-répond-elle-pendant-quun-écrivain-tient-la-base-) |
| États | `stateDiagram-v2` (UML) | Dans quels états passe le fil d'une requête ? | API HTTP locale et distante | R1 | [ci-dessous](#dans-quels-états-passe-le-fil-dune-requête-) |
| Activité | `flowchart` (activité, adaptation UML) | Que juge la règle sur les moniteurs du store ? | Gates et preuves ; Persistance | R3 | [ci-dessous](#que-juge-la-règle-sur-les-moniteurs-du-store-) |

Non applicables : classes (le mécanisme est celui de [`database-worker-admission`](database-worker-admission.md#comment-un-travail-sqlite-est-il-nommé-)) ; persistance au sens d'un schéma (aucune table n'est propre à cette capacité) ; paquets (la frontière `adapter` et `runtime` est décrite par [`sqlite-store-packages`](sqlite-store-packages.md)) ; cas d'utilisation (la sonde n'a qu'une question) ; déploiement et contexte (un seul processus et un seul fichier de base).

### Quels fils une attente SQLite occupe-t-elle ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart LR
    subgraph jvm["Processus MORPHEUS"]
        subgraph car["Fils porteurs, un par processeur"]
            V1["Fil virtuel<br/>requête health"]
            V2["Fil virtuel<br/>requête relayée"]
            V3["Fil virtuel garé<br/>lecture en attente"]
        end
        subgraph pool["DatabaseCallWorkers"]
            W1["Travailleur<br/>fil de plateforme"]
        end
        subgraph store["Persistance"]
            C1["SqliteConnectionScope<br/>pilote natif"]
        end
    end
    DB[("Base SQLite")]
    X["Écrivain qui tient la base"]
    V1 -->|"répond sans la base"| OK(["200"])
    V2 -->|"attend le réseau"| OK2(["réponse amont"])
    V3 -.->|"attend le résultat"| W1
    W1 --> C1
    C1 -->|"attente native"| DB
    X -->|"verrou"| DB
```

L'attente native reste sur un fil de plateforme, qui n'est pas un porteur. Un fil virtuel garé ne tient aucun porteur : le
nombre de lectures en attente ne réduit donc plus le nombre de requêtes que le serveur peut traiter.

### Pourquoi une sonde répond-elle pendant qu'un écrivain tient la base ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R1.

```mermaid
sequenceDiagram
    participant X as Écrivain
    participant DB as Base SQLite
    actor C as Clients en lecture
    actor S as Sonde
    participant L as Serveur local
    participant W as Travailleurs
    X->>DB: verrou exclusif
    C->>L: plus de lectures que de processeurs
    L->>W: une lecture par travailleur, les autres attendent
    W->>DB: lecture
    Note over W,DB: attente native, au plus le délai de base occupée
    S->>L: GET /api/v1/health
    L-->>S: 200, sans travailleur ni base
    alt l'écrivain libère la base à temps
        X->>DB: fin de la transaction
        DB-->>W: données
        W-->>C: 200
    else délai de base occupée dépassé
        DB-->>W: base occupée
        W-->>C: refus nommé
    else aucune place avant ADMISSION_WAIT
        L-->>C: 429 LOCAL_SERVER_BUSY
    end
```

La façade distante a la même propriété pour `server/status` pendant que des sauvegardes attendent. Chaque attente d'une lecture
est bornée, d'abord par l'admission, puis par le délai de base occupée de chaque énoncé.

### Dans quels états passe le fil d'une requête ?

Type : stateDiagram-v2 (UML) · Existant vérifié · Exigence R1.

```mermaid
stateDiagram-v2
    state "Monté sur un porteur" as Monte
    state "Garé, en attente d'une place" as Place
    state "Garé, en attente du résultat" as Resultat
    [*] --> Monte: requête reçue
    Monte --> [*]: route sans base, réponse écrite
    Monte --> Place: toutes les places prises
    Monte --> Resultat: travail remis à un travailleur
    Place --> Resultat: place obtenue
    Place --> Monte: ADMISSION_WAIT dépassé, refus à écrire
    Resultat --> Monte: travailleur revenu
```

L'état absent est celui que la capacité interdit : un fil virtuel monté qui attend SQLite dans du code natif. Il garderait son
porteur jusqu'à la fin de l'attente.

### Que juge la règle sur les moniteurs du store ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R3.

```mermaid
flowchart TD
    A["Classes et sources de<br/>com.morpheus.store.sqlite"] --> B{"Moniteur pris ?<br/>méthode, bloc ou collection synchronisée"}
    B -- non --> D{"Un site nommé<br/>ne prend plus son moniteur ?"}
    B -- oui --> P{"Quel paquet ?"}
    P -- adapter --> X1["Échec : un store confiné à son fil<br/>n'a rien à protéger"]
    P -- runtime --> N{"Site nommé avec sa raison<br/>dans RUNTIME_MONITORS ?"}
    N -- non --> X2["Échec : site nommé"]
    N -- oui --> D
    D -- oui --> X3["Échec : entrée périmée"]
    D -- non --> OK["Conforme"]
```

Le modificateur `synchronized` se lit dans le bytecode ; un bloc ne s'y lit pas avec ArchUnit, et la règle le cherche dans le
texte des sources. La table est exacte dans les deux sens.

## Écarts et questions ouvertes

- `[ÉCART]` R2 demande que la décision porte, par plateforme, le nombre de processeurs, les porteurs tenus et la latence avant et
  après. ADR-0159 ne les porte pas. La mesure est dans les tâches du changement archivé, sur Windows seulement ;
  `OPERABILITY.md` en donne la latence avant. Le nombre de porteurs tenus n'a pas été mesuré.
- `[ÉCART]` « Health answers while a writer holds the database » suppose un écrivain qui tient la base plus longtemps que le
  délai de base occupée. Le test la tient moins longtemps que ce délai : la branche « base occupée » n'est pas exercée ici.
- `[EXISTANT VÉRIFIÉ]` « The reads end » : le test attend la fin de toutes les lectures, donc aucune ne reste en attente, mais il
  affiche leurs statuts sans les vérifier. Preuve partielle pour « refused with a named refusal ».
- `[QUESTION]` La borne de réponse d'une sonde n'est écrite que dans les tests (`HEALTH_BOUND`, `STATUS_BOUND`) ; la spec parle
  d'une « stated bound » sans la donner.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Health answers while a writer holds the database | composants, séquence, états | archive `2026-11-05-keep-the-scheduler-free-while-sqlite-waits` | [`SchedulerAvailabilityUnderSqliteWaitTest`](../../../morpheus-api/src/test/java/com/morpheus/api/SchedulerAvailabilityUnderSqliteWaitTest.java)`#healthIsAnsweredWhileMoreReadsThanCarriersWaitOnABusyDatabase` ; façade : [`RemoteSchedulerAvailabilityUnderSqliteWaitTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteSchedulerAvailabilityUnderSqliteWaitTest.java)`#statusIsAnsweredWhileMoreBackupsThanCarriersWaitOnABusyDatabase` |
| R1 | The reads end | séquence, alternatives | idem | mêmes tests, **preuve partielle** : fin attendue, statuts non vérifiés |
| hors spec | une attente sur un fichier lent ne tient aucun porteur | — | — | [`MorpheusRemoteIdentitySnapshotCacheTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteIdentitySnapshotCacheTest.java)`#requestsWaitingForASlowReloadLeaveTheCarriersToTheOthers` ; Linux seulement : [`RotatingOperationalLogFileTest`](../../../morpheus-application/src/test/java/com/morpheus/application/operability/RotatingOperationalLogFileTest.java)`#writersWaitingForASlowFileLeaveTheCarriersToTheOthers` |
| R2 | The measurement exists | — | idem | **preuve manquante** dans [ADR-0159](../../architecture/adr/BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md) ; relecture du changement archivé |
| R3 | A monitor without a reason is refused | activité | idem | [`SqliteStoreAdapterHoldsNoMonitorArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SqliteStoreAdapterHoldsNoMonitorArchitectureTest.java)`#noMethodOfTheStoreAdapterIsSynchronized`, `#noSourceOfTheStoreAdapterTakesAMonitor`, `#theSynchronizedMethodsOfTheStoreRuntimeAreExactlyTheNamedOnes`, `#theStoreRuntimeSourcesTakeExactlyTheNamedMonitors` |

## Sources

- Décision : [ADR-0159](../../architecture/adr/BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md).
- Page développeur : [`../OPERABILITY.md`](../OPERABILITY.md), section « Une base qui fait attendre ne fait pas taire le
  serveur ».
- Changement archivé : `2026-11-05-keep-the-scheduler-free-while-sqlite-waits`.
