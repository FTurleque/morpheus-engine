# Bornes des appels du proxy distant (`remote-proxy-upstream-bounds`)

Spec de référence : [`openspec/specs/remote-proxy-upstream-bounds/spec.md`](../../../openspec/specs/remote-proxy-upstream-bounds/spec.md)
· Relevé du 2026-11-06 sur `8c038add`, complété par le changement `bound-the-wait-for-a-remote-response-slot`.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

La façade distante relaie chaque requête autorisée au serveur local par le saut loopback. Cette capacité dit combien de
temps elle attend ce serveur, combien de mémoire une réponse relayée peut occuper, et ce qu'un client apprend quand une
borne est atteinte.

- **Acteurs** : client distant d'une route READ, WRITE ou ADMIN relayée ; répartiteur placé devant la façade ;
  opérateur qui lit le journal d'accès et les compteurs de `server/status`.
- **Inclus** : l'échéance amont de chaque appel relayé, le budget de réponses du proxy (taille et créneaux), l'attente
  d'un créneau par une écriture, les refus nommés de ces bornes.
- **Exclus** : le serveur local, qui ne relaie rien ; la sauvegarde distante, que la façade exécute elle-même
  (ADR-0159) ; les délais d'écriture d'une réponse, régis par `TimedBoundedResponseWriter`.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Every upstream call SHALL have a read timeout | 60 s pour une route READ, 300 s pour une route WRITE ou ADMIN | `[EXIGENCE]` |
| R2 | Every proxied response SHALL be read within the memory budget | toute réponse prend un créneau et respecte la taille ; une écriture prend le sien après la réponse amont et l'attend au plus jusqu'à l'échéance de son appel | `[EXIGENCE]` |
| R3 | A timed-out write SHALL be answered as an unknown outcome | `504 UPSTREAM_WRITE_TIMEOUT`, relire avant de rejouer | `[EXIGENCE]` |
| R4 | Une écriture sans créneau de réponse à son échéance reçoit un refus de résultat inconnu | `504 RESPONSE_BUDGET_WRITE_TIMEOUT`, réponse amont fermée, aucun créneau rendu | `[EXIGENCE]` (archive `2026-11-06-bound-the-wait-for-a-remote-response-slot`) |
| R5 | L'adaptateur HTTP n'attend aucun sémaphore sans délai | aucun `Semaphore.acquire` ni `acquireUninterruptibly` dans `com.morpheus.api..` | `[EXIGENCE]` (archive `2026-11-06-bound-the-wait-for-a-remote-response-slot`) |
| R6 | La réponse à une écriture relayée commence avant l'échéance de son appel | réponse commencée à l'échéance au plus tard, terminée après le délai total d'écriture au plus tard ; borne écrite et calculée | `[EXIGENCE]` (archive `2026-11-06-bound-the-wait-for-a-remote-response-slot`) |

## Comportement détaillé

`MorpheusRemoteProxyTransport.forward`
([source](../../../morpheus-api/src/main/java/com/morpheus/api/remote/MorpheusRemoteProxyTransport.java)) `[EXISTANT VÉRIFIÉ]` :

| Situation | Réponse | Effet sur les créneaux de réponse |
|---|---|---|
| lecture, aucun créneau libre avant l'appel | `429 RESPONSE_BUDGET_EXHAUSTED` | aucun pris |
| lecture sans réponse amont à son échéance (`UpstreamDeadline.READ`) | `504 UPSTREAM_TIMEOUT`, rejouable | créneau rendu |
| écriture sans réponse amont à son échéance (`UpstreamDeadline.WRITE`) | `504 UPSTREAM_WRITE_TIMEOUT`, résultat inconnu | aucun pris |
| écriture répondue, créneau obtenu avant l'échéance comptée depuis l'envoi | réponse amont relayée avec son statut | créneau rendu après l'écriture |
| écriture répondue, aucun créneau avant cette échéance | `504 RESPONSE_BUDGET_WRITE_TIMEOUT`, résultat inconnu ; corps amont fermé ; compté dans `throttledPrivilegedRequests` | aucun pris, aucun rendu |
| réponse amont sans `Content-Length` borné ou au-delà de la taille | `502 UPSTREAM_LENGTH_REQUIRED` / `UPSTREAM_RESPONSE_TOO_LARGE` | créneau rendu |
| interruption pendant l'attente de la réponse amont ou d'un créneau | `503 UPSTREAM_INTERRUPTED` ; la requête a pu être relayée ; corps amont fermé s'il était reçu | celui d'une lecture est rendu ; une écriture n'en a pas pris |

