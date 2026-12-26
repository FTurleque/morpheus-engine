# Échec d'un outil MCP et borne d'un appel (`mcp-tool-failure-contract`)

Spec de référence : [`openspec/specs/mcp-tool-failure-contract/spec.md`](../../../openspec/specs/mcp-tool-failure-contract/spec.md)
· Relevé du 2026-11-03 sur `ef006fb7`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Ce que reçoit un client MCP quand un outil de MORPHEUS ne peut pas aboutir, et la borne au-delà de laquelle un appel
d'outil ne peut plus durer.

- **Acteurs** : client MCP (assistant, IDE) ; pairs MCP externes MINOS et NEXUS auxquels certains outils délèguent.
- **Inclus** : échec d'un outil rendu comme résultat d'outil ; échéance d'une opération déléguée à un pair ; borne de
  sûreté du gestionnaire.
- **Exclus** : le lancement des pairs (voir [`mcp-peer-launch-command`](mcp-peer-launch-command.md)) ; les refus
  ordinaires de validation, figés par les transcriptions de `McpToolTranscriptTest`.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Tool failures are tool results | un échec atteignable devient un résultat `isError` dont le message ne nomme aucun chemin du serveur que l'appelant n'a pas fourni ; jamais une erreur JSON-RPC | `[EXIGENCE]` |
| R2 | A peer operation within its configured bound never closes the session | une opération de pair dans ses délais rend son résultat ou son erreur bornée ; la borne du gestionnaire dépasse l'opération la plus longue | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Échec → résultat d'outil** : `McpCatalogTool.answer(...)` (`morpheus-mcp/src/main/java/com/morpheus/mcp/`) attrape
  `IllegalArgumentException` et `KnowledgeStoreException` et rend `McpToolFailure.result(e)`. Les classes d'outils hors du
  catalogue portent leur propre capture : la même, ou élargie à `IllegalStateException` (`MorpheusQueryMcpTools`,
  `MorpheusPolicyMcpManagementTools`, `MorpheusPolicyMcpTools`, qui attrape aussi `PolicyConflictException`).
  `MorpheusProjectMcpTools` y ajoute les refus nommés d'une synchronisation, et en retire tout chemin du serveur, que
  l'appelant n'a pas pu fournir ([`mcp-project-bootstrap`](mcp-project-bootstrap.md)) ;
  `MorpheusChangeAnalysisMcpTools`, qui lit le même workspace, fait de même
  ([`mcp-quality-and-analysis`](mcp-quality-and-analysis.md)).
  `MorpheusReasoningMcpTools`, sans store, attrape `IllegalArgumentException` et `IllegalStateException`. `McpToolFailure.refusal` est le seul endroit qui pose `isError: true` ; un message
  absent ou blanc devient le nom simple de l'exception.
- **Texte d'un store indisponible** : commence par `Cannot initialize SQLite ` (base réservée par une maintenance
  hors ligne, ou fichier illisible), sans chaîne `Caused by` ni chemin du répertoire de données.
- **Bornes** (constantes lues dans le code, non recopiées comme seuils) :
  - `PeerLaunchSettings.MAX_TIMEOUT_SECONDS` : délai maximal configurable d'une requête à un pair ;
  - `PeerOperationDeadline` (`morpheus-mcp-transport`) : `MAX_REQUEST_TIMEOUT`, `MAX_SEQUENTIAL_REQUESTS`,
    `START_UP_ALLOWANCE`, `CLOSE_ALLOWANCE` et `LONGEST_OPERATION = of(MAX_REQUEST_TIMEOUT, MAX_SEQUENTIAL_REQUESTS)` ;
  - `REQUESTS_PER_OPERATION` de `MinosMcpCodeGateway` et de `NexusMcpContextGateway` ;
  - `BoundedStdioServerTransportProvider.DEFAULT_HANDLER_DEADLINE = LONGEST_OPERATION + CLOSE_ALLOWANCE +
    HANDLER_LOCAL_WORK_MARGIN`. Un gestionnaire qui la dépasse ferme la session : c'est une borne de sûreté, pas un
    délai de service.
- **Erreur bornée d'un pair** : `MINOS MCP operation exceeded its <n> ms deadline` (même forme pour NEXUS) ; un pair
  qui sort ou meurt est signalé comme échec de démarrage ou d'appel, jamais comme dépassement d'échéance.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles classes transforment un échec en résultat d'outil, et où sont les bornes ? | Serveur MCP, Socle applicatif, Intégrations MINOS et NEXUS | R1, R2 | [ci-dessous](#quelles-classes-transforment-un-échec-en-résultat-doutil-et-où-sont-les-bornes-) |
