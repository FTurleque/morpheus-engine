# Capture des journaux des bibliothèques embarquées (`third-party-log-capture`)

Spec de référence : [`openspec/specs/third-party-log-capture/spec.md`](../../../openspec/specs/third-party-log-capture/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Ce que les bibliothèques embarquées (SDK MCP, Reactor...) journalisent par SLF4J au niveau avertissement ou au-dessus
rejoint le puits opérationnel quand un mode actif le demande, et n'est écrit nulle part sinon. Le produit ne porte
qu'un fournisseur SLF4J.

- **Acteurs** : opérateur ; bibliothèques embarquées ; mainteneur du packaging.
- **Inclus** : fournisseur `OperationalSlf4jServiceProvider`, niveaux acceptés, rédaction, absence d'écriture sur la
  sortie standard, unicité du binding.
- **Exclus** : les classes du produit qui journalisent par `System.Logger` (sortie d'erreur en texte dans tous les
  modes, BE-0146 décision 9).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Third-party warnings and errors SHALL reach the operational sink when one is active | WARN et ERROR deviennent un événement `THIRD_PARTY_LOG` rédigé ; mode coupé = rien | `[EXIGENCE]` |
| R2 | The product SHALL ship exactly one logging binding | un seul fournisseur SLF4J, celui de MORPHEUS, pas de `slf4j-nop` | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`OperationalSlf4jServiceProvider`, ADR BE-0146 décisions 1 à 3) :

- `initialize()` lit `LocalOperationalRuntime.writesEvents()` et le puits du processus une fois. `isWarnEnabled` et
  `isErrorEnabled` valent `writesEvents()` ; trace, debug et info sont toujours faux : la bibliothèque ne formate rien.
  Mode coupé : comportement de `slf4j-nop`.
