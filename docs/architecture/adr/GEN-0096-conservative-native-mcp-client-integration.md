---
id: GEN-0096
title: "Intégration conservatrice des clients MCP natifs"
domain: general
rules: false
---

# Intégration conservatrice des clients MCP natifs

## Context

MORPHEUS sert MCP en local par `morpheus mcp --stdio`. Cinq clients le lancent : GitHub Copilot JetBrains, GitHub
Copilot CLI, Claude Code, Claude Desktop et OpenAI Codex. Chacun garde sa propre configuration, que l'utilisateur
modifie aussi. La configurer automatiquement risque d'écraser des données tierces, de s'approprier une entrée
existante ou de supprimer une modification de l'utilisateur.

### Critères de décision

1. Aucune donnée que MORPHEUS n'a pas écrite n'est perdue. Ce critère prime.
2. Rien ne change dans un client tiers sans choix explicite.
3. L'intégration ne demande que l'installation native.

### Alternatives

Étudiées à l'époque :

- **Écraser les fichiers JSON** — détruit les données tierces.
- **Supprimer par nom** — le nom ne prouve pas la propriété.
- **Docker comme point d'entrée local** — contraire à la distribution native.
- **Configurer sans opt-in** — mutation silencieuse.
- **Une configuration universelle** — les formats des clients sont incompatibles.

### Définition écrite et clients

```json
{
  "command": "<install-root>\\morpheus.exe",
  "args": ["mcp", "--stdio"],
  "env": {
    "MORPHEUS_DATA_DIR": "<persistent-data-root>",
    "MORPHEUS_CONFIG_DIR": "<persistent-config-root>"
  }
}
```

| Client | Où l'entrée est écrite |
|---|---|
| Copilot JetBrains | JSON, `servers.morpheus` |
| Claude Desktop | JSON, `mcpServers.morpheus` |
| Copilot CLI | `copilot mcp add/get/remove` |
| Claude Code | `claude mcp add --scope user`, `claude mcp get/remove` |
| Codex | `codex mcp add/get/remove` |

### Page « Clients IA » du setup Windows

La page lit le rapport INI de `-Action Detect`. Un client disponible est décoché ; une entrée gérée est cochée et figée,
sauf si elle est à réparer. Rien n'est sélectionnable pour un client absent, une entrée `morpheus` étrangère ou une
détection en échec.

### Ce que fait l'intégration, ce que sert le serveur

L'intégration écrit la définition du serveur chez le client et s'arrête là : elle n'appelle aucun outil. Le serveur
ainsi configuré sert, lui, son catalogue, outils `WRITE` compris (`contracts/public-surfaces.tsv`) ; ce que ces outils
exigent relève d'ADR-0187 et d'ADR-0194.

## Decision

**Statut : acceptée (2026-07-30).** Responsable : mainteneur du dépôt.

L'intégration est native, sans Docker, explicite, opt-in, et conduite par un registre de propriété : lui seul distingue
ce que MORPHEUS a écrit de ce qui appartient à l'utilisateur. `integration/configure-mcp-clients.ps1` (`Install`,
`Uninstall`, `Detect`) et `integration/configure-mcp-clients-setup.ps1` la portent.

1. **Définition** : `morpheus.exe mcp --stdio`, `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR` sur les racines d'ADR-0185,
   pour tous les clients.
2. **Écriture** : JSON validé (invalide : refusé), sauvegardé, fusionné en gardant le tiers, en UTF-8 sans BOM ;
   commande CLI non interactive, sous timeout, stdout et stderr capturés, arbre tué au dépassement.
3. **Propriété** dans `%LOCALAPPDATA%\MORPHEUS\mcp-client-integrations.json` : `managed` (créée par MORPHEUS) ou
   `preexisting` (déjà compatible). Le nom `morpheus` ne la prouve jamais.
4. **Installation** : absente, créée `managed` ; compatible sans état, `preexisting` ; compatible et `managed`, gardée ;
   incompatible sans état ou modifiée, préservée ; CLI absente, avertissement (échec en strict).
5. **Désinstallation**, par le registre seul : `preexisting`, état retiré ; `managed` intacte, entrée retirée ;
   `managed` modifiée, tout gardé ; déjà absente, état nettoyé ; CLI indisponible, gardée et signalée.
6. **Setup Windows** : page « Clients IA » issue de `Detect`. `/MORPHEUSMCPCLIENTS` sélectionne sans interface, dans les
   mêmes limites ; le wrapper retrouve chaque sélection au registre ; le désinstalleur appelle d'abord le gestionnaire.
7. **Linux** : aucun profil modifié automatiquement ; l'archive TAR.GZ porte guide et scripts.
8. **Sécurité** : l'intégration n'appelle aucun outil `WRITE` ; ni listener réseau, ni secret, ni token, ni mutation
   métier, ni contrôle modifié.

Périmètre : `integration/`, setup Windows. Hors périmètre : serveur MCP (ADR-0179).

## Do's and Don'ts

### Do

- Ne modifier un client tiers que sur sélection explicite.
- Enregistrer la propriété de chaque entrée dans le registre.
- Sauvegarder un fichier JSON avant de l'écrire.
- Donner à tous les clients les mêmes racines de données et de configuration.

### Don't

- Ne pas écraser une entrée étrangère, ni une entrée modifiée par l'utilisateur.
- Ne pas chercher une entrée à supprimer par son nom.
- Ne pas introduire Docker dans le gestionnaire ou dans l'installeur.
- Ne pas automatiser la modification des profils clients Linux.

## Consequences

### Positive

- L'utilisateur évite les erreurs de configuration manuelle et garde ses réglages.
- Une sauvegarde permet le retour arrière ; le registre permet l'audit.
- Tous les clients lisent les mêmes données et la même configuration.

### Negative

- Le script PowerShell et les faux clients de test se maintiennent.
- Chaque client a ses commandes propres.

### Risks

- Un client change le format de sa configuration ou de sa commande : son entrée est alors préservée ou signalée, jamais
  forcée, et le gestionnaire se met à jour.

### Réversibilité

`Uninstall` retire les entrées `managed` intactes. Le registre est un fichier local : le format peut changer au prix
d'une lecture de l'ancien, sans quoi les entrées gérées ne seraient plus reconnues.

## Compliance and Enforcement

### Automated Enforcement

- `McpClientIntegrationArchitectureTest` (`morpheus-architecture-tests`) : gestionnaire natif, opt-in, conduit par le
  registre, sans `docker` ; page issue de la détection ; désinstallation conservatrice ; scripts présents dans les
  archives portables.
- `scripts/validate-m28.ps1` lance `scripts/verify-m28-mcp-client-integration.ps1` et
  `scripts/verify-windows-setup-mcp-smoke.ps1`, avec de faux clients ; `scripts/validate-m28.sh` vérifie le contrat
  statique.

### Manual Enforcement

- La revue vérifie les points 7 et 8 : aucun profil Linux modifié, aucun secret ni contrôle de sécurité touché.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 3, contexte](../arc42/03-contexte-perimetre.md),
  [section 4, stratégie](../arc42/04-strategie-solution.md).
- Étude ou PR : [preuve du jalon M28](../../project/validation/VALIDATION_M28.md),
  [guide des clients MCP](../../user/MCP_CLIENTS.md) ; ADR-0185 (distribution), ADR-0179 (serveur MCP STDIO).
- Remplace : aucun · Remplacé par : —
