# Proposition : retirer du catalogue MCP l'outil de mise à jour qui ne fait que refuser

## Why

Le serveur MCP sert `check_product_update`, dont le gestionnaire ne rend qu'un refus : la recherche de mise à jour lit un
manifeste par URI et reste réservée à la CLI. L'outil occupe une place du catalogue et des jetons du contexte de chaque client,
sans jamais répondre. La feuille de route demande de le retirer ou de le finir ; le mainteneur a choisi le retrait.

## What Changes

- **BREAKING** : `check_product_update` n'est plus servi. Un client MCP qui l'appelle reçoit la réponse d'un outil inconnu au
  lieu d'un refus. Aucun client ne perd une réponse utile : l'outil n'en rendait aucune.
- La ligne `product.update-discovery` de `contracts/public-surfaces.tsv` porte `EXPLICITLY_NOT_EXPOSED` en colonne `mcp`.
- Un gate refuse qu'une source de production de `morpheus-mcp` redéclare cet outil.
- `get_product_info` et la commande `update-check --manifest` ne changent pas.

## Type et parties touchées

Type : fonctionnel.
Parties : Serveur MCP ; Gates et preuves ; Distribution et CI (documentation du contrat).

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `public-surface-convergence` : une exigence ajoutée, sur l'absence d'outil MCP de recherche de mise à jour. Aucune exigence
  existante ne change.

## Périmètre et exclusions

**Inclus :** l'outil, sa ligne de manifeste, ses tests, ses transcriptions, les pages qui le décrivent.

**Exclus :**
- une recherche de mise à jour servie par MCP ou HTTP : elle ferait lire au serveur une URI fournie par un modèle ;
- la commande `update-check` ;
- les textes du profil `core`, portés par `say-what-the-core-tool-profile-leaves-out`, qui s'archive après ce change ;
- les relevés datés (audits, notes de version, historique) qui citent l'outil : ils décrivent leur date.

## Acteurs et surfaces concernés

| Surface | Avant | Après |
|---|---|---|
| CLI | `update-check --manifest` | inchangée |
| MCP | `check_product_update` rend un refus | nom inconnu |
| HTTP local et distant | non exposé | non exposé |

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Le gestionnaire ne rend qu'un refus | existant vérifié | `MorpheusProductMcpTools`, `MorpheusProductMcpToolsTest#updateDiscoveryRefusesOnMcpInsteadOfPerformingFileOrNetworkIo` |
| Retirer l'outil | décision | mainteneur, 2026-12-27 |
| Un gate empêche son retour | proposition | même forme que `McpDeclaresNoProviderPluginToolTest` |

## Impact

- `morpheus-mcp` : `MorpheusProductMcpTools`, ses tests, les transcriptions `catalogue.txt` et `tool-schemas.txt`.
- `morpheus-architecture-tests` : un test à écrire, `ProductionIntegrityContractTest`, `GrowingCollectionToolsArePageableTest`,
  Javadoc de `PublicSurfaceManifestCoversEveryServedToolTest`.
- Contrat : une ligne de `contracts/public-surfaces.tsv`. L'OpenAPI ne décrit pas l'outil.
- Aucune migration, aucune dépendance, aucun ADR : le retrait se renverse en réajoutant l'outil.
- Documentation : `PUBLIC_SURFACES.md`, `PRODUCT_INTEGRITY.md`, `mcp-tool-profile.md`, `record-construction.md`,
  `ROADMAP.md`, `.claude/rules/code-style.md`, notes de la version qui le portera.

## Questions ouvertes

Aucune.
