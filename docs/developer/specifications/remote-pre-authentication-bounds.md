# Bornes avant authentification du serveur remote (`remote-pre-authentication-bounds`)

Spec de référence : [`openspec/changes/close-a-remote-connection-that-stalls-before-authentication/specs/remote-pre-authentication-bounds/spec.md`](../../../openspec/changes/close-a-remote-connection-that-stalls-before-authentication/specs/remote-pre-authentication-bounds/spec.md)
(changement non archivé) · décision : [ADR-0170](../../architecture/adr/SEC-0170-the-remote-server-bounds-a-connection-before-and-after-its-request.md), proposée.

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

### À quelle étape une connexion reçoit-elle une échéance ?

Séquence UML, état cible.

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
| R1 | A partial TLS handshake | séquence, 2e alternative | tâches 2.1, 3.1 | [`MorpheusRemotePreAuthenticationBoundsIntegrationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/MorpheusRemotePreAuthenticationBoundsIntegrationTest.java)`#aPartialTlsHandshakeIsClosedWithinTheBound` et `#aConnectionThatSendsNothingIsClosedWithinTheBound` |
| R1 | Partial request headers over an established TLS session | idem | idem | même classe : `#partialHeadersAreClosedWithinTheBound` |
| R1 | A client that completes its request in time is served | séquence, 3e alternative | idem | même classe : `#aClientThatCompletesItsRequestInTimeIsServed` |
| R2 | Connections beyond the bound | séquence, 1re alternative | idem | même classe : `#aConnectionBeyondTheBoundIsNotHeldAndTheServerServesAgainOnceTheStalledOnesAreClosed` |
| R1, R2 | Les bornes sont posées avant tout serveur | séquence, `putInPlace` | tâche 3.1 | [`RemoteServerPreAuthenticationBoundsTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/launch/RemoteServerPreAuthenticationBoundsTest.java) ; `RemoteHttpServerBootstrapArchitectureTest#theRemoteLaunchPutsThePreAuthenticationBoundsInPlaceBeforeItStartsAnyServer` |
| R3 | The operator reads the remote server guide | — | tâche 4.1 | relecture de [`SECURITY.md`](../../../SECURITY.md) et du [guide du serveur d'équipe](../../user/TEAM_REMOTE_SERVER.md) ; `UserDocumentationSpeaksOfTheInstalledProductTest` |

## Sources

- ADR-0170, qui remplace ADR-0099 ; [ADR-0099](../../architecture/adr/archive/0099-bounded-response-lifetime-on-the-remote-facade.md)
  reste en vigueur tant que le premier n'est pas accepté.
- Page développeur : [`../REMOTE_SERVER_PLATFORM.md`](../REMOTE_SERVER_PLATFORM.md), section « Bornes avant la requête ».
- Risque A-10 de [`../../architecture/risks/register.md`](../../architecture/risks/register.md).
