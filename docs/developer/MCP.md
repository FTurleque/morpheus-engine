# Serveur MCP MORPHEUS

MORPHEUS expose un serveur **Model Context Protocol natif sur STDIO** pour IDE, agents et orchestrateurs locaux. M28 ajoute le câblage opt-in vers Copilot, Claude et Codex sans introduire Docker, serveur web ou logique métier dans la couche d’intégration.

```text
client MCP
   |
   | JSON-RPC over stdin/stdout
   v
morpheus mcp --stdio
   |
   v
morpheus-mcp -> application -> domain / stores / providers
```

## 1. Lancement

```bash
morpheus mcp --stdio
morpheus --db /path/to/morpheus.db mcp --stdio
morpheus mcp --stdio --tools core
```

`--tools core|all` choisit le profil d'outils servi ; sans l'option, tous les outils le sont. Les outils que `core` ne
sert pas sont listés dans le [guide des clients](../user/MCP_CLIENTS.md#outils-absents-de-core). Le profil est lu par
`McpLaunchOptions`, déclaré par chaque outil et appliqué à l'assemblage du serveur : vue et tailles dans
[`mcp-tool-profile`](specifications/mcp-tool-profile.md).

Contrat transport :

```text
SDK        Java MCP SDK 2.2.1
transport  STDIO
stdout     JSON-RPC MCP uniquement
stderr     diagnostics uniquement
inputs     JSON Schemas stricts
server     morpheus
```

`--json` n’est pas utilisé en mode MCP : stdout appartient exclusivement au protocole.

## 2. Composition du serveur

`MorpheusMcpServer` (`com.morpheus.mcp.server`) enregistre les familles de tools suivantes, chacune servie par sa
classe de `com.morpheus.mcp` ([ADR-0149](../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md)) :

```text
MorpheusSpecificationMcpTools          spécification courante et contexte d'une spécification
MorpheusRequirementMcpTools            recherche et traçabilité des requirements
MorpheusChangeMcpTools                 changes, éléments attachés, contexte et faits de lifecycle
MorpheusAcceptanceCriteriaMcpTools     critères d'acceptation d'un change
MorpheusSyncStatusMcpTools             fraîcheur de synchronisation
MorpheusProjectMcpTools                liste des projets et synchronisation de l'un d'eux
MorpheusQualityMcpTools                rapport qualité du snapshot ACTIVE
MorpheusChangeAnalysisMcpTools         impact d'un change lu dans le workspace enregistré
MorpheusProductMcpTools                version et informations produit
MorpheusPortfolioMcpTools              portfolios et références inter-projets
MorpheusQueryMcpTools                  Query DSL / saved views / exports
MorpheusPolicyMcpTools                 évaluations et dry-run policies
MorpheusPolicyMcpManagementTools       gestion explicite des Policy Packs
MorpheusReasoningMcpTools              reasoning fondé sur preuves
MorpheusExternalReferenceMcpTools      résolution MINOS optionnelle
MorpheusAugmentedContextMcpTools       contexte NEXUS optionnel
MorpheusJarvisOrchestrationMcpTools    état et évaluation orchestration
MorpheusCompositionMcpTools            composition multi-provider
MorpheusControlledLifecycleMcpTools    mutation lifecycle contrôlée
```

Les définitions des tools du catalogue (noms, descriptions, schémas) sont dans `MorpheusMcpToolCatalog` ; le
serveur les publie dans cet ordre et refuse de démarrer si l'une n'est servie par aucune classe.

Tout tool, du catalogue ou d'une autre classe, est déclaré par un `McpToolDefinition` : nom, description, paramètres
décrits, paramètres obligatoires, intention (`READ` ou `WRITE`) et profil (`CORE` ou `ALL`). Un paramètre sans description
et un tool sans profil sont refusés à la construction. Un tool hors du profil servi n'est pas enregistré : le SDK répond
à son appel comme à un nom inconnu. Ce que le serveur dit de lui-même et la façon d'ajouter un tool sont dans
[`mcp-catalogue-self-description`](specifications/mcp-catalogue-self-description.md).

Le serveur publie la capability `tools`, active `validateToolInputs=true` et construit les handlers sur les mêmes services applicatifs que la CLI et l’API.

## 3. Cycle d’une session

```mermaid
sequenceDiagram
    participant Client as Client MCP
    participant Server as MORPHEUS MCP
    participant App as Application

    Client->>Server: initialize
    Server-->>Client: capabilities + instructions
    Client->>Server: tools/list
    Server-->>Client: catalogue + schemas décrits + readOnlyHint
    Client->>Server: tools/call(name, arguments)
    Server->>Server: validation JSON Schema
    Server->>App: requête ou commande typée
    App-->>Server: résultat métier
    Server-->>Client: tool result
```

Les erreurs de schéma sont rejetées avant l’appel applicatif. Les erreurs métier attendues deviennent des résultats MCP en erreur sans exposer de stack trace sur stdout.

Un refus que le service *rend* au lieu de le lever est aussi un résultat en erreur : `apply_change_lifecycle_transition` répond `isError: true` pour `CONFLICT`, `NOT_AUTHORIZED`, `REQUIRES_CONFIRMATION` et `REJECTED`, et `isError: false` pour `APPLIED` et `ALREADY_APPLIED`. Le corps JSON est identique dans les deux cas (`state`, `reason`, `lifecycleState`, `audit`). La partition est `ChangeLifecycleMutationResultState.successful()`, et tout résultat d'erreur est construit par `McpToolFailure` (ADR-0102).

Un identifiant qui ne désigne rien est un résultat en erreur qui le nomme : `project not found: <id>`, `change not found: <id>`, `requirement not found: <id>`, `external reference not found: <id>`. Un projet enregistré sans snapshot `ACTIVE` en est un autre : `project has no ACTIVE snapshot: <id>`, et `sync_project` le règle. `get_change_status` et `get_blocking_conditions` n'évaluent que le travail en cours : un changement archivé y est une erreur, `change is archived: <id>; only changes in progress are assessed`, alors que `get_change` le rend. Un résultat vide veut donc dire que ce qui est nommé existe et ne porte rien, requêtes et exports à portée projet compris. `get_sync_status` rend `UNKNOWN` sans erreur pour un projet enregistré jamais synchronisé. `evaluate_policies` et `dry_run_policy_pack` rendent alors leur rapport, et `apply_change_lifecycle_transition` son propre état de résultat ; un projet absent reste une erreur pour les trois. Chaque outil demande le projet au `RegisteredProjects` de son runtime ; un appel direct à `findProject` est refusé par la suite d'architecture. Détail : [`named-entity-resolution`](specifications/named-entity-resolution.md).

Un outil qui lit une collection qui ne fait que croître prend `offset` et `limit` (50 par défaut, de 1 à 100), parce que le conseil rendu quand une réponse dépasse le cadre d'1 Mio est de « réessayer avec un `limit` plus petit ». Les bornes sont lues et déclarées par `PageArguments`, la page est `PagedEnvelope.slice`, et `GrowingCollectionToolsArePageableTest` refuse tout outil servi qui ne pagine pas sans figurer, avec une raison, dans sa liste d'exemptions (ADR-0151). Aujourd'hui : `get_policy_audit`, `get_quality_report` (ses constats), `list_policy_pack_versions`, `list_projects`, `list_saved_view_versions`. Pour tous sauf `get_policy_audit`, la borne limite la réponse, pas la lecture. `get_policy_audit` est borné à la source : la page est demandée au store (`PageArguments.request`), qui ne construit que ses enregistrements (ADR-0151).

## 4. Lecture, gestion et mutation

La majorité des tools sont read-only. Certaines surfaces administratives ou lifecycle sont explicitement mutantes, mais aucune lecture ne se transforme implicitement en écriture. Chaque tool l'annonce par l'annotation `readOnlyHint`, que `ServedCatalogueDescribesItselfTest` tient égale à la colonne `intent` du manifeste ; c'est une indication pour le client, pas un contrôle.

```text
READ != WRITE
ALLOWED != applied
policy evaluation != policy mutation
reasoning != lifecycle mutation
saved view query != materialized truth
export != mutation
```

Le tool `sync_project` écrit dans la base de MORPHEUS, jamais dans le workspace : il publie un snapshot du projet désigné
par `projectId`, sans chemin, sans forçage et sans confirmation (ADR-0194). Son reçu dit combien de changements archivés le
snapshot n'a pas (`archivedChangesLeftOut`), et quelle révision demandée n'a pas été attachée faute de publication
(`unattachedRevision`). Un projet dont le snapshot `ACTIVE` est composé avec un autre provider est refusé : l'utilisateur le
rafraîchit par `morpheus composition sync`. Aucun tool n'enregistre un projet. Détail et
refus : [`mcp-project-bootstrap`](specifications/mcp-project-bootstrap.md).

Le tool `get_quality_report` rend le rapport de la commande `quality`, constats par page. Le tool `analyze_change` relit le
workspace enregistré, comme `sync_project`, mais n'écrit rien : ni snapshot, ni état de synchronisation, ni liaison
d'identité. Détail, refus et tailles : [`mcp-quality-and-analysis`](specifications/mcp-quality-and-analysis.md).

Le tool `apply_change_lifecycle_transition` conserve les garde-fous :

```text
WRITE_CHANGE capability explicite
confirmation requise
expectedRevision / CAS
idempotencyKey
validation lifecycle
state + audit atomiques
```

Sans resolver `WRITE_CHANGE`, le serveur utilise une politique deny-by-default.

`get_requirement_history` (`READ`, profils `core` et `all`) rend les écritures que l'archive déclare pour une exigence
courante ([contrat](specifications/requirement-change-history.md)).

## 5. Frontières d’architecture

```text
transport MCP  -> adapter seulement
application    -> use cases et autorisations
store          -> atomicité, CAS, idempotence, audit
provider       -> faits et capabilities
core métier    -> indépendant du packaging et du client MCP
```

Invariants :

```text
MCP request type -X-> domain model
client config type -X-> application model
stdout diagnostics -X-> MCP transport
provider-specific type -X-> domain identity
transport choice -X-> business rule
```

## 6. Câblage clients M28

M28 fournit dans les distributions :

```text
integration/configure-mcp-clients.ps1
integration/configure-mcp-clients-setup.ps1
integration/README.md
```

Clients Windows pris en charge :

```text
GitHub Copilot — JetBrains / IntelliJ
GitHub Copilot CLI
Claude Code
Claude Desktop
OpenAI Codex
```

Définition commune :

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

Le gestionnaire est **Windows-only** pour les mutations automatiques de profils. La distribution Linux embarque le guide et le gestionnaire pour parité documentaire, mais la configuration des clients Linux reste manuelle.

## 7. Clients JSON

### Copilot JetBrains

```text
path       %LOCALAPPDATA%\github-copilot\intellij\mcp.json
container  servers
entry      morpheus
```

### Claude Desktop

```text
path       %APPDATA%\Claude\claude_desktop_config.json
container  mcpServers
entry      morpheus
```

Le merge :

- préserve les propriétés racine ;
- préserve les autres serveurs ;
- écrit en UTF-8 sans BOM ;
- utilise une indentation stable de deux espaces ;
- sauvegarde le fichier existant avant modification ;
- rejette un JSON invalide avant toute écriture.

## 8. Clients CLI

Les clients sont pilotés par leurs commandes officielles `mcp add`, `mcp get` et `mcp remove`.

```text
Copilot CLI  copilot mcp ...
Claude Code  claude mcp add --scope user ...  ·  claude mcp get/remove ...
Codex        codex mcp ...
```

Chaque invocation :

- s’exécute dans un processus non interactif distinct ;
- possède un timeout borné ;
- capture stdout et stderr ;
- termine l’arbre de processus en cas de timeout ;
- lit la réponse en UTF-8, quelle que soit la page de codes de la console ;
- route un launcher `.ps1` via `pwsh` pour éviter les incompatibilités Windows PowerShell 5.1.

Une entrée périmée de Copilot CLI ou de Claude Code est retirée, ajoutée, puis relue ; un échec rétablit la précédente. Codex, dont
le comportement réel n'est pas relevé, garde la sienne. D'après son code public, il masque les valeurs des variables : son entrée est
alors dite acceptée, non relisible, et la désinstallation la laisse. Détail :
[réparation des clients en ligne de commande](specifications/installer-mcp-client-repair.md).

## 9. Propriété des entrées

Le registre persistant est :

```text
%LOCALAPPDATA%\MORPHEUS\mcp-client-integrations.json
```

Deux propriétés sont distinguées :

```text
managed      entrée créée par MORPHEUS
preexisting  entrée déjà présente et exactement compatible
```

La configuration stocke notamment :

```text
client id
kind json|cli
ownership
command
persistent roots
config path ou CLI
arguments de probe/remove
horodatage
```

Ce registre est une preuve de propriété technique, pas une source de vérité métier.

Il est écrit à côté puis mis en place en une étape. Ses racines de tête, dont part un installeur qui n'en retient aucune, sont
toujours celles d'un client : les racines demandées si un client les porte, sinon celles qui y étaient. Un registre illisible
est gardé tel quel : ni l'installation ni la désinstallation n'écrivent alors quoi que ce soit, le message et `mcp-clients.log`
le disent, et le produit se désinstalle quand même.

## 10. Installation conservatrice

Règles d’upsert :

```text
entrée absente                    création + ownership=managed
entrée compatible préexistante   suivi ownership=preexisting
entrée étrangère incompatible    aucune écriture
entrée managed inchangée         idempotence
entrée managed périmée           réparation (Codex : conservée et signalée)
entrée managed modifiée          conservation utilisateur
réponse inconnue ou absente      conservation
JSON invalide                    échec avant écriture
client CLI absent                warning ou échec strict
```

Le mode `-Strict` transforme les avertissements en échecs, notamment pour les tests et le wrapper setup.

## 11. Désinstallation conservatrice

La désinstallation est exclusivement pilotée par le registre :

```text
ownership=preexisting        jamais supprimé
managed + forme identique    supprimé (rien d'autre dans l'entrée : ni variable, ni option, ni réglage ajouté)
managed + forme modifiée     préservé
managed + valeurs masquées   préservé (Codex : `codex mcp remove morpheus`)
client qui ne répond pas     préservé
entrée déjà absente          état nettoyé
client CLI indisponible      aucune suppression aveugle
```

L’installateur appelle le gestionnaire avec `-Action Uninstall` avant de supprimer les fichiers de programme.

Les données MORPHEUS, la base SQLite, les backups et le registre vivent hors du répertoire d’installation : l'installeur
refuse une racine placée dessous, et le désinstalleur ne retire que les entrées du programme qu'il nomme.

## 12. Installer Windows

Les cinq clients ne sont plus des tâches Inno statiques : `MORPHEUS.iss` exécute
`configure-mcp-clients.ps1 -Action Detect` (extrait via `Flags: dontcopy` avant `ssInstall`, puisque
`{app}\integration` n’existe pas encore lors d’une première installation) et sérialise le résultat dans un
rapport INI que la page custom « Clients IA » lit via `GetIniString` — Inno Pascal Script n’a pas de
parseur JSON. Chaque client est classé dans l’un de cinq états (`NotDetected`, `Available`,
`AlreadyManaged`, `NeedsRepair`, `Conflict`) par les **mêmes fonctions** que celles utilisées par
`Install`/`Uninstall` : le wizard et le gestionnaire ne peuvent pas diverger par construction. `NeedsRepair`
correspond à une entrée gérée par MORPHEUS mais dont le chemin d’installation ou les répertoires
données/config trackés ne correspondent plus aux valeurs courantes. `RepairCause` dit ce qui a changé : `command`, `roots`
ou `command,roots` ; `CurrentDataRoot` et `CurrentConfigRoot` sont les racines de l'entrée ; `RepairSupported` dit si le
gestionnaire sait la mettre à jour, ce qui n'est pas le cas de Codex. L'assistant coche une
réparation de cause `command` et laisse décochée celle qui change une racine, donc de base. La sélectionner et relancer
`Install` répare l'entrée : `Install-JsonClient` la réécrit dès qu'elle ne correspond plus à la configuration courante, et
`Repair-CliClient` la remplace par les commandes du client. Une
entrée non réparable (`RepairSupported=0`) a une case inactive : `Install-CliClient` la laisse, écrit
`PRESERVE … reason=outdated-entry-not-updated` dans son journal et avertit, ou échoue avec `-Strict`. `Conflict` (entrée
étrangère, modifiée, illisible ou aux valeurs masquées, ou JSON invalide) reste toujours décoché et désactivé.

Une page `TInputOptionWizardPage` Standard/Advanced précède le choix du répertoire d’installation ; Avancé
expose les répertoires données/config (les seuls réglages runtime réels, pas d’option théorique). Une page
Résumé (`TNewMemo` lecture seule) précède l’installation effective.

`ProposeRoots` choisit les racines proposées avant la première page : paramètres `/MORPHEUSDATADIR` et `/MORPHEUSCONFIGDIR`,
racines de l'installation précédente, variables de l'utilisateur, registre des clients (`-Action Roots`, qui ne lance aucun
client), valeurs par défaut. Après le remplacement réussi, `RegisterPreviousData` écrit `MORPHEUS_DATA_DIR` et
`MORPHEUS_CONFIG_DIR` pour l'utilisateur quand une racine est personnalisée (sauf celle que seuls les clients portent, en
silencieux), et mémorise les racines et ce qu'il a écrit. Détail : [racines retenues par
l'installeur](specifications/installer-chosen-roots.md).

