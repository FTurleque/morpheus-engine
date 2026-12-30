# Operability M19

Statut : **M19 livré et intégré** — ce document décrit le comportement actuel ; la preuve de qualification du jalon reste `docs/project/validation/VALIDATION_M19.md` (historique).

## Principes

MORPHEUS reste local-first :

```text
process-local counters
optional local JSON-lines logs on stderr
no mandatory network telemetry
no automatic SaaS exporter
redaction before structured log write
```

## Liveness et readiness

Les deux notions sont volontairement distinctes :

```text
health/liveness = le processus répond
readiness        = les dépendances locales nécessaires répondent réellement
```

`LocalOperabilityService.health()` renvoie `UP` sans prétendre que SQLite est prêt.

`LocalOperabilityService.readiness()` exécute une vraie opération sur le `SpecificationKnowledgeStore` :

```text
store accessible   -> READY
store unavailable  -> NOT_READY + DATABASE_NOT_READY
```

Les routes HTTP locales réellement enregistrées dans `MorpheusHttpServer` sont :

```text
GET /api/v1/health      liveness UP
GET /api/v1/readiness   vraie sonde SQLite READY / NOT_READY (HTTP 503)
GET /api/v1/metrics     compteurs et timings process-local
```

Le module API expose les mêmes projections transport-neutral :

```text
MorpheusOperabilityApiService.health()
MorpheusOperabilityApiService.readiness()
MorpheusOperabilityApiService.metrics()
```

## Une base qui fait attendre ne fait pas taire le serveur

Chaque requête HTTP arrive sur un thread virtuel. Le pilote SQLite attend une base occupée dans du code natif, où un
thread virtuel garde son porteur ; les porteurs sont aussi nombreux que les processeurs. Mesuré le 13/10/2026 : 64
lectures en attente sur 16 processeurs retardaient une sonde `health` de treize secondes (ADR-0159).

Le serveur local remet donc tout gestionnaire qui peut toucher la base à un pool borné de threads plateforme
(`DatabaseWorkOffloadingHttpServer`, sur `DatabaseCallWorkers`), et le thread virtuel de la requête se gare en
attendant. La taille du pool, `DatabaseCallWorkers.DATABASE_WORKERS`, est la concurrence de la base : huit, quelle que
soit la machine, parce qu'un travailleur attend un fichier SQLite et ne calcule pas. Au-delà, les requêtes font la
queue.

La queue est bornée dans le temps : une requête attend un travailleur dix secondes au plus (`ADMISSION_WAIT`), dans
l'ordre d'arrivée, puis reçoit `429 LOCAL_SERVER_BUSY` avec `Retry-After: 1`. Les refus ne sont pas comptés.

`health`, `metrics` et `version` répondent sans la base et sont enregistrées hors du pool
(`MorpheusRootHttpRoutes.ANSWERED_WITHOUT_THE_DATABASE`) : elles restent servies quand tous les travailleurs
attendent. `readiness` interroge la base et passe par le pool.

Un nouveau contexte HTTP du serveur local s'enregistre à travers `databaseWork`, pas `httpServer` :
`LocalHttpServerBootstrapArchitectureTest` refuse un second enregistrement direct.

La façade distante relaie ses requêtes au serveur local par HTTP, où son thread virtuel se gare sur le réseau ; elle
n'est donc pas décorée entière. Sa seule opération SQLite, la sauvegarde, passe par le même mécanisme, son propre pool
de `DatabaseCallWorkers`, après l'authentification, le rôle `ADMIN` et la voie privilégiée : une sauvegarde qui
n'obtient pas de travailleur dans `ADMISSION_WAIT` reçoit `429 DATABASE_WORKERS_BUSY`, et une sauvegarde qui dépasse
le délai d'une écriture relayée (`BACKUP_DEADLINE`) reçoit `504 BACKUP_TIMEOUT` : son issue est inconnue, elle peut
encore aboutir. `DatabaseWorkArchitectureTest` refuse un appel SQLite de l'adaptateur hors d'un `DatabaseCall`, un
`DatabaseCall` exécuté ailleurs que par les travailleurs, et un second pool de threads plateforme.

