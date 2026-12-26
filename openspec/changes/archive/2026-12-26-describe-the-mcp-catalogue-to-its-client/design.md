# Conception : décrire le catalogue MCP à son client

**Profil :** complet — le contrat publié par `tools/list` et `initialize` change, et un gate est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] `MorpheusMcpServer#build` appelle `McpServer.sync(transport).serverInfo(...).capabilities(...)
  .validateToolInputs(true).tools(tools).build()` : aucun appel à `instructions(...)`.
- [EXISTANT VÉRIFIÉ] `MorpheusMcpToolCatalog` définit quatorze outils ; ses fabriques `stringId()`, `stringValue()`,
  `integer(min, max)` rendent des schémas sans `description`.
- [EXISTANT VÉRIFIÉ] Onze autres classes (`MorpheusPolicyMcpTools`, `MorpheusQueryMcpTools`, `MorpheusPortfolioMcpTools`,
  etc.) appellent chacune `McpSchema.Tool.builder(...)` ; dix d'entre elles portent une méthode privée `schema(...)`,
  comme `MorpheusMcpToolCatalog`.
- [EXISTANT VÉRIFIÉ] `mcp-core-2.2.1.jar` : `McpServer$SyncSpecification` porte `instructions`,
  `McpSchema$Tool$Builder` porte `annotations`, `McpSchema$ToolAnnotations` porte `readOnlyHint`.
- [EXISTANT VÉRIFIÉ] `PublicSurfaceManifestCoversEveryServedToolTest` relie déjà chaque outil servi à une ligne du
  manifeste.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `mcp-catalogue-self-description` | Le serveur MCP donne son mode d'emploi à l'initialisation | D2, §Contrats |
| `mcp-catalogue-self-description` | Chaque paramètre d'un outil servi est décrit | D1, D3 |
| `mcp-catalogue-self-description` | Chaque outil servi déclare s'il se borne à lire | D1, D4 |
| `mcp-catalogue-self-description` | Décrire le catalogue ne change ni un outil ni une réponse | D5 |

## Composants et frontières

- **Cible** : `com.morpheus.mcp.McpToolDefinition` (nom [PROPOSITION]), seul à appeler `McpSchema.Tool.builder`. Il reçoit
  nom, description, propriétés décrites, liste des obligatoires et intention (`READ` ou `WRITE`), et rend le
  `McpSchema.Tool`. Les fabriques de propriété (`stringId`, `integer`, …) y vivent et exigent une description.
- `MorpheusMcpToolCatalog` et les classes de capacité déclarent leurs outils par lui ; leurs `schema(...)` privés
  disparaissent. Chaque classe reste propriétaire de son gestionnaire d'appel (ADR-0149).
- `MorpheusMcpServer` porte le texte d'instructions et l'appel `instructions(...)`.
- Frontière : `adapter-capability-decomposition` (une classe de capacité par famille) inchangée.

## Modèle de domaine et invariants

Sans objet pour le domaine. Invariant de `McpToolDefinition`, tenu à la construction : une propriété sans description
est refusée par `IllegalArgumentException`, avant tout gate.

## Traitements et interactions

Voir la séquence : rien ne change à l'exécution d'un appel d'outil ; seules les réponses à `initialize` et `tools/list`
s'enrichissent.

## États et transitions

Sans objet.

## Contrats d'interface

- `initialize` : champ `instructions` (texte anglais [PROPOSITION], borné).
- `tools/list` : `inputSchema.properties.*.description`, `annotations.readOnlyHint`.
- Aucun changement de `contracts/public-surfaces.tsv` : il devient la source de l'annotation.

## Persistance et intégrité

Sans objet.

## Transactions, concurrence et idempotence

Sans objet : définitions immuables construites au démarrage.

## Sécurité et isolation

`readOnlyHint` est une indication pour le client, pas un contrôle : l'autorisation d'écrire reste tenue par le serveur
(`ChangeWriteCapabilityResolver`, CAS, SEC-0187). Les instructions ne contiennent ni chemin, ni identifiant, ni contenu
de workspace : c'est une constante du code.

## Gestion des erreurs et reprise

Sans objet à l'exécution. Une définition invalide empêche le serveur de se construire, comme un outil servi deux fois
aujourd'hui (`MorpheusMcpServer#byName`).

## Observabilité

Sans objet.

## Performance et stratégie de mesure

`tools/list` grossit. [EXISTANT VÉRIFIÉ] 34 402 caractères le 25/12/2026 (jar 1.2.4). Stratégie : consigner la taille
avant et après dans la page durable ; la trame MCP est bornée par `BoundedStdioServerTransportProvider
.DEFAULT_MAX_FRAME_BYTES`, à comparer à la nouvelle taille par un test. Aucun seuil nouveau n'est inventé.

## Compatibilité, migration et retour arrière

