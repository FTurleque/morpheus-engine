# Mode du journal opérationnel (`operational-log-mode`)

Spec de référence : [`openspec/specs/operational-log-mode/spec.md`](../../../openspec/specs/operational-log-mode/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

La variable d'environnement `MORPHEUS_OPERATIONAL_LOGS` choisit ce que fait le journal opérationnel. Une valeur hors
d'une liste fermée est un refus du lanceur, jamais un repli silencieux sur « aucun journal ».

- **Acteurs** : opérateur qui lance MORPHEUS (CLI, MCP STDIO, serveur local ou distant) ; mainteneur qui ajoute un mode.
- **Inclus** : analyse de la valeur, refus au lancement, documentation opérateur de la variable.
- **Exclus** : l'écriture dans le fichier ([`logs-directory-truth.md`](logs-directory-truth.md)), la capture des
  bibliothèques ([`third-party-log-capture.md`](third-party-log-capture.md)), les traces d'échecs écartés
  ([`suppressed-failure-trace.md`](suppressed-failure-trace.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The operational log mode SHALL be one of a closed list or a refusal | liste fermée comparée après `trim` et mise en minuscules ; toute autre valeur non vide est refusée ; absente ou vide = aucun journal | `[EXIGENCE]` |
| R2 | The refusal SHALL come from the launcher | validation par le point d'entrée avant toute autre classe du produit | `[EXIGENCE]` |
| R3 | The variable SHALL be documented for the user | nom, valeurs et défaut dans la documentation utilisateur ; le gate voit une variable lue par constante | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`OperationalLogMode`, `MorpheusMain`) :

- Les graphies acceptées sont celles de l'énumération : `off`, `none` (OFF) ; `json`, `jsonl`, `structured`
  (JSON_LINES) ; `file` (FILE). `OperationalLogMode.acceptedSpellings()` les rend dans l'ordre où le refus les liste.
- Une valeur `null` ou blanche donne `OFF`. Le trim et la casse ne sont pas une erreur (` JSONL ` choisit JSON_LINES).
- Le refus est une `IllegalArgumentException` dont le message commence par `OPERATIONAL_LOG_MODE_UNKNOWN`
  (`OperationalLogMode.REFUSAL`), nomme la variable, liste les graphies et cite la valeur reçue. Un booléen
  (`true`, `1`, `yes`, `on`, `false`, `0`) n'est pas un mode.
- `MorpheusMain.main` appelle `refusedOperationalLogMode(System.getenv())` en premier, avant `processRuntime()`. En cas
  de refus il sort par `CliErrorLine.refuse(..., CliExitCode.USAGE, ...)` : une ligne `MORPHEUS error [2]: ...` sur la
  sortie d'erreur, code de sortie 2.
- `LocalOperationalRuntime` choisit son puits dans un initialiseur statique (`OperationalLogMode.parse(System.getenv(...))`) :
  c'est la raison de la validation anticipée, sans quoi le refus serait une `ExceptionInInitializerError`.
- Documentation : `docs/user/INSTALLATION.md` (section « Journal opérationnel ») donne la variable, les valeurs et le
  défaut ; `docs/developer/OPERABILITY.md` la reprend.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Séquence | séquence (sequenceDiagram) | Que fait le lanceur d'une valeur de `MORPHEUS_OPERATIONAL_LOGS` ? | CLI et câblage, Socle applicatif | R1, R2 | [ci-dessous](#que-fait-le-lanceur-dune-valeur-de-morpheus_operational_logs-) |
| Classes | classes (classDiagram) | Quel puits chaque mode choisit-il ? | Socle applicatif | R1 | [ci-dessous](#quel-puits-chaque-mode-choisit-il-) |
| Composants | composants (flowchart) | Qui résout le répertoire annoncé, et qui y écrit ? | CLI et câblage, Socle applicatif | R1, R2 | [page `logs-directory-truth`](logs-directory-truth.md#qui-résout-le-répertoire-annoncé-et-qui-y-écrit-) |

Non applicables : activité (le gate de R3 appartient à
[`launch-environment-disclosure.md`](launch-environment-disclosure.md)) ; états (le mode est fixé au lancement et ne change
plus) ; persistance (aucune table) ; paquets (aucune frontière de module propre) ; cas d'utilisation (un seul réglage) ;
déploiement (un seul processus) ; contexte (aucun système externe).

### Que fait le lanceur d'une valeur de `MORPHEUS_OPERATIONAL_LOGS` ?

Type : séquence · Existant vérifié (`MorpheusMain.main`, `OperationalLogMode.parse`) · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant Op as "Opérateur"
    participant M as "MorpheusMain"
    participant Mode as "OperationalLogMode"
    participant RT as "LocalOperationalRuntime"
    Op->>M: "lance une commande (variable éventuelle)"
    M->>Mode: "parse(valeur) via refusedOperationalLogMode"
    alt "valeur hors liste"
        Mode-->>M: "IllegalArgumentException OPERATIONAL_LOG_MODE_UNKNOWN"
        M-->>Op: "une ligne MORPHEUS error [2], sortie 2"
    else "absente, vide ou graphie connue"
        Mode-->>M: "OFF, JSON_LINES ou FILE"
        M->>RT: "processRuntime() charge la classe"
        RT->>Mode: "parse(valeur) dans l'initialiseur statique"
        M-->>Op: "la commande s'exécute"
    end
```

Le refus précède le chargement de `LocalOperationalRuntime` : aucune trace d'initialiseur n'apparaît (R2). La
valeur est analysée deux fois, par le lanceur puis par l'initialiseur, avec la même méthode : les deux ne peuvent pas
diverger.

### Quel puits chaque mode choisit-il ?

Type : classes · Existant vérifié (`OperationalLogMode`, `OperationalRuntime`, puits du paquet `operability`) · Exigence R1.

```mermaid
classDiagram
    class OperationalLogMode {
        <<enumeration>>
        OFF
        JSON_LINES
        FILE
        +parse(String) OperationalLogMode
        +acceptedSpellings() List
    }
    class LocalOperationalRuntime {
        +process() OperationalRuntime
        +writesEvents() boolean
    }
    class OperationalRuntime {
        +of(OperationalLogMode) OperationalRuntime
        +sink() OperationalEventSink
        +recorder() OperationalRecorder
        +writesEvents() boolean
        +writeLogFileIn(Path)
    }
    class OperationalEventSink {
        <<interface>>
        +emit(OperationalEvent)
        +noop() OperationalEventSink
    }
    class StructuredOperationalEventSink
    class DeferredOperationalEventSink {
        +directTo(OperationalEventSink)
    }
    class RotatingOperationalLogFile
    LocalOperationalRuntime ..> OperationalLogMode : analyse la variable
    LocalOperationalRuntime --> "1" OperationalRuntime : tient celui du processus
    OperationalRuntime --> "1" OperationalLogMode : mode
    OperationalRuntime --> "1" OperationalEventSink : puits
    OperationalEventSink <|.. StructuredOperationalEventSink : JSON_LINES
    OperationalEventSink <|.. DeferredOperationalEventSink : FILE
    OperationalEventSink <|.. RotatingOperationalLogFile
    DeferredOperationalEventSink --> "0..1" RotatingOperationalLogFile : destination
```

La liste fermée est l'énumération : `parse` rend un mode ou lève le refus nommé, et `OperationalRuntime` choisit un puits
par mode dans un `switch` exhaustif. `OFF` rend `OperationalEventSink.noop()`, `JSON_LINES` écrit sur la sortie d'erreur,
`FILE` passe par un puits différé que le lanceur dirige. Ajouter un mode oblige à lui choisir un puits.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le scénario « The refusal is not an initialization error » dit « any command is run » ; le test
  de processus n'exerce que `version`. Le chemin est commun à toutes les commandes (premier appel de `main`), mais la
  preuve par commande manque.
- `[EXISTANT VÉRIFIÉ]` R3 : aucun test ne vise `MORPHEUS_OPERATIONAL_LOGS` nommément ; le gate
  `LaunchEnvironmentDisclosureTest` balaie tout littéral `"MORPHEUS_*"` des sources principales (la constante
  `ENVIRONMENT_VARIABLE` en est un) et exige sa présence dans `docs/user`. Il est plus strict que la spec, qui admet
  « the user documentation » sans le circonscrire à `docs/user` (voir [`launch-environment-disclosure.md`](launch-environment-disclosure.md)).
- `[EXISTANT VÉRIFIÉ]` `openspec validate --specs --strict`, relancé sur ce relevé, passe pour cette spec.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A mistyped mode is refused | séquence, classes | archive `2026-10-16-refuse-an-unknown-operational-log-mode` | [`OperationalLogModeTest`](../../../morpheus-application/src/test/java/com/morpheus/application/operability/OperationalLogModeTest.java)`#aMistypedModeIsRefusedWithTheVariableAndTheAcceptedValues` ; [`OperationalLogModeLaunchTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/OperationalLogModeLaunchTest.java)`#aProcessStartedWithAnUnknownModeExitsWithTheUsageCodeAndOneNamedLine` |
| R1 | A boolean is not a mode | idem | idem | `OperationalLogModeTest#aBooleanIsNotAMode` |
| R1 | Case and surrounding spaces are not an error | idem | idem | `OperationalLogModeTest#everyAcceptedSpellingSelectsItsModeWhateverItsCaseAndSurroundingSpaces` ; `OperationalLogModeLaunchTest#theLauncherNamesAnUnknownModeAndAcceptsTheKnownOnes` |
| R1 | An absent variable is the default | idem | idem | `OperationalLogModeTest#anAbsentOrBlankValueMeansNoOperationalLog` ; `OperationalLogModeLaunchTest#aProcessStartedWithAKnownModeOrNoneRuns` |
| R2 | The refusal is not an initialization error | idem | idem | `OperationalLogModeLaunchTest#aProcessStartedWithAnUnknownModeExitsWithTheUsageCodeAndOneNamedLine` (absence de `ExceptionInInitializerError`, une seule ligne) ; preuve limitée à la commande `version` |
| R3 | The gate sees it | — | idem | [`LaunchEnvironmentDisclosureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/LaunchEnvironmentDisclosureTest.java)`#everyMorpheusEnvironmentVariableTheMainSourcesMentionIsNamedInTheOperatorDocumentation` (preuve générique, voir Écarts) |

## Sources

- ADR : [BE-0146](../../architecture/adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md),
  [ARCH-0115](../../architecture/adr/ARCH-0115-the-operational-runtime-is-a-value-the-launcher-hands-on.md).
- Pages développeur et utilisateur : [`../OPERABILITY.md`](../OPERABILITY.md), [`../../user/INSTALLATION.md`](../../user/INSTALLATION.md).
- Pages liées : [`logs-directory-truth.md`](logs-directory-truth.md), [`launch-environment-disclosure.md`](launch-environment-disclosure.md).