## Logs structurés locaux

Le runtime opérationnel est une valeur, `OperationalRuntime` : compteurs, sink, recorder, destination du journal en
fichier (ADR-0115). `MorpheusMain` prend celui du processus une fois et le remet par constructeur aux commandes qu'il
construit. `LocalOperationalRuntime` garde ce même objet pour ce qui ne peut rien recevoir - le binding SLF4J, que le
`ServiceLoader` instancie - et pour les classes qui n'ont pas encore de recorder remis : la liste est nommée dans
`StaticOperationalRuntimeUsersArchitectureTest` et ne fait que rétrécir.

Dans le store SQLite, le recorder voyage avec la connexion : `SqliteConnectionScope.open(chemin, recorder)` le nomme,
et chaque transaction exécutée sur cette connexion est comptée là. Une portée ou une connexion ouverte sans recorder
compte sur le runtime du processus, celui que sert `/metrics`. Un test n'y lit jamais : il construit ses compteurs.

Par défaut :

```text
MORPHEUS_OPERATIONAL_LOGS absent -> aucun log opérationnel additionnel
compteurs/timings                 -> process-local
```

Activation explicite :

```text
MORPHEUS_OPERATIONAL_LOGS=json
```

Les événements sont alors écrits en JSON-lines sur `stderr` uniquement.

```text
MORPHEUS_OPERATIONAL_LOGS=file
```

Les mêmes lignes vont dans `morpheus-operational.jsonl` sous le répertoire de logs, et plus sur `stderr`
(`RotatingOperationalLogFile`, ADR-0146). Le fichier courant est borné à 4 Mio ; quatre générations sont gardées, de
`.1` à `.4`. Répertoire et fichiers sont privés au compte (`LocalWritePermissionHardener`). Rien n'est tenu ouvert
entre deux événements : plusieurs processus du même compte écrivent dans le même journal.

`morpheus-application` ne connaît pas la disposition du processus. `MorpheusMain` résout le répertoire - celui que
`paths` imprime pour les mêmes arguments - et le nomme une fois (`OperationalRuntime.writeLogFileIn`), avant
toute autre action ; un événement émis plus tôt n'a pas de destination. Un répertoire inutilisable arrête le
processus : `OPERATIONAL_LOG_FILE_UNUSABLE`, code d'erreur d'entrée-sortie, jamais un repli sur `stderr`. Une écriture
qui échoue ensuite est perdue et comptée par `operational.log.write.failed`.

Le mode est une liste fermée, `OperationalLogMode` : `off`, `none` (aucun journal), `json`, `jsonl`, `structured`
(JSON-lines), `file`, comparés sans casse ni espaces. Une valeur hors liste est un refus nommé,
`OPERATIONAL_LOG_MODE_UNKNOWN`, jamais un repli : jusqu'au 13/10/2026 toute valeur inconnue sélectionnait le sink
no-op, et un opérateur qui avait écrit `jsno` exploitait un serveur muet sans le savoir.

Le refus vient du lanceur. `MorpheusMain` lit la variable avant toute autre classe du produit et sort en code d'usage ;
`LocalOperationalRuntime` construit le runtime du processus dans un initialiseur statique, où le même refus sortirait
comme une erreur
d'initialisation de la première classe qui l'utilise.

Aucun transport réseau n'est créé.

### Ce que journalisent les bibliothèques embarquées

Le SDK MCP et ses dépendances journalisent par SLF4J. Le produit embarque un seul binding, le sien
(`OperationalSlf4jServiceProvider`, dans `morpheus-cli`, ADR-0146) :

```text
journal coupé   -> aucun niveau accepté, rien n'est écrit
journal actif   -> WARN et ERROR deviennent un événement THIRD_PARTY_LOG ; INFO et en dessous sont refusés
```

L'événement porte `logger`, `message` (formaté, borné à 2 048 caractères) et, quand un échec est joint,
`failureType` - le type seul, comme `FAILURE_SUPPRESSED`. Il passe par le même puits et la même rédaction que les
événements du produit. Jusqu'au 13/10/2026 le produit embarquait `slf4j-nop` : une poignée de main MCP qui expirait
n'était dite nulle part, journal actif ou non.

