# Proposition : retenir les racines choisies d'une version de l'installeur à l'autre

## Why

Un utilisateur qui a choisi ses répertoires de données et de configuration en mode Avancé les perd à la mise à jour :
l'assistant repart en Standard, sur les racines par défaut. Il coche d'office la réparation des clients IA, qui pointent
alors sur une base vide ou ancienne, sans message, y compris en mode silencieux (AUD-DEP-45). Dès la première
installation, ces racines ne valent que pour les clients IA : `morpheus` lancé au terminal reste sur la base par défaut, et
deux bases coexistent (AUD-DEP-48).

## What Changes

- L'installeur mémorise le type d'installation et les deux racines, et les repropose à la mise à jour.
- Deux paramètres de ligne de commande nomment les racines d'une installation silencieuse.
- **BREAKING** : une installation silencieuse ne touche que les clients IA nommés par `/MORPHEUSMCPCLIENTS`. Elle réparait
  aussi, sans le dire, tout client déjà géré dont une valeur avait changé.
- Une réparation qui change la base d'un client annonce l'ancienne et la nouvelle racine, et n'est pas cochée d'office.
- **BREAKING** : des racines personnalisées sont écrites dans l'environnement utilisateur. `morpheus` lancé au terminal
  passe alors sur ces racines, journaux et sauvegardes compris. La désinstallation retire ces variables si elles portent
  encore la valeur écrite.

## Type et parties touchées

Type : correction. Parties : Distribution et CI ; CLI et câblage (environnement lu, code inchangé) ; Gates et preuves.

## Capabilities

### New Capabilities
- `installer-chosen-roots` : ce que l'installeur Windows retient des racines choisies, à qui il les transmet, et comment il
  annonce leur changement.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** `MORPHEUS.iss`, le relevé de détection de `configure-mcp-clients.ps1`, leurs scénarios, les pages utilisateur.

**Exclus :**
- Déplacer ou fusionner des bases existantes : l'installeur choisit un emplacement, il ne touche pas au contenu.
- La réparation des clients en ligne de commande : change `repair-command-line-mcp-clients-through-the-installer`, qui
  dépend de celui-ci.
- Le refus d'une racine sous le programme : change `keep-persistent-data-out-of-the-program-directory`.
- `MORPHEUS_DB`, `MORPHEUS_LOGS_DIR` et `MORPHEUS_BACKUPS_DIR` : l'installeur ne propose pas ces réglages.

## Acteurs et surfaces concernés

Utilisateur Windows de l'installeur ; déploiement silencieux ; clients IA gérés. CLI : même code, environnement différent.
MCP : racines des clients. HTTP local et serveur distant : même environnement que la CLI quand ils sont lancés d'un terminal.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| L'assistant repart toujours en Standard | existant vérifié | `MORPHEUS.iss`, `InitializeWizard` ; aucun appel `GetPreviousData` |
| Une entrée à réparer est cochée d'office, et rien ne la décoche en silencieux | existant vérifié | `MORPHEUS.iss`, `RefreshClientsPage`, `ApplyCommandLineClientSelection` |
| Le registre des clients disparaît quand aucun client n'est géré | existant vérifié | `configure-mcp-clients.ps1`, `Save-ManagedState` |
| `MORPHEUS_DATA_DIR` déplace aussi journaux et sauvegardes | existant vérifié | `CliLayout#resolve` |
| Écrire les deux variables utilisateur, les retirer si elles portent encore la valeur de l'installeur | décision | [DÉCISION] mainteneur, 2026-12-27 |
| Paramètres, annonce du changement, clients nommés seuls | proposition | option recommandée du lot |

## Impact

`distribution/windows/MORPHEUS.iss`, `integration/configure-mcp-clients.ps1`,
`scripts/verify-windows-setup-mcp-smoke.ps1`, `scripts/verify-m28-mcp-client-integration.ps1`,
`McpClientIntegrationArchitectureTest`, `docs/user/INSTALLATION.md`, `docs/user/MCP_CLIENTS.md`, `docs/developer/MCP.md`.
ADR : aucun nouveau. GEN-0096 (mêmes racines pour tous les clients, rien sans choix explicite) et GEN-0185 (Setup par
utilisateur) sont respectés.

Coûteux à inverser : le nom des clés mémorisées et des paramètres, qu'un déploiement automatisé reprend.

Ordre : après `keep-persistent-data-out-of-the-program-directory`, dont le contrôle s'applique aux racines mémorisées.
Les deux changes ont des capacités distinctes ; l'ordre d'archivage est libre.

## Questions ouvertes

Aucune.
