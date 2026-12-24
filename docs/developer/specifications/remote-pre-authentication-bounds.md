# Bornes avant authentification du serveur remote (`remote-pre-authentication-bounds`)

Spec de référence : [`openspec/specs/remote-pre-authentication-bounds/spec.md`](../../../openspec/specs/remote-pre-authentication-bounds/spec.md)
(archive `2026-12-15-close-a-remote-connection-that-stalls-before-authentication`) · décision :
[ADR-0170](../../architecture/adr/SEC-0170-the-remote-server-bounds-a-connection-before-and-after-its-request.md), acceptée le 2026-12-15.
 · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Ce que le serveur remote dépense pour une connexion avant d'avoir lu sa requête. Un client qui n'a que l'accès réseau
ne peut pas tenir sans limite des descripteurs, des moteurs SSL et des fils d'exécution.

- **Acteurs** : tout client réseau, sans compte ; l'opérateur qui lance `morpheus api --remote`.
- **Inclus** : la durée d'une poignée TLS et d'une section d'en-têtes, le nombre de connexions ouvertes, le refus de
  démarrer sans ces bornes, ce que la documentation en dit.
- **Exclus** : les budgets d'après les en-têtes (corps, réponse, concurrence), décrits par
  [`remote-proxy-upstream-bounds.md`](remote-proxy-upstream-bounds.md) et ADR-0170 ; une limite par adresse, qui
  n'existe pas.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A connection that stalls before its request is read is closed in bounded time | poignée partielle, silence et en-têtes partiels : fermés à `PRE_REQUEST_TIMEOUT` plus la granularité du contrôle | `[EXIGENCE]` |
| R2 | The number of open connections of the remote server is bounded | `jdk.httpserver.maxConnections` : quatre fois la limite de requêtes | `[EXIGENCE]` |
| R3 | The pre-authentication bounds are stated to the operator | `SECURITY.md`, guide du serveur d'équipe, page développeur | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` OpenJDK 21.0.12 sans propriété : une connexion muette est fermée au bout de 30 à 40 s, une
connexion à poignée partielle ou à en-têtes partiels ne l'est pas dans la fenêtre mesurée, et une connexion au-delà
de la limite de requêtes est tenue ouverte. `jdk.httpserver` lit ses propriétés une fois, au premier usage du module.

`[DÉCISION]` (ADR-0170) `RemoteServerPreAuthenticationBounds.putInPlace`, appelé par `MorpheusMain.runRemoteApi` avant le
premier serveur du processus :

| Propriété | Valeur posée |
|---|---|
| `jdk.httpserver.maxConnections` | `MorpheusRemoteHttpServer.maxOpenConnections(limite de requêtes)` |
| `sun.net.httpserver.maxReqTime` | secondes de `MorpheusRemoteHttpServer.PRE_REQUEST_TIMEOUT` |
| `sun.net.httpserver.idleInterval` | idem |
| `sun.net.httpserver.clockTick` | 1000 ms |