Un second fournisseur SLF4J sur le chemin de classes est une régression : `OperationalSlf4jServiceProviderTest` le
refuse en énumérant les fournisseurs, `ProductReleaseContractTest` en lisant le POM.

Trois classes du produit journalisent par `System.Logger` (`BoundedStdioClientTransport`,
`BoundedStdioServerTransportProvider`, `SqliteTransactionRunner`). Elles ne passent pas par ce binding : leurs
enregistrements `INFO` et au-dessus sortent en texte sur la sortie d'erreur, dans tous les modes. Avec le journal
sur `stderr`, la sortie d'erreur mêle donc des lignes JSON et ce texte ; avec le journal en fichier, ce texte reste sur
la sortie d'erreur et n'est pas dans le fichier (ADR-0146, décision 9).

### Ce que dit une publication en échec

`SNAPSHOT_PUBLISH_FAILED` porte `errorType`, le type de l'échec, et, quand l'échec a une cause, `causeType`, le type de celle-ci. Ni l'un
ni l'autre message n'y figure. Une validation de snapshot en échec porte toujours `SnapshotValidationException` et se rend comme un refus
d'état, qui n'est pas compté comme erreur interne : `causeType` est ce qui distingue une panne du store (`KnowledgeStoreException`) d'un
défaut du produit.

## Redaction

`SensitiveValueRedactor` masque avant écriture :

```text
password
secret
token
apiKey
authorization
credential
absolute path-like values
user home
recognized inline secret assignments
```

Le contenu métier complet n'est pas ajouté aux événements opérationnels.

## Timings et compteurs

`OperationalMetrics` est thread-safe et process-local.

Les opérations instrumentées ou instrumentables incluent :

```text
source.scan
snapshot.publish
snapshot.recovery
provider.read
external.<integration>
```

Les timings stockent :

```text
count
totalNanos
maxNanos
```

Les benchmarks M19 utilisent en plus un protocole p95 reproductible séparé ; les métriques runtime ne prétendent pas remplacer les gates de performance.

## Échecs écartés

Un échec que le produit choisit de ne pas propager laisse une trace. `OperationalRecorder.suppressed(famille, échec)`
incrémente le compteur `failure.suppressed.<famille>` - quel que soit le mode de journal - et émet un événement
`FAILURE_SUPPRESSED` portant la famille et le **type** de l'échec. Le message de l'échec n'y figure jamais : il peut
nommer un emplacement du serveur.

Les familles sont une liste fermée, `SuppressedFailureFamily`. Un compteur non nul veut dire que le produit a continué
sans quelque chose :

