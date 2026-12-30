# Ce que le serveur MCP dit de lui-même (`mcp-catalogue-self-description`)

Spec de référence : [`openspec/specs/mcp-catalogue-self-description/spec.md`](../../../openspec/specs/mcp-catalogue-self-description/spec.md)
· Changement archivé `2026-12-26-describe-the-mcp-catalogue-to-its-client`
· Relevé du 2026-12-26.

## Objet et périmètre

Ce qu'un client MCP qui ne connaît ni la CLI ni la documentation apprend du serveur avant son premier appel.

- **Acteurs** : client MCP (assistant, IDE) et le modèle qu'il sert.
- **Inclus** : le champ `instructions` d'`initialize` ; la description de chaque paramètre et l'annotation
  `readOnlyHint` de chaque outil dans `tools/list`.
- **Exclus** : le contenu d'une réponse d'outil ; l'autorisation d'écrire, que le serveur contrôle lui-même. Une
  annotation est une indication pour le client, jamais un contrôle.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Le serveur MCP donne son mode d'emploi à l'initialisation | d'où vient un `projectId`, ce que les lectures décrivent, que certains outils écrivent ; aucun outil absent n'est cité ; longueur bornée | `[EXIGENCE]` |
| R2 | Chaque paramètre d'un outil servi est décrit | aucun paramètre sans description, même imbriqué | `[EXIGENCE]` |
| R3 | Chaque outil servi déclare s'il se borne à lire | `readOnlyHint` égal à l'intention du manifeste | `[EXIGENCE]` |
| R4 | Décrire le catalogue ne change ni un outil ni une réponse | noms, types, bornes et caractère obligatoire intacts | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Instructions** : `MorpheusMcpServer.instructions(profil)`, un texte anglais par profil d'outils servi
  ([`mcp-tool-profile`](mcp-tool-profile.md)), sans chemin, identifiant ni contenu de workspace.
  Leur borne est `MorpheusMcpServer.MAX_INSTRUCTIONS_CHARS`. Un nom d'outil y est écrit en toutes lettres et reconnu à son
  tiret bas. Le point de départ est `list_projects` ; `sync_project` sert quand les données ne sont plus à jour,
  sauf pour un projet composé de plusieurs providers, que l'utilisateur rafraîchit par `morpheus composition sync`
  ([`mcp-project-bootstrap`](mcp-project-bootstrap.md)).
- **Définition d'un outil** : `McpToolDefinition` (nom, description, paramètres, obligatoires, intention, profil) est le
  seul type qui construit un `McpSchema.Tool`. Il publie les paramètres dans l'ordre de leur déclaration ; le profil n'est
  pas publié.
- **Refus à la construction** (`IllegalArgumentException`) : un outil ou un paramètre sans description, un outil sans
  profil, un paramètre
  déclaré deux fois, un nom obligatoire qui n'est pas un paramètre. Le serveur ne démarre pas avec une telle définition.
- **Paramètres partagés** : `SharedToolProperties` et `PageArguments` décrivent une fois `projectId`, `changeId`, `offset`,
  `limit` et les autres paramètres que plusieurs familles prennent. Une borne ou une valeur par défaut citée par une
  description vient de la constante que le gestionnaire applique.
- **Intention** : chaque outil déclare `READ` ou `WRITE` ; `readOnlyHint` vaut `true` pour `READ`, `false` pour `WRITE`.

### Ajouter un outil

Déclarer dans les `definitions()` de sa classe de capacité un `McpToolDefinition`, avec le plus petit profil qui sert
l'outil (`ALL` sauf décision contraire), reprendre les paramètres de `SharedToolProperties` quand ils existent, écrire la ligne du manifeste avec la même intention, puis compléter le relevé `tool-schemas.txt` que
`ServedToolSchemasTest` compare. Une description dit ce que la valeur désigne, quel outil ou quelle commande la rend, et
ses valeurs admises quand le schéma ne les énumère pas.

### Taille de `tools/list`

| Date | Mesure | Caractères |
|---|---|---|
| 2026-12-25 | jar de la version 1.2.4, sans description de paramètre ni annotation | 34 402 |
| 2026-12-26 | classes de ce changement, 58 outils décrits et annotés | 65 912 |
| 2026-12-26 | avec `list_projects` et `sync_project`, 60 outils | 67 076 |
| 2026-12-26 | avec `get_quality_report` et `analyze_change`, 62 outils | 68 982 |
| 2026-12-29 | sans l'outil de recherche de mise à jour, 61 outils | 69 059 |
| 2026-12-30 | 61 outils, `sync_project` décrit son refus d'un projet composé, autres changements intégrés compris | 69 345 |

