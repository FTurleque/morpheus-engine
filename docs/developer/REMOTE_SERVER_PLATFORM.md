# M26 — Remote Server Platform

M26 ajoute une frontière réseau optionnelle sans modifier l’autorité du domaine MORPHEUS ni imposer un service distant au mode local.

## Architecture

```mermaid
flowchart LR
    C[Remote client] -->|HTTPS + Bearer| R[MorpheusRemoteHttpServer]
    R --> A[Auth file SHA-256 + live reload + expiry]
    R --> RBAC[Explicit method/route registry]
    R --> ROOTS[AllowedWorkspaceRoots]
    R --> REQ[Request concurrency semaphore]
    R --> RESP[8 proxy response slots / 128 MiB aggregate]
    R -->|streamed body, no Authorization forwarded| L[MorpheusHttpServer loopback : ephemeral port]
    L --> APP[Existing application services]
    APP --> DB[(SQLite)]
    R --> BK[SqliteServerMaintenance]
    BK --> DB
    BK --> B[(Verified backups)]
```

La façade remote est un adapter. Domain/application ne dépendent ni de TLS, ni des rôles réseau, ni des fichiers d’identités.

## Pourquoi une façade devant l’API locale

L’API locale M11-M25 possède déjà les routes métier, validation JSON, CAS, budgets et règles de mutation. M26 évite de dupliquer ou réécrire cette surface :

1. le frontal `HttpsServer` termine TLS ;
2. il authentifie le Bearer à partir du fichier d'identités courant ;
3. il résout le rôle minimum depuis une table exhaustive `(méthode HTTP, route)` ;
4. il applique les limites de concurrence et de réponse agrégée ;
5. il intercepte uniquement les endpoints serveur M26 ;
6. il proxy les autres requêtes vers un `MorpheusHttpServer` interne sur `127.0.0.1:0` en streaming ;
7. `Authorization` n’est jamais relayé vers l’inner server.

Cette composition préserve les contrats M11-M25 et rend la sécurité remote vérifiable à une frontière unique.

## Modes

### LOCAL

`LoopbackHostPolicy` est appliquée à la fois par `ApiLaunchOptions` et directement par
`MorpheusHttpServer.start()`. Chaque adresse résolue doit être loopback, puis le serveur lie le socket à
l’adresse déjà validée sans seconde résolution DNS. Un caller Java direct ne peut donc pas contourner
l’invariant. Seule la façade `MorpheusRemoteHttpServer`, avec TLS et authentification, peut écouter sur une
adresse non-loopback.

### REMOTE

`RemoteApiLaunchOptions` n’est sélectionné qu’en présence de `api --remote`.

Le démarrage exige :

- auth file valide et non symbolique ;
- au moins une identité `ADMIN` **active à l'instant du démarrage** ;
- keystore PKCS12 valide, confiné et borné ;
- mot de passe TLS lu dans la variable d'environnement `MORPHEUS_SERVER_TLS_PASSWORD`, et nulle part ailleurs : ni option, ni propriété JVM ([ADR-0105](../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md)) ;
- limite de concurrence 1..512 ;
- au moins une racine workspace serveur existante et canonique.

Un record `ADMIN` déjà expiré ne satisfait pas le prérequis de démarrage. Un `ADMIN` non expirant reste actif tant qu'il n'est ni révoqué ni rétrogradé.

## Authentication

`MorpheusRemoteIdentityFile` est le provider local de référence.

Format :

```text
principal|role|sha256(token)[|expiresAt]
```

Le quatrième champ est optionnel et contient un `Instant` ISO-8601. Les entrées historiques à trois champs restent compatibles et sont interprétées comme non expirantes. Une échéance absente signifie donc `NEVER`; une échéance malformée est rejetée fail-closed au chargement du store. Une identité dont `expiresAt <= now` ne peut plus s'authentifier.

Contraintes :

```text
identities        <= 256
auth file         <= 256 KiB
audit retained    <= 512 secret-free records
principal         [A-Za-z0-9._@-]{1,128}
token             32 random bytes / 256 bits
expiresAt         optional ISO-8601 Instant
persisted token   never
comparison        MessageDigest.isEqual
```

Cycle de vie CLI de l'expiration :

```text
create sans --expires-at        -> credential permanent
create --expires-at <instant>   -> credential borné dans le temps
rotate sans --expires-at        -> conserve l'échéance actuelle
rotate --expires-at <instant>   -> remplace l'échéance
rotate --expires-at never       -> rend explicitement permanent
```

Les mutations `create`, `revoke`, `rotate`, `role` et `migrate-legacy` utilisent :