| Famille | Compteur | Ce qu'une valeur non nulle veut dire |
|---|---|---|
| `adapter-discovery` | `failure.suppressed.adapter-discovery` | un adaptateur de raisonnement présent sur le class path n'a pas pu être chargé ou décrit ; il est absent de la liste alors qu'il est installé |
| `http-internal-error` | `failure.suppressed.http-internal-error` | une requête HTTP est morte d'un échec que rien n'avait prévu et a reçu `500 INTERNAL_ERROR` ; c'est un défaut du produit à signaler, pas une erreur de l'appelant |
| `sync-recovery-read` | `failure.suppressed.sync-recovery-read` | pendant la reprise d'une synchronisation en échec, l'état qui dirait si le commit ou son marqueur est déjà visible n'a pas pu être lu ; il a été pris pour « non visible », ce qui est la lecture sûre, mais le stockage a un problème |
| `sqlite-conflict-read` | `failure.suppressed.sqlite-conflict-read` | en répondant à un conflit de cycle de vie, l'enregistrement d'audit ou l'état courant n'a pas pu être lu ; le conflit est rendu sans distinguer une mutation déjà appliquée d'une vraie collision |
| `mcp-peer` | `failure.suppressed.mcp-peer` | un pair MCP a échoué - il n'a pas démarré, a dépassé son délai, a répondu quelque chose d'inutilisable - et l'appelant a reçu un « indisponible » nu, la même réponse que pour un projet sans snapshot actif |
| `mcp-peer-shutdown` | `failure.suppressed.mcp-peer-shutdown` | un pair MCP n'a pas pu être fermé ou interrompu proprement ; son processus peut survivre à l'opération qui l'a lancé |
| `mcp-peer-process-tree` | `failure.suppressed.mcp-peer-process-tree` | les descendants d'un processus vivant d'un pair MCP n'ont pas pu être énumérés lors d'une observation - un processus que le pair a lancé entre-temps peut n'être jamais retenu, donc pas terminé avec lui -, ou un processus vivant du pair, sa racine ou un descendant retenu, a refusé son signal de terminaison et peut lui survivre. Compté une fois par énumération ou par signal en échec, pas une fois par pair ; la passe forcée compte à son tour |
| `staged-artifact-cleanup` | `failure.suppressed.staged-artifact-cleanup` | quelque chose que MORPHEUS a déposé dans le répertoire temporaire n'a pas pu être supprimé après usage et y reste : la copie vérifiée d'un JAR épinglé, ou le répertoire privé par lequel une sonde de plugin rend son résultat |
| `plugin-probe-process-tree` | `failure.suppressed.plugin-probe-process-tree` | les descendants d'un processus d'une sonde de plugin n'ont pas pu être énumérés lors d'une observation ; un processus que le plugin a lancé entre-temps peut n'être jamais retenu par le parent. Compté une fois par énumération en échec |
| `plugin-probe-shutdown` | `failure.suppressed.plugin-probe-shutdown` | un processus vivant d'une sonde de plugin - le worker ou un descendant observé - n'a pas pu recevoir son signal de terminaison ; il peut survivre à la sonde. Compté à chaque passe, la passe forcée comprise |
| `sqlite-lease-release` | `failure.suppressed.sqlite-lease-release` | le verrou ou le canal d'un bail de base n'a pas pu être relâché ou fermé ; le bail est rendu alors que le système peut encore tenir le verrou, et la prochaine ouverture de cette base peut être refusée comme occupée |
| `sqlite-post-commit-cleanup` | `failure.suppressed.sqlite-post-commit-cleanup` | la remise d'une connexion en auto-commit a échoué après le commit d'une transaction ; la mutation est durable et rapportée réussie, et la connexion a été retentée, remplacée par sa portée ou mise en quarantaine (sa transaction suivante est refusée). Compté une fois par transaction, quelle que soit l'issue ; les lignes `System.Logger` disent l'issue |
| `cli-internal-error` | `failure.suppressed.cli-internal-error` | une commande de la CLI est morte d'un échec qu'aucun de ses refus ne classe et a répondu le code de sortie `10` ; c'est un défaut du produit à signaler, pas une erreur de l'appelant. Un processus CLI ne sert pas de route `metrics` : le compteur se lit dans le journal opérationnel (mode JSON ou fichier) |

Ces compteurs sont servis avec les autres par `GET /api/v1/metrics`, en local comme à travers la façade remote
(rôle `ADMIN`). La projection ne porte aucune liste de noms : une famille est servie dès qu'elle a compté une fois, et
absente tant qu'elle n'a jamais bougé (`SuppressedFailureCountersServedTest`, `UnforeseenFailureTraceTest` à travers
un vrai serveur local, `RemoteSuppressedFailureCountersServedTest` à travers la façade remote, qui refuse la route au
rôle `READ`).

**Les noms de compteurs ne font pas partie du contrat OpenAPI.** `docs/developer/reference/openapi/morpheus-v1.yaml`
décrit la réponse de `/metrics` comme l'enveloppe générique `Success`, sans schéma de ses compteurs ; le manifeste de
convergence n'a pas de ligne pour cette sonde d'exploitation. Ajouter une famille ne touche donc ni l'OpenAPI ni le
manifeste, et un client ne peut s'appuyer que sur cette page et sur `SuppressedFailureFamily`. C'est l'état constaté le
13/10/2026 et l'option retenue par défaut ; figer l'ensemble des noms dans l'OpenAPI serait une décision de contrat,
qui revient au mainteneur.

Deux modules ne comptent pas par eux-mêmes, et reçoivent ce qui compte de celui qui les construit :

