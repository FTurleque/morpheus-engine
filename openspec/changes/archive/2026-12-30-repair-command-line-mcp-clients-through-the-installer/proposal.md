# Proposition : réparer par l'installeur les clients MCP en ligne de commande

## Why

L'installeur annonce qu'une entrée MORPHEUS périmée de GitHub Copilot CLI, Claude Code ou Codex sera réparée, coche la case,
puis ne fait rien : le gestionnaire quitte la fonction sans agir, sans avertir et sans journaliser. L'installeur conclut
pourtant que le client est configuré, car il ne vérifie que la présence de son identifiant au registre. Le client garde un
programme ou des données qui n'existent peut-être plus (AUD-DEP-46). Les clients configurés par un fichier JSON, eux, sont
réparés.

## What Changes

- Une entrée périmée que MORPHEUS a écrite est retirée puis ajoutée par les commandes officielles du client, et relue.
- Un ajout qui échoue rétablit l'entrée précédente ; le journal dit laquelle est en place.
- Une entrée que l'utilisateur a complétée, par exemple avec `--tools core`, est conservée et signalée : la réparer
  effacerait son réglage.
- L'installeur n'annonce un client configuré que si cette exécution a trouvé les valeurs demandées dans le client et si le registre
  porte la même commande et les mêmes racines.

## Type et parties touchées

Type : correction. Parties : Distribution et CI ; Serveur MCP (configuration des clients, serveur inchangé) ; Gates et
preuves.

## Capabilities

### New Capabilities
- `installer-mcp-client-repair` : ce que l'installeur fait d'une entrée MCP qu'il a écrite dans un client en ligne de
  commande et qui n'est plus à jour.

### Modified Capabilities
- `installer-chosen-roots` : l'entrée que le gestionnaire ne sait pas mettre à jour est désormais celle d'un client non
  relevé, comme Codex ; Claude Code et Copilot CLI sont réparés.

## Périmètre et exclusions

**Inclus :** `integration/configure-mcp-clients.ps1`, `integration/configure-mcp-clients-setup.ps1`, le faux client des
scénarios, les pages MCP.

**Exclus :**
- Les clients configurés par fichier JSON : ils sont déjà réparés. Une option ajoutée y est conservée, une variable ajoutée ne
  l'est pas : ce défaut antérieur se corrige à part.
- Écrire directement dans les fichiers des clients en ligne de commande : leur format ne nous appartient pas.
- Choisir quand proposer la réparation : change `remember-the-chosen-roots-across-installer-updates`.
- Une entrée étrangère ou préexistante : elle reste intacte.

## Acteurs et surfaces concernés

Utilisateur Windows de Copilot CLI, Claude Code ou Codex ; déploiement silencieux. Serveur MCP, CLI, HTTP local et serveur
distant : inchangés.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Une entrée gérée, périmée et conforme au registre sort sans action | existant vérifié | `configure-mcp-clients.ps1`, `Install-CliClient`, `return` nu |
| L'installeur ne vérifie que l'identifiant | existant vérifié | `configure-mcp-clients-setup.ps1` |
| La conformité est jugée par recherche de sous-chaînes | existant vérifié | `Test-ManagedCliProbeMatches` |
| Aucun scénario ne répare un client en ligne de commande, et le faux client accepte un ajout en double | existant vérifié | `scripts/verify-m28-mcp-client-integration.ps1`, scénario 8, `New-FakeMcpCli` |
| `claude mcp remove` retire l'entrée du périmètre qui la porte quand `--scope` manque | existant vérifié | aide de la commande, lue le 2026-12-27 |
| Forme exacte de la sortie de `mcp get` de Claude Code 2.1.337 et de Copilot CLI 1.0.77 | existant vérifié | relevé du 2026-12-29, page durable |
| Forme de la sortie de `mcp get` de Codex, valeurs des variables masquées | lu dans son code public, non essayé | `codex-rs/cli/src/mcp_cmd.rs`, lu le 2026-12-30 ; client absent du poste : son entrée n'est jamais réparée |
| Retirer puis ajouter, rétablir, conserver une entrée complétée | proposition | option recommandée du lot |

## Impact

`integration/`, `scripts/verify-m28-mcp-client-integration.ps1`, `McpClientIntegrationArchitectureTest`,
`docs/user/MCP_CLIENTS.md`, `docs/developer/MCP.md`, `integration/README.md`. ADR : aucun nouveau, GEN-0096 décide déjà les
commandes officielles, la propriété des entrées et la conservation de ce que l'utilisateur modifie. Retour arrière sans
migration : le format du registre ne change pas.

**Dépend de** `remember-the-chosen-roots-across-installer-updates` : réparer ces clients avant de retenir les racines
étendrait à eux le rebranchement sur la base par défaut. Les deux changes touchent `configure-mcp-clients.ps1` ; leurs
capacités sont distinctes.

## Questions ouvertes

Aucune.
