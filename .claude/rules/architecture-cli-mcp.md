---
paths:
  - "morpheus-cli/**"
  - "morpheus-mcp/**"
  - "morpheus-mcp-transport/**"
  - "morpheus-integration-*/**"
---

# Règles — CLI, serveur MCP et transport MCP

Complète `architecture.md`.

## `morpheus-cli` et `morpheus-mcp` : une commande, un outil, une classe de capacité (ADR-0149)
Une commande CLI va dans une classe de `com.morpheus.cli.command`, un outil MCP dans une classe de
`com.morpheus.mcp` qui déclare la lambda de son gestionnaire ; la classe sert une famille de
`contracts/public-surfaces.tsv`. `MorpheusMain`, `MorpheusCli`, `CliCommandPaths` (`com.morpheus.cli`) et
`MorpheusMcpServer` (`com.morpheus.mcp.server`) distribuent et ne nomment de l'application, d'un provider ou d'un
store que la liste autorisée exacte de leur adaptateur ; `MorpheusCli` ne sert que l'aide (et `version` appelé directement), et l'écrit **tout entière** : `MorpheusMain` n'écrit rien sur la sortie standard.
Le parseur des options, auquel chaque sous-commande déclare ce qu'elle accepte (`CommandOptions`), le cadre d'exécution
(`CliCommandRun`), la ligne d'erreur et le texte d'un échec (`CliErrorLine`), la lecture du jeton de commande
(`GlobalArgs`), les enveloppes de page du catalogue MCP (`McpContentPayloads`) et le cadre des outils du catalogue
(`McpCatalogTool`) existent une fois. Les paquets de chaque adaptateur sont sans cycle ; les autres modules n'utilisent de
`morpheus-mcp` que `MorpheusMcpServer`.
> `DispatchersHoldNoUseCaseArchitectureTest` (dont `theLauncherWritesNothingOnTheStandardOutput`), `CliCommandDispatchIsExhaustiveTest`, `ServedToolsAreClaimedOnceTest`, `CliAndMcpPackageCyclesArchitectureTest`, `McpEntryTypesArchitectureTest`, `CliArgumentBaseArchitectureTest`, `CliOptionParsingRefusesUnknownOptionsTest`

## `com.morpheus.transport.mcp` ne dépend d'aucun autre paquet MORPHEUS
Le transport STDIO borné, livré par le module `morpheus-mcp-transport`, est partagé par le serveur MCP et les clients
MINOS/NEXUS. Son paquet n'est ni sous `com.morpheus.integration..` ni sous `com.morpheus.mcp..` : une règle qui doit
l'interdire le nomme (`com.morpheus.transport..`).
> `theMcpTransportDependsOnNoOtherMorpheusPackage`, `theSharedMcpTransportResidesOutsideTheIntegrationsAndTheMcpAdapter`

## Familles technologiques de la CLI (ADR-0150)

`com.morpheus.cli` porte ce transport et le câblage du processus : chaque famille du vocabulaire y a un
régime, avec sa raison. SQL, bibliothèque JSON et exécution de processus y sont refusés ; réseau sortant, fils
d'exécution, accès fichier, environnement du processus et flux standard n'y sont atteints que par les classes que
`CliTechnologyBoundaryArchitectureTest` nomme, chacune avec sa raison, et chaque liste égale l'ensemble mesuré ;
l'horloge murale y est libre (la CLI donne son heure à une commande) ; la réflexion reste à
`ReflectionAndClassLoadingBoundaryArchitectureTest`. Ces listes sont des **tables de faits**, pas des compteurs de
dette : une classe ajoutée s'écrit dans le test avec sa raison, sans ADR. Une famille ajoutée à `TechnologyFamily`
exige un régime dans chaque gate de familles.

> `CliTechnologyBoundaryArchitectureTest` — `everyFamilyOfTheVocabularyHasARegimeInTheCli`, `aFamilyTheCliRefusesIsReachedByNoClassOfTheCli`, `aConfinedFamilyIsReachedOnlyByTheClassesOfTheCliNamedForIt`, `everyClassNamedForAConfinedFamilyStillReachesIt`