- `morpheus-mcp-transport` ne peut dépendre d'aucun autre paquet MORPHEUS. Le cycle de vie d'un client de pair y
  existe une fois (`McpPeerSession`), et chaque passerelle (`MinosMcpCodeGateway`, `NexusMcpContextGateway`) lui remet
  à l'ouverture trois observateurs construits sur son enregistreur (`observers`) : l'interruption d'une opération qui
  a dépassé son délai, ou une fermeture du pair qui échoue, est comptée sur le premier (`mcp-peer-shutdown`,
  `Observers.countingAbort` compte l'échec de l'interruption avant de le laisser remonter), une copie vérifiée restée
  sur le disque sur le deuxième (`staged-artifact-cleanup`). De même, le transport **signale** une
  énumération de descendants en échec, et un processus du pair - racine ou descendant retenu - qui refuse son signal
  de terminaison, au troisième (`Consumer<? super RuntimeException>`), que la passerelle construit
  (`processTreeFailures`), et c'est lui qui compte (`mcp-peer-process-tree`). Le transport n'a pas
  d'observateur par défaut : un signal refusé y était journalisé au niveau `DEBUG`, que le gestionnaire par défaut du
  JDK jette, et ne laissait donc aucune trace.
- `morpheus-provider-sdk` ne lit pas le runtime du processus. `ProviderPluginService` prend son enregistreur par
  constructeur : la CLI lui passe celui du processus, le serveur HTTP celui dont il sert les métriques. L'adaptateur
  MCP ne sonde pas ; il ne tient qu'une `ProviderPluginDiscovery` et n'a besoin d'aucun enregistreur.

Compter ne change rien à la terminaison : les mêmes signaux partent dans le même ordre, et la terminaison des
descendants d'un pair MCP reste best-effort (`SECURITY.md`). Un compteur à zéro ne prouve pas qu'aucun processus n'a
survécu ; il dit seulement qu'aucune énumération ni aucun signal n'a échoué.

**Ce qui reste sans trace.** `ProviderPluginProbeWorker` termine son propre sous-arbre dans un autre processus que
MORPHEUS : il n'a pas d'enregistreur, sa sortie est jetée par le parent, et son fichier de résultat est déjà écrit
quand il nettoie. Un descendant qu'il ne parvient pas à signaler n'est donc compté nulle part. Le parent signale
ensuite chaque processus qu'il a lui-même observé et compte ses propres échecs (`plugin-probe-shutdown`) ; un
descendant que seul le worker a vu échappe aux deux. Ce catch est nommé avec cette raison dans
`SilentCatchArchitectureTest`. Le remonter demanderait un canal de plus entre le worker et le parent - un second
fichier dans le répertoire de résultat, ou un code de sortie - donc un changement du protocole de sonde, qui n'a pas
été pris ici.

Le cœur de raisonnement reste pur : `ReasoningAdapterRegistry` ne connaît aucun enregistreur. Il **signale** ce qu'il
écarte à un observateur (`Consumer<Throwable>`) que lui passent les trois adaptateurs qui le construisent - CLI, MCP,
HTTP -, et ce sont eux qui comptent.

`SilentCatchArchitectureTest` empêche le suivant d'arriver sans être vu : un `catch` dont le corps ne contient aucune
instruction, ou dont la variable s'appelle `ignored`, doit enregistrer l'échec ou figurer dans une liste fermée avec sa
raison - une sonde dont l'exception est la réponse, un nettoyage sur un chemin dont l'issue est déjà décidée. Une
seconde liste, qui ne fait que rétrécir, nomme ceux qui perdent encore un échec sans le compter.

Avant le 13/10/2026 aucun de ces échecs ne laissait quoi que ce soit : le `catch` portait un commentaire, et après la
fin du processus rien ne disait qu'un adaptateur avait été présent et cassé, ni que des requêtes mouraient.

## Recovery

`RuntimeSnapshotRecovery` est le hook explicite de composition root, exécuté au démarrage des runtimes CLI, API et MCP.

Il ne s'exécute pas implicitement lors d'une simple lecture SQLite.

Policy par défaut :