| Séquence | sequenceDiagram (UML) | Que reçoit le client quand un outil échoue, et quand la session se ferme-t-elle ? | Serveur MCP, Persistance, Intégrations MINOS et NEXUS | R1, R2 | [ci-dessous](#que-reçoit-le-client-quand-un-outil-échoue-et-quand-la-session-se-ferme-t-elle-) |
| États | stateDiagram-v2 (UML) | Par quels états passe une session, et comment se termine-t-elle ? | Serveur MCP (`morpheus-mcp-transport`) | R2 | [`mcp-peer-gateway-lifecycle`](mcp-peer-gateway-lifecycle.md#par-quels-états-passe-une-session-et-comment-se-termine-t-elle-) |

Non applicables : activité (le comportement d'exécution est montré par la séquence) ; classes (deux méthodes statiques et des
constantes, sans type porteur) ; persistance (aucune table) ; paquets (aucune frontière nouvelle) ; cas d'utilisation, déploiement et contexte (le client MCP est
le seul acteur).

### Que reçoit le client quand un outil échoue, et quand la session se ferme-t-elle ?

Type : séquence UML · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    actor C as Client MCP
    participant T as BoundedStdioServerTransportProvider
    participant O as Classe d'outil (McpCatalogTool.answer)
    participant S as Store SQLite
    participant P as Pair MINOS ou NEXUS
    C->>T: tools/call
    T->>O: gestionnaire (borne DEFAULT_HANDLER_DEADLINE)
    alt outil de lecture du store
        O->>S: lecture
        S-->>O: KnowledgeStoreException
        O-->>T: résultat isError: true, « Cannot initialize SQLite … »
    else outil délégué à un pair
        O->>P: passerelle, au plus REQUESTS_PER_OPERATION requêtes, chacune bornée
        alt chaque réponse dans son délai
            P-->>O: résultat
        else échéance de l'opération dépassée
            O->>O: erreur bornée convertie en état UNAVAILABLE
        end
        O-->>T: résultat de l'outil, isError: false
    end
    T-->>C: résultat d'outil, la session reste ouverte
    Note over T,C: au-delà de DEFAULT_HANDLER_DEADLINE seulement,<br/>la session est fermée
```

R1 est la branche du store, R2 la branche du pair et la note finale. Un pair injoignable ou trop lent ne rend pas
`isError: true` : `get_augmented_*_context` et `resolve_external_reference` aboutissent, et leur contenu porte l'état
`UNAVAILABLE`.

### Quelles classes transforment un échec en résultat d'outil, et où sont les bornes ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    T["BoundedStdioServerTransportProvider<br/>DEFAULT_HANDLER_DEADLINE"]
    C["outils du catalogue<br/>McpCatalogTool.answer"]
    H["autres classes d'outils<br/>capture propre"]
    F["McpToolFailure<br/>seul isError: true"]
    X["FailureText<br/>(morpheus-application)"]
    R["MorpheusMcpRuntime<br/>stores de l'appel"]
    P{{"ports TechnicalContextProvider<br/>et résolveur de références"}}
    I["adaptateurs MINOS et NEXUS"]
    D["PeerOperationDeadline<br/>LONGEST_OPERATION"]
    T --> C
    T --> H
    C --> R
    H --> R
    C -->|"échec attrapé"| F
    H -->|"échec attrapé"| F
    F --> X
    H --> P
    I -.->|"implémente"| P
    I --> D
    T -->|"borne plus longue que"| D
```

Le serveur MCP n'atteint un pair que par un port de l'application. La borne du gestionnaire est calculée depuis
`PeerOperationDeadline`, pas recopiée : allonger une opération de pair allonge la borne.

## Écarts et questions ouvertes

- `[DÉCISION]` R1 exclut les chemins que l'appelant n'a pas fournis, pas ceux qu'il a donnés en argument : le
  serveur MCP est local (STDIO, même compte), et un refus de l'application qui nomme le chemin reçu
  (`workspace root must be a real directory: <chemin>`) dit quoi corriger. `McpToolFailure.result` rend donc le texte de
  `FailureText.of` sans filtre, ce que tient
  [`McpToolFailureTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolFailureTest.java)`#aRefusalThatNamesAPathReachesTheClientUnfiltered` ;
  `ServerLocationDisclosure.relayableText` reste le filtre du seul transport distant. Décidé par le mainteneur le
  6 novembre 2026.
- `[EXISTANT VÉRIFIÉ]` Un échec hors des familles attrapées par la classe d'outil (par exemple un `NullPointerException`,
  ou un `IllegalStateException` dans un outil du catalogue) traverse le gestionnaire : `McpToolFailure` ne le voit pas.
  `[QUESTION]` Est-ce « un échec atteignable » au sens de R1 ? Ce que le SDK en rend au client n'est tenu par aucun test
  relevé ici.
- `[EXISTANT VÉRIFIÉ]` R2 parle de « l'erreur bornée du pair » ; elle arrive au client dans un résultat réussi dont
  l'observation est `UNAVAILABLE`, pas dans un résultat `isError`. La spec ne dit pas laquelle des deux formes est due.
- `[EXISTANT VÉRIFIÉ]` `McpStoreFailureInjectionTest.STORELESS_CLASSES` nomme encore `ProviderPlugin`, alors qu'aucune
  classe d'outil de plugin n'existe plus (voir [`public-surface-convergence`](public-surface-convergence.md), R6).
- `[EXISTANT VÉRIFIÉ]` Le scénario « The database is reserved by an offline maintenance » attend un message disant que
  le store est indisponible ; le code et le test ne garantissent que le préfixe `Cannot initialize SQLite `.
- `[EXISTANT VÉRIFIÉ]` « Names no server path » est vérifié pour le répertoire temporaire du test (deux séparateurs) et
  l'absence de `Caused by`, pas pour tout chemin possible.
- `[EXISTANT VÉRIFIÉ]` Aucun test ne joue le scénario de R2 à l'échelle réelle (délai maximal, pair qui répond juste à
  temps) : la preuve combine un calcul (`ProductionIntegrityContractTest`), des pairs factices à délai court et un test
  de la borne du gestionnaire.