Le payload applicatif n’est plus copié directement par `[Files]` : `PrepareToInstall` (avant `ssInstall`)
extrait `update-installation.ps1` et `morpheus-payload.zip`, puis délègue à un moteur transactionnel
(stage → vérification → activation avec journal → rollback automatique sur échec → nettoyage des fichiers
obsolètes de l’ancienne version). Voir `distribution/windows/update-installation.ps1` et
`docs/architecture` pour le détail du protocole (marqueur de propriété, refus des points de jonction,
récupération après crash au lancement suivant).

Avant de créer ou de déplacer un fichier, le moteur compare `-DataRoot` et `-ConfigRoot` au répertoire du programme, puis
cherche un état persistant dessous, y compris les racines que nomme le registre des clients (`-ClientRegistryPath`) et ce que
nomment `MORPHEUS_DATA_DIR`, `MORPHEUS_CONFIG_DIR` et `MORPHEUS_DB`. Un état trouvé refuse l'installation. La mise de côté est
fouillée à son tour avant l'activation, et une reprise ne supprime rien, `.install-staging` compris, sans l'avoir fouillé.
`-CheckPersistentState` lance la recherche seule, pour la construction. Détail :
[données persistantes et répertoire du programme](specifications/installer-program-data-separation.md).

Le moteur attend, au plus `-ReleaseWaitSeconds` par passe, qu'un fichier tenu ouvert soit libéré. Son journal, remplacé
en une étape, dit ce que sont les fichiers en place, pour qu'un retour arrière n'efface jamais la version installée :