Ajout de champs facultatifs du protocole. Un client qui les ignore n'est pas affecté. Retour arrière : retirer
`instructions(...)` et les annotations ; les descriptions sont sans effet de bord.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui construit une définition d'outil, avant et après ? | Serveur MCP, Gates et preuves | Chaque paramètre d'un outil servi est décrit ; Chaque outil servi déclare s'il se borne à lire | page durable ; `docs/developer/MCP.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : le parcours d'un appel d'outil ne change pas ; pour le gate, la vue d'activité ci-dessous remplace la séquence | | | |
| Activité ou décision | flowchart (activité) | Comment le gate juge-t-il un outil servi ? | Gates et preuves | les trois premières exigences | page durable |
| Domaine et ports | classDiagram (UML) | Quels invariants porte une définition d'outil ? | Serveur MCP | Chaque paramètre d'un outil servi est décrit | page durable |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête de module nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun acteur ni outil nouveau | | | |
| Déploiement | flowchart (déploiement) | Non applicable : même processus | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui construit une définition d'outil, avant et après ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `mcp-catalogue-self-description` › Chaque paramètre d'un outil servi est décrit ; Chaque outil servi déclare s'il se borne à lire

```mermaid
flowchart TB
    subgraph mcp["Serveur MCP : morpheus-mcp"]
        catalog["MorpheusMcpToolCatalog"]
        frame["McpCatalogTool"]
        families["Onze classes de capacité hors catalogue"]
        definition["McpToolDefinition (cible)"]
        server["MorpheusMcpServer"]
    end
    subgraph sdk["SDK MCP 2.2.1"]
        builder["McpSchema.Tool.Builder"]
    end
    subgraph gates["Gates et preuves"]
        manifest["contracts/public-surfaces.tsv"]
        gate["Gate de description (cible)"]
    end
    frame --> builder
    families --> builder
    catalog -.->|"cible"| definition
    families -.->|"cible"| definition
    definition -.-> builder
    server -.->|"instructions (cible)"| sdk
    gate -.->|"lit l'intention"| manifest
    gate -.->|"lit les outils servis"| server
```

Les flèches pleines vers le constructeur du SDK disparaissent ; une seule classe l'appelle.

### Comment le gate juge-t-il un outil servi ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les trois premières exigences de `mcp-catalogue-self-description`

```mermaid
flowchart TD
    debut(["Outils servis par le câblage par défaut"]) --> vide{"Ensemble non vide ?"}
    vide -->|"non"| echecVide["Échec : contrôle à vide"]
    vide -->|"oui"| decrit{"Chaque propriété est décrite ?"}
    decrit -->|"non"| echecParam["Échec : outil et propriété nommés"]
    decrit -->|"oui"| ligne{"Ligne de manifeste trouvée ?"}
    ligne -->|"non"| echecLigne["Échec : outil sans ligne"]
    ligne -->|"oui"| accord{"readOnlyHint conforme à l'intention ?"}
    accord -->|"non"| echecHint["Échec : outil, intention, annotation"]
    accord -->|"oui"| cite{"Outils cités par les instructions tous servis ?"}
    cite -->|"non"| echecCite["Échec : outil cité absent"]
    cite -->|"oui"| ok(["Passe"])
```

Le premier losange tient la règle du dépôt : une assertion négative est appariée à la preuve que l'ensemble n'est pas vide.

### Quels invariants porte une définition d'outil ?

Type : classDiagram (UML, classes) · Portée : cible · Exigences : `mcp-catalogue-self-description` › Chaque paramètre d'un outil servi est décrit

```mermaid
classDiagram
    class McpToolDefinition {
        <<record>>
        +String name
        +String description
        +List~McpToolProperty~ properties
        +List~String~ required
        +McpToolIntent intent
        +toTool() Tool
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
    McpToolDefinition "1" *-- "0..*" McpToolProperty
    McpToolDefinition --> "1" McpToolIntent
```

Invariants au constructeur compact : `description` de propriété non vide ; chaque nom de `required` est une propriété.

## Décisions

### D1 : un propriétaire unique des définitions d'outil
- **Nature** : [DÉCISION]
- **Exigences servies** : Chaque paramètre d'un outil servi est décrit ; Chaque outil servi déclare s'il se borne à lire
- **Choix** : `McpToolDefinition` dans `com.morpheus.mcp`. Cherché avant : `PayloadMap` (construit des maps, ne connaît
  pas les schémas), `PublicPayloads` (réponses, pas entrées), SDK 2.2.1 (aucune fabrique de schéma décrit).
