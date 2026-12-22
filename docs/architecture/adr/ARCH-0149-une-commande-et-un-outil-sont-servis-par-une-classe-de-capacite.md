---
id: ARCH-0149
title: "Une commande CLI et un outil MCP sont servis par une classe de capacité ; un dispatcher ne tient aucun cas d'usage"
domain: architecture
rules: false
---

# Une commande CLI et un outil MCP sont servis par une classe de capacité ; un dispatcher ne tient aucun cas d'usage

## Context

`morpheus-cli` et `morpheus-mcp` ont chacun une classe qui distribue les appels : `MorpheusMain` et
`MorpheusMcpServer`. Une commande ou un outil servi par cette classe est un comportement que rien ne range : elle
devient l'endroit où tout arrive sans que personne le décide (AUD-ARC-09). Les réponses (texte, JSON, codes de sortie,
charges utiles) sont une surface publique, identique quelle que soit la classe qui les sert.

Deux contraintes viennent du code. `MorpheusMain` est la classe principale que nomment `jpackage` et le JAR ombré : elle
reste dans `com.morpheus.cli`. `MorpheusMcpRuntime` est une racine de composition nommée d'ADR-0162 : elle reste dans
`com.morpheus.mcp`.

### Critères de décision

1. Le build refuse un comportement placé au mauvais endroit, sans juger d'une taille ni d'un nom. Ce critère prime.
2. La réponse d'une commande ou d'un outil ne dépend pas de la classe qui la sert.

### Alternatives

Étudiées à l'époque :

- **Borner le nombre de méthodes de commande d'une classe** — la borne ne se justifie pas, et découper une méthode la
  satisfait.
- **Une règle sur les noms** (`MorpheusCli` ne dépend que de classes `Morpheus*Cli`) — un nom y tient lieu de rôle.

### Ce que distribuer exige

- CLI : le runtime opérationnel que le lanceur transmet, la version du produit et la borne que l'aide imprime.
  `MorpheusCli` sert aussi `version` quand il est appelé directement ; `MorpheusCli.main` remet le runtime du processus
  à `MorpheusMain.run` (ADR-0115).
- MCP : le recorder, la version du produit et les types d'intégration passés aux classes de capacité. Le propriétaire
  d'un outil se lit par la classe qui déclare la lambda de son gestionnaire, dans une méthode privée de quelques lignes.

## Decision

**Statut : acceptée (2026-10-25).** Responsable : mainteneur du dépôt.

Chaque rôle est un paquet, et une règle de dépendance sur ces paquets sépare distribuer de servir : elle juge ce qu'une
classe emploie, pas sa taille ni son nom.

1. **Un rôle de l'adaptateur est un paquet** :

   | Paquet | Rôle |
   |---|---|
   | `com.morpheus.cli` | lanceur, dispatcher, chemins de commande |
   | `com.morpheus.cli.launch` | câblage des serveurs que le lanceur démarre |
   | `com.morpheus.cli.command` | classes de capacité de la CLI et leur socle |
   | `com.morpheus.mcp.server` | le serveur, qui enregistre les outils |
   | `com.morpheus.mcp` | classes de capacité du serveur et leur socle |

   Les paquets sont sans cycle : `cli` au-dessus de `launch`, `launch` au-dessus de `command` ; `mcp.server` au-dessus
   de `mcp`. Les autres modules n'utilisent de `morpheus-mcp` que `MorpheusMcpServer`.
2. **Une classe de capacité sert** : chaque chemin de `CliCommandPaths` est revendiqué par une seule classe de la table
   de `MorpheusMain.run` ; chaque outil publié a pour gestionnaire une lambda déclarée par une seule classe de
   `com.morpheus.mcp`. Une classe sert une famille de `contracts/public-surfaces.tsv`. L'aide et `unknown command`
   restent à `MorpheusCli`, branche par défaut.
3. **Un dispatcher ne tient aucun cas d'usage** : une classe de `com.morpheus.cli` ou de `com.morpheus.mcp.server` ne
   nomme de l'application, d'un provider ou d'un store que la liste autorisée de son adaptateur, exacte, réduite à ce
   que distribuer exige.
