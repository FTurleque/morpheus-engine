# Trace d'un échec écarté (`suppressed-failure-trace`)

Spec de référence : [`openspec/specs/suppressed-failure-trace/spec.md`](../../../openspec/specs/suppressed-failure-trace/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a` ; R6 et sa vue, le 2026-12-28.

## Objet et périmètre

Quand le produit choisit de ne pas propager un échec (adaptateur optionnel qui ne se charge pas, requête HTTP morte
d'un défaut imprévu, pair MCP défaillant...), il laisse une trace : un compteur par famille nommée, un événement quand
un puits écoute, jamais le message de l'échec.

- **Acteurs** : code du produit qui attrape un échec sans le relancer ; opérateur qui lit les métriques ou le journal ;
  mainteneur qui ajoute un `catch`.
- **Inclus** : `OperationalRecorder.suppressed`, liste fermée `SuppressedFailureFamily`, événement `FAILURE_SUPPRESSED`,
  service des compteurs par `GET /api/v1/metrics`, garde `SilentCatchArchitectureTest`.
- **Exclus** : le contenu des journaux eux-mêmes ([`operational-log-mode.md`](operational-log-mode.md)) ; le texte d'un
  échec rendu à un appelant HTTP ([`http-failure-disclosure.md`](http-failure-disclosure.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A deliberately swallowed failure SHALL be counted under a named family | chaque `catch` sans relance enregistre l'échec (compteur, événement) ou figure dans une liste fermée avec sa raison | `[EXIGENCE]` |
| R2 | The trace SHALL name the family and the type and SHALL NOT carry the message | l'événement porte la famille et le nom simple du type, jamais le message | `[EXIGENCE]` |
| R3 | The counters SHALL be served with the metrics the product already exposes | compteurs servis par les métriques locales et distantes, sans nouvelle route | `[EXIGENCE]` |
| R4 | L'échec de nettoyage après commit d'une transaction SQLite est compté | la remise en auto-commit qui échoue après un commit est comptée une fois par transaction (`sqlite-post-commit-cleanup`), reprise, remplacement ou quarantaine | `[EXIGENCE]` |
| R5 | Un échec imprévu d'une commande CLI est compté sous une famille nommée | une commande qui répond le code `10` compte l'échec sous `cli-internal-error` ; un refus d'un autre code n'est pas compté | `[EXIGENCE]` |
| R6 | Toute famille déclarée a un émetteur et une ligne d'exploitation | une famille est enregistrée par une classe de production et décrite par une seule ligne d'`OPERABILITY.md`, avec son compteur ; une ligne sans famille est refusée | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`OperationalRecorder`, `SuppressedFailureFamily`, `OPERABILITY.md`) :

- `suppressed(famille, échec)` incrémente `failure.suppressed.<clé>` **quel que soit le puits**, puis émet un
  événement de code `FAILURE_SUPPRESSED` dont les attributs sont exactement `family` et `failureType`
  (`getClass().getSimpleName()`). `suppressing(famille)` en donne la forme `Consumer<Throwable>` pour un composant qui
  ne connaît pas son écoute.
- Les familles sont une liste fermée de l'énumération (la liste exacte est à lire dans `SuppressedFailureFamily`, avec
  leur niveau d'événement) ; chaque clé suit `[a-z]+(-[a-z]+)*` et a un compteur propre.
- Découverte des adaptateurs de raisonnement : `ReasoningAdapterRegistry.standard(setAside)` appelle `setAside` pour
  tout fournisseur absent car en échec ; la CLI, l'outil MCP et le service API câblent
  `recorder.suppressing(SuppressedFailureFamily.ADAPTER_DISCOVERY)`.
- Métriques : la projection `MorpheusOperabilityApiService.metrics()` ne porte aucune liste de noms ; une famille est
  servie dès qu'elle a compté et absente tant qu'elle n'a jamais bougé. La route est celle de `/api/v1/metrics`, servie
  localement et, derrière la façade distante, au rôle ADMIN.
- Les noms de compteurs ne font pas partie du contrat OpenAPI (`OPERABILITY.md`) : décision de contrat laissée au
  mainteneur.
- Garde de build : `SilentCatchArchitectureTest` lit les sources principales et compare les `catch` « silencieux »
  (corps sans instruction, ou variable nommée `ignored`, `ignore`, `unused`) à la table `EXPLAINED` (fichier, types,
  nombre, raison).
- Garde de la liste des familles : `SuppressedFailureFamilyEmitterArchitectureTest` cherche dans le bytecode de
  production, pour chaque constante, une méthode qui la lit et appelle `suppressed` ou `suppressing` ; il compare les
  clés à la table d'`OPERABILITY.md` dans les deux sens, et le compteur de chaque ligne à celui de sa famille.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | composants (flowchart) | Quelles parties comptent un échec écarté, et où le compteur est-il servi ? | toutes les parties qui comptent, Socle applicatif, API HTTP locale et distante | R1, R3 | [ci-dessous](#quelles-parties-comptent-un-échec-écarté-et-où-le-compteur-est-il-servi-) |
| Activité | activité (flowchart) | Que devient un échec écarté ? | Socle applicatif, API HTTP locale et distante, Gates et preuves | R1, R2, R3 | [ci-dessous](#que-devient-un-échec-écarté-) |
| Séquence | séquence (sequenceDiagram) | Comment une commande CLI répond-elle à un échec imprévu ? | CLI et câblage, Socle applicatif | R5, R2 | [ci-dessous](#comment-une-commande-cli-répond-elle-à-un-échec-imprévu-) |
| États | états (stateDiagram-v2) | Que devient une connexion SQLite dont le nettoyage échoue après le commit ? | Persistance | R4 | [ci-dessous](#que-devient-une-connexion-sqlite-dont-le-nettoyage-échoue-après-le-commit-) |
| Activité | activité (flowchart) | Quand une famille déclarée ou décrite est-elle refusée ? | Socle applicatif, Gates et preuves | R6 | [ci-dessous](#quand-une-famille-déclarée-ou-décrite-est-elle-refusée-) |

Non applicables : classes (une énumération fermée et une méthode, décrites en texte) ; persistance (les compteurs vivent en
mémoire du processus, aucune table) ; paquets (aucune frontière de module propre) ; cas d'utilisation (aucune action
d'utilisateur, seulement une lecture de métriques) ; déploiement (un seul processus) ; contexte (aucun système externe).

### Quelles parties comptent un échec écarté, et où le compteur est-il servi ?

Type : composants · Existant vérifié (appels de `OperationalRecorder.suppressed` et `suppressing` dans les sources principales) · Exigences R1, R3.

```mermaid
flowchart LR
    subgraph EM["Parties qui écartent un échec"]
        CLI["CLI et câblage<br/>CliCommandRun, MorpheusReasoningCli"]
        MCP["Serveur MCP<br/>MorpheusReasoningMcpTools"]
        HTTP["API HTTP<br/>UnforeseenFailureTrace, MorpheusReasoningApiService"]
        APP["Ingestion et socle<br/>IncrementalSyncService, ExternalJarIntegrity"]
        SQL["Persistance<br/>SqliteTransactionRunner, SqliteDatabaseLease"]
        INT["Intégrations MINOS et NEXUS<br/>passerelles MCP"]
        PLG["Providers et plugins<br/>ProviderPluginProbeProcess"]
    end
    TR["BoundedStdioClientTransport"]
    subgraph SOC["Socle applicatif : operability"]
        REC["OperationalRecorder"]
        MET["OperationalMetrics"]
        SK{{"port OperationalEventSink"}}
    end
    subgraph API["API HTTP locale et distante"]
        OP["MorpheusOperabilityApiService.metrics()"]
    end
    CLI --> REC
    MCP --> REC
    HTTP --> REC
    APP --> REC
    SQL --> REC
    INT --> REC
    PLG --> REC
    TR -. "observateur reçu" .-> INT
    REC -->|"compteur, toujours"| MET
    REC -->|"FAILURE_SUPPRESSED"| SK
    OP -->|"instantané"| MET
```

Toutes les parties passent par un seul type, `OperationalRecorder`, qui leur est remis. Le transport MCP partagé ne
le connaît pas : la passerelle qui le construit lui remet un observateur. La route des métriques lit l'instantané et n'a
aucune liste de familles.

### Que devient un échec écarté ?

Type : activité · Existant vérifié (`OperationalRecorder.suppressed`, `MorpheusOperabilityApiService`) · Exigences R1, R2, R3.

```mermaid
flowchart TD
    C["catch qui ne relance pas"] --> Q{"enregistre ou figure dans EXPLAINED ?"}
    Q -- "ni l'un ni l'autre" --> B["SilentCatchArchitectureTest échoue (si le catch est silencieux)"]
    Q -- "enregistre" --> R["OperationalRecorder.suppressed(famille, échec)"]
    R --> K["compteur failure.suppressed.famille +1 (toujours)"]
    R --> E["événement FAILURE_SUPPRESSED : famille + type, sans message"]
    E --> S{"puits actif ?"}
    S -- "non" --> N["rien d'écrit"]
    S -- "oui" --> W["JSON-lines ou fichier, rédigé"]
    K --> M["GET /api/v1/metrics : local, ou façade distante ADMIN"]
```

Le compteur ne dépend pas du puits : il avance journal éteint. L'événement ne porte que la famille et le type. Le test de
build ne voit que les `catch` de forme silencieuse, ce que la section des écarts précise.

### Comment une commande CLI répond-elle à un échec imprévu ?

Type : séquence · Existant vérifié (`CliCommandRun.run`, `refuse`, `internalError`) · Exigences R5, R2.

```mermaid
sequenceDiagram
    participant O as Opérateur
    participant R as CliCommandRun
    participant C as Command
    participant Rec as OperationalRecorder
    participant E as CliErrorLine
    O->>R: run(args)
    R->>C: run(tokens, run)
    alt refus classé, usage ou état
        C-->>R: CliFailure, IllegalArgumentException, KnowledgeStoreException...
        R->>E: write(code de la classe)
        E-->>O: ligne d'erreur, aucun compteur
    else échec imprévu
        C-->>R: autre RuntimeException
        R->>Rec: suppressed(CLI_INTERNAL_ERROR, échec)
        Rec->>Rec: compteur +1, puis événement si un puits écoute
        opt le recorder échoue
            Rec-->>R: exception ajoutée en suppressed à l'échec
        end
        R->>E: write(INTERNAL_ERROR)
        E-->>O: ligne d'erreur, sortie 10
    end
```

Le comptage précède la ligne d'erreur, donc l'événement est écrit avant la fin du processus. Un recorder défaillant ne
cache pas la ligne. L'événement ne porte que la famille et le type ; la ligne d'erreur, elle, porte le message, comme pour
tout refus de la CLI.

### Que devient une connexion SQLite dont le nettoyage échoue après le commit ?

Type : états · Existant vérifié (`SqliteTransactionRunner.restoreAfterSuccessfulCommit`, `rejectQuarantined`) · Exigence R4.

```mermaid
stateDiagram-v2
    state "Transaction validée" as Validee
    state "Échec compté" as Compte
    state "Connexion utilisable" as Utilisable
    state "Connexion de la portée remplacée" as Remplacee
    state "Connexion en quarantaine" as Quarantaine
    [*] --> Validee : commit réussi
    Validee --> Utilisable : auto-commit remis du premier coup, rien compté
    Validee --> Compte : première remise en échec, sqlite-post-commit-cleanup +1
    Compte --> Utilisable : reprise réussie
    Compte --> Remplacee : reprise en échec, connexion d'une portée
    Compte --> Quarantaine : reprise en échec, connexion directe fermée
    Remplacee --> Utilisable : les proxys de la portée continuent
    Quarantaine --> Quarantaine : transaction suivante refusée par nom
    Utilisable --> [*]
    Quarantaine --> [*]
```

Dans tous les cas la mutation est validée et la transaction rend son résultat. Le compteur avance une seule fois, avant
la reprise, quelle que soit l'issue. Seule une connexion directe finit en quarantaine ; celle d'une
`SqliteConnectionScope` est remplacée.

### Quand une famille déclarée ou décrite est-elle refusée ?

Type : activité · Existant vérifié (`SuppressedFailureFamilyEmitterArchitectureTest`) · Exigence R6.

```mermaid
flowchart TD
    famille["Famille de SuppressedFailureFamily"] --> emise{"Enregistrée par une classe de production ?"}
    emise -->|"non"| refus(["Build rouge, famille nommée"])
    emise -->|"oui"| decrite{"Une seule ligne, avec son compteur, dans OPERABILITY.md ?"}
    decrite -->|"non"| refus
    decrite -->|"oui"| admise(["Admise"])
    ligne["Ligne de la table d'OPERABILITY.md"] --> declaree{"Famille déclarée ?"}
    declaree -->|"non"| refus
    declaree -->|"oui"| admise
```

L'émetteur se lit dans le bytecode, la ligne dans le texte de la page. Une famille seulement comparée ou nommée dans un
`switch` est refusée. Deux limites : une méthode qui enregistre une famille et en cite une autre compte pour les deux, et
rien ne prouve que l'appel est atteint à l'exécution. La revue les lit.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Écart de portée (R1).** La spec vise « every `catch` of the product that does not rethrow ».
  `SilentCatchArchitectureTest` ne voit que les `catch` dont le corps ne contient aucune instruction ou dont la
  variable est nommée `ignored`/`ignore`/`unused` ; sa javadoc reconnaît qu'un `catch` qui rend une valeur par défaut
  sous une variable bien nommée lui échappe et que la revue doit le lire.
- `[EXISTANT VÉRIFIÉ]` **Écart de message (R1).** Le scénario « A new silent catch fails the build » promet que la suite
  « names the file and the line ». Le message d'échec de `everySilentCatchOfTheProductIsNamedWithItsReason` compare
  deux tables `fichier.java#types` -> nombre : il nomme le fichier et les types attrapés, pas la ligne.
- `[EXISTANT VÉRIFIÉ]` Scénario « A broken optional adapter is visible » : le test d'enregistrement prouve que
  `setAside` reçoit l'échec (`ReasoningAdapterRegistryTest`) et un autre que le compteur de la famille se déplace
  (`SuppressedFailureTraceTest`), mais aucun test ne relie les deux par le câblage CLI, MCP ou API vers le compteur
  `failure.suppressed.adapter-discovery`. Preuve manquante pour la chaîne complète.
- `[EXISTANT VÉRIFIÉ]` Scénario « A message that names a location stays out » : le test sur le puits JSON vérifie
  l'absence du mot `plugins` et non celle du chemin entier ; l'attribut `Map.of("family", ..., "failureType", ...)`
  est lui vérifié exactement (`theEventNamesTheFamilyAndTheTypeAndNeverTheMessage`).
- `[EXISTANT VÉRIFIÉ]` Le transport MCP ne compte pas par lui-même et reçoit un observateur de la passerelle
  qui le construit ; l'hôte de plugins du SDK reçoit un `OperationalRecorder` (`ProviderPluginService`) et compte ; `theModulesThatCannotCountAreHandedWhatDoes` tient ce câblage par texte.
- `[EXISTANT VÉRIFIÉ]` Comportement absent de la spec : un descendant vu par le seul worker de sonde de plugin ne
  laisse aucune trace ; c'est une entrée de `EXPLAINED` (`ProviderPluginDescendantTermination.java`).
- `[QUESTION]` Figer les noms de compteurs dans l'OpenAPI serait une décision de contrat (réservée au mainteneur).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A broken optional adapter is visible | activité, composants | archive `2026-10-16-leave-a-trace-when-a-failure-is-swallowed` | [`ReasoningAdapterRegistryTest`](../../../morpheus-application/src/test/java/com/morpheus/application/reasoning/ReasoningAdapterRegistryTest.java)`#anInstalledAdapterThatCannotBeBuiltIsLeftOutAndReported` ; [`SuppressedFailureTraceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/operability/SuppressedFailureTraceTest.java)`#theCounterOfTheFamilyMovesWhenNoSinkListens` ; chaîne de câblage : preuve manquante |
| R1 | The counter moves with logs off | idem | idem | `SuppressedFailureTraceTest#theCounterOfTheFamilyMovesWhenNoSinkListens` |
| R1 | A new silent catch fails the build | idem | idem | [`SilentCatchArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SilentCatchArchitectureTest.java)`#everySilentCatchOfTheProductIsNamedWithItsReason` (nomme fichier et types, pas la ligne) ; `#theShapeOfASilentCatchIsRecognised` |
| R2 | A message that names a location stays out | idem | idem | `SuppressedFailureTraceTest#theEventNamesTheFamilyAndTheTypeAndNeverTheMessage` ; `#theStructuredSinkWritesTheEventWithoutTheLocationTheFailureNamed` |
| R3 | An operator reads them | idem | idem | [`SuppressedFailureCountersServedTest`](../../../morpheus-api/src/test/java/com/morpheus/api/SuppressedFailureCountersServedTest.java)`#aFamilyThatNeverMovedIsAbsentAndEveryFamilyThatMovedIsServedUnderItsOwnName` ; [`UnforeseenFailureTraceTest`](../../../morpheus-api/src/test/java/com/morpheus/api/transport/UnforeseenFailureTraceTest.java)`#anUnforeseenFailureIsAnsweredGenericallyAndCountedInTheMetricsTheServerServes` ; [`RemoteSuppressedFailureCountersServedTest`](../../../morpheus-api/src/test/java/com/morpheus/api/remote/RemoteSuppressedFailureCountersServedTest.java)`#aFailureSetAsideBehindTheFacadeIsCountedInTheMetricsTheFacadeServesToAnAdministrator` |
| R4 | Une connexion mise en quarantaine est visible | états ; `SqliteTransactionRunner.restoreAfterSuccessfulCommit` compte avant l'issue | archive `2026-12-15-count-a-post-commit-cleanup-failure-of-a-sqlite-transaction` | [`SqliteTransactionRunnerTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteTransactionRunnerTest.java)`#aQuarantinedConnectionIsCountedOnTheRecorderItWasOpenedWith` |
| R4 | Une reprise réussie est comptée aussi | idem | idem | `SqliteTransactionRunnerTest#aCleanupThatSucceedsOnRetryIsCountedOnceAndTheConnectionStaysUsable` |
| R4 | Une transaction dont le nettoyage réussit n'est pas comptée | idem | idem | `SqliteTransactionRunnerTest#aTransactionWhoseCleanupSucceedsIsNotCounted` |
| R4 | Le compteur est servi par la route existante | route `metrics` inchangée (R3) | idem | `SuppressedFailureCountersServedTest` (parcourt `values()`) |
| R4 | (R2 appliquée à la famille) | idem | idem | `SqliteTransactionRunnerTest#theCountCarriesTheFamilyAndTheTypeAndNeverTheMessage` |
| R5 | Un défaut interne avec le journal JSON sur la sortie d'erreur | séquence ; `CliCommandRun.refuse` compte avant d'écrire la ligne `10` | archive `2026-12-15-answer-an-unforeseen-cli-failure-as-an-internal-error` | `CliInternalErrorCountTest` (`morpheus-cli`) |
| R5 | Le compteur bouge journal éteint | idem | idem | `CliInternalErrorCountTest` |
| R5 | Un refus d'état n'est pas compté | idem | idem | `CliInternalErrorCountTest` |
| R6 | Une famille sans émetteur | activité (familles) | changement `2026-12-28-remove-the-source-watch-failure-family` | [`SuppressedFailureFamilyEmitterArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SuppressedFailureFamilyEmitterArchitectureTest.java)`#everyDeclaredFamilyIsRecordedByAProductionClassOtherThanItsDeclaration` |
| R6 | Une famille seulement citée | idem | idem | `SuppressedFailureFamilyEmitterArchitectureTest#everyDeclaredFamilyIsRecordedByAProductionClassOtherThanItsDeclaration` |
| R6 | Une ligne de la page sans famille | idem | idem | `SuppressedFailureFamilyEmitterArchitectureTest#everyRowOfTheOperabilityPageNamesADeclaredFamily` |
| R6 | Une famille absente de la page | idem | idem | `SuppressedFailureFamilyEmitterArchitectureTest#everyDeclaredFamilyHasExactlyOneRowInTheOperabilityPage` |
| R6 | Un compteur faux dans la page | idem | idem | `SuppressedFailureFamilyEmitterArchitectureTest#everyRowOfTheOperabilityPageGivesTheCounterOfItsFamily` |
| R6 | Les familles livrées | idem | idem | `SuppressedFailureFamilyEmitterArchitectureTest`, les quatre méthodes, qui refusent une énumération ou une table vide |

Preuves par famille hors de ce tableau : `MinosSuppressedFailureTraceTest` et `NexusSuppressedFailureTraceTest`
(`morpheus-integration-minos` et `morpheus-integration-nexus`, famille des pairs MCP et du nettoyage de copie).

## Sources

- Page développeur : [`../OPERABILITY.md`](../OPERABILITY.md), section « Échecs écartés ».
- ADR : [BE-0146](../../architecture/adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) (même option que `FAILURE_SUPPRESSED` pour le type seul).
- Pages liées : [`http-failure-disclosure.md`](http-failure-disclosure.md), [`mcp-peer-launch-command.md`](mcp-peer-launch-command.md).