```text
JVM mutation lock
    -> owner-hardened <auth-file>.lock
    -> FileChannel/FileLock inter-processus
    -> read current snapshot
    -> validate invariants, dont dernier ADMIN actif
    -> retain only the latest 512 audit records
    -> temp file owner-only dès sa création
    -> atomic move/replace
```

Deux processus administratifs coopérants ne peuvent donc plus effectuer simultanément un read-modify-write qui perdrait une mutation. L'audit est secret-free et borné à une fenêtre roulante de 512 événements ; sa croissance ne peut pas remplir indéfiniment le fichier de 256 KiB et empêcher une rotation/révocation urgente.

Le fichier d'identités reste l'autorité d'authentification. À chaque requête, `MorpheusRemoteIdentitySnapshotCache` compare les métadonnées du fichier à celles de sa dernière lecture ; il le recharge dès qu'elles diffèrent, et au plus tard après `DEFAULT_REVALIDATION_INTERVAL` (1 s). Une rotation/révocation/changement de rôle est effective dès l'authentification suivante, sans redémarrage serveur ; l'expiration est elle aussi évaluée à chaque authentification. Une erreur de lecture/validation du store d'authentification produit un refus fail-closed plutôt qu'un fallback sur une ancienne copie en mémoire.

Les répertoires locaux sensibles nouvellement créés sont durcis. Sur POSIX, un répertoire préexistant modifiable par groupe/autres est refusé ; sur les filesystems ACL-only, les ACL natives du profil/administrateur restent l'autorité de plateforme et les fichiers créés par MORPHEUS sont durcis quand la vue ACL est disponible.

## Authorization

Ordre :

```text
READ < WRITE < ADMIN
```

`MorpheusRemoteRoutePolicy` porte une table exhaustive `(méthode HTTP, route) -> rôle minimum`. Il n'existe aucun fallback générique du type `GET/HEAD => READ` ou `mutation => WRITE`.

Les routes et leurs méthodes viennent de `MorpheusHttpRouteTable`, qui ne connaît aucun rôle et dont l'en-tête `Allow` local est aussi calculé. La politique refuse de se charger (`IllegalStateException`) si ses entrées ne couvrent pas exactement ces routes et ces méthodes : une route sans rôle, un rôle pour une route ou une méthode non déclarée, ou une entrée en double. Un `405` décidé par le serveur remote lui-même, avant tout proxy, porte un en-tête `Allow` lu dans la même table ; un `405` proxifié recopie celui du serveur local, calculé de la même façon.

Sémantique fail-closed :

```text
route inconnue                 -> 404 NOT_FOUND
route connue, méthode inconnue -> 405 METHOD_NOT_ALLOWED
route + méthode connues        -> rôle minimum déclaré explicitement
```

Les routes sensibles sont également déclarées explicitement :

- `GET /metrics` : ADMIN ;
- `POST /provider-plugins/probe` : ADMIN ;
- `POST /server/backups` : ADMIN ;
- `GET /projects/{projectId}/changes/{changeId}/analysis` : WRITE, sans rien écrire ;
- `GET /server/status` : READ.

Les POST read-only sont des exceptions **déclarées dans le registre**, notamment Query DSL (`queries/execute`), exports, policy evaluate/dry-run, reasoning analyze, augmented context, transition-check et saved-view execute/export. La résolution d'une external reference est un `GET` explicitement déclaré READ.

L'ajout futur d'un endpoint, y compris un GET, ne lui confère donc aucune autorisation distante tant que sa méthode et son template de route ne sont pas enregistrés. Une route inconnue n'obtient jamais implicitement READ, WRITE ou ADMIN.

### Provider plugins en remote

La discovery reste une opération metadata-only et n’effectue aucun classloading. Elle refuse un répertoire de plugins symbolique, ignore/refuse les candidats JAR symboliques et contrôle leurs attributs avec `NOFOLLOW_LINKS` avant l’inspection. La sélection des candidats est bornée à 256 chemins avant le tri final, puis l’inspection utilise `JarFile` pour accéder directement aux métadonnées et refuse les archives dépassant 10 000 entrées. L’exécution du plugin reste une frontière distincte et plus stricte.

Le probe exécutable remote :

- est réservé à ADMIN ;
- utilise uniquement le répertoire de plugins configuré côté serveur ;
- réapplique `AllowedWorkspaceRoots` au workspace demandé ;
- exige un paramètre `sha256` de 64 hex ;
- refuse un probe sans pin avec `PLUGIN_SHA256_REQUIRED`.

Pour un plugin épinglé, `ExternalJarIntegrity` copie d'abord le JAR dans un fichier de staging privé, vérifie le SHA-256 de **cette copie**, puis `URLClassLoader` charge exclusivement cette copie. Le chemin original peut changer après le staging sans modifier le code réellement exécuté. Le staging est supprimé après fermeture du classloader.

