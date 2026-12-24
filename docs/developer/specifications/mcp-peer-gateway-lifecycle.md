# Cycle de vie d'un client de pair MCP (`mcp-peer-gateway-lifecycle`)

Spec de référence : [`openspec/specs/mcp-peer-gateway-lifecycle/spec.md`](../../../openspec/specs/mcp-peer-gateway-lifecycle/spec.md)
· Relevé du 2026-11-06 sur `8c038add`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Comment une passerelle MORPHEUS ouvre un pair MCP externe (MINOS, NEXUS), l'interroge et le ferme, et ce qui empêche
ce cycle de vie d'exister en deux copies.

- **Acteurs** : `MinosMcpCodeGateway` (`morpheus-integration-minos`), `NexusMcpContextGateway`
  (`morpheus-integration-nexus`), mainteneur et CI.
- **Inclus** : démarrage du client borné, échéance d'opération, vérification des outils requis, appel d'un outil,
  fermeture, suppression de la copie vérifiée du JAR, comptage de ce qui échoue sans faire échouer l'opération.
- **Exclus** : réglages des pairs et lanceur (voir [commande de lancement d'un pair MCP](mcp-peer-launch-command.md)),
  opérations des pairs et lecture de leurs charges, runtimes et fournisseurs des intégrations, environnement transmis
  au pair (`.claude/rules/security.md`, « Processus MCP externes »).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Le cycle de vie d'un client de pair MCP existe une fois | une seule implémentation, dans `morpheus-mcp-transport`, paramétrée par le pair | `[EXIGENCE]` |
| R2 | Le socle du cycle de vie ne connaît aucun type MORPHEUS | nom, outils, borne, fabrique d'exception et observateurs remis par la passerelle | `[EXIGENCE]` |
| R3 | Le comportement observable des deux passerelles est conservé | mêmes messages, types d'exception, familles comptées, échéances et commandes | `[EXIGENCE]` |
| R4 | Une passerelle ne refait pas le cycle de vie | règle d'architecture qui nomme la classe fautive | `[EXIGENCE]` |
| R5 | Les sessions simultanées d'un même pair sont bornées par processus | `McpPeerAdmission`, 2 places par pair, refus immédiat nommé avant toute copie ou tout lancement, observation `UNAVAILABLE` | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` `McpPeerSession` (`morpheus-mcp-transport/src/main/java/com/morpheus/transport/mcp/`) :

- **Ouverture** (`open(Peer, Launch, Observers, Permit)`) : construit `BoundedStdioClientTransport` sur le `McpPeerLaunch` de
  la passerelle, avec la borne de réponse du pair et l'observateur des processus ; arme `PeerOperationDeadline` avec
  une interruption qui ferme le client et compte son propre échec ; appelle `initialize` puis `tools/list`. Un échec
  ferme le client, supprime la copie (leurs échecs attachés à l'échec primaire par `addSuppressed`) et lève
  `<PAIR> MCP operation exceeded its <n> ms deadline` si l'échéance a expiré, sinon
  `cannot start or initialize <PAIR> MCP server`. Un outil requis absent lève
  `<PAIR> MCP server is incompatible; required tools missing: [<outils triés>]`, après le même nettoyage.
- **Admission** (`McpPeerAdmission`, `morpheus-mcp-transport`) : un sémaphore à `tryAcquire`, sans attente, qui compte les
  sessions ouvertes d'un pair ; `McpPeerAdmission.SESSIONS_PER_PEER` (2) en est la valeur. `admit(peer)` rend une place
  (`Permit`) ou lève, dans le type d'exception du pair, `<PAIR> MCP peer is saturated: <n> sessions are already open`.
  Chaque runtime d'intégration (`MinosIntegrationRuntime`, `NexusIntegrationRuntime`) crée l'admission de son pair une
  fois par processus et la remet à ses passerelles : les deux pairs ont des bornes séparées. La passerelle prend sa place
  **avant** de préparer le lancement, donc avant la copie vérifiée du JAR ; la session reçoit la place, la rend une fois à
  sa fermeture, quand un `Error` la termine à un appel, et quand son ouverture échoue quelle qu'en soit la raison ; une
  passerelle qui n'arrive pas à construire son lancement la rend aussi. Le refus est converti par le fournisseur ou le
  résolveur en observation `UNAVAILABLE` qui porte ce message, comme toute défaillance d'un pair ; aucune route, aucun
  rôle ni aucun outil ne change.
- **Appel** (`call(outil, arguments)`) : un échec du SDK devient l'échéance si elle a expiré, sinon
  `<PAIR> MCP call failed: <outil>` ; la réponse doit tenir un seul `TextContent`
  (`<PAIR> MCP response must contain exactly one TextContent item`), ne pas dépasser la borne en caractères ni en
  octets UTF-8 (`<PAIR> MCP response exceeds <borne> bytes: <outil>`), ne pas être marquée en erreur
  (`<PAIR> tool failed: <outil>: <contenu>`) ni vide (`<PAIR> tool returned an empty payload: <outil>`).
- **Fermeture** (`close()`) : désarme l'échéance, ferme le client (un échec compté sur l'observateur des fermetures),
  puis supprime la copie (un résidu compté sur l'observateur des copies, sans échec).
- **Exceptions** : toutes sont construites par `Peer.failure`, la fabrique de la passerelle
  (`MinosIntegrationException::new`, `NexusIntegrationException::new`) ; la session n'en définit aucune.

`[EXISTANT VÉRIFIÉ]` Chaque passerelle garde : ses constantes d'outils, `REQUESTS_PER_OPERATION`, les bornes de ses
charges, son `JsonMapper`, ses constructeurs, ses opérations et records de charge, `launch` (copie vérifiée par
`ExternalJarIntegrity.stageVerifiedCopy`, forme `-cp` ou `-jar`, propriété du répertoire de travail), sa constante
`PEER` et `observers(recorder)`, qui construit les trois observateurs sur `OperationalRecorder.suppressing` pour
`MCP_PEER_SHUTDOWN`, `STAGED_ARTIFACT_CLEANUP` et `MCP_PEER_PROCESS_TREE` (ce dernier par `processTreeFailures`).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles classes portent le cycle de vie, et quelles dépendances chacune garde-t-elle ? | Serveur MCP (`morpheus-mcp-transport`), Intégrations MINOS et NEXUS, Socle applicatif | R1, R2, R5 | [ci-dessous](#quelles-classes-portent-le-cycle-de-vie-et-quelles-dépendances-chacune-garde-t-elle-) |
| Séquence | sequenceDiagram (UML) | Comment une opération traverse-t-elle la session, et qui compte quoi ? | Serveur MCP (`morpheus-mcp-transport`), Intégrations MINOS et NEXUS | R1, R2, R3, R5 | [ci-dessous](#comment-une-opération-traverse-t-elle-la-session-et-qui-compte-quoi-) |
| États | stateDiagram-v2 (UML) | Par quels états passe une session, et comment se termine-t-elle ? | Serveur MCP (`morpheus-mcp-transport`) | R1, R3, R5 | [ci-dessous](#par-quels-états-passe-une-session-et-comment-se-termine-t-elle-) |
| Classes | classDiagram (UML) | Que remet la passerelle au socle, et quel type porte chaque règle ? | Serveur MCP (`morpheus-mcp-transport`) | R1, R2, R5 | [ci-dessous](#que-remet-la-passerelle-au-socle-et-quel-type-porte-chaque-règle-) |

Non applicables : activité (R4 est une règle d'architecture sans étape, lue dans la traçabilité) ; persistance (seule une copie
temporaire du JAR est écrite) ; paquets (la vue de composants montre la frontière du transport) ; cas d'utilisation, déploiement et contexte (portés par les
pages des intégrations, aucun acteur ni nœud nouveau).

### Quelles classes portent le cycle de vie, et quelles dépendances chacune garde-t-elle ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2, R5.

```mermaid
flowchart LR
    MG["MinosMcpCodeGateway<br/>lancement préparé, opérations"] --> S["McpPeerSession<br/>(com.morpheus.transport.mcp)"]
    NG["NexusMcpContextGateway<br/>lancement préparé, opérations"] --> S
    S --> T["BoundedStdioClientTransport<br/>PeerOperationDeadline"]
    MG --> AD["McpPeerAdmission<br/>places par pair"]
    NG --> AD
    MG --> A["OperationalRecorder<br/>ExternalJarIntegrity"]
    NG --> A
```

La session ne dépend que du transport et du SDK MCP ; seules les passerelles voient l'application.

### Comment une opération traverse-t-elle la session, et qui compte quoi ?

Type : séquence UML · Existant vérifié · Exigences R1, R2, R3, R5.

```mermaid
sequenceDiagram
    participant G as Passerelle
    participant A as McpPeerAdmission
    participant S as McpPeerSession
    participant D as PeerOperationDeadline
    participant P as Pair MCP
    G->>A: admit(PEER)
    alt toutes les places prises
        A-->>G: exception de la passerelle (pair saturé), rien copié ni lancé
    end
    G->>G: launch : copie vérifiée, arguments du pair
    G->>S: open(PEER, lancement, observers(recorder), place)
    S->>D: arm(échéance, interruption comptée)
    S->>P: initialize, tools/list
    alt outil requis absent ou échec
        S->>S: fermer le client, supprimer la copie
        S-->>G: exception de la passerelle
    else ouvert
        S-->>G: session
    end
    G->>S: call(outil, arguments)
    S->>P: tools/call
    S-->>G: texte de la charge, ou exception de la passerelle
    G->>S: close()
    S->>D: close()
    S->>P: closeGracefully (échec compté mcp-peer-shutdown)
    S->>S: supprimer la copie (résidu compté staged-artifact-cleanup)
    S->>A: rendre la place
```

### Par quels états passe une session, et comment se termine-t-elle ?

Type : états UML · Existant vérifié (`McpPeerSession`, `McpPeerAdmission.Permit`, `PeerOperationDeadline`) · Exigences
R1, R3, R5.

```mermaid
stateDiagram-v2
    state "Refusée" as Refusee
    state "Place prise" as Place
    state "Client démarré" as Client
    state "Échéance armée" as Armee
    state "Ouverte" as Ouverte
    state "Échéance expirée" as Expiree
    state "Fermée" as Fermee
    [*] --> Place : admit, place libre
    [*] --> Refusee : admit, pair saturé
    Refusee --> [*] : rien copié ni lancé
    Place --> Client : client borné construit
    Client --> Armee : arm
    Armee --> Ouverte : initialize et outils requis présents
    Ouverte --> Ouverte : call, réponse ou exception de la passerelle
    Ouverte --> Expiree : échéance passée, client interrompu
    Ouverte --> Fermee : close, ou Error pendant un appel
    Expiree --> Fermee : close
    Place --> Fermee : lancement ou démarrage refusé
    Client --> Fermee : échéance impossible à armer
    Armee --> Fermee : échec, outil manquant ou échéance
    Fermee --> [*] : copie supprimée, place rendue
```

Ces états sont ceux d'une opération, pas d'un champ : la session ne garde que le drapeau `closed`. Une exception
ordinaire d'un appel laisse la session ouverte ; un `Error` la ferme aussitôt. Tout chemin vers `Fermée` rend la place
une seule fois. Une copie qui ne peut être supprimée reste sur le disque et est comptée.

### Que remet la passerelle au socle, et quel type porte chaque règle ?

Type : classes UML · Existant vérifié (`com.morpheus.transport.mcp`) · Exigences R1, R2, R5.

```mermaid
classDiagram
    class McpPeerSession {
        +open(Peer, Launch, Observers, Permit)$ McpPeerSession
        +call(String, Map) String
        +close()
    }
    class Peer {
        <<record>>
        String name
        Set~String~ requiredTools
        int maxResponseBytes
        BiFunction failure
    }
    class Launch {
        <<record>>
        Duration requestTimeout
        Duration operationDeadline
        Optional~Path~ stagedJar
    }
    class Observers {
        <<record>>
        Consumer~Throwable~ shutdownFailures
        Consumer~Throwable~ stagedCopyResidues
        Consumer~Throwable~ processTreeFailures
    }
    class McpPeerLaunch {
        <<record>>
        String command
        List~String~ arguments
        Map explicitEnvironment
    }
    class McpPeerAdmission {
        +int SESSIONS_PER_PEER$
        +admit(Peer) Permit
        +openSessions() int
    }
    class Permit {
        +close()
    }
    class PeerOperationDeadline {
        +arm(Duration, Runnable)$ PeerOperationDeadline
        +expired() boolean
        +close()
    }
    McpPeerSession --> Peer
    McpPeerSession --> Observers
    McpPeerSession --> PeerOperationDeadline
    McpPeerSession --> Permit
    McpPeerSession ..> Launch
    Launch --> McpPeerLaunch
    McpPeerAdmission ..> Peer
    McpPeerAdmission ..> Permit
```

`Peer`, `Launch` et `Observers` sont des records imbriqués de `McpPeerSession` : aucun ne nomme un type d'un autre
paquet MORPHEUS. `Peer.failure` construit toute exception levée, et `Permit.close` ne rend la place qu'une fois.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` La préparation de la copie vérifiée (une dizaine de lignes) reste écrite dans chaque
  passerelle : elle appelle `ExternalJarIntegrity`, un type de l'application que le transport ne peut pas voir, et son
  invariant `Path launchJar = staged.orElseThrow();` est épinglé par passerelle
  (`UnreachableSecurityBranchArchitectureTest#anMcpPeerIsLaunchedFromItsVerifiedCopyOrNotAtAll`).
- `[EXISTANT VÉRIFIÉ]` Une commande nulle ou blanche remise à un constructeur de paquet d'une passerelle est refusée
  par `McpPeerLaunch`, `IllegalArgumentException` « command must not be null or blank », avant tout processus. Le
  constructeur public ne reçoit jamais de commande nulle : elle vient de `PeerLaunchSettings`.
- `[EXISTANT VÉRIFIÉ]` Un `Error` qui traverse l'ouverture laisse le client fermé, l'échéance désarmée et la copie
  vérifiée supprimée, puis se propage tel quel ; un `Error` qui traverse un appel termine la session sur-le-champ, et
  la fermeture qui suit ne fait rien.
- `[DÉCISION]` Un `Error` pendant un appel ferme la session sur-le-champ plutôt que d'attendre le `close()` de
  l'appelant : après un `Error`, l'état du client et du processus du pair n'est plus fiable, et le pair ne doit pas
  survivre à un appelant qui ne fermerait pas la session. Décidé par le mainteneur le 6 novembre 2026.
- `[EXISTANT VÉRIFIÉ]` L'interdit de `Throwable.addSuppressed` ne vise que les classes qui décrivent un lancement de
  pair : `javac` compile chaque try-with-resources en un appel de `addSuppressed`, et les runtimes et fournisseurs des
  intégrations ferment leur passerelle ainsi.
- `[QUESTION]` Un module dédié aux clients de pairs, qui verrait `morpheus-application`, plutôt que la session dans le
  transport : écarté par la conception du changement pour son coût (entrée de réacteur, de règles et de population de
  couverture pour une classe).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Les deux passerelles ouvrent leur pair par le même socle | D1, D3, diagramme des classes | archive `2026-11-10-share-one-lifecycle-between-the-two-mcp-gateways` 2.1, 2.2 | `McpPeerGatewayLifecycleArchitectureTest#everyClassThatDescribesAPeerLaunchOpensItThroughTheSession` ; `McpPeerSessionTest#aSessionCallsAToolAndDeletesItsVerifiedCopyWhenItCloses` ; `MinosMcpTransportIntegrationTest`, `NexusMcpTransportIntegrationTest` |
| R1 | Un pair auquel il manque un outil requis | D1, séquence | 1.3, 2.1 | `McpPeerSessionTest#aPeerWithoutARequiredToolIsRefusedInThePeersTypeAndItsCopyIsDeleted` |
| R1 | Un `Error` qui traverse l'ouverture ou un appel | D1, séquence, états | 2.7 | `McpPeerSessionTest#anErrorThatCrossesTheOpeningClosesThePeerAndDeletesItsCopy` ; `McpPeerSessionTest#anErrorThatCrossesACallEndsTheSessionAtOnceAndItsCloseIsThenANoOp` |
| R1 | Une réponse au-delà de la borne | D1, séquence | 2.1 | `McpPeerSessionTest#anAnswerPastTheBoundIsRefusedInCharactersOrInUtf8Bytes` |
| R1 | Une réponse sans contenu texte unique | D1, séquence | 1.3, 2.1 | `McpPeerSessionTest#anErrorResultAnEmptyPayloadAndMoreThanOneContentAreRefusedWithTheirMessage` (deux contenus) |
| R1 | Une passerelle à qui l'on remet une commande nulle | D3 | 2.2 | `MinosMcpTransportIntegrationTest#aGatewayGivenNoCommandIsRefusedByNameBeforeAnyProcessStarts` et son jumeau NEXUS ; `BoundedStdioClientTransportTest#aPeerLaunchNeedsACommandAndCopiesWhatItIsGiven` |
| R2 | Un abandon qui échoue est compté par la passerelle qui l'a remis | D2 | 2.1, 2.3 | `McpPeerSessionTest#anAbortThatFailsIsToldToItsObserverAndStillFails` ; `MinosSuppressedFailureTraceTest#anAbortThatFailsIsCountedAndStillFailsForTheDeadlineThatAskedForIt` et son jumeau NEXUS ; `AdapterCompositionRootArchitectureTest#theMcpTransportDependsOnNoOtherMorpheusPackage` |
| R2 | Une copie vérifiée qui ne peut être supprimée | D2 | 2.1, 2.3 | `McpPeerSessionTest#aCopyThatCannotBeDeletedIsToldToItsObserverAndOneThatCanIsNot` ; `MinosSuppressedFailureTraceTest#aVerifiedCopyThatCannotBeDeletedIsCountedAndOneThatCanIsNot` et son jumeau NEXUS |
| R3 | Une opération qui dépasse son échéance | D2, D4 | 2.2 | `McpPeerSessionTest#anOperationPastItsDeadlineEndsWithTheDeadlineInThePeersType` ; `MinosMcpOperationDeadlineTest`, `NexusMcpOperationDeadlineTest` |
| R3 | Un outil qui rend une erreur ou une charge vide | D2, D4 | 1.3, 2.2 | `McpPeerSessionTest#anErrorResultAnEmptyPayloadAndMoreThanOneContentAreRefusedWithTheirMessage` |
| R4 | Une passerelle qui reconstruit son client | D5 | 1.2, 2.5 | `McpPeerGatewayLifecycleArchitectureTest#noIntegrationBuildsItsOwnPeerClientArmsItsDeadlineOrCleansItsCopy` |
| R4 | Une passerelle qui nettoie sa copie elle-même | D5 | 1.2, 2.5 | idem ; `McpPeerGatewayLifecycleArchitectureTest#noGatewayAttachesACleanUpFailureToThePrimaryOneItself` |
| R5 | Une ouverture au-delà de la borne | D1, D2, séquence | archive `2026-12-15-bound-concurrent-calls-to-each-mcp-peer` 1.1, 1.2, 2.1, 2.2 | `McpPeerSessionAdmissionTest#anOpeningBeyondTheBoundLaunchesNothingAndNamesTheSaturation` ; `NexusMcpTechnicalContextProviderTest#aSaturatedPeerIsAnUnavailableObservationThatNamesItBeforeAnythingIsCopied` ; `MinosMcpExternalReferenceResolverTest#aSaturatedPeerIsUnavailableBeforeItsJarIsCopiedAndAFreedPlaceServesAgain` |
| R5 | Une session libérée rend sa place | D1 | idem | `McpPeerSessionAdmissionTest#aClosedSessionReturnsItsPlaceAndItsPermitIsReturnedOnce`, `#aSessionThatFailsToOpenReturnsItsPlace`, `#anErrorThatCrossesAnOpeningOrACallReturnsThePlace` ; `NexusMcpTechnicalContextProviderTest#aProviderWhoseGatewayCannotBeBuiltReturnsItsPlace` |
| R5 | Les deux pairs ont des bornes séparées | D1 | idem | chaque runtime crée sa propre `McpPeerAdmission` (`MinosIntegrationRuntime`, `NexusIntegrationRuntime`) ; `McpPeerSessionAdmissionTest` prouve qu'une admission saturée ne touche pas une autre (`#twoPeersHaveSeparateAdmissions`) |
| R5 | La borne tient sous une rafale de lecteurs | D1, D2 | 2.3 (au niveau de la passerelle : `morpheus-api` ne dépend d'aucune intégration) | `NexusPeerBurstAdmissionIntegrationTest#aBurstOfReadersHoldsNoMoreSessionsThanTheBoundAndTheOthersAreRefusedAtOnce` |

Toutes les classes de test citées vivent sous `morpheus-mcp-transport/src/test/java/com/morpheus/transport/mcp/`,
`morpheus-integration-<pair>/src/test/java/com/morpheus/integration/<pair>/` et
`morpheus-architecture-tests/src/test/java/com/morpheus/architecture/`.

## Sources

- [ADR-0181](../../architecture/adr/ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) : pairs MINOS et NEXUS par MCP
  STDIO, outils requis de chaque pair.
- [ARCH-0162](../../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md), décision 3 : le
  transport ne connaît aucun type MORPHEUS.
- [Trace d'un échec écarté](suppressed-failure-trace.md) : les familles comptées.
- [Échec d'un outil MCP et borne d'un appel](mcp-tool-failure-contract.md) : l'échéance d'une opération déléguée.
