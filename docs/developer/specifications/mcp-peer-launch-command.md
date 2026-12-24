# Commande de lancement d'un pair MCP (`mcp-peer-launch-command`)

Spec de référence : [`openspec/specs/mcp-peer-launch-command/spec.md`](../../../openspec/specs/mcp-peer-launch-command/spec.md)
· Relevé du 2026-11-03 sur `ef006fb7`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Quel exécutable démarre un pair MCP (MINOS, NEXUS), et ce qu'un lanceur configuré doit être pour être accepté, afin
que le lancement ne dépende jamais du chemin de recherche (`PATH`) du processus MORPHEUS.

- **Acteurs** : opérateur qui configure une intégration ; MORPHEUS qui lance le pair.
- **Inclus** : lanceur par défaut, validation d'un lanceur configuré, exposition du chemin du lanceur.
- **Exclus** : l'empreinte du JAR du pair, l'environnement transmis, le cycle de vie du processus (voir
  `.claude/rules/security.md`, « Processus MCP externes »).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Without a configured launcher, a peer SHALL be started with the runtime MORPHEUS runs on | lanceur absolu sous `java.home` de la JVM courante | `[EXIGENCE]` |
| R2 | A configured launcher SHALL be an absolute path to an existing regular file | chemin absolu vers un fichier exécutable existant, sinon erreur de configuration et intégration non démarrée | `[EXIGENCE]` |
| R3 | The launcher path SHALL follow the existing disclosure boundary | visible dans les vues locales, jamais relayé par la projection distante | `[EXIGENCE]` — écart de libellé |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`morpheus-application/src/main/java/com/morpheus/application/security/`) :

- **Résolution unique** : `PeerLaunchSettingsResolver.resolve(Peer, environnement, propriétés)` pour les deux pairs ;
  `MinosIntegrationSettings` et `NexusIntegrationSettings` délèguent et ne résolvent rien eux-mêmes. Une propriété JVM
  l'emporte sur la variable d'environnement.
- **Lanceur par défaut** : `<java.home>/bin/java.exe` s'il existe, sinon `<java.home>/bin/java`, absolu et normalisé.
- **Refus** (le nom est celui du pair, `MINOS` ou `NEXUS`, joints par `; ` quand il y en a plusieurs) :
  `<PAIR> Java command must be an absolute path` ; `<PAIR> Java command is not an executable file` ;
  `<PAIR> Java command is not configured and the MORPHEUS runtime carries no launcher`.
- **État** (`PeerLaunchSettings.state()`) : `INVALID` dès qu'une erreur de configuration existe, sinon `CONFIGURED`
  si un JAR est configuré, sinon `DISABLED`. Le constructeur compact refuse un lanceur non absolu
  (`javaCommand must be an absolute path`) : un réglage refusé garde le lanceur du runtime.