Le même principe de staging vérifié est utilisé pour les JARs MINOS/NEXUS lorsqu'un pin d'intégrité est configuré ; les clients MCP déjà démarrés sont fermés si `initialize()` ou `listTools()` échoue. Les réponses MCP sont également bornées avant désérialisation : 4 MiB maximum de `TextContent`, avec contrôle des cardinalités retournées côté MORPHEUS.

Ces contrôles apportent intégrité, confinement de chemins et isolation de cycle de vie, mais **ne constituent pas une sandbox du système d'exploitation**. Un plugin ou serveur MCP explicitement approuvé s'exécute avec les permissions OS du compte MORPHEUS ; le déploiement doit donc appliquer le moindre privilège au compte de service et ne charger que du code tiers de confiance et épinglé lorsque l'intégrité est configurable.

## Autorité filesystem des workspaces

`AllowedWorkspaceRoots` sépare le rôle métier `WRITE` des droits OS du compte
serveur. La configuration vient de `--workspace-root` (répétable),
`MORPHEUS_SERVER_WORKSPACE_ROOTS` ou `morpheus.server.workspaceRoots`; aucune
requête ne peut modifier cette allowlist.

L’enregistrement canonicalise et persiste le real path autorisé. Les opérations
ultérieures, notamment `sync`, réappliquent la politique au chemin persisté afin
qu’un ancien projet hors racine ou un répertoire remplacé par un lien soit
refusé. La décision exige à la fois confinement lexical, absence de composant
symbolique et confinement du real path.

L’enregistrement, `sync` et le probe de plugin jugent d’abord le texte du chemin.
Hors des racines, le refus est le même `400` qu’un répertoire s’y trouve ou non,
et le serveur n’accède pas au disque ; sous Windows, il ne contacte pas l’hôte
d’un chemin UNC, et refuse de même un chemin qui a une racine sans être absolu
(`Q:projet`, `\projet`), que le lecteur soit monté ou non. Sous une racine, le premier lien ou la première jonction est
refusé par `symbolic workspace path is not allowed`. Pour `sync`, un répertoire
disparu sous une racine est un état du serveur : `409 STATE_CONFLICT`, sans le chemin ([résolution du répertoire](specifications/registered-workspace-resolution.md)). L’analyse d’un changement suit les mêmes règles que `sync` ([`http-change-analysis`](specifications/http-change-analysis.md)). Le mode local conserve son comportement
historique sans politique remote.

Les lectures provider passent par `SafeWorkspaceFileResolver`, qui applique un décodage UTF-8 strict (`REPORT`) : un flux malformé est rejeté et n'est jamais normalisé silencieusement avec le caractère de remplacement Unicode. La même primitive expose une lecture binaire bornée qui revalide l’identité, les métadonnées et le contenu après lecture afin de détecter un remplacement concurrent.

### Budget du scan d'inventaire

Le scan source qui précède l'ingestion est lui aussi borné **avant** le fingerprint SHA-256 des fichiers. `SourceScanPolicy.safeDefaults()` limite :

```text
profondeur             128 segments
répertoires traversés  50 000
fichiers                50 000
taille d'un fichier     64 MiB
volume agrégé           2 GiB
```

Le dépassement produit un `SourceInventoryScanResult` incomplet ; la synchronisation ne publie pas cette observation comme nouvelle baseline. Le compteur de répertoires empêche également une arborescence composée de très nombreux répertoires vides de contourner le budget. Les budgets provider plus fins continuent ensuite de s'appliquer à l'ingestion métier.

## TLS

Implémentation JDK uniquement :

```text
HttpsServer
KeyStore PKCS12
KeyManagerFactory
SSLContext TLS
protocols TLSv1.3 + TLSv1.2
```

Le parent du keystore doit appartenir à une frontière d’écriture protégée. Le PKCS12 est lu par `SafeWorkspaceFileResolver.readBytes()` avec un plafond de **4 MiB**, refus des symlinks et revalidation anti-TOCTOU. Le mot de passe du keystore est cloné pour l’initialisation puis effacé ; le buffer binaire contenant le PKCS12 est lui aussi écrasé après chargement.

## Bornes avant la requête

Les budgets de la façade (corps, réponse, concurrence) commencent une fois les en-têtes lus par `jdk.httpserver`. Une
connexion qui s'arrête dans sa poignée TLS ou dans ses en-têtes n'est pas encore une requête et n'en dépend d'aucun :
OpenJDK 21 ne ferme seul qu'une connexion muette, en une trentaine de secondes, et ne borne pas le nombre de connexions
ouvertes (`MorpheusRemotePreAuthenticationBoundsIntegrationTest` le reproduit sans propriétés).