- `[EXISTANT VÉRIFIÉ]` `PeerLaunchSettings.MAX_TIMEOUT_SECONDS` et `PeerOperationDeadline.MAX_REQUEST_TIMEOUT` sont deux
  déclarations distinctes (le transport ne dépend pas de l'application), tenues égales par la plage refusée de `of`.
- `[EXISTANT VÉRIFIÉ]` Comportements testés absents de la spec : la fermeture de session au-delà de la borne, et la
  distinction entre échéance dépassée et pair mort.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The database is reserved by an offline maintenance | séquence | archive `2026-10-09-unify-mcp-tool-failure-contract` | [`McpStoreFailureInjectionTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpStoreFailureInjectionTest.java)`#aDatabaseReservedForExclusiveMaintenanceIsRefusedByEveryHandlerThatReachesTheStore` (tous les outils publiés) |
| R1 | The database cannot be opened | séquence | idem | même classe : `#aDatabaseTheDriverCannotReadIsRefusedByEveryHandlerThatReachesTheStore` ; `MorpheusMcpRuntimeConnectionTest#aDatabaseThatCannotBeOpenedIsTheStoreFailureEveryToolHandlerAnswers` |
| R1 | A refusal names the path the caller supplied | — | décision du 6 novembre 2026 | [`McpToolFailureTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolFailureTest.java)`#aRefusalThatNamesAPathReachesTheClientUnfiltered` |
| R1 | (liste d'outils couverte) | — | idem | `McpStoreFailureInjectionTest#theInjectedClassesAreExactlyTheServedOnes` |
| R2 | A slow peer at its maximum timeout | séquence | idem | **composée** : [`ProductionIntegrityContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/ProductionIntegrityContractTest.java)`#theHandlerSafetyBoundOutlastsTheLongestPeerOperation` ; `MinosMcpOperationDeadlineTest` et `NexusMcpOperationDeadlineTest#aPeerAnsweringEachCallJustUnderItsTimeoutCompletesTheOperation` ; [`BoundedStdioServerTransportProviderHandlerDeadlineTest`](../../../morpheus-mcp-transport/src/test/java/com/morpheus/transport/mcp/BoundedStdioServerTransportProviderHandlerDeadlineTest.java)`#aHandlerWithinItsDeadlineIsServedNormally`, `#aHandlerThatNeverCompletesDoesNotBlockTheReaderForever` |
| R2 | The handler safety bound outlasts the longest peer operation | composants | idem | `ProductionIntegrityContractTest#theHandlerSafetyBoundOutlastsTheLongestPeerOperation` |

## Sources

- Décision : [ARCH-0179](../../architecture/adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md).
- Page développeur : [`../MCP.md`](../MCP.md).