- **Lien symbolique** : résolu par `toRealPath()` ; le lanceur retenu et affiché est le fichier réel.
- **Exposition** : la vue locale porte `javaCommand` ; `IntegrationStatusDisclosure` (`application.context`) remplace,
  pour les surfaces distantes et tournées vers un modèle, les clés de chemin (`LOCATION_KEYS`) par
  `<clé>Configured` et écarte toute valeur qui nomme un emplacement du serveur.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Quel lanceur est retenu, et dans quel état le réglage se trouve-t-il ? | Socle applicatif | R1, R2 | [ci-dessous](#quel-lanceur-est-retenu-et-dans-quel-état-le-réglage-se-trouve-t-il-) |
| Séquence | sequenceDiagram (UML) | Qui voit le chemin du lanceur, et qui ne voit que son existence ? | Intégrations MINOS et NEXUS, Socle applicatif, CLI et câblage, API HTTP locale et distante, Serveur MCP | R3 | [ci-dessous](#qui-voit-le-chemin-du-lanceur-et-qui-ne-voit-que-son-existence-) |
| Composants | flowchart (composants, adaptation UML) | Quelles classes résolvent les réglages d'un pair, et qui les emploie ? | Socle applicatif, Intégrations MINOS et NEXUS | R1, R2 | [`mcp-peer-settings-resolution`](mcp-peer-settings-resolution.md#quelles-classes-résolvent-les-réglages-dun-pair-et-qui-les-emploie-) |
| Classes | classDiagram (UML) | Quel type porte les réglages, leur état et leurs bornes ? | Socle applicatif, Intégrations MINOS et NEXUS | R1, R2 | [`mcp-peer-settings-resolution`](mcp-peer-settings-resolution.md#quel-type-porte-les-réglages-leur-état-et-leurs-bornes-) |

Non applicables : états (l'état d'un réglage est calculé une fois, sans transition ; l'activité le montre) ; persistance (rien n'est
écrit) ; paquets (aucune frontière nouvelle) ; cas d'utilisation, déploiement et contexte (aucun acteur ni nœud nouveau).

### Quel lanceur est retenu, et dans quel état le réglage se trouve-t-il ?

Type : activité (organigramme, adaptation UML) · Existant vérifié (`PeerLaunchSettingsResolver`,
`PeerLaunchSettings.state`) · Exigences R1, R2.

```mermaid
flowchart TD
    A{"lanceur configuré ?<br/>(propriété, sinon variable)"} -- non --> B{"java.home porte<br/>bin/java(.exe) ?"}
    B -- oui --> D["lanceur du runtime, absolu"]
    B -- non --> E["erreur : runtime sans lanceur"]
    A -- oui --> F{"chemin absolu ?"}
    F -- non --> G["erreur : must be an absolute path"]
    F -- oui --> H{"fichier exécutable existant<br/>(après toRealPath) ?"}
    H -- non --> I["erreur : not an executable file"]
    H -- oui --> J["fichier réel retenu"]
    E --> X["state = INVALID<br/>aucun pair démarré"]
    G --> X
    I --> X
    D --> Y{"JAR configuré ?"}
    J --> Y
    Y -- oui --> Z["state = CONFIGURED"]
    Y -- non --> W["state = DISABLED"]
```

R1 est la branche sans lanceur configuré, R2 les branches de refus. Simplifications : l'erreur « runtime sans lanceur »
n'est levée que si un JAR est configuré, et d'autres erreurs (JAR, délai) mènent aussi à `INVALID`.

### Qui voit le chemin du lanceur, et qui ne voit que son existence ?

Type : séquence UML · Existant vérifié (`IntegrationStatusDisclosure`, `IntegrationStatusViews`,
`MorpheusAugmentedContextMcpTools`) · Exigence R3.

```mermaid
sequenceDiagram
    actor L as Opérateur local
    actor X as Client HTTP ou MCP
    participant C as CLI
    participant A as Adaptateur HTTP ou MCP
    participant I as Runtime d'intégration
    participant D as IntegrationStatusDisclosure
    L->>C: statut d'une intégration
    C->>I: status()
    I-->>C: détails avec javaCommand
    C-->>L: chemin du lanceur affiché
    X->>A: statut ou contexte augmenté
    A->>I: status() ou build(requête)
    I-->>A: détails avec javaCommand
    A->>D: project(statut)
    alt clé d'emplacement (LOCATION_KEYS)
        D-->>A: javaCommandConfigured, sans le chemin
    else autre valeur qui nomme un emplacement
        D-->>A: valeur écartée
    end
    A-->>X: aucun chemin du serveur
```

La projection est appliquée par l'adaptateur HTTP, local comme distant, et par les outils MCP de contexte augmenté. La
CLI ne l'appelle pas : c'est la vue locale que R3 demande.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Écart de libellé, R3.** Le scénario « The remote view gains nothing » parle de
  « l'allowlist of remote-safe detail keys » ; cette liste (`REMOTE_SAFE_DETAIL_KEYS`) appartient aux vues des plugins
  providers (`ProviderPluginViews`), pas au statut des intégrations. Le mécanisme réel est
  `IntegrationStatusDisclosure.LOCATION_KEYS`. Aucun test n'affirme que cette liste « reste inchangée ».
  `[PROPOSITION]` Reformuler le scénario par un changement de spec.
- `[EXISTANT VÉRIFIÉ]` R2 dit que l'erreur « names the setting » ; les messages nomment le pair, pas la propriété ni
  la variable.
- `[EXISTANT VÉRIFIÉ]` Comportements testés absents de la spec : un lanceur écrit sans `.exe` est accepté sous Windows
  si le fichier `.exe` voisin existe ; toutes les erreurs sont rapportées, pas seulement la dernière ; un lanceur
  configuré sans JAR rend l'intégration `INVALID`.
- `[EXISTANT VÉRIFIÉ]` Le scénario du lien symbolique n'est prouvé qu'hors Windows (`@EnabledOnOs({LINUX, MAC})`) ;
  « no process is started » n'a pas de test direct (l'intégration n'est pas activée, et la passerelle refuse de
  démarrer une intégration non activée).
- `[EXISTANT VÉRIFIÉ]` La résolution commune aux deux pairs a sa propre page :
  [`mcp-peer-settings-resolution`](mcp-peer-settings-resolution.md).

## Traçabilité

Abréviations : `M` = `MinosPeerLauncherResolutionTest`, `N` = `NexusPeerLauncherResolutionTest` (mêmes noms de
méthodes), `R` = `PeerLaunchSettingsResolverTest`.

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The default names no bare command | organigramme | archive `2026-10-30-resolve-the-peer-java-command-without-the-path` | [`M`](../../../morpheus-integration-minos/src/test/java/com/morpheus/integration/minos/MinosPeerLauncherResolutionTest.java), [`N`](../../../morpheus-integration-nexus/src/test/java/com/morpheus/integration/nexus/NexusPeerLauncherResolutionTest.java)`#withoutAConfiguredLauncherThePeerRunsOnTheRuntimeOfThisJvm` ; [`PeerLauncherArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PeerLauncherArchitectureTest.java)`#theOnlyBareLauncherNamesAreTheTwoFilesLookedForUnderTheRuntime` |
| R1 | A manipulated PATH changes nothing | organigramme | idem | `M`, `N#aSearchPathThatNamesAnotherJavaFirstChangesNothing` |
| R2 | A bare name is refused | organigramme | idem | `M`, `N#aBareCommandIsRefusedBecauseItWouldBeLookedUpOnTheSearchPath` ; [`R`](../../../morpheus-application/src/test/java/com/morpheus/application/security/PeerLaunchSettingsResolverTest.java)`#aLauncherTheSearchPathWouldResolveIsRefused` |
| R2 | A relative path is refused | organigramme | idem | `M`, `N#aRelativePathIsRefused` |
| R2 | A missing file or a directory is refused | organigramme | idem | `M`, `N#aMissingFileAndADirectoryAreRefused` |
| R2 | A link is resolved, and the real file is what runs | organigramme | idem | `M`, `N#aLinkIsResolvedAndTheRealFileIsWhatWouldRun` (Linux et macOS seulement) ; `R#aConfiguredLauncherIsLaunchedFromItsRealFile` |
| R2 | (parité des deux pairs) | — | spec `mcp-peer-settings-resolution` | [`McpPeerSettingsResolutionArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/McpPeerSettingsResolutionArchitectureTest.java)`#bothPeersResolveTheSameInputsAlike` |
| R3 | The remote view gains nothing | séquence | archive ci-dessus | [`IntegrationStatusDisclosureTest`](../../../morpheus-application/src/test/java/com/morpheus/application/context/IntegrationStatusDisclosureTest.java)`#noValueOfAProjectedStatusNamesAServerLocation` ; [`IntegrationStatusViewsTest`](../../../morpheus-api/src/test/java/com/morpheus/api/IntegrationStatusViewsTest.java)`#serverLaunchLocationsAreReportedAsConfiguredWithoutBeingNamed` ; vue locale : `MinosIntegrationRuntimeTest#anAbsentConfigurationIsReportedDisabledAndRegistersNoResolver` (côté NEXUS, `NexusIntegrationRuntimeTest#anAbsentConfigurationIsDisabledAndBuildsAnExplicitAbsence` ne lit pas `javaCommand`) |

## Sources

- Règle de sécurité du dépôt : `.claude/rules/security.md`, section « Processus MCP externes ».
- Page développeur : [`../INTEGRATIONS.md`](../INTEGRATIONS.md).