| Phase | Fichiers en place | Reprise |
|---|---|---|
| `setting-aside` | version installée, le reste est dans le rollback | remettre le rollback |
| `activating-payload` | noms du payload listés au journal | les retirer, passer à `restoring` |
| `restoring` | version installée, en cours de remise | remettre le reste du rollback |
| `committed` | nouvelle version entière | écrire le marqueur, supprimer le rollback |

Une restauration qui échoue garde le journal et le rollback ; le lancement suivant la reprend. Un journal illisible, ou
écrit par 1.2.1 (`activating`), ne prouve rien : seuls les fichiers en place, le staging et le rollback décident.
Dans chaque passe, `morpheus.exe` part le premier et revient le dernier : sa présence dit que la version en place est
entière. Un client IA qui relance son serveur dès qu'il s'arrête ne le peut plus une fois ce fichier mis de côté.

Avant de remplacer, Setup relève les programmes lancés depuis `{app}` (`-SurveyPrograms`) et demande : réessayer, les
fermer, ou annuler. Il ne passe `-CloseHeldPrograms` qu'après la deuxième réponse ; le client IA n'est jamais fermé. Sans ce
commutateur, donc en mode silencieux, le moteur attend puis refuse sans rien fermer ni déplacer. Un refus écrit sa raison,
le fichier tenu et les programmes relevés dans `%LOCALAPPDATA%\MORPHEUS\install.log`, et dans un rapport INI (`-ReportPath`)
que Setup, qui lance le moteur masqué, affiche. Détail :
[programmes qui tiennent une installation ouverte](specifications/installer-held-program-recovery.md).