Du 26 au 29 décembre, la réponse gagne 420 caractères par les autres changements intégrés (69 402 pour 62 outils, relevé juste
avant le retrait) et en perd 343 avec l'outil retiré : 77 de plus au total.

La réponse tient dans une trame, bornée par `BoundedStdioServerTransportProvider.DEFAULT_MAX_FRAME_BYTES` (1 Mio).

### Session réelle

Relevé du 2026-12-26 : le client du SDK Java MCP lance `MorpheusMain mcp --stdio` depuis les classes compilées, sur une base
vide et jetable.

```text
initialize   instructions 1 446 caractères
tools/list   58 outils, dont 14 avec readOnlyHint=false
```

`apply_change_lifecycle_transition`, outil d'écriture, y est servi avec `"annotations":{"readOnlyHint":false}` et ses neuf
paramètres décrits, par exemple :

```json
"expectedRevision": {
  "description": "Lifecycle revision the change is at: 0 before its first transition, then the one the last applied transition returned. Another value is refused as CONFLICT, which names the current one.",
  "type": "integer",
  "minimum": 0
}
```

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui construit une définition d'outil, et qui la contrôle ? | Serveur MCP, SDK MCP, Gates et preuves | R1, R2, R3 | [ci-dessous](#qui-construit-une-définition-doutil-et-qui-la-contrôle-) |
| Domaine et ports | classDiagram (UML) | Quels invariants porte une définition d'outil ? | Serveur MCP | R2, R3 | [ci-dessous](#quels-invariants-porte-une-définition-doutil-) |
| Activité ou décision | flowchart (activité, adaptation UML) | Comment le gate juge-t-il un outil servi ? | Gates et preuves | R1, R2, R3 | [ci-dessous](#comment-le-gate-juge-t-il-un-outil-servi-) |

Non applicables : séquence (le parcours d'un appel ne change pas, voir [`../MCP.md`](../MCP.md)) ; états (aucun cycle de vie) ;
persistance (aucune table) ; paquets (aucune frontière nouvelle) ; cas d'utilisation, déploiement et contexte (le client MCP
est le seul acteur, dans le même processus serveur).

### Qui construit une définition d'outil, et qui la contrôle ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart TB
    subgraph mcp["Serveur MCP : morpheus-mcp"]
        catalog["MorpheusMcpToolCatalog"]
        families["Classes de capacité hors catalogue"]
        shared["SharedToolProperties, PageArguments"]
        definition["McpToolDefinition"]
        server["MorpheusMcpServer<br/>instructions(profil)"]
    end
    subgraph sdk["SDK MCP"]
        builder["McpSchema.Tool.Builder"]
        initialize["réponse à initialize"]
    end
    subgraph gates["Gates et preuves"]
        manifest["contracts/public-surfaces.tsv"]
        gate["ServedCatalogueDescribesItselfTest"]
    end
    catalog --> definition
    families --> definition
    catalog --> shared
    families --> shared
    definition --> builder
    server -->|"instructions"| initialize
    gate -.->|"lit l'intention"| manifest
    gate -.->|"lit les outils servis"| server
```

Une seule classe appelle le constructeur du SDK, donc aucun outil n'échappe aux refus de `McpToolDefinition`.

### Quels invariants porte une définition d'outil ?

Type : classes UML · Existant vérifié · Exigences R2, R3.

```mermaid
classDiagram
    class McpToolDefinition {
        <<record>>
        +String name
        +String description
        +List~McpToolProperty~ properties
        +List~String~ required
        +McpToolIntent intent
        +McpToolProfile profile
        +inputSchema() Map
        ~toTool() Tool
    }
    class McpToolProperty {
        <<record>>
        +String name
        +String description
        +Map schema
    }
    class McpToolIntent {
        <<enumeration>>
        READ
        WRITE
    }
    class McpToolProfile {
        <<enumeration>>
        CORE
        ALL
        +serves(McpToolProfile) boolean
    }
    McpToolDefinition "1" *-- "0..*" McpToolProperty
    McpToolDefinition --> "1" McpToolIntent
    McpToolDefinition --> "1" McpToolProfile
```

Au constructeur compact : les deux descriptions sont non vides, un nom de paramètre est unique, chaque nom de `required`
est un paramètre, le profil est donné.

### Comment le gate juge-t-il un outil servi ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart TD
    debut(["Outils servis par le câblage par défaut"]) --> vide{"Ensemble non vide ?"}
    vide -->|"non"| echecVide["Échec : contrôle à vide"]
    vide -->|"oui"| decrit{"Chaque paramètre est décrit ?"}
    decrit -->|"non"| echecParam["Échec : outil et paramètre nommés"]
    decrit -->|"oui"| ligne{"Ligne de manifeste trouvée ?"}
    ligne -->|"non"| echecLigne["Échec : outil sans ligne"]
    ligne -->|"oui"| accord{"readOnlyHint conforme à l'intention ?"}
    accord -->|"non"| echecHint["Échec : outil, intention, annotation"]
    accord -->|"oui"| borne{"Instructions dans leur borne ?"}
    borne -->|"non"| echecBorne["Échec : longueur et borne"]
    borne -->|"oui"| cite{"Outils cités tous servis ?"}
    cite -->|"non"| echecCite["Échec : outil cité absent"]
    cite -->|"oui"| ok(["Passe"])
```

Chaque losange est un test distinct : un défaut n'en cache pas un autre. Les deux derniers sont jugés dans chaque profil ;
le dernier porte sur les instructions et sur toutes les descriptions.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Aucun outil servi ne liste les portfolios : un `portfolioId` vient de `create_portfolio` ou de
  `morpheus portfolio list`.
- `[EXISTANT VÉRIFIÉ]` Une règle de politique `QUERY_ASSERTION` attend une requête encodée en Base64 qu'aucune surface
  publique ne rend ; la description du paramètre le dit.
- `[EXISTANT VÉRIFIÉ]` Le gate prouve qu'une description existe, pas qu'elle est juste : la revue la lit.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Initialisation d'un client | composants | `2026-12-26-describe-the-mcp-catalogue-to-its-client` | [`MorpheusMcpServerSelfDescriptionTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/server/MorpheusMcpServerSelfDescriptionTest.java)`#initializeTellsWhereAProjectIdentifierComesFromWhatIsReadAndThatSomeToolsWrite` |
| R1 | Les instructions citent un outil retiré | activité | idem | [`ServedCatalogueDescribesItselfTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/ServedCatalogueDescribesItselfTest.java)`#theInstructionsAreWithinTheirBoundAndNameOnlyServedTools`, `#instructionsThatNameNoToolOrAToolNoLongerServedAreRefused` |
| R1 | Texte à la borne et au-delà | activité | idem | même classe : `#instructionsPassAtTheBoundAndAreRefusedOneCharacterPast` |
| R2 | Catalogue complet | activité | idem | même classe : `#everyParameterOfEveryServedToolIsDescribed` |
| R2 | Un paramètre ajouté sans description | classes, activité | idem | même classe : `#anUndescribedParameterIsNamedWithItsToolEvenWhenItIsNested`, `#anEmptyCatalogueIsAFailureNotAPass` ; [`McpToolDefinitionTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/McpToolDefinitionTest.java)`#aPropertyWithoutADescriptionIsRefusedByName` |
| R3 | Outil de lecture ; Outil d'écriture | activité | idem | `MorpheusMcpServerSelfDescriptionTest#theCatalogueSaysWhichToolReadsAndWhichWrites` ; `ServedCatalogueDescribesItselfTest#everyServedToolIsAnnotatedWithTheIntentOfItsManifestRow` |
| R3 | Annotation contraire au manifeste | activité | idem | `ServedCatalogueDescribesItselfTest#anAnnotationAgainstTheManifestIsNamedWithBothValues` |
| R4 | Schémas comparés avant et après | — | idem | [`ServedToolSchemasTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/ServedToolSchemasTest.java)`#theServedSchemasConstrainExactlyWhatTheRecordSays` ; réponses d'outils : `McpToolTranscriptTest` |
| R4 | Une borne modifiée en passant | — | idem | `ServedToolSchemasTest#aChangedBoundIsNamedWithItsToolItsParameterAndBothValues` |
| (taille) | la réponse à `tools/list` tient dans une trame | — | idem | `MorpheusMcpServerSelfDescriptionTest#theDescribedCatalogueFitsInOneFrame` |

## Sources

- Décisions : [ARCH-0179](../../architecture/adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md),
  [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md).
- Capacités voisines : [`mcp-tool-failure-contract`](mcp-tool-failure-contract.md),
  [`public-surface-convergence`](public-surface-convergence.md).
- Page développeur : [`../MCP.md`](../MCP.md).
