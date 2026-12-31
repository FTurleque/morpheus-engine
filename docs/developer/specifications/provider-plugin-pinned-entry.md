# Entrée épinglée du code de plugin provider (`provider-plugin-pinned-entry`)

Spec de référence : [`openspec/specs/provider-plugin-pinned-entry/spec.md`](../../../openspec/specs/provider-plugin-pinned-entry/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` ; R6 et R7 ajoutées par l'archive
`2026-12-18-build-the-probe-worker-classpath-from-the-launcher-classpath-only`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le code d'un plugin provider est du code tiers. La capacité fixe par quelle porte il s'exécute, ce que cette porte
refuse avant toute lecture, ce que le chargeur de classes voit, et comment le build garde ces propriétés.

- **Acteurs** : `ProviderPluginService.probe` (seule entrée publique), `ProviderPluginActivator` et
  `ProviderPluginActivation` (non publics, dans `morpheus-provider-sdk`), `ExternalJarIntegrity` (pin, copie vérifiée).
- **Inclus** : la visibilité des entrées, les refus d'un pin absent, vide ou mal formé, le chargement de la copie
  vérifiée, la citation de ces refus dans la règle de sécurité du dépôt.
- **Exclus** : la découverte (métadonnées seules), le cycle de vie du sous-arbre de processus du worker du probe
  (son classpath est couvert par R6 et R7), l'exposition remote-only et ADMIN du probe. Ces propriétés relèvent de
  [`SEC-0173`](../../architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) et de
  `.claude/rules/security.md`.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Provider plugin code SHALL be reachable only through the pinned probe | `probe` est la seule entrée publique et prend le pin ; activateur et activation non publics ; une seule surcharge d'`activate`, avec pin ; aucun `@Deprecated` ; le build échoue sinon | `[EXIGENCE]` |
| R2 | The probe SHALL refuse a missing pin by name before reading the plugin directory | pin nul ou blanc : refus nommé, avant lecture du répertoire | `[EXIGENCE]` |
| R3 | Activation SHALL refuse a missing or malformed pin by name before reading the JAR | pin absent ou mal formé refusé par nom, sans copie ni chargeur ; pin bien formé mais faux : refus d'intégrité avant tout chargement de classe | `[EXIGENCE]` |
| R4 | Activation SHALL load the verified copy or nothing | le chargeur ne lit que la copie préparée, jamais le chemin d'origine | `[EXIGENCE]` |
| R6 | Le worker du probe DOIT être lancé avec le classpath de la JVM hôte seulement | le `-cp` de la JVM enfant vient d'un fournisseur ; la production lit `java.class.path` et rien d'autre ; vide ou absent : refus nommé « current JVM classpath is unavailable », sans processus | `[EXIGENCE]` |
| R7 | Aucune source principale NE DOIT lire une propriété de l'outillage de test | aucune source de `src/main/java` du réacteur ne nomme une propriété `surefire.` ; les sources de test gardent leur lecture | `[EXIGENCE]` |
| R5 | The security rule SHALL cite what is enforced | la règle de sécurité et sa commande d'audit citent les tests qui tiennent le pin, pas un message que le chemin d'activation ne produit pas | `[EXIGENCE]` |

## Comportement détaillé

### Entrées et refus

| Entrée | Visibilité | Pin absent ou blanc | Pin mal formé | Pin faux |
|---|---|---|---|---|
| `ProviderPluginService.probe(Path, String, Path, String)` | publique, unique surcharge | `IllegalArgumentException` « provider plugin probe requires a trusted SHA-256 pin » | refus de `ExternalJarIntegrity.normalizeSha256` | diagnostic `PLUGIN_INTEGRITY_VERIFICATION_FAILED` dans le résultat du probe |
| `ProviderPluginActivator.activate(ProviderPluginCandidate, String)` | non publique, unique surcharge | `IllegalArgumentException` « provider plugin activation requires a trusted SHA-256 pin » | « expected SHA-256 must contain exactly 64 hexadecimal characters » | refus « integrity mismatch » avant tout chargeur |

- `[EXISTANT VÉRIFIÉ]` Dans `probe`, le test du pin précède `discovery.discover` ; il suit seulement la validation des
  arguments non nuls et de `pluginId`. Le pin est normalisé avant la découverte.
- `[EXISTANT VÉRIFIÉ]` Le parent vérifie le pin (`ExternalJarIntegrity.verifySha256`) pour un diagnostic précis, puis
  l'enfant le vérifie de nouveau avant de charger : un échange de fichier entre les deux ne contourne pas le pin.
- `[EXISTANT VÉRIFIÉ]` `activatePinned` appelle `ExternalJarIntegrity.stageVerifiedCopy(candidate.jarPath(), trustedSha256)`
  et ne construit le `URLClassLoader` que sur le chemin renvoyé. Aucune expression ne retombe sur `candidate.jarPath()`.
- `[EXISTANT VÉRIFIÉ]` Un échec pendant l'exécution du code tiers (initialiseur statique, `LinkageError`, métadonnées
  discordantes) ferme le chargeur et supprime la copie préparée (`releaseLoaderAndStaging`) ; voir
  `ProviderPluginActivationCleanupTest`. Ce volet est hors de la spec.

### Classpath du worker (R6, R7)

`[EXISTANT VÉRIFIÉ]` `ProviderPluginProbeProcess.command` compose
`java.home/bin/java -Djava.io.tmpdir=<valeur du parent> -cp <classpath> ProviderPluginProbeWorker <jar> <espace> <pin> <résultat>`.
Le worker prépare ainsi sa copie du JAR dans le répertoire temporaire de MORPHEUS. Le classpath vient d'un
`Supplier<String>` que reçoit le constructeur complet de la classe (paquet seulement) ; les constructeurs de production
lui passent `java.class.path`, et une valeur nulle ou blanche lève `ProviderPluginProbeProcessException` « current JVM
classpath is unavailable » avant tout processus. Il n'y a plus de lecture de `surefire.test.class.path` dans le code
principal : les tests qui lancent un vrai probe sous Surefire passent un fournisseur qui la lit dans leur propre source
(`ProbeTestClasspath`). `MainSourcesReadNoTestHarnessPropertyArchitectureTest` refuse, par texte, le littéral `"surefire.`
dans toute source de `src/main/java` ; la recherche d'une propriété dont le nom serait construit reste à la revue.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Paquets | paquets (flowchart) | Quels modules voient le SPI, et lesquels voient l'hôte ? | Providers et plugins, CLI et câblage, API HTTP locale et distante | R1 | [ci-dessous](#quels-modules-voient-le-spi-et-lesquels-voient-lhôte-) |
| Déploiement | déploiement (flowchart) | Dans quel processus chaque partie tourne-t-elle ? | Providers et plugins | R1, R4, R6 | [ci-dessous](#dans-quel-processus-chaque-partie-tourne-t-elle-) |
| Séquence | séquence (sequenceDiagram) | Par quelle porte du code de plugin s'exécute-t-il, et où le pin est-il exigé ? | CLI et câblage, API HTTP locale et distante, Providers et plugins | R1 à R4 | [ci-dessous](#par-quelle-porte-du-code-de-plugin-sexécute-t-il-et-où-le-pin-est-il-exigé-) |
| Séquence | séquence (sequenceDiagram) | D'où vient le classpath de la JVM enfant du probe ? | Providers et plugins | R6 | [ci-dessous](#doù-vient-le-classpath-de-la-jvm-enfant-du-probe-) |
| Activité | activité (flowchart) | Comment le build tient-il la visibilité des entrées ? | Gates et preuves | R1, R4 | [ci-dessous](#comment-le-build-tient-il-la-visibilité-des-entrées-) |

Non applicables : composants (les vues de paquets et de déploiement montrent les mêmes parties) ; classes (la règle porte sur la
visibilité, que la vue des paquets et la table des entrées montrent) ; états (une activation s'ouvre et se ferme dans un
seul probe) ; persistance (aucune table) ; cas d'utilisation (une seule action, le probe) ; contexte (l'auteur du plugin
n'échange rien à l'exécution).

### Quels modules voient le SPI, et lesquels voient l'hôte ?

Type : paquets · Existant vérifié (imports des sources principales, `ProviderPluginSpiArchitectureTest`, `ProviderPluginTrustBoundaryContractTest`) · Exigence R1.

```mermaid
flowchart LR
    subgraph CLI["CLI et câblage"]
        PC["MorpheusProviderPluginCli"]
    end
    subgraph API["API HTTP locale et distante"]
        PA["MorpheusProviderPluginApiService"]
    end
    subgraph SDK["Providers et plugins : morpheus-provider-sdk"]
        subgraph HOST["com.morpheus.sdk.provider.host"]
            SV["ProviderPluginService<br/>publique, probe avec pin"]
            NP["ProviderPluginActivator<br/>ProviderPluginActivation<br/>non publiques"]
        end
        subgraph SPI["com.morpheus.sdk.provider : SPI"]
            T["MorpheusProviderPlugin<br/>ProviderPluginMetadata<br/>ProviderSdk"]
        end
    end
    REF["morpheus-provider-reference"]
    KIT["morpheus-provider-testkit"]
    MCP["Serveur MCP"]
    PC --> SV
    PA --> SV
    HOST -->|"dépend de"| SPI
    REF --> SPI
    KIT --> SPI
    REF -. "interdit" .-x HOST
    MCP -. "interdit" .-x SDK
```

Un plugin ne voit que le SPI. La CLI et l'API n'atteignent que `ProviderPluginService` : l'activateur et l'activation
n'ont pas de visibilité publique. Le serveur MCP n'atteint aucun paquet du SDK
(`AdapterSiblingArchitectureTest`).

### Dans quel processus chaque partie tourne-t-elle ?

Type : déploiement · Existant vérifié (`ProviderPluginProbeProcess`, `ProviderPluginProbeWorker`, `ProviderPluginActivator`) · Exigences R1, R4, R6.

```mermaid
flowchart LR
    subgraph POSTE["Compte système de MORPHEUS"]
        subgraph H["JVM hôte : launcher ou serveur"]
            S["ProviderPluginService"]
            P["ProviderPluginProbeProcess"]
        end
        subgraph E["JVM enfant : java.home/bin/java"]
            W["ProviderPluginProbeWorker"]
            A["ProviderPluginActivator"]
            C["URLClassLoader<br/>code du plugin"]
        end
        J[("JAR d'origine")]
        K[("copie vérifiée")]
        D[("répertoire privé<br/>probe-result.properties")]
    end
    S --> P
    P -->|"-cp de l'hôte, pin, environnement réduit"| W
    S -->|"vérifie le pin"| J
    W --> A
    A -->|"revérifie et copie"| J
    A -->|"écrit"| K
    C -->|"lit seule"| K
    W -->|"écrit le résultat"| D
    P -->|"lit puis supprime"| D
```

Le code du plugin ne tourne que dans la JVM enfant, bornée en temps et terminée par l'hôte. L'hôte reçoit un fichier de
résultat, jamais un objet du plugin. Les deux JVM tournent sous le même compte : cette frontière isole le cycle de vie et
l'environnement, ce n'est pas un bac à sable du système (SEC-0173).

### Par quelle porte du code de plugin s'exécute-t-il, et où le pin est-il exigé ?

Type : séquence · Existant vérifié (`ProviderPluginService.probe`, `ProviderPluginActivator.activate`) · Exigences R1 à R4.

```mermaid
sequenceDiagram
    participant H as Hôte (CLI, API)
    participant S as ProviderPluginService
    participant I as ExternalJarIntegrity
    participant W as ProviderPluginProbeWorker (enfant)
    participant A as ProviderPluginActivator
    H->>S: probe(répertoire, id, espace, pin)
    alt pin nul ou blanc (R2)
        S-->>H: IllegalArgumentException, avant toute découverte
    else pin présent
        S->>I: normalizeSha256(pin)
        S->>S: découverte, métadonnées seules
        S->>I: verifySha256(jar, pin)
        alt empreinte différente
            S-->>H: PLUGIN_INTEGRITY_VERIFICATION_FAILED
        else empreinte égale
            S->>W: lancement avec le pin
            W->>A: activate(candidat, pin)
            A->>I: stageVerifiedCopy(jar, pin), refus si absent, mal formé ou faux (R3)
            I-->>A: copie vérifiée
            A->>A: URLClassLoader sur la copie seule (R4)
            W-->>S: fichier de résultat
            S-->>H: résultat du probe
        end
    end
```

L'hôte n'atteint jamais l'activateur : le code du plugin ne s'exécute que dans le worker (R1). Le pin est exigé à
l'entrée du probe, revérifié par le parent, puis revérifié par l'activateur dans l'enfant.

### D'où vient le classpath de la JVM enfant du probe ?

Type : séquence · Existant vérifié (`ProviderPluginProbeProcess.command`) · Exigence R6.

```mermaid
sequenceDiagram
  participant S as ProviderPluginService
  participant P as ProviderPluginProbeProcess
  participant C as JVM enfant (ProviderPluginProbeWorker)
  S->>P: probe(candidat, espace, pin)
  P->>P: classpath = fournisseur injecté (production : java.class.path)
  alt classpath absent ou vide
    P-->>S: ProviderPluginProbeProcessException "current JVM classpath is unavailable"
  else classpath présent
    P->>C: java.home/bin/java -Djava.io.tmpdir=... -cp classpath ProviderPluginProbeWorker ...
    C-->>P: fichier de résultat
  end
```

Le classpath a une seule source en production. Son absence est constatée avant `ProcessBuilder.start` ;
`ProviderPluginService` en fait un diagnostic `PLUGIN_ACTIVATION_OR_PROBE_FAILED` qui porte ce message.

### Comment le build tient-il la visibilité des entrées ?

Type : activité · Existant vérifié (`ProviderPluginTrustBoundaryContractTest`, `ExternalCodeTrustBoundaryArchitectureTest`) · Exigences R1, R4.

```mermaid
flowchart LR
    R1["ArchUnit sur les classes compilées<br/>activateur et activation non publics<br/>une seule activate, une seule probe publique<br/>aucun Deprecated"] --> B["build"]
    R4["texte de ProviderPluginActivator<br/>ni orElse(candidate.jarPath())<br/>ni Deprecated"] --> B
```

La règle de bytecode tient la forme ; le texte tient ce qu'une règle ne voit pas (un repli écrit sur une ligne).

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` `ProviderPluginProbeWorker` est une classe publique : la JVM enfant la lance par son `main`. Elle
  prend le pin en argument et passe par `ProviderPluginActivator`, donc n'ouvre pas de porte sans pin ; R1 ne la nomme pas.
- `[EXISTANT VÉRIFIÉ]` **Ordre du refus du probe.** R2 dit « avant de lire le répertoire ». `ProviderPluginServicePinTest`
  passe un répertoire temporaire existant et vide : un probe qui lirait ce répertoire avant de refuser passerait aussi.
  **Preuve manquante** pour l'ordre (il faudrait un répertoire inexistant ou illisible).
- `[EXISTANT VÉRIFIÉ]` Le scénario « A public activator fails the build » (le build échoue et nomme la classe ou la
  méthode) est tenu par les messages de `ProviderPluginTrustBoundaryContractTest#theOnlyPublicEntryToPluginCodeIsThePinnedProbe` ;
  aucun test ne produit la violation pour constater l'échec (c'est la preuve manuelle exigée par `.claude/rules/architecture-enforcement.md`).
- `[EXISTANT VÉRIFIÉ]` R5 : [`SecurityAuditCommandAnchorsTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SecurityAuditCommandAnchorsTest.java)
  tient les deux messages que `.claude/commands/security-audit.md` attend de `ProviderPluginService` et de
  `ProviderPluginActivator`. Aucun test ne compare le texte de `.claude/rules/security.md` aux messages produits : la revue
  le lit. Les deux pages citent les tests et les deux messages
  exacts, et `ProviderPluginServicePinTest` / `ProviderPluginActivatorTest` obtiennent ces messages de l'entrée épinglée.
- `[EXISTANT VÉRIFIÉ]` Le nom de l'activateur dans R1 désigne une classe non publique ; sa méthode `activate` n'est
  donc atteinte que par les tests du paquet et par le worker.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The activator is not public | paquets, déploiement, activité | archive `2026-10-29-remove-the-unpinned-plugin-entry-points` | [`ProviderPluginTrustBoundaryContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m22/ProviderPluginTrustBoundaryContractTest.java)`#theOnlyPublicEntryToPluginCodeIsThePinnedProbe` |
| R1 | A public activator fails the build | flowchart | idem | même test (messages d'échec nommant la classe et la méthode) ; **preuve manquante** pour l'échec constaté |
| R2 | Probe without a pin | séquence | idem | [`ProviderPluginServicePinTest`](../../../morpheus-provider-sdk/src/test/java/com/morpheus/sdk/provider/host/ProviderPluginServicePinTest.java)`#aProbeWithoutAPinIsRefusedByName`, `#aProbeWithABlankPinIsRefusedByName` ; ordre avant lecture du répertoire : **preuve manquante** |
| R3 | No pin | séquence | idem | [`ProviderPluginActivatorTest`](../../../morpheus-provider-sdk/src/test/java/com/morpheus/sdk/provider/host/ProviderPluginActivatorTest.java)`#aMissingPinIsRefusedByNameBeforeAnyCopyIsStaged`, `#aBlankPinIsRefusedByNameBeforeAnyCopyIsStaged` |
| R3 | A pin of the wrong shape | séquence | idem | `ProviderPluginActivatorTest#aPinOfTheWrongShapeIsRefusedWithTheExpectedShapeBeforeAnyCopyIsStaged` |
| R3 | A pin that does not match | séquence | idem | `ProviderPluginActivatorTest#rejectsDigestMismatchBeforeCreatingPluginClassLoader` |
| R4 | No fallback to the original file | déploiement, activité | idem | [`ExternalCodeTrustBoundaryArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ExternalCodeTrustBoundaryArchitectureTest.java)`#executablePluginActivationStaysPinnedStagedAndFailClosed` |
| R6 | Une propriété d'outillage de test posée au lanceur est ignorée | séquence du classpath, déploiement | archive `2026-12-18-build-the-probe-worker-classpath-from-the-launcher-classpath-only` (D1) | `ProviderPluginProbeCommandTest#theChildClasspathIsTheHostClasspathWhateverTheTestHarnessSets`, `#aClasspathSupplierChoosesTheChildClasspathAndNothingElseDoes` ; la propriété n'est pas posée par un test (elle serait en course avec ceux qui la lisent) : la lecture est refusée par R7 |
| R6 | Classpath de l'hôte indisponible | séquence | idem | `ProviderPluginProbeCommandTest#anEmptyHostClasspathIsRefusedByNameAndNoResultFileIsWritten` |
| R6 | Non-régression : un vrai probe | séquence | idem | `ProviderPluginProcessRoundTripTest`, `ProviderPluginProcessIsolationTest` (fournisseur de test) |
| R7 | Une lecture de propriété Surefire dans le code principal fait échouer le build | — | idem (D2) | `MainSourcesReadNoTestHarnessPropertyArchitectureTest#noMainSourceReadsASurefireProperty` ; rouge avant le correctif sur `ProviderPluginProbeProcess.java:260` |
| R7 | Les sources de test gardent leur lecture | — | idem | `#aMainSourceNamingASurefirePropertyIsReportedWithItsLineAndATestSourceIsNot` |
| R5 | The cited message is one the product says | — | idem | `ProviderPluginServicePinTest#aProbeWithoutAPinIsRefusedByName` et `ProviderPluginActivatorTest#aMissingPinIsRefusedByNameBeforeAnyCopyIsStaged` ; [`ProviderPluginPlatformContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m22/ProviderPluginPlatformContractTest.java) sur le JAR de référence ; citation dans la commande : `SecurityAuditCommandAnchorsTest` ; dans la règle : revue |

## Sources

- ADR : [SEC-0173](../../architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md).
- Règle du dépôt : `.claude/rules/security.md`, section « Plugins providers (M22) » ; commande `.claude/commands/security-audit.md`.
- Archive OpenSpec : `2026-10-29-remove-the-unpinned-plugin-entry-points`, `2026-10-29-forbid-adapter-dependencies-from-the-provider-sdk`.
- Pages liées : [`mcp-peer-launch-command.md`](mcp-peer-launch-command.md) (autre frontière de code externe).