Setup lance ses scripts par Windows PowerShell 5.1, qui hérite du `PSModulePath` du terminal d'origine. Chaque script
place d'abord les modules de sa propre édition (`$PSHOME\Modules`) : ceux de PowerShell 7 n'y fonctionnent pas.

Une installation silencieuse (`/VERYSILENT`) ne rend jamais la page « Clients IA » — aucune case n'est donc
jamais cochée par un clic. En revanche, Inno exécute quand même `CurPageChanged` en interne pour cette page
même sans l'afficher (constaté empiriquement) : la détection tourne donc dans les deux modes, et `RefreshClientsPage` coche
les lignes qu'elle cocherait pour un utilisateur. `ApplyCommandLineClientSelection` décoche alors toutes les lignes, puis
coche celles que nomme `/MORPHEUSMCPCLIENTS="id1,id2"` (uniquement parmi les lignes sélectionnables ou déjà gérées, jamais un
client `Conflict`/`NotDetected`) ; `install.log` nomme les clients laissés à réparer. C'est pour cette raison qu'elle
s'exécute dans `PrepareToInstall` **sans être conditionné** par le fait que la détection ait déjà tourné ou
non : la première version conditionnait les deux au même indicateur, ce qui empêchait toute sélection en
mode silencieux puisque la détection avait déjà tourné via `CurPageChanged` avant que `PrepareToInstall` ne
s'exécute. `/NOICONS` exige `AllowNoIcons=yes` dans `[Setup]` pour avoir un effet.

