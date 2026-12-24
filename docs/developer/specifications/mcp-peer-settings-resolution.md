# Résolution des réglages d'un pair MCP (`mcp-peer-settings-resolution`)

Spec de référence : [`openspec/specs/mcp-peer-settings-resolution/spec.md`](../../../openspec/specs/mcp-peer-settings-resolution/spec.md)
· Relevé du 2026-12-24 sur `9edf499a`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Comment les réglages de lancement d'un pair MCP (MINOS, NEXUS) sont lus dans l'environnement et les propriétés JVM, de la
même façon pour chaque pair, et ce qui refuse une intégration qui les résout elle-même.

- **Acteurs** : opérateur qui configure une intégration ; mainteneur qui durcit une validation ou ajoute un pair.
- **Inclus** : chemin du JAR et son empreinte SHA-256, lanceur, répertoire du pair, borne d'une requête ; priorité des
  sources ; états et textes de refus ; comparaison des deux pairs.
- **Exclus** : le choix du lanceur et l'exposition de son chemin (voir
  [`mcp-peer-launch-command`](mcp-peer-launch-command.md)) ; l'ouverture et la fermeture du pair (voir
  [`mcp-peer-gateway-lifecycle`](mcp-peer-gateway-lifecycle.md)) ; la documentation des variables (voir
  [`launch-environment-disclosure`](launch-environment-disclosure.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The launch settings of every MCP peer SHALL be resolved by one implementation | une seule résolution, paramétrée par le pair ; une intégration n'apporte que des noms | `[EXIGENCE]` |
| R2 | The resolution SHALL keep every existing setting, state and refusal | noms, priorité, bornes, trois états et empreinte obligatoire conservés ; une mauvaise configuration n'empêche pas MORPHEUS de démarrer | `[EXIGENCE]` |
| R3 | The two peers SHALL be compared on the same inputs | une table d'entrées résolue pour chaque pair ; toute différence autre que le nom échoue | `[EXIGENCE]` |
| R4 | An integration SHALL NOT resolve a launch setting itself | un type de réglages qui lit un fichier, vérifie l'empreinte ou porte un lanceur nu est refusé | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`morpheus-application/src/main/java/com/morpheus/application/security/`) :

- **Paramètre** (`PeerLaunchSettingsResolver.Peer`) : `Peer.named("MINOS")` donne les préfixes `morpheus.minos` et
  `MORPHEUS_MINOS` ; de même pour NEXUS. Un nom blanc est refusé.
- **Noms des réglages**, dérivés des deux préfixes :

  | Réglage | Propriété JVM | Variable d'environnement |
  |---|---|---|
  | JAR du pair | `<préfixe>.jar` | `<PRÉFIXE>_JAR` |
  | Empreinte SHA-256 | `<préfixe>.jar.sha256` | `<PRÉFIXE>_JAR_SHA256` |
  | Lanceur Java | `<préfixe>.java` | `<PRÉFIXE>_JAVA` |
  | Répertoire du pair | `<préfixe>.home` | `<PRÉFIXE>_HOME` |
  | Borne d'une requête, en secondes | `<préfixe>.timeoutSeconds` | `<PRÉFIXE>_TIMEOUT_SECONDS` |

- **Priorité** : la propriété JVM l'emporte sur la variable. Une valeur blanche compte comme absente.
- **Bornes** : `PeerLaunchSettings.DEFAULT_TIMEOUT_SECONDS` et `MAX_TIMEOUT_SECONDS` ; lire les constantes. Une borne
  refusée laisse la valeur par défaut.
- **Refus** : chacun s'ajoute à une liste, et `configurationError` les joint par `; `. Aucun ne lève d'exception hors de la
  résolution. Avec `<PAIR>` le nom du pair :

  | Entrée | Texte |
  |---|---|
  | JAR absent du disque ou répertoire | `<PAIR> JAR is not a file: <chemin>` |
  | empreinte malformée ou différente | `<PAIR> JAR integrity verification failed: <raison>` |
  | empreinte sans JAR | `<PAIR> JAR SHA-256 pin requires <variable>/<propriété>` |
  | chemin que le système ne sait pas lire | `invalid <PAIR> path: <entrée>` |
  | lanceur refusé | textes de [`mcp-peer-launch-command`](mcp-peer-launch-command.md) |
  | borne non numérique | `invalid <PAIR> timeout: <valeur>` |
  | borne hors plage | `<PAIR> timeout must be between 1 and <maximum> seconds` |

- **États** (`PeerLaunchSettings.state()`) : `INVALID` si une erreur existe ; sinon `CONFIGURED` si un JAR est retenu ;
  sinon `DISABLED`. `enabled()` exige `CONFIGURED` **et** une empreinte : un JAR sans empreinte est valide, et rien
  n'est lancé.
- **Types des intégrations** : `MinosIntegrationSettings` et `NexusIntegrationSettings` déclarent les noms de leurs
  réglages et délèguent. Leur constructeur compact construit un `PeerLaunchSettings` : un lanceur non absolu ou une borne
  hors plage ne peut pas y entrer non plus.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles classes résolvent les réglages d'un pair, et qui les emploie ? | Socle applicatif, Intégrations MINOS et NEXUS, CLI et câblage | R1, R4 | [ci-dessous](#quelles-classes-résolvent-les-réglages-dun-pair-et-qui-les-emploie-) |
| Séquence | sequenceDiagram (UML) | Comment une configuration est-elle résolue, et que devient une valeur refusée ? | Socle applicatif, Intégrations MINOS et NEXUS | R1, R2 | [ci-dessous](#comment-une-configuration-est-elle-résolue-et-que-devient-une-valeur-refusée-) |
| Classes | classDiagram (UML) | Quel type porte les réglages, leur état et leurs bornes ? | Socle applicatif, Intégrations MINOS et NEXUS | R1, R2, R4 | [ci-dessous](#quel-type-porte-les-réglages-leur-état-et-leurs-bornes-) |
| Activité | flowchart (activité, adaptation UML) | Que compare le build entre les deux pairs ? | Gates et preuves | R3, R4 | [ci-dessous](#que-compare-le-build-entre-les-deux-pairs-) |
| Activité | flowchart (activité, adaptation UML) | Quel lanceur est retenu, et dans quel état le réglage se trouve-t-il ? | Socle applicatif | R2 | [`mcp-peer-launch-command`](mcp-peer-launch-command.md#quel-lanceur-est-retenu-et-dans-quel-état-le-réglage-se-trouve-t-il-) |

Non applicables : états (l'état est calculé une fois à partir des réglages, sans transition) ; persistance (rien n'est écrit) ; paquets
(aucune frontière nouvelle, la vue de composants montre le sens des dépendances) ; cas d'utilisation, déploiement et contexte (aucun acteur ni nœud nouveau).

### Quelles classes résolvent les réglages d'un pair, et qui les emploie ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R4.

```mermaid
flowchart LR
    CLI["MorpheusMain, commandes CLI<br/>environnement et propriétés"]
    subgraph INT["intégrations"]
        MR["MinosIntegrationRuntime"]
        NR["NexusIntegrationRuntime"]
        MS["MinosIntegrationSettings<br/>noms MINOS"]
        NS["NexusIntegrationSettings<br/>noms NEXUS"]
    end
    subgraph SEC["application.security"]
        R["PeerLaunchSettingsResolver"]
        P["PeerLaunchSettings"]
        J["ExternalJarIntegrity"]
    end
    CLI --> MR
    CLI --> NR
    MR --> MS
    NR --> NS
    MS --> R
    NS --> R
    MS --> P
    NS --> P
    R --> P
    R --> J
    P --> J
    MS -.->|"refusé"| J
    NS -.->|"refusé"| J
```

Une validation ajoutée au résolveur vaut pour les deux pairs sans toucher aux intégrations. Les flèches pointillées sont
refusées par le build, comme un accès au système de fichiers depuis un type de réglages.

### Comment une configuration est-elle résolue, et que devient une valeur refusée ?

Type : séquence UML · Existant vérifié (`PeerLaunchSettingsResolver.resolve`) · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant I as Runtime d'intégration
    participant S as Réglages du pair
    participant R as PeerLaunchSettingsResolver
    participant J as ExternalJarIntegrity
    participant P as PeerLaunchSettings
    I->>S: resolve(environnement, propriétés)
    S->>R: resolve(PEER, environnement, propriétés)
    R->>R: lire cinq réglages, propriété puis variable
    alt JAR et empreinte présents
        R->>J: verifySha256(JAR, empreinte)
        alt empreinte refusée
            J-->>R: IllegalArgumentException
            R->>R: ajouter le refus, JAR non retenu
        else empreinte vérifiée
            J-->>R: chemin du JAR
        end
    else empreinte sans JAR
        R->>R: ajouter le refus qui nomme les deux réglages
    end
    R->>R: lanceur, puis borne, refus ajoutés
    R->>P: new PeerLaunchSettings(réglages, refus joints)
    P-->>S: réglages bien formés, même en cas de refus
    S-->>I: DISABLED, CONFIGURED ou INVALID
```

Un refus ne lève rien vers le runtime : MORPHEUS démarre, et le statut de l'intégration porte l'erreur. Le lanceur du
runtime et la borne par défaut remplacent les valeurs refusées. La passerelle vérifie l'empreinte une seconde fois, sur la
copie qu'elle lance.

### Quel type porte les réglages, leur état et leurs bornes ?

Type : classes UML · Existant vérifié · Exigences R1, R2, R4.

```mermaid
classDiagram
    class PeerLaunchSettingsResolver {
        +resolve(Peer, Map, Properties)$ PeerLaunchSettings
    }
    class Peer {
        <<record>>
        String name
        String propertyPrefix
        String environmentPrefix
        +named(String)$ Peer
    }
    class PeerLaunchSettings {
        <<record>>
        Optional~Path~ jarPath
        String javaCommand
        Optional~Path~ homeDirectory
        Duration timeout
        Optional~String~ jarSha256
        Optional~String~ configurationError
        +state() State
        +enabled() boolean
    }
    class State {
        <<enumeration>>
        DISABLED
        CONFIGURED
        INVALID
    }
    class MinosIntegrationSettings {
        <<record>>
        +resolve(Map, Properties)$ MinosIntegrationSettings
    }
    class NexusIntegrationSettings {
        <<record>>
        +resolve(Map, Properties)$ NexusIntegrationSettings
    }
    PeerLaunchSettingsResolver ..> Peer
    PeerLaunchSettingsResolver ..> PeerLaunchSettings
    PeerLaunchSettings --> State
    MinosIntegrationSettings ..> PeerLaunchSettings
    NexusIntegrationSettings ..> PeerLaunchSettings
    MinosIntegrationSettings ..> PeerLaunchSettingsResolver
    NexusIntegrationSettings ..> PeerLaunchSettingsResolver
```

`PeerLaunchSettings` porte les invariants : lanceur absolu, borne dans la plage, empreinte bien formée. Les deux records
des intégrations ont les six mêmes composants et leur propre énumération d'états, traduite de `State`.

### Que compare le build entre les deux pairs ?

Type : activité (organigramme, adaptation UML) · Existant vérifié (`McpPeerSettingsResolutionArchitectureTest`) ·
Exigences R3, R4.

```mermaid
flowchart TD
    A["constantes publiques<br/>des deux types de réglages"] --> B{"mêmes noms, au nom<br/>du pair près ?"}
    B -- non --> X1["échec : réglage nommé"]
    B -- oui --> C["table d'entrées résolue<br/>pour MINOS et NEXUS"]
    C --> D{"mêmes résultats, au nom<br/>du pair près ?"}
    D -- non --> X2["échec : entrée et deux résultats"]
    D -- oui --> E{"la table couvre chaque état,<br/>chaque réglage malformé, chaque borne ?"}
    E -- non --> X3["échec : ligne en défaut"]
    E -- oui --> OK["pairs équivalents"]
    F["bytecode des types de réglages"] --> G{"dépend du système de fichiers<br/>ou d'ExternalJarIntegrity ?"}
    G -- oui --> X4["échec : type nommé"]
    G -- non --> OK
```

Chaque losange est un test distinct ; l'ordre de lecture n'est pas un ordre d'exécution. Un lanceur nu (`java`) est refusé
par un autre test, `PeerLauncherArchitectureTest`, qui lit le texte des quatre sources.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` R4 dit que le contrôle nomme « the type » qui porte un lanceur nu ; `PeerLauncherArchitectureTest`
  nomme le chemin du fichier source.
- `[EXISTANT VÉRIFIÉ]` Un pair nommé seulement par ses constantes ne suffit pas pour entrer dans la comparaison : la liste
  des pairs comparés est écrite dans le test. Une troisième intégration y serait à ajouter à la main.
- `[EXISTANT VÉRIFIÉ]` Le scénario « The existing suites » décrit une migration achevée (« after the change ») ; la règle
  permanente est tenue par les suites des deux intégrations.
- `[EXISTANT VÉRIFIÉ]` « MORPHEUS starts » n'a pas de test qui démarre le produit avec une configuration invalide : les
  tests prouvent que la résolution rend des réglages `INVALID` sans lever d'exception.
- `[EXISTANT VÉRIFIÉ]` Comportements testés absents de la spec : une valeur blanche compte comme absente ; tous les refus
  d'une configuration sont rapportés ensemble.

## Traçabilité

Abréviations : `R` = `PeerLaunchSettingsResolverTest`, `C` = `McpPeerSettingsResolutionArchitectureTest`. Archive =
`2026-11-10-resolve-both-mcp-peers-through-one-settings-resolver`.

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | The same malformed configuration for both peers | composants, séquence | Archive | [`R`](../../../morpheus-application/src/test/java/com/morpheus/application/security/PeerLaunchSettingsResolverTest.java)`#aJarThatIsNotAFileIsRefusedInTheSameWordsForEveryPeer` ; [`C`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/McpPeerSettingsResolutionArchitectureTest.java)`#bothPeersResolveTheSameInputsAlike` |
| R1 | A hardening is added once | composants | Archive | par construction : `C#theSettingsTypesOfTheIntegrationsResolveNothingThemselves` |
| R1 | (noms dérivés du pair) | classes | Archive | `R#theSettingNamesOfAPeerDeriveFromItsTwoPrefixes`, `#aPeerNamedAloneTakesThePrefixesEveryPeerHas`, `#aPeerWithoutANameIsRefused` |
| R2 | A pin without a JAR | séquence | Archive | `R#aPinWithoutAJarNamesBothSettingsOfThePeer` ; « MORPHEUS starts » : voir les écarts |
| R2 | A JAR without a pin | classes | Archive | `R#anUnpinnedJarIsValidAndStartsNothing` |
| R2 | A time bound out of range | séquence | Archive | `R#aTimeoutOutOfBoundsOrNotANumberIsRefusedAndTheDefaultIsRetained` |
| R2 | The existing suites | — | Archive | [`MinosIntegrationSettingsTest`](../../../morpheus-integration-minos/src/test/java/com/morpheus/integration/minos/MinosIntegrationSettingsTest.java), [`NexusIntegrationSettingsTest`](../../../morpheus-integration-nexus/src/test/java/com/morpheus/integration/nexus/NexusIntegrationSettingsTest.java) |
| R2 | A time bound at its maximum | classes | Archive | `R#bothBoundsOfTheTimeoutAreAccepted` |
| R2 | (configuration absente, priorité) | séquence | Archive | `R#anAbsentConfigurationDisablesThePeerWithoutError`, `#aPinnedJarEnablesThePeerAndPropertiesOverrideTheEnvironment` |
| R3 | One peer's settings type alters a result | activité | Archive | `C#bothPeersResolveTheSameInputsAlike`, `#theTableCoversEveryStateEveryMalformedSettingAndEveryBound` |
| R3 | A setting exists for one peer only | activité | Archive | `C#bothPeersDeclareTheSameSettings` |
| R4 | A path check pasted into one integration | activité | Archive | `C#theSettingsTypesOfTheIntegrationsResolveNothingThemselves` |
| R4 | A bare launcher returns | activité | Archive | [`PeerLauncherArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PeerLauncherArchitectureTest.java)`#theOnlyBareLauncherNamesAreTheTwoFilesLookedForUnderTheRuntime`, `#bothIntegrationsRefuseALauncherTheSearchPathWouldResolve` |

## Sources

- Changement d'origine : [`2026-11-10-resolve-both-mcp-peers-through-one-settings-resolver`](../../../openspec/changes/archive/2026-11-10-resolve-both-mcp-peers-through-one-settings-resolver/proposal.md).
- Décision : [ARCH-0181](../../architecture/adr/ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md), pairs lancés par MCP STDIO.
- Règle de sécurité du dépôt : `.claude/rules/security.md`, section « Processus MCP externes ».
- Page développeur : [`../INTEGRATIONS.md`](../INTEGRATIONS.md).