- L'événement porte le code `THIRD_PARTY_LOG`, le niveau (ERROR ou WARNING), `logger` (nom), `message` formaté et borné
  à `MAX_MESSAGE_CHARACTERS`, et `failureType` (nom simple du type de l'échec joint) s'il y en a un ; jamais le message
  de l'échec joint.
- Le puits est celui du processus : la rédaction (`SensitiveValueRedactor`) s'applique comme pour tout événement.
- Rien n'est écrit sur la sortie standard, flux de protocole du serveur MCP.
- `morpheus-cli/pom.xml` déclare `slf4j-api` et ne nomme pas `slf4j-nop`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | composants (flowchart) | Quelles parties relient une bibliothèque embarquée au journal ? | Serveur MCP, Intégrations MINOS et NEXUS, CLI et câblage, Socle applicatif | R1, R2 | [ci-dessous](#quelles-parties-relient-une-bibliothèque-embarquée-au-journal-) |
| Activité | activité (flowchart) | Où va un enregistrement SLF4J d'une bibliothèque ? | CLI et câblage, Socle applicatif | R1, R2 | [ci-dessous](#où-va-un-enregistrement-slf4j-dune-bibliothèque-) |
| Séquence | séquence (sequenceDiagram) | Que se passe-t-il quand une bibliothèque journalise un avertissement ? | CLI et câblage, Socle applicatif | R1 | [ci-dessous](#que-se-passe-t-il-quand-une-bibliothèque-journalise-un-avertissement-) |

Non applicables : classes (le seul type propre, `OperationalSlf4jServiceProvider`, réalise une interface de SLF4J ; les puits
sont dans [`operational-log-mode.md`](operational-log-mode.md#quel-puits-chaque-mode-choisit-il-)) ; états (aucun cycle de vie, le mode est lu une
fois) ; persistance (aucune table) ; paquets (la règle porte sur une dépendance Maven, montrée par les composants) ; cas
d'utilisation (un seul réglage) ; déploiement (un seul processus) ; contexte (aucun système externe).

### Quelles parties relient une bibliothèque embarquée au journal ?

Type : composants · Existant vérifié (`OperationalSlf4jServiceProvider`, `morpheus-cli/pom.xml`) · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph EMB["Bibliothèques embarquées"]
        SDK["SDK MCP, Reactor"]
    end
    API{{"port SLF4J : slf4j-api"}}
    subgraph CLI["CLI et câblage : morpheus-cli"]
        PR["OperationalSlf4jServiceProvider"]
        SL["SinkLogger"]
    end
    subgraph SOC["Socle applicatif : operability"]
        RT["LocalOperationalRuntime"]
        SK{{"port OperationalEventSink"}}
    end
    NOP["slf4j-nop"]
    SDK -->|"journalise"| API
    PR -. "réalise SLF4JServiceProvider" .-> API
    PR -->|"writesEvents(), sink()"| RT
    PR -->|"crée par nom de logger"| SL
    SL -->|"THIRD_PARTY_LOG"| SK
    RT -->|"choisit le puits"| SK
    NOP -. "interdit dans le POM" .-x API
```

Les bibliothèques ne connaissent que `slf4j-api`. Le seul fournisseur livré est celui de `morpheus-cli`, qui emploie le
puits du processus et n'en crée pas. `slf4j-nop` est dessiné parce que R2 l'exclut : le test de packaging refuse sa mention
dans le POM.

### Où va un enregistrement SLF4J d'une bibliothèque ?

Type : activité · Existant vérifié (`SinkLogger`, `OperationalRuntime`) · Exigences R1, R2.

```mermaid
flowchart TD
    L["bibliothèque embarquée : logger.xxx(...)"] --> P["OperationalSlf4jServiceProvider (seul binding)"]
    P --> Lv{"niveau"}
    Lv -- "trace, debug, info" --> X["refusé à la source, rien formaté"]
    Lv -- "warn, error" --> W{"mode opérationnel actif ?"}
    W -- "OFF" --> X
    W -- "JSON_LINES" --> S1["événement THIRD_PARTY_LOG rédigé, sortie d'erreur"]
    W -- "FILE" --> S2["événement THIRD_PARTY_LOG rédigé, fichier du répertoire de logs"]
    S1 -. "jamais" .-> O["sortie standard : protocole MCP seul"]
    S2 -. "jamais" .-> O
```

Le niveau est jugé avant le mode : ce qui est sous l'avertissement n'est jamais formaté. Les deux sorties possibles
excluent la sortie standard, que le serveur MCP réserve à son protocole.

### Que se passe-t-il quand une bibliothèque journalise un avertissement ?

Type : séquence · Existant vérifié (`OperationalSlf4jServiceProvider.initialize`, `SinkLogger.handleNormalizedLoggingCall`) · Exigence R1.

```mermaid
sequenceDiagram
    participant B as Bibliothèque embarquée
    participant P as OperationalSlf4jServiceProvider
    participant R as LocalOperationalRuntime
    participant L as SinkLogger
    participant S as OperationalEventSink
    B->>P: premier accès à SLF4J, initialize()
    P->>R: writesEvents() et sink()
    R-->>P: actif ou non, puits du processus
    B->>L: warn(modèle, arguments, échec)
    L->>L: isWarnEnabled()
    alt mode OFF
        L-->>B: retour, rien formaté ni écrit
    else mode JSON_LINES ou FILE
        L->>L: message formaté puis borné
        L->>S: emit(THIRD_PARTY_LOG, logger, message, failureType)
        S->>S: rédaction puis écriture d'une ligne
        L-->>B: retour
    end
```

Le mode est lu une fois, à l'initialisation de SLF4J. Mode coupé, l'appel s'arrête au test de niveau. Mode actif, le nom du
type de l'échec joint est gardé, jamais son message. La rédaction appartient au puits, commun à tous les événements.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le scénario « A failed MCP handshake is heard » est prouvé avec un logger de fixture
  (`io.example.Fixture`, processus `FixtureThirdPartyLogProcess`), pas avec un vrai client MCP qui échoue. Le chemin
  testé est le même (SLF4J vers le puits).
- `[EXISTANT VÉRIFIÉ]` « The protocol stream stays clean » : prouvé sur un processus de fixture (sortie standard vide),
  pas sur un serveur MCP STDIO réel avec journal actif.
- `[EXISTANT VÉRIFIÉ]` « No second binding » dit « the packaged application's class path » : le test du binding lit le
  chemin de classes de test de `morpheus-cli` (`ServiceLoader`), et le gate d'architecture lit le POM de
  `morpheus-cli` ; aucun test n'énumère le chemin de classes de l'image empaquetée. Preuve manquante à cet étage.
- `[EXISTANT VÉRIFIÉ]` Une règle Archgate compagnon (`no-other-slf4j-provider`) est citée par BE-0146 ; elle ne tourne
  pas dans le build (hors CI).
- `[EXISTANT VÉRIFIÉ]` « Off stays silent ... as before this change » : formulation historique de la spec, non reprise.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A failed MCP handshake is heard | activité, séquence, composants | archive `2026-10-16-leave-a-trace-when-a-failure-is-swallowed` | [`OperationalSlf4jServiceProviderTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/launch/OperationalSlf4jServiceProviderTest.java)`#aWarningAndAnErrorBecomeOneEventEachWithTheLoggerTheLevelAndTheFormattedMessage` ; `#aSecretALibraryPutInItsMessageIsRedactedByTheSinkLikeAnyOtherEvent` ; [`OperationalLogFileLaunchTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/OperationalLogFileLaunchTest.java)`#whatAnEmbeddedLibraryLogsGoesToTheFileAndNotToStandardError` |
| R1 | Off stays silent | idem | idem | `OperationalSlf4jServiceProviderTest#nothingIsAcceptedWhenNoOperationalLogIsWritten` ; `#aProcessWithLogsOffWritesNothingAtAllNotEvenTheWarningOfAMissingBinding` ; `#whatIsBelowAWarningIsNotAccepted` |
| R1 | The protocol stream stays clean | idem | idem | `OperationalSlf4jServiceProviderTest#aProcessWithLogsOnWritesOneJsonLineOnStandardErrorAndNothingOnStandardOutput` (processus de fixture, pas un serveur MCP) |
| R2 | No second binding | composants | idem | `OperationalSlf4jServiceProviderTest#theClassPathOfTheProductCarriesOneBindingAndItIsThisOne` ; [`ProductReleaseContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m20/ProductReleaseContractTest.java)`#releaseScriptsEnforcePerUserInstallExactTagChecksumsAndVerifiedToolBootstrap` (assertions sur le POM de `morpheus-cli`) ; chemin de classes empaqueté : preuve manquante |

## Sources

- ADR : [BE-0146](../../architecture/adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md).
- Pages : [`../OPERABILITY.md`](../OPERABILITY.md), [`../../user/INSTALLATION.md`](../../user/INSTALLATION.md).
- Pages liées : [`operational-log-mode.md`](operational-log-mode.md), [`logs-directory-truth.md`](logs-directory-truth.md).