Après activation des fichiers, `configure-mcp-clients-setup.ps1` :

1. appelle le gestionnaire avec les clients effectivement sélectionnés ;
2. reçoit ce que chaque client porte à la fin de l'exécution (`-PassThru`), et relit le registre ;
3. compare les deux aux valeurs demandées, pour chaque client sélectionné, et écrit le verdict par client
   (`-ResultPath`) ;
4. échoue explicitement si l'un d'eux ne les porte pas, en le nommant.

Un échec de câblage n’altère pas le binaire MORPHEUS : la CLI et le serveur MCP natif restent lançables directement. La page de
fin et `install.log` nomment les clients qui ne portent pas les valeurs demandées ; l'installation réussit.

Le vrai `Setup.exe` produit est testé de bout en bout (pas seulement les scripts en isolation) par
`scripts/verify-windows-setup-lifecycle.ps1` : installation silencieuse dans un répertoire sandboxé,
`morpheus.exe --version`, démarrage/arrêt du serveur MCP STDIO, réinstallation idempotente,
suppression réelle d’un fichier obsolète lors d’une réactivation, création/suppression d’une intégration
cliente via le gestionnaire réellement installé (chemins injectés, jamais les vraies configs
Claude/Copilot/Codex de la machine), puis désinstallation complète (répertoire programme et clé de
registre per-user tous deux supprimés).

