# MORPHEUS 1.2.4 — Notes de version

Statut : **PUBLISHED / STABLE / LATEST**

Publication : 25 décembre 2026

Cette page recense les changements qu'un utilisateur de 1.2.1 doit connaître avant de migrer. Les versions 1.2.2 et 1.2.3 n'ont pas été publiées : 1.2.4 suit directement 1.2.1.

## Limite connue

Le fichier `morpheus-1.2.4-windows-x64-release-manifest.json` publié avec la release commence par une marque d'ordre des
octets UTF-8. Son contenu est exact, mais un lecteur JSON strict le refuse : le lire en « UTF-8 avec BOM ». Aucun
programme installé ne lit ce fichier.

## Ruptures

### CLI : une option mal formée est refusée de la même façon par toutes les commandes

Toutes les commandes de la CLI lisent leurs options de la même manière. Un appel bien formé ne change pas ; seul le
message d'un appel mal formé change, et parfois son code de sortie. Les codes de sortie des appels bien formés sont
inchangés. La ligne d'erreur elle-même est décrite dans la rupture suivante.

Les refus sont, pour toutes les commandes :

| Saisie | Refus (code de sortie 2) |
|---|---|
| un mot qui n'est pas une option | `unexpected positional argument: <mot>` |
| une option que la commande ne connaît pas | `unknown option: --<option>` |
| une option à une valeur, ou un drapeau, donné deux fois | `duplicate option: --<option>` |
| une option sans valeur, ou suivie d'une autre option | `--<option> requires a value` |
| une valeur vide ou faite d'espaces | `--<option> requires a non-blank value; omit the option to leave it unset` |

Une option inconnue est refusée avant que les autres options ne soient lues : `changes list --bogus x` répond
`unknown option: --bogus`, pas `--project is required`. Une action ou une sous-commande inconnue est refusée avant que
ses options ne soient lues.

Ce qui change, commande par commande :

- `paths` refuse une option ou un mot en trop, code de sortie 2 ; la 1.2.1 les ignorait et répondait 0.
- `projects`, `sync`, `sync-status`, `requirements`, `trace-requirement`, `changes`, `constraints list`, `decisions`,
  `tasks`, `change-context`, `analyze-change`, `quality`, `external-references` : une option inconnue est nommée seule
  (`unknown option: --bogus`, et non `unknown options: [bogus]`), un mot en trop aussi
  (`unexpected positional argument: x`, et non `unexpected positional arguments: [x]`), et `sync --force --force`
  répond `duplicate option: --force` (et non `duplicate flag: --force`). Un nombre entouré d'espaces
  (`--limit " 5 "`) est accepté.
- `policy`, `portfolio`, `query`, `views`, `export` : un mot en trop répond `unexpected positional argument: x`, et non
  `unknown token: x`.
- `acceptance-criteria`, `constraints evaluate`, `composition`, `lifecycle`, `change-orchestration`,
  `augmented-context` : un mot en trop répond `unexpected positional argument: x`, et non `unknown option: x`.
- `augmented-context` : `--explain` donné deux fois répond `duplicate option: --explain` ; la 1.2.1 ignorait le second.
- `change-orchestration` : une option de l'autre action (`--from` pour `state`, `--lifecycle` pour `transition-check`)
  est refusée avant l'ouverture de la base, code de sortie 2, même quand le projet n'existe pas.
- `version`, `product-info`, `update-check` : une option inconnue répond `unknown option: --x`, et non
  `unknown option for <commande>: --x` ; un mot en trop, `unexpected positional argument: x`.
- `provider-plugins` : une option inconnue répond `unknown option: --x`, et non `unknown provider-plugins option: --x` ;
  un mot en trop, `unexpected positional argument: x`.
- `reason` : une option inconnue répond `unknown option: --x`, et non `unknown reason option: --x` (ni
  `--x requires a value` quand elle venait en dernier) ; un mot en trop, `unexpected positional argument: x`, et non
  `x requires a value`.
- `server` : une option inconnue répond `unknown option: --x`, et non `unknown server option: --x` ; un mot en trop,
  `unexpected positional argument: x`, et non `unexpected server argument: x`.

### CLI : chaque échec s'écrit sur une seule ligne d'erreur

Toutes les commandes de la CLI, et les lancements `api`, `api --remote` et `mcp`, écrivent un échec sur la sortie
d'erreur par une seule ligne, `MORPHEUS error [<code de sortie>]: <message>`, ou, quand l'appel porte `--json`, par un
objet JSON `{"exitCode":…,"code":"…","message":"…"}`. Les codes de sortie ne changent pas.

