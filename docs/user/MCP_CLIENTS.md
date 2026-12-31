# Connecter MORPHEUS aux clients MCP

MORPHEUS expose un serveur **Model Context Protocol natif sur STDIO**. Docker n’est requis pour aucune intégration locale.

```text
command  <installation>/morpheus.exe
args     mcp --stdio
```

Sous Linux :

```text
command  <installation>/bin/morpheus
args     mcp --stdio
```

Tous les clients doivent utiliser les mêmes répertoires persistants afin d’interroger la même base SQLite et les mêmes snapshots publiés.

## 1. Installation Windows recommandée

Le setup MORPHEUS exécute une détection réelle avant d'afficher la page **Clients IA** : chaque ligne
reflète l'état constaté sur la machine, pas une simple case à cocher indépendante.

```text
Connecter le MCP natif MORPHEUS à :
  ☐ GitHub Copilot — JetBrains / IntelliJ   [non détecté]
  ☑ GitHub Copilot CLI                      [déjà configuré]
  ☐ Claude Code                             [détecté — disponible]
  ☐ Claude Desktop                          [changera de répertoires de données]
  ☐ OpenAI Codex                            [entrée « morpheus » étrangère, non modifiée]
```

Règles d'affichage par état :

- **non détecté** → case décochée et désactivée ;
- **détecté, disponible** → case décochée, activée (sélection possible) ;
- **déjà configuré** (MORPHEUS possède l'entrée et elle est à jour) → case cochée et désactivée ;
- **programme déplacé** (l'entrée pointe vers un ancien emplacement d'installation, avec les mêmes répertoires de
  données et de configuration) → case cochée, activée : l'entrée est mise à jour à l'installation ;
- **répertoires changés** (l'entrée utilise d'autres répertoires de données ou de configuration que ceux choisis) → case
  décochée, activée. La ligne et le résumé nomment l'ancien et le nouveau répertoire. Cocher la case fait passer ce client
  sur l'autre base ; la laisser décochée le garde sur la sienne ;
- **entrée périmée que l'installeur ne sait pas mettre à jour** (OpenAI Codex, quand le programme ou les répertoires ont
  changé) → case décochée et désactivée. Le client garde son programme et ses répertoires, que la ligne nomme s'ils
  diffèrent. Pour le faire suivre : retirer son entrée (`codex mcp remove morpheus`), puis relancer le setup et cocher le
  client ;
- **entrée non relisible** (OpenAI Codex) → case décochée et désactivée, entrée laissée en place. Codex n'affiche pas la valeur des
  variables d'une entrée : MORPHEUS ne peut pas vérifier la sienne, et ne la dit ni configurée ni modifiée ;
- **conflit** (une entrée `morpheus` n'appartient pas à MORPHEUS, a été modifiée à la main ou ne peut pas être lue, ou le
  fichier JSON est invalide) → case décochée et désactivée, jamais écrasée automatiquement. Pour Copilot CLI et
  Claude Code, la commande qui remplace une entrée modifiée est dans `%LOCALAPPDATA%\MORPHEUS\mcp-clients.log` ; elle ne reprend pas
  ce que vous aviez ajouté. Pour Codex, retirer l'entrée, puis relancer le setup et cocher le client.

Copilot CLI et Claude Code sont mis à jour par leurs propres commandes : l'entrée est retirée, ajoutée, puis relue. Si
l'ajout échoue, l'entrée précédente est rétablie. À la fin de l'installation, la page nomme les clients configurés et ceux qui ne
portent pas les valeurs demandées ; `mcp-clients.log` donne la raison et la marche à suivre. Si l'entrée manque, relancer le setup et
cocher le client : une entrée ajoutée à la main n'est ensuite ni mise à jour ni retirée par MORPHEUS.

Codex accepte l'entrée sans montrer les valeurs de ses variables. La page de fin et `install.log` le disent à part. Pour vérifier :
relancer Codex et contrôler qu'il propose le serveur `morpheus`. **La désinstallation de MORPHEUS ne retire pas cette entrée**, faute de
pouvoir la lire ; la retirer avec `codex mcp remove morpheus`. Ce comportement est tiré du code public de Codex, pas d'un essai.