### Mode smoke — sélectionner réellement un client sans toucher la machine

`[Environment]::GetFolderPath` et les constantes Inno `{localappdata}`/`{userappdata}`/`{group}` résolvent
via l’API Windows Known Folder et ignorent les variables d’environnement `LOCALAPPDATA`/`APPDATA` du
process (constaté empiriquement) — un vrai `Setup.exe` ne peut donc jamais rediriger ces chemins par
variables d’environnement seules. Plutôt que de renoncer à tester la sélection réelle d’un client,
`MORPHEUS.iss` compile un mécanisme d’override dédié **uniquement** quand `ISCC` reçoit `/DSmokeMode=1` :

- `BuildSmokeOverrideParameters` (appelée à l’identique par `RunDetect`, `ConfigureNativeMcpClients` et
  `UninstallParameters`, donc le preflight et le gestionnaire ne peuvent jamais recevoir des chemins
  différents) lit des variables `MORPHEUS_SMOKE_*` (`MORPHEUS_SMOKE_MODE`, `_DATA_ROOT`, `_CONFIG_ROOT`,
  `_STATE_PATH`, `_LOG_PATH`, `_BACKUP_ROOT`, `_CLAUDE_DESKTOP_CONFIG_PATH`,
  `_COPILOT_JETBRAINS_CONFIG_PATH`) et les repasse en `-DataRoot`/`-ConfigRoot`/`-StatePath`/`-LogPath`/
  `-BackupRoot`/`-ClaudeDesktopConfigPath`/`-CopilotJetBrainsConfigPath` au script appelé ;