- **Alternatives écartées** : ajouter une description dans chacune des onze copies de `schema(...)` (onze endroits où
  l'oublier) ; générer les schémas par réflexion sur des records (réflexion hors des classes nommées, interdit).
- **Compromis** : toutes les classes de capacité sont touchées une fois.
- **ADR** : non concerné.

### D2 : instructions en constante, vérifiées contre les outils servis
- **Nature** : [DÉCISION]
- **Exigences servies** : Le serveur MCP donne son mode d'emploi à l'initialisation
- **Choix** : constante de `MorpheusMcpServer`, noms d'outils écrits en toutes lettres et comparés aux outils servis par
  le gate ; les descriptions qui citent un outil passent par le même contrôle. Le texte nomme `get_portfolio_overview`,
  seul outil servi qui rend un `projectId` à qui ne l'a pas déjà donné, et renvoie sinon à l'utilisateur et à
  `morpheus projects list`. Le changement `let-an-mcp-client-list-projects-and-synchronize-one` remplace cette phrase, et
  la description partagée de `projectId`, par `list_projects` et `sync_project` : ces outils ne sont pas servis ici.
- **Alternatives écartées** : noms pris aux constantes des classes de capacité (texte illisible dans le code, visibilité
  élargie pour rien, le gate voyant déjà un nom disparu) ; fichier de ressource (une lecture de plus au démarrage, sans bénéfice) ; texte généré depuis
  le manifeste (illisible pour un modèle).
- **Compromis** : le texte se maintient à la main ; le gate empêche qu'il cite un outil disparu.
- **ADR** : non concerné.

### D3 : la description est exigée par le type, puis par un gate
- **Nature** : [DÉCISION]
- **Exigences servies** : Chaque paramètre d'un outil servi est décrit
- **Choix** : refus à la construction, et test de build sur les outils du câblage par défaut ; assertion sur la valeur
  servie, pas sur le texte des sources (skill `enforcement-choice`).
- **Alternatives écartées** : assertion textuelle seule.
- **Compromis** : aucun.
- **ADR** : non concerné.

### D4 : `readOnlyHint` dérive du manifeste
- **Nature** : [DÉCISION]
- **Exigences servies** : Chaque outil servi déclare s'il se borne à lire
- **Choix** : chaque classe déclare l'intention ; le gate la compare à la colonne `intent` de la ligne de l'outil.
- **Alternatives écartées** : lire le manifeste à l'exécution (le TSV n'est pas embarqué) ; déduire du nom de l'outil.
- **Compromis** : double déclaration, tenue par le gate.
- **ADR** : non concerné.

### D5 : la non-régression se prouve par comparaison de schémas
- **Nature** : [DÉCISION]
- **Exigences servies** : Décrire le catalogue ne change ni un outil ni une réponse
- **Choix** : enregistrer les schémas actuels (noms, types, bornes, obligatoires) dans une ressource de test avant la
  première édition, puis comparer.
- **Alternatives écartées** : se fier aux tests existants de chaque outil (ne couvrent pas les bornes de tous).
- **Compromis** : une ressource de test de plus, à tenir à jour quand un outil change volontairement.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Onze copies privées de `schema(...)`, deux ordres d'arguments différents | `MorpheusPolicyMcpTools`, `MorpheusQueryMcpTools`, … (`required, properties`) | `MorpheusProductMcpTools`, `MorpheusReasoningMcpTools`, `MorpheusJarvisOrchestrationMcpTools` (`properties, required`) | D1 |
| `check_product_update` est servi comme « no-I/O error stub » | `contracts/public-surfaces.tsv`, ligne `product.update-discovery` | `tools/list` | hors périmètre ; à signaler dans la feuille de route (outil sans usage pour un modèle) |
| Une règle `QUERY_ASSERTION` attend une requête encodée en Base64 qu'aucune surface publique ne rend | `MorpheusPolicyMcpTools`, `MorpheusPolicyApiService`, `MorpheusPolicyCli` (décodage par `QueryDefinitionCodec`) | réponses CLI, MCP et HTTP | hors périmètre ; la description du paramètre le dit |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Le serveur MCP donne son mode d'emploi à l'initialisation | les trois scénarios | `MorpheusMcpServerSelfDescriptionTest` ; `ServedCatalogueDescribesItselfTest`, violation plantée | écrit |
| Chaque paramètre d'un outil servi est décrit | les deux scénarios | `McpToolDefinitionTest` ; `ServedCatalogueDescribesItselfTest`, violation plantée | écrit |
| Chaque outil servi déclare s'il se borne à lire | les trois scénarios | `ServedCatalogueDescribesItselfTest`, violation plantée ; `MorpheusMcpServerSelfDescriptionTest` | écrit |
| Décrire le catalogue ne change ni un outil ni une réponse | les deux scénarios | `ServedToolSchemasTest` ; `McpToolTranscriptTest` | écrit |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/mcp-catalogue-self-description.md` (nouvelle, indexée) ; `docs/developer/MCP.md`.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Borne d'`instructions` : 2 000 caractères, déclarée une fois et lue par le gate.
- Langue : anglais, comme les descriptions d'outils servies.