| Commandes | 1.2.1 | 1.2.4 |
|---|---|---|
| `version`, `product-info`, `update-check` | `MORPHEUS usage error: …`, `MORPHEUS product-integrity error: …` | `MORPHEUS error [2]: …`, `MORPHEUS error [4]: …` |
| `reason` | `MORPHEUS usage error: …`, `MORPHEUS assisted-reasoning error: …` | `MORPHEUS error [2]: …`, `MORPHEUS error [4]: …` |
| `provider-plugins` | `MORPHEUS provider-plugin usage error: …`, `MORPHEUS provider-plugin error: …` | `MORPHEUS error [2]: …`, `MORPHEUS error [4]: …` |
| `server` | `MORPHEUS server usage error: …`, `MORPHEUS server error: …` | `MORPHEUS error [<code>]: …`, code 2, 3, 4 ou 10 |
| `api`, `api --remote`, `mcp` | `MORPHEUS API usage error: …`, `MORPHEUS MCP startup error: …`, etc. | `MORPHEUS error [2]: …` ; un démarrage refusé, `MORPHEUS error [10]: MCP startup failed: …` (de même `API`, `remote API`) |
| mode ou répertoire de journal refusé au lancement | `MORPHEUS usage error: …`, `MORPHEUS error: …` | `MORPHEUS error [2]: …`, `MORPHEUS error [5]: …` |
| `acceptance-criteria`, `augmented-context`, `nexus-status`, `composition`, `constraints evaluate`, `lifecycle`, `external-references`, `minos-status`, `change-orchestration`, `policy`, `portfolio`, `query`, `views`, `export`, appelées avec `--json` | ligne de texte | objet JSON |

Un script qui reconnaissait l'un des anciens préfixes doit lire `MORPHEUS error [`, ou, plus sûrement, le code de
sortie.

Ce qui reste propre à une commande : `server` lit aussi les options de disposition sous la forme `--data-dir=CHEMIN` ;
`augmented-context` et `change-orchestration` refusent une option de l'autre sujet ou de l'autre action par un message
qui le dit (`--change is not valid for augmented-context requirement`) ; `export query` refuse `--offset` et `--limit`
en disant qu'un export n'est jamais paginé ; `help` ne lit pas les mots qui le suivent.

### CLI : un défaut interne sort avec le code 10 sur toutes les commandes

Une commande qui échoue sur un défaut que rien n'avait prévu sort avec le code `10` (`INTERNAL_ERROR`), quelle que
soit sa famille. En 1.2.1, treize familles (`acceptance-criteria`, `augmented-context`, `composition`,
`constraints evaluate`, `lifecycle`, `external-references`, `minos-status`, `change-orchestration`, `policy`,
`portfolio`, `product-info`, `update-check`, `provider-plugins`, `query`, `views`, `export`, `reason`) répondaient `4`
pour un tel défaut, comme pour un refus d'état. Un refus d'état garde le code `4`. Un script qui traitait ce `4` comme
un refus réessayable lit `10` en 1.2.4 : le défaut est à signaler, pas à rejouer.

Chaque défaut rendu en `10` est aussi compté, sous le nom `cli-internal-error`, dans le journal opérationnel du
processus (mode JSON ou fichier).

### Plugins provider : le SDK ne publie plus que le contrat d'un plugin

**BREAKING pour un auteur de plugin.** Le paquet `com.morpheus.sdk.provider` ne contient plus que trois types : `MorpheusProviderPlugin`, `ProviderPluginMetadata` et `ProviderSdk`. La découverte, la compatibilité, l'activation, le probe et leurs projections passent dans `com.morpheus.sdk.provider.host`, qui n'est pas une API de plugin : un plugin qui importait un de ces types ne compile plus. Un plugin qui n'utilise que le contrat n'est pas touché, et un plugin déjà compilé continue de se charger tel quel. Retirer l'import et ne garder que les trois types du contrat.

### Serveur distant : toute requête relayée a une échéance

Le serveur distant attend la réponse du traitement interne 60 secondes pour une route READ et 300 secondes pour une
route WRITE ou ADMIN, probe de plugin compris. En 1.2.1, une écriture ou une opération ADMIN n'avait aucune échéance :
une réponse qui ne venait jamais retenait sa place sur la voie privilégiée jusqu'au redémarrage du serveur.

Une écriture expirée reçoit `504 UPSTREAM_WRITE_TIMEOUT`, distinct du `504 UPSTREAM_TIMEOUT` d'une lecture expirée.
Son résultat est **inconnu** : l'opération peut avoir abouti, ou aboutir encore. Un client relit l'état concerné avant
de la rejouer ; il ne la rejoue jamais aveuglément comme une lecture. Voir le guide du serveur d'équipe, section
concurrence.