`RemoteServerPreAuthenticationBounds.putInPlace` (`morpheus-cli`, `com.morpheus.cli.launch`) pose, avant le premier
serveur du processus, quatre propriétés que `jdk.httpserver` lit **une fois** au premier usage :

| Propriété | Valeur | Source |
|---|---|---|
| `jdk.httpserver.maxConnections` | `maxOpenConnections(--max-concurrent)` | `MorpheusRemoteHttpServer.OPEN_CONNECTIONS_PER_CONCURRENT_REQUEST` fois la limite |
| `sun.net.httpserver.maxReqTime` | secondes de `PRE_REQUEST_TIMEOUT` | `MorpheusRemoteHttpServer.PRE_REQUEST_TIMEOUT` |
| `sun.net.httpserver.idleInterval` | secondes de `PRE_REQUEST_TIMEOUT` | idem |
| `sun.net.httpserver.clockTick` | 1000 ms | granularité du contrôle d'échéance |

Elle est appelée par `MorpheusMain.runRemoteApi` avant `startRemoteServer`, donc avant le serveur local loopback que le
mode remote démarre dans le même processus. Une valeur donnée en `-D` plus stricte est conservée ; une valeur absente est
posée ; une valeur plus lâche ou non numérique est refusée par `IllegalArgumentException` qui nomme la propriété, relue
après la pose. `RemoteHttpServerBootstrapArchitectureTest#theRemoteLaunchPutsThePreAuthenticationBoundsInPlaceBeforeItStartsAnyServer`
tient cet ordre. Le code de `morpheus-api` ne touche aucune propriété système : la borne n'y est pas posée
(`BoundaryResilienceContractTest#theResponseDeadlineDoesNotRestOnAnInternalJdkProperty`).

Un test dans la JVM de la suite ne peut pas changer ces propriétés une fois un serveur démarré : le test d'intégration
lance le serveur dans un processus fils (`PreAuthenticationBoundsChildServer`) avec les valeurs qu'il veut mesurer.

**Limite.** Les bornes sont celles du processus, pas d'une adresse. Un terminateur TLS ou un proxy qui limite par
adresse reste la défense recommandée devant un serveur exposé. La page durable est
[`specifications/remote-pre-authentication-bounds.md`](specifications/remote-pre-authentication-bounds.md).

## Concurrence et timeout proxy

Le frontal utilise deux budgets indépendants et fail-closed :

```text
requêtes simultanées configurables   1..512
réponse proxy individuelle           <= 16 MiB
réponses proxy simultanées           <= 8
budget agrégé de réponses in-flight  <= 128 MiB
```

Le `Semaphore` de requêtes est équitable. `tryAcquire()` est non bloquant : lorsque le budget de requêtes est atteint, la requête reçoit `429`. Un second `Semaphore`, équitable, réserve les slots de réponse du proxy, au nombre de `MorpheusRemoteHttpServer.MAX_PROXY_IN_FLIGHT_BYTES / MAX_PROXY_RESPONSE_BYTES` ; une lecture qui n'en trouve pas reçoit `429 RESPONSE_BUDGET_EXHAUSTED`, une écriture l'attend dans l'échéance de son appel (voir ci-dessous).

Le hop loopback utilise `HttpResponse.BodyHandlers.ofInputStream()` : le body n’est plus matérialisé intégralement dans un `byte[]`. Le frontal exige un `Content-Length` borné pour les réponses avec body, refuse toute valeur supérieure à 16 MiB et relaie le flux par blocs de 8 KiB en vérifiant que le nombre réel d’octets correspond exactement à la longueur annoncée. Ainsi, augmenter `maxConcurrentRequests` jusqu’à 512 n’augmente pas proportionnellement la mémoire allouable aux bodies de réponses.

Le modèle n’ajoute pas une queue applicative non bornée. Les invariants SQLite/CAS existants restent responsables des conflits métier.

