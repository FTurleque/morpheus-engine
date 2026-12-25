# Proposition : décrire le catalogue MCP à son client

## Why

Le serveur MCP publie ses outils presque sans mode d'emploi. Relevé du 25 décembre 2026 sur le jar 1.2.4
(`initialize` puis `tools/list` sur `morpheus mcp --stdio`) : la réponse d'initialisation ne porte aucun champ
`instructions` ; sur 58 outils, 56 n'ont aucune description de paramètre ; aucun ne porte d'annotation, alors que le
manifeste de convergence sait pour chaque capacité si elle lit ou écrit (colonne `intent`). Un assistant apprend donc par
essais ce qu'est un `projectId`, dans quel ordre appeler, et quel outil modifie l'état. La cause est structurelle :
la définition d'un outil est construite à douze endroits (`McpSchema.Tool.builder` dans onze classes de capacité et
`McpCatalogTool`), onze classes portent leur copie privée de `schema(...)`, et aucune ne sait décrire un paramètre. Le SDK épinglé
(`io.modelcontextprotocol.sdk:mcp` 2.2.1) offre déjà `instructions` et `ToolAnnotations` : rien n'est à ajouter aux
dépendances.

## What Changes

- La réponse d'`initialize` porte un texte `instructions` : ce que sert MORPHEUS, par quel outil commencer, ce qui écrit.
- Chaque paramètre de chaque outil servi porte une `description`.
- Chaque outil servi porte l'annotation `readOnlyHint`, dérivée de la colonne `intent` du manifeste.
- La définition d'un outil (nom, description, schéma, annotations) est construite par un propriétaire unique dans
  `morpheus-mcp` ; les copies privées de `schema(...)` disparaissent.
- Un gate refuse un outil servi dont un paramètre est sans description, ou dont l'annotation contredit le manifeste.

## Type et parties touchées

Type : fonctionnel (contrat publié par MCP) et outillage (gate). Parties : Serveur MCP ; Gates et preuves.

## Capabilities

### New Capabilities
- `mcp-catalogue-self-description` : ce que le serveur MCP dit de lui-même et de chaque outil à un client qui ne connaît
  rien d'autre.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** `instructions`, descriptions de paramètres, `readOnlyHint`, propriétaire unique des définitions.

**Exclus :**
- Les noms d'outils, leurs paramètres et leurs réponses : inchangés.
- `outputSchema` : il demande des réponses typées au lieu de `Map<String, Object>` (réserve AUD-QUA-36) ; à traiter
  avec elle.
- Un profil d'outils réduit par défaut : rupture pour les clients existants, à décider à part (feuille de route).
- Les annotations `destructiveHint`, `idempotentHint`, `openWorldHint` : aucune source du dépôt ne les fonde encore.

## Acteurs et surfaces concernés

Client MCP et le modèle qu'il sert. Surfaces voisines : la CLI a son aide embarquée, HTTP son OpenAPI ; MCP est la seule
surface sans description de ses entrées. Ce changement comble l'écart.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Aucune `instructions`, 56 outils sur 58 sans description de paramètre, aucune annotation | existant vérifié | `tools/list` du jar 1.2.4, 25/12/2026 ; `MorpheusMcpToolCatalog` (`stringId()`, `integer(...)` sans description) |
| Douze sites construisent une définition d'outil | existant vérifié | recherche de `McpSchema.Tool.builder` dans `morpheus-mcp` |
| Le SDK épinglé porte `instructions`, `ToolAnnotations`, `Tool.Builder#annotations` | existant vérifié | classes de `mcp-core-2.2.1.jar` : `McpServer$SyncSpecification`, `McpSchema$ToolAnnotations`, `McpSchema$Tool$Builder` |
| L'intention de chaque capacité est déclarée | existant vérifié | `contracts/public-surfaces.tsv`, colonne `intent` |
| `readOnlyHint` vaut vrai si et seulement si l'intention est `READ` | décision | ce changement |
| Le texte d'`instructions` a une longueur bornée | proposition à valider | borne à fixer, voir question ouverte |

## Impact

- `morpheus-mcp` : toutes les classes de capacité, `MorpheusMcpToolCatalog`, `McpCatalogTool`, `MorpheusMcpServer`.
  Une trentaine de fichiers au plus, tests compris ; le découpage par famille d'outils est possible si la revue le demande.
- `morpheus-architecture-tests` : nouveau gate ; `PublicSurfaceManifestCoversEveryServedToolTest` fournit déjà la
  correspondance outil → ligne de manifeste.
- Contrat : `tools/list` grossit (descriptions). Aucun outil ni paramètre n'est renommé.
- ADR : non concerné (aucune décision coûteuse à inverser ; ARCH-0179 reste vrai).
- Documentation : `docs/developer/MCP.md`, page durable de la capacité.

## Questions ouvertes

- **Borne d'`instructions`** (mainteneur) : quelle longueur maximale tenir par le gate ? Aucune source ne la fixe.
- **Langue** (mainteneur) : descriptions en anglais, comme les descriptions d'outils actuelles ? Proposé : oui.