Pour connaître l'état d'un client, le setup lance ses commandes (`copilot mcp get`, `claude mcp get`, `codex mcp get`). Le client peut
alors démarrer le serveur déclaré, MORPHEUS ou un autre, le temps de répondre.

Une page **Standard / Avancé** précède le choix des répertoires (Avancé permet de personnaliser les
répertoires de données et de configuration) et une page **Résumé** en lecture seule précède l'installation
réelle. Le choix reste explicite : installer MORPHEUS ne modifie aucun client tiers sans sélection de
l'utilisateur, et une installation silencieuse (`/VERYSILENT`) ne modifie que les clients nommés par
`/MORPHEUSMCPCLIENTS="id1,id2"` sur la ligne de commande (identifiants : `copilot-jetbrains`,
`claude-desktop`, `copilot-cli`, `claude-code`, `codex`) — et uniquement parmi les clients que la détection
a laissés sélectionnables. Un client déjà configuré mais non nommé, ou que l'installeur ne sait pas mettre à jour, garde son
entrée, même périmée : `%LOCALAPPDATA%\MORPHEUS\install.log` le nomme et dit ce qui a changé.

Le gestionnaire installé est :

```text
<installation>\integration\configure-mcp-clients.ps1
```

Il applique les garanties suivantes :

- sauvegarde du JSON avant toute écriture ;
- conservation des autres serveurs MCP et propriétés ;
- refus d’écraser une entrée étrangère nommée `morpheus` ;
- exécution idempotente ;
- registre de propriété sous `%LOCALAPPDATA%\MORPHEUS\mcp-client-integrations.json` ;
- journal sous `%LOCALAPPDATA%\MORPHEUS\mcp-clients.log` ;
- sauvegardes sous `%LOCALAPPDATA%\MORPHEUS\backups\mcp-clients` ;
- désinstallation limitée aux entrées toujours conformes à celles créées par MORPHEUS ;
- conservation d’une entrée modifiée manuellement après installation, une variable ou un réglage ajouté compris ;
- arrêt sans rien écrire quand le registre des clients (`%LOCALAPPDATA%\MORPHEUS\mcp-client-integrations.json`) est illisible. Il
  est gardé : le réparer, ou le déplacer, puis relancer le setup. Les entrées déjà présentes dans les clients ne sont alors plus
  gérées par MORPHEUS ;
- désinstallation faite avec un registre illisible : le produit est retiré, mais chaque client garde son entrée `morpheus`, qui
  nomme un programme absent. La retirer à la main (`claude mcp remove morpheus`, `copilot mcp remove morpheus`,
  `codex mcp remove morpheus`, ou la clé `morpheus` du fichier JSON de Claude Desktop et de JetBrains), puis supprimer le registre.

## 2. Premier échange avec un assistant

Une fois le client connecté (section 1 sous Windows, sections 3 à 10 pour une configuration manuelle) et relancé, enregistrer le projet une fois, depuis un terminal ; c'est le seul geste que l'assistant ne peut pas faire :

```powershell
& "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe" projects add --workspace C:\chemin\du\projet
```

Demander ensuite à l'assistant, par exemple : « Avec MORPHEUS, quelles exigences parlent de la connexion ? » Il enchaîne
seul :

```text
list_projects      trouve l'identifiant du projet et son répertoire
sync_project       lit les spécifications et publie un premier snapshot
find_requirements  cherche dans ce snapshot
```

On peut aussi lui demander d'où vient une exigence : `get_requirement_history` rend les changements archivés qui disent
l'avoir écrite.

Après une modification des spécifications, lui demander de resynchroniser : `sync_project` relit le répertoire enregistré.
Sans changement, il ne publie rien et répond `published: false`. Il n'écrit que dans la base de MORPHEUS, jamais dans le
projet. Votre client peut demander votre accord, car l'outil s'annonce comme une écriture.

Si le projet a été composé de plusieurs providers par `morpheus composition sync`, `sync_project` refuse et le dit : relancer cette
commande dans un terminal, puis poursuivre avec l'assistant.