Une valeur donnée en `-D` qui est dans l'intervalle de 1 à la valeur du produit est gardée ; une absente est posée ; une
autre est refusée par un `IllegalArgumentException` qui nomme la propriété, et le lancement se termine en erreur
d'usage. Les valeurs sont relues après la pose.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Séquence | `sequenceDiagram` (UML) | À quelle étape une connexion reçoit-elle une échéance ? | CLI et câblage ; API HTTP locale et distante | R1, R2, R3 | [ci-dessous](#à-quelle-étape-une-connexion-reçoit-elle-une-échéance-) |
| Composants | `flowchart` (composants, adaptation UML) | Qui pose les bornes, et qui les applique ? | CLI et câblage ; API HTTP locale et distante ; Gates et preuves | R1, R2 | [ci-dessous](#qui-pose-les-bornes-et-qui-les-applique-) |
| Activité | `flowchart` (activité, adaptation UML) | Comment une borne est-elle posée ou refusée ? | CLI et câblage | R1, R2, R3 | [ci-dessous](#comment-une-borne-est-elle-posée-ou-refusée-) |
| États | `stateDiagram-v2` (UML) | Quels états une connexion traverse-t-elle avant sa requête ? | API HTTP locale et distante | R1, R2 | [ci-dessous](#quels-états-une-connexion-traverse-t-elle-avant-sa-requête-) |

Non applicables : classes (`Limit` est un record privé de deux champs, propriété et maximum) ; persistance (rien n'est écrit) ; paquets (`morpheus-cli` appelle `morpheus-api` dans le sens permis) ; cas d'utilisation (un seul geste de l'opérateur, lancer le serveur) ; déploiement (mode serveur d'équipe, [arc42 §7.4](../../architecture/arc42/07-vue-deploiement.md#74-mode-serveur-déquipe)) ; contexte (aucun système externe).

### À quelle étape une connexion reçoit-elle une échéance ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
sequenceDiagram
    participant C as Client réseau
    participant M as MorpheusMain.runRemoteApi
    participant B as RemoteServerPreAuthenticationBounds
    participant J as jdk.httpserver (HttpsServer)
    participant F as Façade MorpheusRemoteHttpServer
    M->>B: putInPlace(propriétés, limite de requêtes)
    B-->>M: quatre propriétés posées et relues, ou refus nommé
    M->>J: premier serveur du processus (lit les propriétés une fois)
    C->>J: TCP accepté
    alt au-delà de maxConnections
        J--xC: connexion non tenue
    else poignée TLS ou en-têtes incomplets à maxReqTime
        J--xC: connexion fermée
    else en-têtes complets
        J->>F: handle(exchange)
        F-->>C: réponse, sous les budgets d'ADR-0170
    end
```

Exigences : R1 et R2 pour les deux premières alternatives, R3 pour le refus nommé et la documentation.

### Qui pose les bornes, et qui les applique ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph cli["CLI et câblage"]
        M["MorpheusMain.runRemoteApi"]
        O["RemoteApiLaunchOptions.parse"]
        B["RemoteServerPreAuthenticationBounds.putInPlace"]
    end
    subgraph api["API HTTP locale et distante"]
        S["MorpheusRemoteHttpServer<br/>PRE_REQUEST_TIMEOUT, maxOpenConnections"]
    end
    subgraph jdk["JDK"]
        P[("Propriétés du processus")]
        J["jdk.httpserver<br/>HttpsServer"]
    end
    G["RemoteHttpServerBootstrapArchitectureTest"]
    M -->|"1"| O
    M -->|"2"| B
    M -->|"3"| S
    B -->|"lit les valeurs du produit"| S
    B -->|"pose puis relit"| P
    J -->|"lit une fois"| P
    S --> J
    G -.->|"tient l'ordre des appels"| M
```

`morpheus-api` déclare les valeurs, la CLI les pose, le JDK les applique. L'ordre des appels porte la garantie : une propriété
posée après le premier serveur du processus n'aurait aucun effet, sans erreur visible.

### Comment une borne est-elle posée ou refusée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart TD
    A["Pour chacune des quatre propriétés"] --> B{"Valeur absente ou vide ?"}
    B -- oui --> S["Poser la valeur du produit"]
    B -- non --> K["Garder la valeur donnée"]
    S --> R["Relire la propriété"]
    K --> R
    R --> N{"Nombre entre 1 et<br/>la valeur du produit ?"}
    N -- oui --> OK["Borne en place"]
    N -- non --> X["IllegalArgumentException<br/>qui nomme la propriété"]
    X --> U["Erreur d'usage, aucun serveur démarré"]
```

L'opérateur peut resserrer une borne, jamais l'élargir. La relecture traite de la même façon une valeur posée et une valeur
donnée, donc une pose sans effet est refusée elle aussi.

### Quels états une connexion traverse-t-elle avant sa requête ?

Type : stateDiagram-v2 (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
stateDiagram-v2
    state "Poignée TLS" as Poignee
    state "Lecture des en-têtes" as Entetes
    state "Requête remise à la façade" as Remise
    state "Fermée" as Fermee
    [*] --> Fermee: au-delà de maxConnections
    [*] --> Poignee: connexion acceptée
    Poignee --> Entetes: poignée complète
    Poignee --> Fermee: PRE_REQUEST_TIMEOUT atteint
    Entetes --> Remise: ligne vide reçue
    Entetes --> Fermee: PRE_REQUEST_TIMEOUT atteint
    Remise --> [*]
    Fermee --> [*]
```

Les deux premiers états ne connaissent ni identité ni route : c'est pourquoi la borne ne peut pas dépendre d'un rôle. Après la
remise, les budgets de [`remote-proxy-upstream-bounds`](remote-proxy-upstream-bounds.md) prennent le relais.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Les bornes sont celles du processus : un client peut occuper la limite de connexions pendant
  la durée de la borne de temps. Aucune limite par adresse n'existe ; un terminateur TLS ou un proxy est recommandé.
- `[EXISTANT VÉRIFIÉ]` Deux des quatre propriétés sont internes (`sun.net.httpserver.*`) : leur effet n'est vu que par le
  test d'intégration, qui lance un processus fils.
- `[DÉCISION]` Les propriétés sont posées par la CLI, pas par `morpheus-api` : `ApiTechnologyBoundaryArchitectureTest`
  refuse l'environnement du processus dans l'adaptateur HTTP, et la CLI les pose sur l'objet `Properties` qu'elle a déjà
  reçu, sans appel à `System`.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | A partial TLS handshake | séquence, 2e alternative ; états | tâches 2.1, 3.1 | [`MorpheusRemotePreAuthenticationBoundsIntegrationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemotePreAuthenticationBoundsIntegrationTest.java)`#aPartialTlsHandshakeIsClosedWithinTheBound` et `#aConnectionThatSendsNothingIsClosedWithinTheBound` |
| R1 | Partial request headers over an established TLS session | idem | idem | même classe : `#partialHeadersAreClosedWithinTheBound` |
| R1 | A client that completes its request in time is served | séquence, 3e alternative | idem | même classe : `#aClientThatCompletesItsRequestInTimeIsServed` |
| R2 | Connections beyond the bound | séquence, 1re alternative ; états | idem | même classe : `#aConnectionBeyondTheBoundIsNotHeldAndTheServerServesAgainOnceTheStalledOnesAreClosed` |
| R1, R2 | Les bornes sont posées avant tout serveur | composants, activité | tâche 3.1 | [`RemoteServerPreAuthenticationBoundsTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/launch/RemoteServerPreAuthenticationBoundsTest.java) ; `RemoteHttpServerBootstrapArchitectureTest#theRemoteLaunchPutsThePreAuthenticationBoundsInPlaceBeforeItStartsAnyServer` |
| R3 | The operator reads the remote server guide | — | tâche 4.1 | relecture de [`SECURITY.md`](../../../SECURITY.md) et du [guide du serveur d'équipe](../../user/TEAM_REMOTE_SERVER.md) ; `UserDocumentationSpeaksOfTheInstalledProductTest` |

## Sources

- ADR-0170, accepté, qui remplace [ADR-0099](../../project/history/adr/0099-bounded-response-lifetime-on-the-remote-facade.md),
  archivé.
- Page développeur : [`../REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md), section « Bornes avant la requête ».
- Risque A-10 de [`../../architecture/risks/register.md`](../../architecture/risks/register.md).
