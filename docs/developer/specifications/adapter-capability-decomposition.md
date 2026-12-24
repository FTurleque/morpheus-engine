# Commandes et outils servis par des classes de capacité (`adapter-capability-decomposition`)

Spec de référence : [`openspec/specs/adapter-capability-decomposition/spec.md`](../../../openspec/specs/adapter-capability-decomposition/spec.md)
· Relevé du 2026-11-03 sur `ef006fb7`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Où vit le comportement d'une commande CLI et d'un outil MCP, ce que peut contenir la classe qui distribue vers lui,
et ce qu'une extraction hors d'un distributeur doit laisser intact.

- **Acteurs** : mainteneur qui ajoute une commande ou un outil ; utilisateur de la CLI ; client MCP.
- **Inclus** : distributeurs (`com.morpheus.cli`, `com.morpheus.mcp.server`), classes de capacité
  (`com.morpheus.cli.command`, `com.morpheus.mcp`), revendication unique des mots publiés, racines de composition.
- **Exclus** : l'analyse des options et la ligne d'erreur (voir [`cli-argument-base`](cli-argument-base.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A CLI command and an MCP tool SHALL be served by a capability class, and a dispatch class SHALL hold no use case | un distributeur ne dépend d'aucun cas d'usage hors d'une liste exacte | `[EXIGENCE]`, `[DÉCISION]` ARCH-0149 |
| R2 | Every published command word and tool name SHALL be claimed by exactly one capability class | ni mot orphelin, ni mot revendiqué deux fois ; un mot inconnu reste refusé | `[EXIGENCE]` |
| R3 | An extraction from a dispatcher SHALL change no output, no exit code, no tool name and no payload | sorties, codes, noms et schémas identiques avant et après une extraction | `[EXIGENCE]` — règle de procédure, voir écarts |
| R4 | An extraction SHALL NOT add a composition root | aucune classe MCP ne gagne l'accès à un store concret ; la CLI passe par le port provider | `[EXIGENCE]`, `[DÉCISION]` ARCH-0162 |
| R5 | The embedded help of the CLI SHALL be written by the help branch alone | tout le texte de l'aide générale est écrit par `MorpheusCli`, le lanceur n'écrit rien sur la sortie standard | `[EXIGENCE]`, `[DÉCISION]` ARCH-0149 (décision 2) |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Distribution CLI** : `MorpheusMain.run` refuse d'abord un chemin non déclaré (`CliCommandPaths.refusalOf`), puis
  parcourt une liste ordonnée de capacités ; la première qui revendique le chemin le sert ; la branche par défaut
  (`MorpheusCli`) ne sert que l'aide, tout le texte de l'aide générale compris (usage, commandes de base, modes
  `mcp`/`api`/serveur distant et familles de commandes) : `MorpheusMain` n'écrit rien sur la sortie standard. `api` et
  `mcp` sont lancés avant la distribution.
- **Distribution MCP** : `MorpheusMcpServer.toolSpecifications(...)` assemble les outils des classes de capacité ; un
  outil du catalogue servi par aucune classe, ou par deux, empêche la construction du serveur
  (`IllegalStateException`).
- **Listes exactes** : `CLI_ALLOWANCE` et `MCP_ALLOWANCE` dans `DispatchersHoldNoUseCaseArchitectureTest` (types de
  l'application qu'un distributeur peut nommer) ; `COMPOSITION_ROOTS` dans `AdapterCompositionRootArchitectureTest`.
  Lire les listes dans les tests.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Comment un chemin de commande trouve-t-il la classe qui le sert ? | CLI et câblage | R1, R2, R5 | [ci-dessous](#comment-un-chemin-de-commande-trouve-t-il-la-classe-qui-le-sert-) |
| Composants | flowchart (composants, adaptation UML) | Que peut atteindre chaque catégorie de classe ? | CLI et câblage, Serveur MCP, Socle applicatif, Persistance, Providers et plugins | R1, R4 | [ci-dessous](#que-peut-atteindre-chaque-catégorie-de-classe-) |
| Séquence | sequenceDiagram (UML) | Comment le serveur MCP vérifie-t-il que chaque outil du catalogue a une seule classe ? | Serveur MCP | R2 | [ci-dessous](#comment-le-serveur-mcp-vérifie-t-il-que-chaque-outil-du-catalogue-a-une-seule-classe-) |
| Séquence | sequenceDiagram (UML) | Comment une invocation de la CLI est-elle lue, et par où passe un refus ? | CLI et câblage | R1, R2 | [`cli-argument-base`](cli-argument-base.md#comment-une-invocation-est-elle-lue-et-par-où-passe-un-refus-) |

Non applicables : classes (la règle porte sur les dépendances des classes, pas sur la forme d'un type) ; états et persistance (aucun état ni table) ; paquets (la vue de
composants est déjà découpée par paquets) ; cas d'utilisation, déploiement et contexte (aucun acteur ni nœud nouveau).

### Comment un chemin de commande trouve-t-il la classe qui le sert ?

Type : activité (organigramme, adaptation UML) · Existant vérifié (`MorpheusMain.run`) · Exigences R1, R2, R5.

```mermaid
flowchart TD
    A["arguments"] --> B{"CliCommandPaths.refusalOf :<br/>chemin déclaré ?"}
    B -- non --> X["unknown command: … (code 2)"]
    B -- oui --> C["liste ordonnée des CliCapability"]
    C --> D{"une capacité revendique<br/>le chemin (handles) ?"}
    D -- "oui, la première" --> E["classe de capacité<br/>com.morpheus.cli.command"]
    D -- non --> F["MorpheusCli : aide seulement"]
    E --> G["cas d'usage via ports de l'application"]
```

Exigences : R1 (le distributeur ne contient aucun cas d'usage), R2 (chaque chemin déclaré, sauf `help`, est revendiqué
par exactement une classe, quel que soit l'ordre de la liste). Le refus d'un chemin inconnu précède la liste.

### Que peut atteindre chaque catégorie de classe ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R4.

Les flèches pleines sont permises, les pointillées refusées par le build.

```mermaid
flowchart LR
    D["distributeurs<br/>com.morpheus.cli, com.morpheus.mcp.server"]
    K["classes de capacité<br/>com.morpheus.cli.command, com.morpheus.mcp"]
    A["application : ports et cas d'usage"]
    R["racines de composition nommées<br/>(ADR-0162)"]
    S["stores et providers concrets"]
    D --> K
    D -->|"liste exacte seulement"| A
    K --> A
    R --> S
    K -.->|"refusé (MCP)"| S
    D -.->|"refusé"| S
```

La CLI atteint un provider par le port de lecture seulement. Côté MCP, une classe de capacité reçoit ses stores par
`MorpheusMcpRuntime`, qui rend des ports.

### Comment le serveur MCP vérifie-t-il que chaque outil du catalogue a une seule classe ?

Type : séquence UML · Existant vérifié (`MorpheusMcpServer.toolSpecifications`, `catalogueTools`, `byName`) · Exigence R2.

```mermaid
sequenceDiagram
    participant M as MorpheusMcpServer
    participant K as Classes de capacité du catalogue
    participant C as MorpheusMcpToolCatalog
    participant A as Autres classes de capacité
    M->>K: specifications()
    K-->>M: outils servis
    M->>M: byName(outils)
    alt même nom servi deux fois
        M--xM: IllegalStateException « served by two capability classes »
    end
    M->>C: tools()
    C-->>M: définitions, dans l'ordre du catalogue
    alt définition sans classe
        M--xM: IllegalStateException « served by no capability class »
    else outil servi mais absent du catalogue
        M--xM: IllegalStateException « absent from the catalogue »
    else correspondance exacte
        M->>A: specifications()
        A-->>M: outils hors catalogue
        M->>M: liste complète des outils servis
    end
```

Le contrôle s'exécute à la construction du serveur : un refus empêche tout service, aucun outil n'est servi à moitié.
Il ne couvre que les outils du catalogue ; l'unicité des autres outils est tenue par `ServedToolsAreClaimedOnceTest`.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` R2 dit que l'exhaustivité se juge contre « les commandes de l'aide embarquée » et « le
  catalogue d'outils » ; l'oracle réel côté CLI est `CliCommandPaths.paths()`, que `CliCommandPathsTest` relie à
  l'aide. `help` est une exception explicite (`SERVED_BY_THE_DEFAULT_BRANCH`) que la spec ne nomme pas.
- `[EXISTANT VÉRIFIÉ]` Le refus d'un outil du catalogue servi par aucune classe n'est provoqué par aucun test ; seul
  le cas « deux classes » l'est (`MorpheusMcpServerContractTest`).
- `[EXISTANT VÉRIFIÉ]` R3 et ses scénarios décrivent une extraction passée (« recorded before the move », « identical
  to what they were ») : c'est une règle de procédure pour une future extraction, prouvée aujourd'hui par les
  transcriptions de sortie. Celles-ci normalisent identifiants, instants, répertoires temporaires et version : ce n'est
  pas une égalité octet par octet. Le scénario « The contracts did not move » n'a pas de test permanent.
- `[EXISTANT VÉRIFIÉ]` Les règles sont plus larges que la spec : un distributeur ne dépend pas non plus d'un type de
  provider ou de store, et la règle des racines de composition couvre tout `com.morpheus.api..` et
  `com.morpheus.mcp..`, pas seulement les classes de capacité.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A command is added to the dispatcher | les deux | archive `2026-10-25-give-each-cli-command-and-mcp-tool-a-capability-class` | [`DispatchersHoldNoUseCaseArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/DispatchersHoldNoUseCaseArchitectureTest.java)`#aDispatchClassDependsOnNoGuardedTypeBesideItsAllowance`, `#aDispatchSourceNamesNoGuardedTypeBesideItsAllowance` |
| R1 | A tool is added to the server class | les deux | idem | mêmes méthodes (partie MCP) |
| R1 | An allowance that is no longer used | — | idem | `DispatchersHoldNoUseCaseArchitectureTest#everyNameOfEachListIsStillUsed` |
| R2 | A command documented by the help and claimed by no class | distribution | idem | [`CliCommandDispatchIsExhaustiveTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CliCommandDispatchIsExhaustiveTest.java)`#everyDeclaredPathIsClaimedByExactlyOneClassOfTheDispatch` ; lien aide ↔ déclaration : `CliCommandPathsTest#everyDeclaredPathIsInAUsageLineOfTheEmbeddedHelp` |
| R2 | Two classes claim the same word | distribution, séquence MCP | idem | même méthode (CLI) ; [`ServedToolsAreClaimedOnceTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/ServedToolsAreClaimedOnceTest.java)`#everyPublishedToolIsServedByExactlyOneClass` ; [`MorpheusMcpServerContractTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/server/MorpheusMcpServerContractTest.java)`#aCatalogueToolServedByTwoClassesStopsTheServerFromBeingBuilt` |
| R2 | An unknown command | distribution | idem | [`CliCommandPathsTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandPathsTest.java)`#anUnknownFirstWordAndAnUnknownOptionAreRefusedAsUnknownCommands` ; outil inconnu : [`MorpheusMcpToolCatalogTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusMcpToolCatalogTest.java)`#rejectsUnknownToolName` |
| R3 | A moved command prints what it printed | — | idem | [`CliCommandTranscriptTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandTranscriptTest.java)`#eachCommandPrintsAndRefusesAsItsTranscriptSays` ; [`McpToolTranscriptTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolTranscriptTest.java)`#eachToolAnswersAndRefusesAsItsTranscriptSays` (sorties normalisées) |
| R3 | A moved command refuses as it refused | — | idem | mêmes transcriptions (refus, projet absent, option inconnue) |
| R3 | The contracts did not move | — | idem | **preuve manquante** comme test permanent ; indirecte : transcriptions de l'aide et du catalogue, gates du manifeste |
| R4 | A tool class reads a store of a concrete type | composants | archive `2026-10-09-decide-adapter-composition-roots` | [`AdapterCompositionRootArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AdapterCompositionRootArchitectureTest.java)`#onlyTheNamedCompositionRootsReachAConcreteStoreOrProvider` |
| R4 | A root that no longer reaches a concrete adapter | composants | idem | `AdapterCompositionRootArchitectureTest#everyNamedCompositionRootStillReachesAConcreteStoreOrProvider` |
| R5 | L'aide complète est imprimée par une seule classe | distribution | archive `2026-12-18-serve-the-whole-cli-help-from-the-help-branch` | [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#theHelpBranchWritesTheWholeHelpForEveryFormOfTheHelpRequest` ; [`CliCommandTranscriptTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandTranscriptTest.java) (transcription `help`, inchangée) |
| R5 | Une option globale devant la commande | distribution | idem | [`MorpheusMainTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusMainTest.java)`#helpIsDetectedAfterSkippingAValueConsumingGlobalFlag` |
| R5 | Le lanceur écrit une ligne d'aide | distribution | idem | `DispatchersHoldNoUseCaseArchitectureTest#theLauncherWritesNothingOnTheStandardOutput`, `#theStandardOutputRuleSeesAWriteAndNotAnErrorLine` |
| R5 | Une demande d'aide refusée | — | idem | [`CliOptionRefusalTableTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliOptionRefusalTableTest.java) |
| R4 | A CLI capability class reaches a provider outside the port | composants | idem | [`TransportsReadAProjectThroughTheProviderPortTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/TransportsReadAProjectThroughTheProviderPortTest.java)`#aTransportReachesAProviderOnlyThroughThePort` |

## Sources

- Décisions : [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md),
  [ARCH-0162](../../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md).
- Règle du dépôt : `.claude/rules/architecture-cli-mcp.md`, section « `morpheus-cli` et `morpheus-mcp` ».