```text
staleAfter = 10 minutes
BUILDING/VALIDATING stale -> FAILED
READY/ACTIVE/RETIRED      -> untouched
```

Cette séparation évite qu'un lecteur ou un second processus invalide un candidat frais détenu par une commande concurrente.

## Scan local sûr

`SourceScanPolicy.safeDefaults()` :

```text
followSymbolicLinks = false
ignored = .git, .hg, .svn, .idea, .gradle, .morpheus,
          target, build, dist, node_modules
```

Une source root symbolique n'est pas suivie par défaut.

Une source root manquante produit un scan `incomplete` sans inventaire publiable.

## Liens externes

Aucune lecture de source ne suit un lien réseau : les providers lisent des fichiers locaux de l'espace de travail, et
aucune classe de lecture ne consulte une politique de liens. Une URL reste un fait ou une référence de spécification
sans devenir une instruction de navigation réseau : l'application n'atteint pas le réseau sortant
(`ApplicationTechnologyBoundaryArchitectureTest`).

## Permissions d'écriture

`LocalWritePermissionHardener` applique, lorsque le filesystem le permet :

```text
POSIX directory rwx------
POSIX file      rw-------
Windows ACL     compte d'exécution seul
```

Les chemins symboliques sont refusés. Un fichier d'état ou de journal est créé vide avec ces droits, avant qu'on y écrive ; les droits d'un fichier déjà présent sont relus après sa restriction. Le détail est dans [`specifications/local-state-file-privacy.md`](specifications/local-state-file-privacy.md).

Les neuf adapters SQLite publics passent par `SqliteDatabaseSecurity`. Le factory refuse les chemins symboliques/non réguliers, crée un fichier principal absent vide et privé avant la première connexion, durcit celui qui existe et ne remplace pas les ACL d'un parent utilisateur préexistant. Les PRAGMA locales imposent notamment :

```text
foreign_keys = ON
busy_timeout = 5000
temp_store = MEMORY
locking_mode = NORMAL
journal_mode = PERSIST
```

Un probe sans donnée écrit une fois les premières pages de la base ; le rollback journal `-journal`, réutilisable, est ensuite créé vide et privé avant toute donnée métier, et durci à chaque ouverture. Les sidecars symboliques ou non réguliers sont refusés. Le contrat exécutable vérifie ses permissions pendant et après une transaction ainsi que l'absence de WAL/SHM. Les gates de taille incluent le fichier principal et les sidecars présents.

## Diagnostics SQLite

`SqliteFailureClassifier` fournit notamment :

```text
SQLITE_BUSY / SQLITE_LOCKED -> DATABASE_LOCKED
```

Le timeout de production du store principal reste :

```text
PRAGMA busy_timeout = 5000
```

Les tests peuvent utiliser une durée plus courte pour prouver la borne sans ralentir le reactor.

Ce délai borne la transaction d'une autre connexion, pas la préparation d'une base : créer son journal et appliquer ses
migrations peut durer plus longtemps sur un disque lent. Dans un même processus, `SqliteInitializationGate` ordonne
donc les ouvertures : une seule connexion prépare la base, les autres attendent leur tour soixante secondes au plus
(`DEFAULT_WAIT`), et celles qui trouvent le schéma à jour se vérifient ensemble. Un tour qui n'arrive pas est refusé et
classé `DATABASE_LOCKED`. Entre deux processus, seul `busy_timeout` s'applique.

## Preuve

La preuve autoritative est enregistrée dans :

```text
docs/project/validation/VALIDATION_M19.md
```

```text
Code SHA      = dca27db969b426ad43941ccb8cee7e926efb931b
Windows proof = PASS
Linux proof   = PASS sur ext4 / WSL2
M19 result    = VALIDATED TECHNICALLY / MERGED
```

Les deux plateformes ont exécuté 449/449 tests, 178/178 tests d'architecture, 14/14 modules et les budgets gelés sans failure, error ou skipped. Ces chiffres restent la preuve historique de la qualification M19 au SHA ci-dessus ; ils ne sont pas recalculés ici. La PR #89 est **MERGED** (2026-07-27) ; le jalon M19 est intégré dans `develop` depuis lors.