Toute requête relayée a une échéance amont, que `MorpheusRemoteRoutePolicy.Authorization.upstreamDeadline()` donne selon le rôle de la route : `MorpheusRemoteProxyTransport.UpstreamDeadline.READ` (60 s, `504 UPSTREAM_TIMEOUT`) pour READ, `UpstreamDeadline.WRITE` (300 s, `504 UPSTREAM_WRITE_TIMEOUT`) pour WRITE et ADMIN. Les 300 s valent cinq fois le budget figé d'une publication complète sur la grande fixture, 60 s au 95e centile (`M19FullPublishPerformanceGate`), seule durée que le dépôt fixe pour le travail le plus long d'une écriture. Une écriture expirée a un résultat inconnu : l'API loopback n'annule pas une opération commencée, donc le message demande de relire l'état avant de rejouer. La requête rend alors son slot de requête et son slot privilégié dans le `finally` de `serve`, alors que l'opération locale peut continuer : le plafond privilégié borne les requêtes attendues, le contrôle d'admission local borne le travail. `MorpheusRemoteRoutePolicyTest#onEveryRouteOfTheTableEveryRoleHasTheUpstreamDeadlineOfItsRole` exige l'échéance de son rôle sur toute la table de routes.

Le budget de réponse s'applique à toute réponse, à deux moments différents : une lecture prend son slot avant l'appel et est refusée en `429 RESPONSE_BUDGET_EXHAUSTED` s'il n'y en a plus ; une écriture le prend une fois l'en-tête amont reçu, car la refuser aussitôt rapporterait un échec pour un commit déjà fait. Pris avant l'appel, le slot serait tenu jusqu'à l'échéance des écritures par des requêtes sans aucun octet de réponse, alors que les slots sont moins nombreux que les écritures admises par `privilegedConcurrencyLimit`.

L'attente de ce slot partage l'échéance de l'appel, comptée depuis l'envoi amont : `MorpheusRemoteProxyTransport.awaitResponseBudget` appelle `tryAcquire` avec le reste de l'échéance, jamais `acquire`. Si aucun slot ne revient à temps, la façade ferme la réponse amont sans en relayer un octet, compte le refus dans `throttledPrivilegedRequests` et répond `504 RESPONSE_BUDGET_WRITE_TIMEOUT` : comme `UPSTREAM_WRITE_TIMEOUT`, c'est un résultat inconnu, et le message demande de relire l'état avant de rejouer. Le code est distinct parce que l'amont a répondu : il dit un budget de réponse saturé, pas un serveur local lent. L'issue est consignée au journal d'accès par le `finally` de `serve`, avec le statut `504`, comme tout refus (`RemoteAccessJournalHttpTest#aWriteRefusedForWantOfAResponseSlotIsRecordedOnceAndGivesBackEverySlotItHeld`). L'OpenAPI distante déclare ce refus et `UPSTREAM_WRITE_TIMEOUT` (réponse `RelayedWriteOutcomeUnknown`) sur chaque opération relayée à l'échéance des écritures, c'est-à-dire chaque route WRITE et chaque route ADMIN relayée, `GET /metrics` compris : l'échéance suit le rôle, pas la méthode. La réponse à une écriture relayée commence au plus tard 300 s après l'envoi amont et se termine au plus tard 420 s après cet envoi : l'échéance `UpstreamDeadline.WRITE`, puis le délai total d'écriture d'une réponse, `TimedBoundedResponseWriter.RESPONSE_TOTAL_TIMEOUT`. `RemoteWriteResponseBoundDocumentationTest` calcule ces deux valeurs depuis les constantes et exige cette phrase ici et dans le guide utilisateur. `RemoteServerArchitectureTest#noClassOfTheHttpAdapterWaitsOnASemaphoreWithoutADeadline` refuse tout appel de `Semaphore.acquire` ou `acquireUninterruptibly` dans `com.morpheus.api..`.

`provider-plugins/probe` est une route ADMIN et a l'échéance des écritures. Le processus de sondage est borné par `ProviderPluginProbeProcess.DEFAULT_TIMEOUT` (45 s) et son sous-arbre terminé par le worker ; l'échéance de la façade n'est atteinte que si ce mécanisme ne répond pas.

Une coupure réseau côté client reste un résultat distribué potentiellement ambigu ; le client doit réconcilier l'état avant un retry d'une opération non idempotente.

### Sessions SQLite par opération

Chaque opération locale ou remote passe par un seul type, `ApiRuntime`, qui enveloppe `SqliteOperationRuntime` (`morpheus-store-sqlite`). Celui-ci ouvre un `SqliteConnectionScope` thread-confined avant tout store, puis construit chaque store la première fois que l'opération le demande : les stores lus empruntent autant de connexions logiques, mais partagent exactement une connexion physique, et la vérification/migration du schéma est exécutée une seule fois dans ce scope. La fermeture libère les stores ouverts, du dernier au premier, puis la connexion physique propriétaire. Les accesseurs rendent des ports de l'application, jamais un type SQLite.