- `GetInstallLogPath` lit de même `MORPHEUS_SMOKE_INSTALL_LOG_PATH` : une fumée qui provoque un refus n'écrit pas dans
  l'`install.log` de la machine ;
- le groupe du menu Démarrer porte le nom de la fumée, pour ne pas remplacer le raccourci de l'installation réelle ;
- `DefaultRoot` prend ses valeurs par défaut dans `MORPHEUS_SMOKE_DEFAULT_DATA_ROOT` et `MORPHEUS_SMOKE_DEFAULT_CONFIG_ROOT`,
  et `EnvironmentKey`, constante compilée, vaut `Software\MORPHEUS Setup Smoke\Environment` : la fumée n'atteint ni le PATH ni
  les variables de l'utilisateur, quelles que soient les variables données ;
- `InitializeSetup` et `InitializeUninstall` refusent de démarrer s'il manque un emplacement. Seuls les CLI des clients
  viennent du `PATH` du processus : le script de fumée le réduit à Windows avant de lancer le Setup ;
- tout le code lisant ces variables est entouré de `#ifdef SmokeMode` : un build de production (sans ce
  define) ne contient tout simplement pas ce chemin de code, même si les variables d’environnement sont
  présentes sur la machine ;
- un build smoke porte un `AppId`/`AppName`/nom de sortie distincts et stables (`MORPHEUS Setup Smoke`,
  `MORPHEUS-<version>-windows-x64-setup-smoke.exe`) pour qu’un crash de test ne puisse jamais laisser une
  clé de registre HKCU identifiée comme l’installation de production.

`distribution/build-installer.ps1 -SmokeMode` produit ce build à partir du même app-image que la
production. `scripts/verify-windows-setup-mcp-smoke.ps1` l’utilise pour dérouler le chemin de code réel
(wizard → détection → sélection via `/MORPHEUSMCPCLIENTS` → `CurStepChanged` → `configure-mcp-clients-setup.ps1`
→ gestionnaire → écriture) contre un faux Claude Desktop sandboxé, preuve incluse que les entrées MCP
étrangères et les propriétés non liées sont préservées, que l’opération est idempotente, qu’une mise à jour silencieuse
est refusée tant qu’un serveur MCP est ouvert et réussit une fois ce serveur fermé, qu’une entrée
modifiée manuellement survit à la désinstallation, et qu’une entrée possédée non modifiée est retirée
proprement — sans jamais toucher la vraie configuration Claude Desktop de la machine.

## 13. Packaging

Windows :

```text
<app-image>/morpheus.exe
<app-image>/integration/configure-mcp-clients.ps1
<app-image>/integration/configure-mcp-clients-setup.ps1
<app-image>/integration/README.md
```

Linux :

```text
<app-image>/bin/morpheus
<app-image>/integration/*
```

Les builders vérifient explicitement la présence de la couche M28 avant de produire les archives.

## 14. Qualification

Windows :

```powershell
scripts\validate.cmd m28 -Version 1.2.6 -BaseRef origin/main
```

Le gate couvre notamment :

```text
cinq faux clients
merge JSON
arguments et environnement CLI
UTF-8 sans BOM
idempotence
backups
protection entrée étrangère
protection entrée modifiée
réparation, rétablissement et interruption des clients CLI
uninstall state-driven
JSON invalide
portable Windows
setup Windows
```

Linux/WSL :

```bash
MORPHEUS_M28_BASE_REF=origin/main bash ./scripts/validate-m28.sh 1.2.6
```

Le gate Linux couvre les contrats statiques, la non-régression reactor et le packaging Linux. Les écritures de profils Windows ne sont pas simulées comme une preuve Linux équivalente.

## 15. Sécurité

```text
client integration is opt-in
no secret in MCP schemas
no token added by M28
no Docker requirement
no network listener added
stdout remains JSON-RPC only
third-party config is backed up
foreign entry is not overwritten
manual user changes are preserved
write capability is not escalated
```

## 16. Références

- [Guide utilisateurs MCP](../user/MCP_CLIENTS.md)
- [Plan M28](../project/roadmap/M28_EXECUTION.md)
- [Validation M28](../project/validation/VALIDATION_M28.md)
- [ADR-0179 — MCP SDK et STDIO](../architecture/adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md)
- [CLI](../user/CLI.md)
- [Intégrations](../user/INTEGRATIONS.md)