Le nombre de créneaux est `MorpheusRemoteHttpServer.MAX_PROXY_IN_FLIGHT_BYTES / MAX_PROXY_RESPONSE_BYTES`, et le
sémaphore est équitable : l'attente d'une écriture, par `tryAcquire` avec le reste de l'échéance, garde l'ordre
d'arrivée. Un refus suit le chemin de toute `TransportException` : `serve` le rend par `renderFailure`, puis écrit
l'issue au journal d'accès une fois, dans son `finally`, avec le statut et sans le code. Aucun effet persisté.

Borne vue du client d'une écriture : la réponse commence au plus tard à l'échéance `UpstreamDeadline.WRITE` comptée
depuis l'envoi amont, et se termine au plus tard `TimedBoundedResponseWriter.RESPONSE_TOTAL_TIMEOUT` plus tard. Les
deux valeurs sont écrites dans [`../REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md) et dans le guide
utilisateur du serveur d'équipe, et `RemoteWriteResponseBoundDocumentationTest` les recalcule depuis les constantes.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Séquence (écriture) | `sequenceDiagram` (UML) | Que se passe-t-il pour une écriture relayée quand tous les créneaux de réponse sont pris ? | API HTTP locale et distante | R2, R3, R4, R6 | [ci-dessous](#que-se-passe-t-il-pour-une-écriture-relayée-quand-tous-les-créneaux-de-réponse-sont-pris-) |
| Séquence (lecture) | `sequenceDiagram` (UML) | Pourquoi une lecture est-elle refusée avant d'être relayée ? | API HTTP locale et distante | R1, R2 | [ci-dessous](#pourquoi-une-lecture-est-elle-refusée-avant-dêtre-relayée-) |
| Composants | `flowchart` (composants, adaptation UML) | Quelles classes portent les bornes du relais ? | API HTTP locale et distante ; Gates et preuves | R1, R2, R5 | [ci-dessous](#quelles-classes-portent-les-bornes-du-relais-) |
| Classes | `classDiagram` (UML) | Quel type porte l'échéance d'un appel ? | API HTTP locale et distante | R1, R3 | [ci-dessous](#quel-type-porte-léchéance-dun-appel-) |

Non applicables : activité (les décisions sont les alternatives des deux séquences) ; états (un créneau est pris ou rendu dans un seul appel, sans état suivi) ; persistance (aucun effet persisté par ces bornes) ; paquets (tout est dans `com.morpheus.api.remote`) ; cas d'utilisation (le client n'a aucun choix à faire) ; déploiement (mode serveur d'équipe, [arc42 §7.4](../../architecture/arc42/07-vue-deploiement.md#74-mode-serveur-déquipe)) ; contexte (aucun système externe).

### Que se passe-t-il pour une écriture relayée quand tous les créneaux de réponse sont pris ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R2, R3, R4, R6. Les alternatives montrent les trois issues d'une
écriture.

```mermaid
sequenceDiagram
    actor C as Client distant (WRITE ou ADMIN)
    participant S as MorpheusRemoteHttpServer.serve
    participant T as MorpheusRemoteProxyTransport
    participant L as Serveur local (loopback)
    participant R as responseSlots (équitable)
    participant J as RemoteAccessJournal
    S->>J: accepted
    S->>T: forward(échéance de l'appel)
    Note over T: t0 = instant d'envoi
    T->>L: client.send (timeout = échéance)
    alt pas d'en-têtes avant t0 + échéance
        T-->>S: 504 UPSTREAM_WRITE_TIMEOUT (résultat inconnu)
    else en-têtes reçus (commit possible)
        T->>R: tryAcquire(reste jusqu'à t0 + échéance)
        alt créneau obtenu
            T->>C: relais borné (TimedBoundedResponseWriter)
            T->>R: release
        else échéance atteinte sans créneau
            T->>L: fermer le corps amont
            T-->>S: 504 RESPONSE_BUDGET_WRITE_TIMEOUT (résultat inconnu)
        end
    end
    S->>C: refus éventuel (renderFailure)
    S->>J: completed(statut), une fois, dans le finally
```

Exigences : R2 et R6 pour l'attente bornée et la borne vue du client, R3 pour la première alternative, R4 pour la
dernière. La séquence complète de la façade (authentification, autorisation, journal) est dans
[`remote-access-journal.md`](remote-access-journal.md#séquence-de-la-façade-distante).

### Pourquoi une lecture est-elle refusée avant d'être relayée ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    actor C as Client distant (READ)
    participant S as MorpheusRemoteHttpServer.serve
    participant T as MorpheusRemoteProxyTransport
    participant R as responseSlots
    participant L as Serveur local (loopback)
    S->>T: forward(échéance READ)
    T->>R: tryAcquire sans attente
    alt aucun créneau libre
        T-->>S: 429 RESPONSE_BUDGET_EXHAUSTED, rien n'est envoyé
    else créneau obtenu
        T->>L: client.send (timeout = échéance)
        alt pas d'en-têtes à l'échéance
            T-->>S: 504 UPSTREAM_TIMEOUT
        else longueur absente ou au-delà de la borne
            T-->>S: 502 UPSTREAM_LENGTH_REQUIRED ou UPSTREAM_RESPONSE_TOO_LARGE
        else réponse bornée
            T->>C: relais borné (TimedBoundedResponseWriter)
        end
        T->>R: release
    end
    S->>C: refus éventuel (renderFailure)
```

Une lecture peut être refusée tôt parce que la rejouer ne change rien. Une écriture prend son créneau après la réponse amont :
la refuser avant serait sûr, la refuser après sans le dire ferait croire à un échec d'une opération peut-être faite.

### Quelles classes portent les bornes du relais ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R5.

```mermaid
flowchart LR
    subgraph api["API HTTP locale et distante"]
        S["MorpheusRemoteHttpServer.serve"]
        P["MorpheusRemoteRoutePolicy<br/>rôle de la route"]
        U["UpstreamDeadline<br/>READ ou WRITE"]
        T["MorpheusRemoteProxyTransport"]
        X["MorpheusRemoteProxyTargetResolver"]
        R["responseSlots<br/>sémaphore équitable"]
        W["TimedBoundedResponseWriter"]
        L["Serveur local<br/>127.0.0.1"]
    end
    subgraph gates["Gates et preuves"]
        G["RemoteServerArchitectureTest"]
    end
    S --> P
    P -->|"upstreamDeadline"| U
    S --> T
    U --> T
    T --> X
    T --> R
    T -->|"HTTP loopback, capacité interne"| L
    T --> W
    G -.->|"refuse une attente sans délai"| R
```

L'échéance vient de la route autorisée, donc du rôle, jamais de la méthode HTTP. Le transport ne relaie pas l'en-tête
`Authorization` ; il ajoute la capacité interne du serveur local.

### Quel type porte l'échéance d'un appel ?

Type : classDiagram (UML) · Existant vérifié · Exigences R1, R3.

```mermaid
classDiagram
    class MorpheusRemoteProxyTransport {
        forward(...)
        -awaitResponseBudget(...)
    }
    class UpstreamDeadline {
        <<record>>
        Duration timeout
        boolean readOnly
        +UpstreamDeadline READ$
        +UpstreamDeadline WRITE$
        -expired() TransportException
    }
    class TransportException {
        <<exception>>
        int status
        String code
    }
    MorpheusRemoteProxyTransport ..> UpstreamDeadline : reçoit
    MorpheusRemoteProxyTransport ..> TransportException : lève
    UpstreamDeadline ..> TransportException : nomme le refus
```

Le même record porte la durée et le sens du dépassement : une échéance de lecture donne `UPSTREAM_TIMEOUT`, une échéance
d'écriture `UPSTREAM_WRITE_TIMEOUT` avec un résultat inconnu. Un appel ne peut donc pas recevoir la durée d'un rôle et le
message de l'autre.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Un commentaire Javadoc de `MorpheusRemoteRuntimeState` dit encore qu'une mutation n'a pas d'échéance
  amont et peut rester active sans fin. Le code lui donne `UpstreamDeadline.WRITE`, comme R1 le demande : le commentaire est
  périmé.
- `[EXISTANT VÉRIFIÉ]` `morpheus-v1-remote-m26.yaml` déclare la réponse `RelayedWriteOutcomeUnknown`
  (`UPSTREAM_WRITE_TIMEOUT`, `RESPONSE_BUDGET_WRITE_TIMEOUT`) sur chaque opération que la façade relaie à l'échéance
  des écritures, `GET /metrics` compris : c'est une route ADMIN, et l'échéance suit le rôle, pas la méthode. Les
  opérations dont la route est déclarée par un autre document y sont des surcouches distantes, qui ne listent que les
  réponses ajoutées par la façade. `RemoteWriteResponseBoundDocumentationTest` dérive cet ensemble de
  `MorpheusRemoteRoutePolicy` sur toute la table des routes et exige qu'il soit exactement celui du document ; il ne
  compare pas le texte d'un message émis à celui de l'OpenAPI.
- `[DÉCISION]` `GET /metrics` garde l'échéance des écritures : l'échéance suit le rôle de la route, et une lecture
  ADMIN partage le budget des opérations privilégiées. Décidé par le mainteneur le 6 novembre 2026.
- `[EXISTANT VÉRIFIÉ]` Le test du scénario « Le refus est consigné une fois » remplace, sur un serveur démarré, les
  créneaux de réponse de son transport par un budget sans créneau qui répond à une attente bornée comme l'échéance
  atteinte : le serveur construit son transport lui-même et l'échéance des écritures dure plusieurs minutes. Le
  remplacement passe par la réflexion, dans le test seul.
- Question ouverte : nommer, dans le message du refus, le statut que l'amont avait répondu.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | A write that never answers ends | séquence ci-dessus, 1re alternative | — | [`MorpheusRemoteProxyResponseBudgetTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemoteProxyResponseBudgetTest.java)`#aWriteTheUpstreamNeverAnswersEndsAtItsDeadlineAsAnUnknownOutcome` |
| R1 | The privileged ceiling recovers | séquence, 1re alternative | — | même classe : `#asManyStuckWritesAsThePrivilegedCeilingEndAndTheCeilingAdmitsTheNext` |
| R1 | Every role has the deadline of its role | classes | — | `MorpheusRemoteRoutePolicyTest#onEveryRouteOfTheTableEveryRoleHasTheUpstreamDeadlineOfItsRole` |
| R2 | An oversized response to a write is refused | composants | — | `MorpheusRemoteProxyResponseBudgetTest#anOversizedResponseToAWriteIsRefusedByNameAndItsSlotComesBack` |
| R2 | A write waits for a slot that frees in time | séquence, « créneau obtenu » | `bound-the-wait-for-a-remote-response-slot`, tâche 2.2 | même classe : `#aMutationWaitsForTheBudgetRatherThanBeingRefusedAfterItsCommit` |
| R3 | The client is told to read before retrying | séquence, 1re alternative | — | même classe : `#aWriteTheUpstreamNeverAnswersEndsAtItsDeadlineAsAnUnknownOutcome` |
| R4 | Aucun créneau ne se libère avant l'échéance | séquence, dernière alternative | tâches 1.2, 2.1 | même classe : `#aWriteThatGetsNoSlotBeforeItsDeadlineIsRefusedAsAnUnknownOutcome` |
| R4 | Le refus n'est pas celui d'un amont lent | idem | tâche 1.2 | même classe : `#aWriteThatGetsNoSlotBeforeItsDeadlineIsRefusedAsAnUnknownOutcome` et `#aWriteTheUpstreamNeverAnswersEndsAtItsDeadlineAsAnUnknownOutcome` |
| R4 | Le refus est consigné une fois | séquence, `completed` dans le `finally` | tâche 1.3 | [`RemoteAccessJournalHttpTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteAccessJournalHttpTest.java)`#aWriteRefusedForWantOfAResponseSlotIsRecordedOnceAndGivesBackEverySlotItHeld` |
| R4 | Le refus est documenté pour les clients distants | — | tâches 1.3, 3.3 | [`RemoteWriteResponseBoundDocumentationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteWriteResponseBoundDocumentationTest.java)`#theRemoteOpenApiDeclaresTheUnknownOutcomeOnExactlyTheOperationsRelayedOnTheWritesDeadline` sur [`morpheus-v1-remote-m26.yaml`](../reference/openapi/morpheus-v1-remote-m26.yaml) ; `PublicHttpRouteConvergenceTest` |
| R5 | Une attente non bornée réintroduite | composants | tâches 1.1, 2.3 | [`RemoteServerArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m26/RemoteServerArchitectureTest.java)`#noClassOfTheHttpAdapterWaitsOnASemaphoreWithoutADeadline` |
| R6 | La borne écrite suit les constantes | — | tâche 1.4 | [`RemoteWriteResponseBoundDocumentationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteWriteResponseBoundDocumentationTest.java) |

## Sources

- ADR-0159 (travailleurs de base de données de la façade), dont la sauvegarde distante suit le même patron de refus
  nommés.
- Page développeur : [`../REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md), section « Concurrence et timeout
  proxy ».
- Changements archivés : `2026-10-28-bound-every-upstream-call-of-the-remote-proxy`,
  `2026-11-04-bound-every-write-of-the-remote-proxy`, `2026-11-06-bound-the-wait-for-a-remote-response-slot`.