Une écriture que le traitement interne a déjà répondue attend ensuite un créneau de réponse du serveur distant, qui ne
garde en mémoire qu'un nombre borné de réponses à la fois. Cette attente partage l'échéance de 300 secondes de
l'écriture, comptée depuis son envoi : en 1.2.1, elle n'avait aucune borne propre. Une écriture qui n'obtient aucun
créneau à temps reçoit `504 RESPONSE_BUDGET_WRITE_TIMEOUT`, dont le résultat est lui aussi **inconnu** : la réponse
interne n'est pas relayée, et le client relit l'état avant de rejouer, comme pour `UPSTREAM_WRITE_TIMEOUT`. La réponse
à une écriture commence donc au plus tard 300 secondes après son envoi et se termine au plus tard 420 secondes après.

### Serveur distant : le fichier d'identités et le keystore ne doivent être inscriptibles par aucun autre compte

Le serveur distant refuse de démarrer, et cesse d'authentifier après un rechargement, quand le fichier d'identités ou
le keystore TLS peut être écrit par un autre compte que le sien : droit d'écriture du groupe ou des autres, ou entrée
d'ACL qui l'accorde à un autre compte. Le message nomme le fichier. Un déploiement qui provisionnait ces fichiers avec un
groupe inscriptible doit rétablir `rw-------` ou une ACL réservée au propriétaire ; le serveur ne corrige jamais les
droits lui-même. Voir le guide du serveur d'équipe.

### Serveur distant : une connexion qui s'arrête avant sa requête est fermée

`morpheus api --remote` borne désormais une connexion qui n'a pas fini sa poignée TLS ou ses en-têtes : elle est fermée au
bout de 20 secondes, et le serveur tient au plus quatre fois `--max-concurrent` connexions ouvertes. Une option `-D` qui
desserre une de ces bornes est refusée par un message qui nomme la propriété. Les bornes valent pour le processus, pas
par adresse : placez un terminateur TLS ou un reverse proxy devant un serveur exposé. Voir le guide du serveur d'équipe.

### Serveur distant : le journal d'accès tient deux fichiers

Le journal d'accès s'écrit désormais dans deux fichiers à côté du fichier d'identités : `morpheus-remote-access-writes.jsonl`
pour les requêtes qui modifient quelque chose et que leur principal avait le droit de faire, `morpheus-remote-access.jsonl`
pour le reste, refus de rôle compris. Chacun a sa rotation et ses bornes : un principal en lecture seule ne peut plus
faire tourner le fichier des écritures par un flot de lectures. Les deux fichiers sont à collecter ; un fichier des
écritures inécrivable refuse toujours les écritures par `503 ACCESS_JOURNAL_UNAVAILABLE`. Voir le guide du serveur
d'équipe et `SECURITY.md`.

### API locale : une capacité par démarrage est exigée sur toute route sauf les sondes

`morpheus api` n'écoute plus pour tous les comptes de la machine. À chaque démarrage il écrit une capacité dans le
fichier `local-api-capability` du répertoire de données, lisible par le seul propriétaire, et refuse par `401
LOCAL_CAPABILITY_REQUIRED` toute requête qui ne la porte pas dans l'en-tête `X-Morpheus-Local-Capability`. Seuls
`GET /api/v1/health` et `GET /api/v1/readiness` répondent sans elle. Un script, un outil d'éditeur ou une commande
`curl` qui appelait l'API locale doit lire ce fichier avant chaque appel ; le serveur ne démarre pas s'il ne peut pas
l'écrire. Voir le guide de `morpheus api` et `SECURITY.md`.

### Portfolio : les références se lisent dans l'ordre de leur identité

Une page de références d'un portfolio (`portfolio references`, `GET /api/v1/portfolios/{id}/references`, l'outil MCP
`list_portfolio_references`) suit désormais l'ordre de l'identité des références, qui est l'ordre dans lequel elles ont
été observées, en portée portfolio comme avec un projet. Il suivait auparavant l'ordre de la clé de la référence (projet
source, type d'entité, entité, relation, cible). L'ordre est total : deux pages successives ne répètent ni n'omettent
une référence. Aucun champ ne change. Un script qui comptait sur l'ancien ordre doit trier lui-même ; la requête DSL
(`query execute`) garde l'ordre qu'elle déclare.

### Projets : un projet se publie par le provider avec lequel il a été enregistré

Enregistrer un projet (`projects add`, `POST /api/v1/projects`) sonde le répertoire avec chaque provider embarqué et
retient celui de plus haute priorité (OpenSpec avant Structured Markdown) ; le projet garde ce provider, et `sync`,
`analyze-change` et la résolution de l'écriture passent par lui. La 1.2.1 lisait toujours OpenSpec : un répertoire
Structured Markdown s'enregistrait, puis sa synchronisation lisait ce qu'OpenSpec ne trouvait pas.