4. **Le partagé est écrit une fois** : `CommandOptions`, `CliCommandRun` et `CliFailure` dans
   `com.morpheus.cli.command` ; `McpContentPayloads` et `McpCatalogTool` dans `com.morpheus.mcp`.

Périmètre : `morpheus-cli`, `morpheus-mcp`. Hors périmètre : adaptateur HTTP (ADR-0155), options de la CLI (ADR-0186).

## Do's and Don'ts

### Do

- Ajouter une commande dans une classe de `com.morpheus.cli.command`, avec son chemin dans `CliCommandPaths`, sa ligne
  d'aide et sa classe dans la table de `MorpheusMain.run`.
- Ajouter un outil dans une classe de `com.morpheus.mcp`, qui déclare la lambda de son gestionnaire.
- Ranger une commande ou un outil avec ceux de sa famille du manifeste.

### Don't

- Ne pas écrire de commande dans `MorpheusMain`, `MorpheusCli` ou `CliCommandPaths`, ni d'outil dans
  `MorpheusMcpServer`.
- Ne pas ajouter de type à la liste autorisée d'un dispatcher pour servir une commande ou un outil.
- Ne pas recopier dans une classe de capacité le parseur, le cadre d'exécution ou une projection partagés.
- Ne pas faire dépendre `com.morpheus.cli.command` de `com.morpheus.cli`, ni `com.morpheus.mcp` de
  `com.morpheus.mcp.server`.

## Consequences

### Positive

- La famille d'une commande ou d'un outil désigne sa classe ; le dispatcher ne grossit pas.
- Une transcription fixe chaque sortie, quelle que soit la classe qui la sert.
- Le parseur de la CLI et les projections MCP se changent en un seul endroit.

### Negative

- Les classes de capacité sont publiques pour leur dispatcher : une règle, et non le compilateur, tient la frontière
  avec les autres modules.

### Risks

- Une commande ajoutée à `MorpheusCli` sans type de l'application passe la règle de dépendance. La liste des chemins que
  `MorpheusCli` sert, réduite à l'aide, la refuse.

### Réversibilité

Le code peut revenir dans un dispatcher sans changer une réponse publique, ce que les transcriptions vérifient. Le coût
est un déplacement de classes et le retrait des règles.

## Compliance and Enforcement

### Automated Enforcement

Dans `morpheus-architecture-tests`, sauf mention contraire ; les trois premiers ont été vus en échec :

- `DispatchersHoldNoUseCaseArchitectureTest` : bytecode et sources des dispatchers, liste autorisée exacte, import joker
  et nom inutilisé refusés.
- `CliCommandDispatchIsExhaustiveTest` : chaque chemin revendiqué par une seule classe, lue dans le bytecode de
  `MorpheusMain.run`.
- `ServedToolsAreClaimedOnceTest` (`morpheus-mcp`) : un outil publié une fois, servi hors du paquet du serveur.
- `CliAndMcpPackageCyclesArchitectureTest`, `McpEntryTypesArchitectureTest` : ordre des paquets, frontière du module
  MCP.
- `CliCommandTranscriptTest` (`morpheus-cli`), `McpToolTranscriptTest` (`morpheus-mcp`) : sorties, codes, refus et
  catalogue publié.

### Manual Enforcement

- La revue refuse une copie du parseur, du cadre d'exécution ou d'une projection, et vérifie la famille choisie.

## References

- Changement OpenSpec : [give-each-cli-command-and-mcp-tool-a-capability-class](../../../openspec/changes/archive/2026-10-25-give-each-cli-command-and-mcp-tool-a-capability-class/proposal.md).
- Vues arc42 : [section 5, vue des blocs](../arc42/05-vue-blocs.md).
- Étude ou PR : constat AUD-ARC-09 ; ADR-0115 (points d'entrée de la CLI), ADR-0155 (rôles de l'adaptateur HTTP),
  ADR-0162 (racines de composition), ADR-0186 (options de la CLI).
- Remplace : aucun · Remplacé par : —