Si le projet n'apparaît pas dans `list_projects`, il n'est pas enregistré, ou le client utilise un autre répertoire de
données que le terminal. Sous Windows, cela arrive quand `MORPHEUS_DATA_DIR` a été posée à la main, ou quand la case d'un
client dont les répertoires changent est restée décochée. `morpheus paths` affiche la base du terminal ; l'entrée du client
porte la sienne dans `MORPHEUS_DATA_DIR`. Relancer le setup et cocher le client les réunit (pour Codex, retirer d'abord
l'entrée : section 1), sauf si la variable posée à la main nomme un autre répertoire : la corriger ou la retirer.

## 3. Configuration commune Windows

Installation per-user par défaut :

```text
command = %LOCALAPPDATA%\Programs\MORPHEUS\morpheus.exe
args    = mcp --stdio
```

Environnement :

```text
MORPHEUS_DATA_DIR   = %LOCALAPPDATA%\MORPHEUS\data
MORPHEUS_CONFIG_DIR = %LOCALAPPDATA%\MORPHEUS\config
```

Exemple conceptuel :

```json
{
  "command": "C:\\Users\\<user>\\AppData\\Local\\Programs\\MORPHEUS\\morpheus.exe",
  "args": ["mcp", "--stdio"],
  "env": {
    "MORPHEUS_DATA_DIR": "C:\\Users\\<user>\\AppData\\Local\\MORPHEUS\\data",
    "MORPHEUS_CONFIG_DIR": "C:\\Users\\<user>\\AppData\\Local\\MORPHEUS\\config"
  }
}
```

### Servir un catalogue d'outils plus court

Sans autre option, le serveur sert tous ses outils, et c'est ce que l'installation configure. Un client qui charge toute la
liste dans son contexte peut demander un catalogue plus court en ajoutant `--tools core` aux arguments :

```json
"args": ["mcp", "--stdio", "--tools", "core"]
```

Pour un client configuré en ligne de commande, l'option se place à la fin : `… mcp --stdio --tools core`.

| Valeur | Ce qui est servi |
|---|---|
| `core` | lire les projets, exigences, changements, décisions, liens, qualité, impact, composition et contexte ; synchroniser un projet |
| `all` (par défaut) | ce que sert `core`, plus les [outils absents de `core`](#outils-absents-de-core) |

- Une autre valeur fait refuser le démarrage, avec les valeurs admises sur la sortie d'erreur.
- L'assistant apprend au début de la session quel catalogue est servi. L'appel d'un outil qui n'en fait pas partie échoue
  comme celui d'un outil inconnu, et la session continue.
- Ce choix réduit ce qui est proposé à l'assistant ; **ce n'est pas un contrôle d'accès**. Le droit d'écrire reste contrôlé
  par MORPHEUS (section 12).
- L'installation n'ajoute jamais l'option d'elle-même, et une mise à jour garde celle que vous avez ajoutée, dans un fichier
  JSON comme en ligne de commande. L'entrée ainsi modifiée n'est plus mise à jour quand le programme ou les répertoires
  changent, et la désinstallation la conserve : corrigez-la ou retirez-la vous-même.
- Relancez le client après la modification.

#### Outils absents de `core`

Seul le profil `all` les sert, y compris ceux qui ne font que lire, exporter ou évaluer :

- Portefeuilles : `create_portfolio`, `register_portfolio_project`, `mark_portfolio_project_missing`,
  `observe_portfolio_freshness`, `add_cross_project_reference`, `get_portfolio_overview`,
  `list_portfolio_references`, `traverse_portfolio`.
- Requêtes structurées et exports : `execute_query`, `export_query`.
- Vues enregistrées : `create_saved_view`, `list_saved_views`, `get_saved_view`, `list_saved_view_versions`,
  `update_saved_view`, `archive_saved_view`, `execute_saved_view`, `export_saved_view`.
- Packs de règles et leur évaluation : `create_policy_pack`, `list_policy_packs`, `get_policy_pack`,
  `list_policy_pack_versions`, `update_policy_pack`, `activate_policy_pack`, `deactivate_policy_pack`,
  `list_policy_activations`, `put_policy_override`, `list_policy_overrides`, `evaluate_policies`,
  `dry_run_policy_pack`, `get_policy_audit`.
- Raisonnement assisté : `list_reasoning_adapters`, `reason_with_evidence`.
- Application d'une transition de cycle de vie : `apply_change_lifecycle_transition`.

## 4. GitHub Copilot dans IntelliJ / JetBrains

Le gestionnaire fusionne `servers.morpheus` dans :

```text
%LOCALAPPDATA%\github-copilot\intellij\mcp.json
```

Forme créée :

```json
{
  "servers": {
    "morpheus": {
      "command": "C:\\Users\\<user>\\AppData\\Local\\Programs\\MORPHEUS\\morpheus.exe",
      "args": ["mcp", "--stdio"],
      "env": {
        "MORPHEUS_DATA_DIR": "C:\\Users\\<user>\\AppData\\Local\\MORPHEUS\\data",
        "MORPHEUS_CONFIG_DIR": "C:\\Users\\<user>\\AppData\\Local\\MORPHEUS\\config"
      }
    }
  }
}
```

Dans Copilot Chat, utiliser le mode **Agent**, ouvrir les outils MCP et vérifier que le serveur `morpheus` est disponible.

## 5. GitHub Copilot CLI

Enregistrement manuel équivalent. Garder les apostrophes autour de `'--'` : npm installe Copilot CLI comme un script, et
PowerShell retire un `--` sans apostrophes avant de le lancer. L'entrée serait alors écrite sans `--stdio`.

```powershell
$MorpheusExe = "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe"
$DataRoot = "$env:LOCALAPPDATA\MORPHEUS\data"
$ConfigRoot = "$env:LOCALAPPDATA\MORPHEUS\config"

copilot mcp add morpheus `
  --env "MORPHEUS_DATA_DIR=$DataRoot" `
  --env "MORPHEUS_CONFIG_DIR=$ConfigRoot" `
  '--' "$MorpheusExe" mcp --stdio
```

Contrôle :

```powershell
copilot mcp get morpheus --json
copilot mcp list --json
```

Suppression manuelle :

```powershell
copilot mcp remove morpheus
```

## 6. Claude Code

Le nom du serveur suit immédiatement `mcp add`. L'option `--env` accepte plusieurs valeurs : un nom écrit après elle
serait lu comme une variable d'environnement de plus, et Claude Code refuserait la commande
(`Invalid environment variable format: morpheus`).

```powershell
$MorpheusExe = "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe"
$DataRoot = "$env:LOCALAPPDATA\MORPHEUS\data"
$ConfigRoot = "$env:LOCALAPPDATA\MORPHEUS\config"

claude mcp add morpheus `
  --scope user `
  --env "MORPHEUS_DATA_DIR=$DataRoot" `
  --env "MORPHEUS_CONFIG_DIR=$ConfigRoot" `
  '--' "$MorpheusExe" mcp --stdio
```

Contrôle :

```powershell
claude mcp list
claude mcp get morpheus
```

Dans Claude Code :

```text
/mcp
```

Suppression :

```powershell
claude mcp remove morpheus
```

## 7. Claude Desktop

Le fichier Windows est :

```text
%APPDATA%\Claude\claude_desktop_config.json
```

Quand Claude Desktop est installé depuis le Microsoft Store, son profil est celui du paquet,
`%LOCALAPPDATA%\Packages\Claude_<identifiant>\LocalCache\Roaming\Claude\claude_desktop_config.json`. Ce profil n'est
retenu que si le paquet est installé pour l'utilisateur : un dossier `Packages\Claude_*` laissé par une désinstallation
ne compte pas, et c'est alors le fichier de `%APPDATA%\Claude` qui est configuré.

Le gestionnaire fusionne uniquement `mcpServers.morpheus` :

```json
{
  "mcpServers": {
    "morpheus": {
      "command": "C:\\Users\\<user>\\AppData\\Local\\Programs\\MORPHEUS\\morpheus.exe",
      "args": ["mcp", "--stdio"],
      "env": {
        "MORPHEUS_DATA_DIR": "C:\\Users\\<user>\\AppData\\Local\\MORPHEUS\\data",
        "MORPHEUS_CONFIG_DIR": "C:\\Users\\<user>\\AppData\\Local\\MORPHEUS\\config"
      }
    }
  }
}
```

Quitter complètement Claude Desktop puis le relancer après modification.

## 8. OpenAI Codex

```powershell
$MorpheusExe = "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe"
$DataRoot = "$env:LOCALAPPDATA\MORPHEUS\data"
$ConfigRoot = "$env:LOCALAPPDATA\MORPHEUS\config"

codex mcp add morpheus `
  --env "MORPHEUS_DATA_DIR=$DataRoot" `
  --env "MORPHEUS_CONFIG_DIR=$ConfigRoot" `
  '--' "$MorpheusExe" mcp --stdio
```

Contrôle :

```powershell
codex mcp get morpheus
codex mcp list
```

Suppression :

```powershell
codex mcp remove morpheus
```

Codex CLI et l’intégration IDE utilisent la configuration MCP du même environnement Codex.

## 9. Distribution ZIP / configuration manuelle

Depuis la racine extraite :

```powershell
& .\integration\configure-mcp-clients.ps1 `
  -InstallRoot (Resolve-Path .) `
  -CopilotJetBrains `
  -CopilotCli `
  -ClaudeCode `
  -ClaudeDesktop `
  -Codex
```

Configurer uniquement certains clients en ne passant que les switches concernés.

Pour retirer les intégrations gérées :

```powershell
& .\integration\configure-mcp-clients.ps1 `
  -InstallRoot (Resolve-Path .) `
  -Action Uninstall
```

## 10. Linux

La configuration est manuelle. Exemple générique :

```json
{
  "command": "/opt/morpheus/bin/morpheus",
  "args": ["mcp", "--stdio"],
  "env": {
    "MORPHEUS_DATA_DIR": "/home/<user>/.local/share/morpheus",
    "MORPHEUS_CONFIG_DIR": "/home/<user>/.config/morpheus"
  }
}
```

Avec XDG :

```text
MORPHEUS_DATA_DIR=$XDG_DATA_HOME/morpheus
MORPHEUS_CONFIG_DIR=$XDG_CONFIG_HOME/morpheus
```

Sans XDG :

```text
MORPHEUS_DATA_DIR=~/.local/share/morpheus
MORPHEUS_CONFIG_DIR=~/.config/morpheus
```

## 11. Diagnostic

Si le client annonce que le serveur MORPHEUS ne démarre pas, vérifier la variable `MORPHEUS_OPERATIONAL_LOGS` de son
environnement : une valeur qui n'est pas un mode connu fait refuser le démarrage, avec le motif sur la sortie d'erreur
du serveur. Voir « Journal opérationnel » dans le guide d'installation.

Tester le launcher :

```powershell
& "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe" --version
& "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe" paths
```

Ne pas tester `mcp --stdio` comme une commande interactive ordinaire : le processus attend une négociation JSON-RPC MCP sur stdin et réserve stdout au protocole.

Consulter :

```text
%LOCALAPPDATA%\MORPHEUS\mcp-clients.log
%LOCALAPPDATA%\MORPHEUS\mcp-client-integrations.json
```

Une entrée sélectionnée mais non créée peut indiquer :

- client CLI absent du `PATH` ;
- entrée `morpheus` étrangère déjà présente ;
- JSON invalide ;
- client modifié depuis une installation précédente ;
- commande cliente ayant dépassé le timeout borné.

## 12. Sécurité et writes

Le câblage d’un client ne lui accorde pas automatiquement la capacité de modifier un changement.

```text
READ_CHANGES != WRITE_CHANGE
ALLOWED != applied
```

Le tool `apply_change_lifecycle_transition` conserve les garde-fous applicatifs : capability explicite, confirmation, CAS, idempotency et audit. Sans provider `WRITE_CHANGE`, la mutation est refusée.

Un refus se lit comme un refus : le résultat de l'outil porte `isError: true` et son corps JSON garde l'état (`CONFLICT`, `NOT_AUTHORIZED`, `REQUIRES_CONFIRMATION` ou `REJECTED`) et la raison. Seuls `APPLIED` et `ALREADY_APPLIED` sont des succès.
