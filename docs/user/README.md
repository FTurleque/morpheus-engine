# Guide utilisateur MORPHEUS

MORPHEUS est un **Specification & Intent Intelligence Engine** local-first. Il normalise, versionne, compose et expose les faits de spécification et d’intention via CLI, MCP STDIO et API HTTP.

Version stable publiée : **MORPHEUS 1.2.5** (26 décembre 2026). Ces pages décrivent **1.2.6**, en préparation : ses fichiers seront ceux de sa publication, et ceux de la release publiée portent `1.2.5`.
Avant de mettre à jour, lire le guide de la version installée vers la suivante : [UPGRADE_1_2_4.md](UPGRADE_1_2_4.md) depuis 1.2.1, [UPGRADE_1_2_5.md](UPGRADE_1_2_5.md) depuis 1.2.4, [UPGRADE_1_2_6.md](UPGRADE_1_2_6.md) depuis 1.2.5. 1.2.4, 1.2.5 et 1.2.6 font chacune avancer le schéma de la base : une base ouverte par l’une ne se rouvre pas avec la précédente.

## Capacités principales

MORPHEUS permet notamment de :

- publier et interroger requirements, changes, contraintes, décisions, critères et tâches ;
- conserver identité, versions, snapshots et provenance ;
- composer plusieurs providers sans masquer les conflits ;
- corréler plusieurs projets dans un portfolio ;
- exécuter un Query DSL provider-neutral ;
- gérer des saved views et exporter JSON/CSV/Markdown ;
- appliquer des Policy Packs versionnés et auditables ;
- évaluer des policies en dry-run sans mutation ;
- exposer un serveur HTTPS d’équipe explicitement opt-in ;
- produire des analyses assistées séparant faits, inférences et suggestions ;
- connecter le MCP natif à Copilot, Claude et Codex.

## Surfaces

| Surface | Usage | Transport | Écriture |
|---|---|---|---|
| CLI | humain, scripts, administration | processus local | explicite |
| MCP | IDE, agents, orchestrateurs | STDIO / JSON-RPC | selon tool et capability |
| API locale | intégration locale | HTTP `/api/v1`, loopback | selon route |
| API remote | équipe | HTTPS `/api/v1` | RBAC READ/WRITE/ADMIN |

Les surfaces reposent sur les mêmes services applicatifs et les omissions sont explicites.

## Démarrage rapide

```bash
morpheus projects add --workspace /path/to/project
morpheus projects list
morpheus sync --project <projectId>
morpheus sync-status --project <projectId>
```

Le dossier doit contenir des spécifications OpenSpec ou Structured Markdown ; [QUICKSTART.md](QUICKSTART.md) donne un projet d’exemple à copier. Référence des commandes : [CLI.md](CLI.md). Vocabulaire : [GLOSSAIRE.md](GLOSSAIRE.md).

## MCP et clients IA

Serveur local :

```text
morpheus mcp --stdio
```

Clients pris en charge par le gestionnaire Windows opt-in :

```text
GitHub Copilot — JetBrains / IntelliJ
GitHub Copilot CLI
Claude Code
Claude Desktop
OpenAI Codex
```

Le gestionnaire sauvegarde avant écriture, conserve les autres serveurs, refuse d’écraser une entrée `morpheus` étrangère, conserve les modifications manuelles et retire uniquement les entrées qu’il gère encore. Docker n’est pas requis.

Guide : [MCP_CLIENTS.md](MCP_CLIENTS.md).

## Données persistantes

```text
--data-dir PATH       MORPHEUS_DATA_DIR
--config-dir PATH     MORPHEUS_CONFIG_DIR
--db PATH             MORPHEUS_DB
```

Windows :

```text
data    %LOCALAPPDATA%\MORPHEUS\data
config  %LOCALAPPDATA%\MORPHEUS\config
db      %LOCALAPPDATA%\MORPHEUS\data\morpheus.db
```

Linux :

```text
data    $XDG_DATA_HOME/morpheus ou ~/.local/share/morpheus
config  $XDG_CONFIG_HOME/morpheus ou ~/.config/morpheus
```

## Garanties structurantes

**Ce que MORPHEUS affirme**

- Un changement proposé n’apparaît jamais comme en vigueur tant qu’il n’a pas été appliqué.
- Les exigences en vigueur ne changent que par une synchronisation : MORPHEUS n’applique jamais lui-même un changement proposé aux spécifications.
- « Inconnu » n’est pas « échec » : une information absente est signalée comme absente.
- L’identité d’une entité, sa version et son emplacement dans un fichier sont trois informations distinctes : modifier l’énoncé d’une exigence en crée une nouvelle version, pas une nouvelle exigence.
- La version d’une spécification et le snapshot qui la publie sont deux objets distincts.

**Ce que MORPHEUS écrit**

- Le droit de lire les changements ne donne pas celui de les modifier.
- Une transition jugée possible n’est pas appliquée pour autant : l’application est une commande séparée, avec confirmation.
- Exporter, enregistrer une vue ou demander une analyse assistée ne modifie aucune spécification publiée.
- Une vue enregistrée est une requête rejouée à chaque appel, pas une copie des données.
- L’analyse assistée présente séparément les faits et ce qui en est déduit.

**Où MORPHEUS s’exécute**

- Le mode local se suffit à lui-même ; le serveur distant ne démarre que si on le demande.
- Sur le serveur distant, s’authentifier ne donne pas tous les droits : chaque route exige un rôle.
- La connexion à un client IA se fait sur demande, conserve une entrée `morpheus` que MORPHEUS n’a pas créée et ne demande pas Docker.

MORPHEUS préfère `UNAVAILABLE` ou `UNKNOWN` à un fait inventé.

## Documentation associée

- [Installation](INSTALLATION.md)
- [Démarrage rapide](QUICKSTART.md)
- [Glossaire](GLOSSAIRE.md) — les termes de ces guides, une phrase chacun
- [Référence CLI](CLI.md)
- [Clients MCP](MCP_CLIENTS.md)
- [Intégrations optionnelles](INTEGRATIONS.md)
- [Portfolios](PORTFOLIOS.md)
- [Query DSL / Saved Views / Reporting](QUERY_VIEWS_REPORTING.md)
- [Policy Packs](POLICY_PACKS.md)
- [Team / Remote Server](TEAM_REMOTE_SERVER.md)
- [Assisted Reasoning](ASSISTED_REASONING.md)
- [Plugins provider](PROVIDER_PLUGINS.md)
- [Upgrade 1.2.6](UPGRADE_1_2_6.md) — version en préparation, fait avancer le schéma SQLite (V030) : sauvegarde obligatoire avant d'installer
- [Upgrade 1.2.5](UPGRADE_1_2_5.md) — fait avancer le schéma SQLite (V029) : sauvegarde obligatoire avant d'installer
- [Upgrade 1.2.4](UPGRADE_1_2_4.md) — fait avancer le schéma SQLite (V028) : sauvegarde obligatoire avant d'installer
- [Upgrade 1.2.1](UPGRADE_1_2_1.md) — fait avancer le schéma SQLite : sauvegarde obligatoire avant d'installer
- [Upgrade 1.2](UPGRADE_1_2.md)
- [Intégrité produit](PRODUCT_INTEGRITY.md)
- [Upgrade 1.1](UPGRADE_1_1.md)
- [Notes de version](release-notes/)

Pour compiler, modifier ou étendre MORPHEUS, voir le [guide développeur](../developer/README.md). Les preuves de qualification des releases sont dans le [suivi du projet](../project/README.md).