Les services de requête et de policy sont câblés par le même runtime : il n'y a plus d'ensemble de stores propre à la requête ou à la policy. HTTP, CLI (`CliRuntime`) et MCP (`MorpheusMcpRuntime`) ont chacun un seul type de runtime, qui enveloppe le même : une connexion physique par opération, quel que soit le transport. Jusqu'au 13/10/2026 seul le runtime Query de l'adaptateur HTTP ouvrait une portée ; jusqu'au 15/10/2026 le portefeuille, la gestion de policy, la readiness et la récupération au démarrage ouvraient un store seul, hors portée.

Une invocation CLI ouvre elle aussi une seule portée partagée par ses stores. La récupération des snapshots (`CliRuntime.recovering`), les lectures et les mutations d'une commande restent donc dans une pression d'une seule connexion physique, avec fermeture du scope en dernier.

Un scope compte la connexion physique qu'il ouvre et libère et la vérification de schéma qu'il exécute (`SqliteConnectionScope.CONNECTIONS_OPENED`, `CONNECTIONS_CLOSED`, `SCHEMA_CHECKS`) sur le recorder que son ouvreur nomme, sans chemin de base ni donnée métier — le runtime du processus pour un serveur lancé par le launcher, le sien pour un test. Ce furent des compteurs statiques du processus (`diagnostics()`, avec un `peak`), lus en différence par les tests, qui ne pouvaient donc pas tourner ensemble ; ils ont été retirés le 15/10/2026 (ADR-0115). Un scope ne peut pas être imbriqué, changer de base/timeout, traverser un thread ou survivre à l’opération qui le possède. Un appel `close()` depuis le mauvais thread est rejeté **avant** de modifier l'état du scope afin que le thread propriétaire puisse encore effectuer le cleanup réel.

Les blocs transactionnels des stores et du gestionnaire de schéma délèguent à `SqliteTransactionRunner`. Le runner emprunte la connexion sans jamais la fermer, possède la transition d’auto-commit, le commit/rollback et la restauration du mode précédent. Il exige `autoCommit=true` à l'entrée : une transaction déjà ouverte appartient au caller et est refusée sans `commit()` ni `rollback()` afin d'interdire les transactions imbriquées implicites.

Une erreur métier, SQL **ou `Error`** quittant le work avant commit provoque un rollback best-effort. La défaillance primaire est réémise ; les échecs de rollback et de restauration sont rattachés comme exceptions `suppressed`.

Si le `commit()` réussit mais que la restauration du mode auto-commit échoue ensuite, la mutation est **déjà durable** : la signaler comme un échec inviterait à la rejouer. Le runner ne lève donc rien et traite le problème comme un défaut de connexion, en trois temps : il retente le cleanup une fois ; si la connexion appartient à un scope d'opération, il remplace la connexion physique pour que les proxys logiques existants restent utilisables ; sinon il met la connexion directe en quarantaine et la ferme. Dans les trois cas l'opération est rapportée comme réussie et l'incident est journalisé. C'est la **transaction suivante** sur une connexion en quarantaine qui est refusée, par un `KnowledgeStoreException`.

### Réconciliation du sync après publication

La publication d'un snapshot et la persistance de la baseline de synchronisation restent deux transactions distinctes ; MORPHEUS ne prétend pas les transformer artificiellement en transaction distribuée atomique.

`IncrementalSyncService.complete()` applique une réconciliation bornée :

1. tente la persistance de la baseline ;
2. en cas d'exception, relit état + inventaire et accepte un commit déjà visible ;
3. sinon tente **un seul retry idempotent** ;
4. relit à nouveau après le retry ;
5. si une publication a pu avoir lieu mais que la baseline reste impossible à persister, enregistre `BASELINE_INCONSISTENT` plutôt que `EXECUTION_FAILED` ;
6. le plan suivant force alors un full rebuild conservateur.

`fail()` ne dégrade pas un commit déjà visible. Un scan incomplet conserve sa cause `SCAN_INCOMPLETE` et n'est plus reclassé comme échec d'exécution générique.

## Schéma SQLite

Le gestionnaire de migrations connaît la version maximale supportée par le runtime : `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION`, qui est la seule source normative — **ne jamais recopier sa valeur ici**, elle change à chaque migration. Après création/lecture du ledger et **avant toute migration connue**, une base dont `MAX(schema_migrations.version)` dépasse cette constante est refusée. `SqliteServerMaintenance` dérive sa propre limite de la même constante, ce qui empêche le backup/restore de diverger du gestionnaire de schéma.

Les migrations historiques restent immuables ; chacune décrite ci-dessous l'est à titre de contenu, pas comme borne courante. V017, par exemple, réserve durablement les numéros de `SpecificationVersion.sequence` dans la transaction d'écriture, là où `MAX(sequence)+1` pouvait attribuer le même numéro à deux connexions concurrentes.

