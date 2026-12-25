# Proposition : servir un profil d'outils MCP déclaré

## Why

Le serveur MCP sert tous ses outils à tout client. Relevé du 25 décembre 2026 (jar 1.2.4) : `tools/list` rend 58 outils
et 34 402 caractères de définitions, chargés dans le contexte de chaque session d'assistant. Une trentaine d'entre eux
administrent des portefeuilles, des vues enregistrées et des packs de règles (`MorpheusPortfolioMcpTools`,
`MorpheusQueryMcpTools`, `MorpheusPolicyMcpTools`, `MorpheusPolicyMcpManagementTools`) : un assistant qui écrit du code n'en
appelle aucun, mais les paie à chaque session et doit choisir parmi eux. `McpLaunchOptions` n'accepte aujourd'hui que
`--stdio` et les options de disposition : rien ne permet de réduire le catalogue.

## What Changes

- `morpheus mcp --stdio` accepte `--tools <profil>`, avec deux profils déclarés : `core` et `all`.
- Chaque outil servi appartient à un profil, déclaré par sa classe de capacité.
- Un outil hors du profil servi n'est ni listé ni appelable ; l'appeler est un échec d'outil nommé.
- Les instructions MCP disent quel profil est servi et comment obtenir l'autre.
- **Le profil par défaut est une décision du mainteneur** (question ouverte) : `all` ne rompt rien ; `core` allège tous
  les clients mais retire des outils aux installations existantes.

## Type et parties touchées

Type : fonctionnel. Parties : Serveur MCP ; CLI et câblage ; Distribution et CI (scripts de configuration des clients).

## Capabilities

### New Capabilities
- `mcp-tool-profile` : quels outils le serveur MCP sert selon le profil demandé, et ce qu'il répond pour un outil non servi.

### Modified Capabilities

Aucune. `public-surface-convergence` continue d'exiger que tout outil du câblage complet ait sa ligne de manifeste.

## Périmètre et exclusions

**Inclus :** option de lancement, appartenance des outils, instructions, scripts `integration/configure-mcp-clients*.ps1`.

**Exclus :**
- Un profil par outil ou configurable par fichier : deux profils nommés suffisent à une personne pour les maintenir.
- Le serveur HTTP et la CLI.
- Le retrait de `check_product_update`, servi comme bouchon d'erreur sans entrée-sortie : à décider à part.

## Acteurs et surfaces concernés

Client MCP ; utilisateur qui configure son client ; l'installeur Windows, qui écrit la commande de lancement.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| 58 outils, 34 402 caractères | existant vérifié | `tools/list`, jar 1.2.4, 25/12/2026 |
| Le lancement MCP n'accepte que `--stdio` et les options de disposition | existant vérifié | `McpLaunchOptions#parse` |
| Les outils sont assemblés par classe de capacité | existant vérifié | `MorpheusMcpServer#toolSpecifications` |
| La composition du profil `core` | proposition à valider | liste dans `design.md`, D2 |
| Le profil par défaut | question ouverte | mainteneur |

## Impact

- `morpheus-mcp`, `morpheus-cli` (`McpLaunchOptions`, aide embarquée), `integration/`, `docs/user/MCP_CLIENTS.md`.
- Si le défaut devient `core` : **BREAKING** pour un client qui appelle un outil d'administration ; notes de version et
  guide de mise à niveau.
- Dépend de `describe-the-mcp-catalogue-to-its-client` (instructions, propriétaire des définitions).
- ADR : à proposer si le défaut devient `core` (contrat public MCP rompu).

## Questions ouvertes

- **Défaut** (mainteneur) : `all` ou `core` ?
- **Composition de `core`** (mainteneur) : la liste proposée convient-elle ?