- Un répertoire qu'aucun provider embarqué ne supporte est refusé à l'enregistrement (`NO_PROVIDER_FOUND`, HTTP 400,
  code de sortie 4 de la CLI), avec la raison du refus d'un provider qui a reconnu des sources ; il n'est plus enregistré
  puis refusé à la synchronisation. Deux providers de même priorité la plus haute sont refusés
  (`MULTIPLE_PROVIDER_MATCHES`). Rien n'est enregistré dans les deux cas.
- La réponse de l'enregistrement nomme le provider retenu (`provider`) et les autres providers qui supportent le
  répertoire (`otherProviders`) ; `projects list` et `GET /api/v1/projects` rendent aussi le provider de chaque projet.
  Aucune option, aucun champ de requête n'est ajouté : le choix est celui de la priorité.
- Les projets déjà enregistrés reçoivent `openspec` à la migration du schéma (V028) : leur publication ne change pas.
- Le refus d'une écriture de cycle de vie nomme le provider du projet ; le refus « plusieurs providers exposent
  WRITE_CHANGE » n'existe plus, un seul provider étant sondé.

## Corrections

### Serveur distant : un refus « serveur occupé » dit quand réessayer

Une requête qui ne trouve pas sa place à temps est refusée par `429 LOCAL_SERVER_BUSY`. Le serveur distant transmet
l'en-tête `Retry-After` de ce refus, comme le serveur local ; la 1.2.1 ne le transmettait pas.

### Installation Windows : un fichier ouvert ne fait plus perdre une installation

L'installeur attend jusqu'à 30 secondes qu'un fichier ouvert par un autre programme (antivirus, client IA qui utilise
MORPHEUS) soit libéré. En 1.2.1, il échouait aussitôt :

- une mise à jour refusée pouvait supprimer des fichiers de la version en place, dont son désinstalleur ;
- une première installation refusée laissait un dossier que l'installeur refusait ensuite de réutiliser.

Une mise à jour refusée ou interrompue ne supprime plus aucun fichier de la version en place. Si l'un d'eux est encore
ouvert au moment de la rétablir, l'installation suivante termine la remise en état avant de commencer. La raison du refus est écrite dans `%LOCALAPPDATA%\MORPHEUS\install.log`. Si un client IA ou un serveur MORPHEUS est ouvert,
fermez-le avant de mettre à jour.

### Installation Windows : l'installeur fonctionne depuis un terminal PowerShell 7

En 1.2.1, l'installeur lancé depuis un terminal PowerShell 7 pouvait échouer sans installer MORPHEUS (code de sortie
7), selon la version de PowerShell 7. Lancé par un double-clic, il n'était pas touché. La 1.2.4 s'installe dans les
deux cas.

### Installation Windows : l'intégration Claude Code est configurée

En 1.2.1, l'installeur ne parvenait pas à enregistrer MORPHEUS dans Claude Code quand cette intégration était
cochée : il signalait qu'une ou plusieurs intégrations MCP natives n'avaient pas pu être configurées, et le journal
`%LOCALAPPDATA%\MORPHEUS\mcp-clients.log` contenait `Invalid environment variable format: morpheus`. Les autres
intégrations, la CLI et le serveur MCP n'étaient pas touchés. L'installeur 1.2.4 enregistre le serveur `morpheus`
dans la portée utilisateur de Claude Code. Une entrée `morpheus` créée à la main entre-temps est conservée telle
quelle.

### Installation Windows : Claude Desktop est configuré dans le profil qu'il lit

En 1.2.1, un dossier `%LOCALAPPDATA%\Packages\Claude_*` laissé par une ancienne installation de Claude Desktop depuis
le Microsoft Store suffisait pour que l'installeur écrive l'entrée `morpheus` dans ce profil abandonné, alors que
Claude Desktop, installé de façon classique, lit `%APPDATA%\Claude\claude_desktop_config.json` : le serveur MCP
n'apparaissait pas. L'installeur 1.2.4 ne retient le profil du Store que si le paquet est installé pour l'utilisateur.
Une installation déjà touchée se répare en relançant le setup 1.2.4.

La détection des clients IA ne s'interrompt plus quand l'outil en ligne de commande d'un client dépasse son délai de
réponse : en 1.2.1, ce cas faisait échouer la page « Clients IA » de l'assistant.

### Installation Windows : la page de fin dit quand relancer un terminal ou un client IA

Un terminal ouvert avant l'installation garde l'ancien `PATH` et ne reconnaît pas la commande `morpheus` ; un client IA
déjà lancé ne charge le serveur MCP qu'à son prochain démarrage. La dernière page de l'assistant le dit quand l'ajout
au `PATH` ou un client IA a été choisi.