V016 répare d’éventuels doublons historiques de `SpecificationVersion.sequence` par projet, puis impose un index unique partiel `(project_id, sequence)` pour toute séquence non nulle. Une candidate de publication FAILED reste durable pour l’audit et consomme sa séquence ; un retry alloue donc la suivante au lieu de produire un doublon logique.

Le runtime utilise `journal_mode=PERSIST` avec busy timeout et refuse les sidecars WAL/SHM dans ce mode. La mitigation de concurrence ne repose donc pas sur WAL.

## Runtime status

`/api/v1/server/status` expose l'adresse d'écoute, l'uptime, les bornes de la façade et ses compteurs de requêtes, dont ceux de la voie privilégiée. La liste des champs est le schéma `ServerStatus` de [`morpheus-v1-remote-m26.yaml`](reference/openapi/morpheus-v1-remote-m26.yaml), et leur construction est `MorpheusRemoteRuntimeState.status`.

Aucun header, token, token hash, keystore password ou payload métier.

## Backup

`SqliteServerMaintenance.createBackup` :

1. ouvre le store pour confirmer/migrer normalement le schéma courant ;
2. crée une destination sous le répertoire explicitement fourni ;
3. rejette symlink et path escape ;
4. crée le fichier vide et privé ;
5. exécute `VACUUM INTO`, qui le remplit et garde ses droits ;
6. exécute `integrity_check` ;
7. lit `schema_migrations` ;
8. calcule SHA-256.

V016 est une migration générale d’intégrité du schéma MORPHEUS, pas une nouvelle table de configuration remote. Les identités remote, secrets TLS et paramètres de façade restent de la configuration externe/opérationnelle et ne deviennent pas une vérité métier SQLite.

## Restore offline

`restoreOffline` :

```text
explicit --confirm
    -> verify backup
    -> acquire <db>.server.lock
    -> reject unsafe target/sidecars
    -> copy to staging file
    -> verify staging checksum
    -> replace target atomically when supported
    -> harden permissions
    -> verify final database
```

Le remote server garde le même file lock pendant toute sa durée de vie. Une restauration concurrente échoue donc avant remplacement.

`SUPPORTED_SCHEMA_VERSION` est dérivé de `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION` (la valeur courante se lit dans la constante, jamais ici). Un backup au-delà de cette valeur est rejeté. Un backup à cette valeur ou en deçà est accepté ; les migrations normales restent l’unique mécanisme d’upgrade lors de l’ouverture suivante.

### Format des migrations SQLite

Les ressources `db/migration/VNNN__*.sql` peuvent contenir plusieurs instructions. Leur découpage reconnaît les
littéraux SQL, les identifiants quotés (`"..."`, `` `...` ``, `[...]`), les commentaires de ligne/bloc et les corps
`CREATE TRIGGER ... BEGIN ... END`. Un point-virgule dans l’une de ces constructions n’est donc jamais interprété
comme une fin d’instruction. Les expressions `CASE ... END` imbriquées dans un trigger sont également prises en
charge.

Une chaîne, un identifiant, un commentaire de bloc ou un corps de trigger non terminé est rejeté avec sa position
ligne/colonne. L’ensemble du script et l’écriture correspondante dans `schema_migrations` s’exécutent dans la même
transaction : toute erreur SQL annule les instructions précédentes et n’avance pas la version du schéma.

## Surface publique

M26 ajoute :

```text
server.status
server.identity.create
server.identity.list
server.identity.revoke
server.identity.rotate
server.identity.role
server.identity.migrate-legacy
server.backup.create
server.backup.verify
server.restore
```

Expositions intentionnelles :

```text
server.status             HTTP remote
identity lifecycle        CLI local only
backup create             CLI local + HTTP POST ADMIN
backup verify             CLI local only
restore                   CLI offline only
provider plugin discover  HTTP GET READ
provider plugin probe     HTTP POST ADMIN + trusted SHA-256
MCP                       aucune surface control-plane M26
```

Voir `contracts/public-surfaces.tsv` et `docs/developer/reference/openapi/morpheus-v1-remote-m26.yaml`.

## Profil de charge et clients adverses

`MorpheusRemoteLoadProfileTest` (module `morpheus-api`) est le harnais reproductible qui mesure la façade sous charge.
Il pilote la vraie façade HTTPS et écrit ce qu'il a observé dans `morpheus-api/target/remote-load-profile.txt` :

```bash
./mvnw -pl morpheus-api test -Dtest=MorpheusRemoteLoadProfileTest
```

Ce que le harnais **affirme** n'est délibérément pas une latence. Un chiffre absolu sur un runner partagé n'est pas une
propriété de MORPHEUS, et un build qui casse quand la machine est occupée apprend surtout à ignorer l'échec. Les
assertions portent sur les propriétés qui doivent tenir à n'importe quelle vitesse :

- toute requête reçoit une réponse ;
- cette réponse n'est **jamais** un 5xx : la saturation s'exprime en `429` explicite, jamais en requête perdue ;
- `server/status` reste répondable pendant toute une charge mixte lecture + mutation ;
- un corps surdimensionné (`413`) ne laisse **aucun** slot derrière lui ;
- fermer la façade libère réellement sa socket et son executor.

Les latences (`p50`, `p95`, `max`, `wall`) sont **enregistrées comme preuve**, pas asserties : elles alimentent les
critères de remplacement de `jdk.httpserver`, que le guide d'exploitation énonce pour l'opérateur
([`../user/TEAM_REMOTE_SERVER.md`](../user/TEAM_REMOTE_SERVER.md)). Le tir à 240 lectures concurrentes contre
`--max-concurrent 8` que ce guide cite est celui du harnais.

`MorpheusRemoteAdversarialClientTest` pilote, depuis une socket TLS brute contre la vraie façade, les trois
comportements de client que borne ADR-0170 : lecture des seuls en-têtes puis arrêt, lecture lente avec pauses, et
disparition brutale en cours de réponse.

## Tests

- `MorpheusRemoteIdentityFileTest` / lifecycle tests : hash-only, auth, expiry rétrocompatible, malformed/duplicates, mutations, concurrence et compaction de l'audit ;
- `MorpheusRemoteHttpServerStartupPolicyTest` : store vide, ADMIN expiré, ADMIN actif et ADMIN permanent au démarrage ;
- `MorpheusRemoteHttpServerTest` : PKCS12 réel, HTTPS, 401/403, rôles, live revoke, pin plugin, timeout classification, headers, backup ADMIN, concurrence/429, budgets proxy, PKCS12 surdimensionné et secret non-disclosure ;
- `MorpheusRemoteRoutePolicyTest` : registre exhaustif, exceptions read-only, 404 sur route inconnue et 405 sur méthode non déclarée ;
- `ProviderPluginDiscoveryTest` : discovery metadata-only, sélection bornée, ordre déterministe et refus des symlinks ;
- `RemoteApiLaunchOptionsTest` : local loopback et startup remote fail-closed ;
- `MorpheusServerCliTest` : provisioning/lifecycle/expiry + backup/verify/restore ;
- `ApiRuntimeSqliteSessionTest` / `CliRuntimeSqliteSessionTest` : une connexion physique par runtime ;
- `HttpRequestConnectionCountTest` / `McpToolCallConnectionCountTest` / `CliCommandConnectionCountTest` : une connexion physique pour la même opération sur chaque transport, comptée au pilote JDBC ;
- `SqliteConnectionScopeTest` / `SqliteTransactionRunnerTest` : confinement thread, transaction ownership, `Error`, cleanup et résultat post-commit explicite ;
- `SyncReliabilityFallbackTest` : commit visible, retry borné, `BASELINE_INCONSISTENT`, `SCAN_INCOMPLETE` ;
- `SqliteFutureSchemaCompatibilityTest` / `SqliteServerMaintenanceTest` : integrity/schema/lease/future-schema ;
- `FailedPublishRecoveryContractTest` : séquences durables `1 -> FAILED 2 -> retry 3` ;
- `RemoteServerArchitectureTest` / `RepositoryDocumentationCoherenceTest` : boundaries et contrats source/manifest/OpenAPI/documentation.

## Gates

Sur les pull requests et sur `main`, `MORPHEUS CI` exécute le gate durable exact-head M21 sur Linux et le gate M28 sur Windows, avec la baseline active `1.2.6` ([détail par plateforme](BUILD_AND_TEST.md#gate-durable-m21)). Sur pull request, Linux applique en plus un gate JaCoCo différentiel : au moins **80 % des lignes Java de production modifiées et exécutables** et **70 % des branches modifiées** doivent être couvertes ; l’évidence est conservée dans `validation-output/m21/diff-coverage.txt`.

Les gates milestone M26 restent des preuves historiques/spécialisées :

```text
Windows  scripts\validate.cmd m26 -Version <version>
Linux    bash ./scripts/validate-m26.sh <version>
```

Le workflow `MORPHEUS Security` ajoute OWASP Dependency-Check à la frontière `main` et sur cadence quotidienne (04:17 UTC). Les actions GitHub sont épinglées par SHA immuable et le Maven Wrapper vérifie le SHA-256 de la distribution Maven que nomme `.mvn/wrapper/maven-wrapper.properties`.
