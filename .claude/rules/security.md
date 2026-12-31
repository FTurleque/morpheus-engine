---
paths:
  - "morpheus-api/**"
  - "morpheus-mcp/**"
  - "morpheus-mcp-transport/**"
  - "morpheus-integration-*/**"
  - "morpheus-provider-sdk/**"
  - "morpheus-store-sqlite/**"
  - "morpheus-cli/src/main/**"
  - ".github/workflows/**"
  - "distribution/**"
  - "SECURITY.md"
  - ".claude/settings.json"
  - "**/ExternalJarIntegrity.java"
  - "**/PeerLaunchSettings*.java"
  - "**/UpdateDiscoveryService.java"
---

# Règles — Sécurité (D2 + M22 + M26 + audit 2026-08-26)

Les chaînes des tables de `.claude/commands/security-audit.md` sont comparées aux sources par
`SecurityAuditCommandAnchorsTest` : en supprimer une du code casse le build. Tout autre invariant de cette page est tenu par le
test que sa ligne nomme ; sans test nommé, chercher le test avant de conclure qu'il est tenu par la revue.

## Secrets — règle absolue

- `NVD_API_KEY` et `MORPHEUS_SERVER_TLS_PASSWORD` sont des **variables d'environnement** : jamais un flag CLI,
  jamais un littéral
- Le mot de passe TLS n'est **jamais** lu depuis une propriété JVM (`-Dmorpheus.server.tls.password=…`) : c'est un
  argument de ligne de commande comme un autre, et `/proc/<pid>/cmdline` est lisible par tous les comptes d'un
  Linux par défaut, là où `/proc/<pid>/environ` ne l'est que par le propriétaire. Contrairement aux autres réglages
  du mode remote, il n'a **pas** de repli propriété — ne pas l'aligner sur eux (ADR-0105,
  `RemoteHttpServerBootstrapArchitectureTest`, `RemoteApiLaunchOptionsTest#aTlsPasswordGivenOnlyAsAJvmPropertyIsRefused`)
- MORPHEUS ne persiste **aucun secret réutilisable** : jetons remote stockés en empreinte SHA-256 seulement, pas de
  coffre de secrets — le modèle de menace et les conditions de réouverture sont dans ADR-0105
- Aucun secret, clé API, token ou mot de passe en dur dans le code, les logs ou les messages de commit

## Désérialisation JSON — interdits absolus

- **Aucun** fichier sous `src/main/java/` ne doit contenir `activateDefaultTyping(` ou `enableDefaultTyping(`
  → scanné sur **tout le repo** par `D2RepositoryHardeningArchitectureTest`
- `MorpheusHttpServer` doit conserver `MAX_REQUEST_BODY_BYTES = 65_536`
- `MorpheusHttpRequestDecoder`, seul site de `JsonMapper.builder()` de `morpheus-api` depuis DT-16, doit conserver
  `FAIL_ON_UNKNOWN_PROPERTIES` et `FAIL_ON_TRAILING_TOKENS`
- `morpheus-api/src/test/java/com/morpheus/api/JacksonSecurityRegressionTest.java` doit exister

## Serveur local — loopback obligatoire

- `MorpheusLocalHttpServerBootstrap` → `LoopbackHostPolicy.requireLoopbackAddress`
- `ApiLaunchOptions` → `LoopbackHostPolicy.requireLoopback`
- Toute exposition non-loopback **exige le mode remote explicite**
- Toute réponse locale pose le même jeu d'en-têtes, déclaré une fois dans
  `MorpheusHttpResponseWriter.applySecurityHeaders` : le writer partagé, le refus d'origine, le refus de capacité
  interne et le refus d'admission (`LOCAL_SERVER_BUSY`) l'appellent. Une réponse qui écrit ses en-têtes elle-même en
  oublie ; toute nouvelle réponse écrite hors du writer appelle cette méthode

## Chemin d'une requête HTTP — une seule lecture

- `MorpheusHttpPathParser.api()` est le **seul** lecteur d'un chemin de requête : il découpe le chemin **tel qu'envoyé**
  (`getRawPath()`), puis décode chaque segment une fois, sans transformer `+`. Le serveur local, les routeurs à contexte
  propre (par `MorpheusHttpRequestDecoder`), la politique de rôles distante et le resolver du proxy passent par lui
- **Jamais** `getRequestURI().getPath()`, `URLDecoder` sur un chemin, ni comparaison du chemin comme texte
  (`equals`, `startsWith`, `endsWith`) : c'est par là que l'autorisation distante et le routage local ont lu un même
  chemin de deux façons (`HttpPathReadingArchitectureTest`)
- Le serveur remote autorise une requête **une fois** (`MorpheusRemoteRoutePolicy.authorize`) et lit la route et le
  rôle dans ce résultat ; il ne relit pas le chemin pour décider

## Serveur remote (M26) — surface durcie

| Invariant | Exigence |
|---|---|
| Transport | `HttpsServer`, `PKCS12`, `TLSv1.3` + `TLSv1.2` |
| Mot de passe TLS | **variable d'env `MORPHEUS_SERVER_TLS_PASSWORD`** — jamais un flag `--tls-password` |
| Tokens | `SecureRandom`, `TOKEN_BYTES = 32`, stockés en `sha256`, comparés par `MessageDigest.isEqual` |
| Audit | `MAX_AUDIT_RECORDS = 512`, écriture via `FileChannel` + `FileLock` |
| Journal d'accès | fichier à part (`RemoteAccessJournal`), écrit dans le `finally` de `serve` ; ni jeton, ni empreinte, ni chemin ; les écritures dans un fichier que les lectures ne font pas tourner (ADR-0188) |
| RBAC | `MorpheusRemoteRole.ADMIN` pour les opérations sensibles |
| Rate limit | `TOO_MANY_REQUESTS` (429) |
| Headers | `X-Frame-Options`, `Content-Security-Policy`, `Strict-Transport-Security: max-age=31536000` (façade remote seulement — le serveur local parle HTTP sur loopback et ne le pose pas) |

- Un refus rendu par la façade pour une requête **qui portait un corps** annonce `Connection: close`
  (`MorpheusRemoteResponseWriter.sendError`). La plupart des refus sont décidés avant la lecture du corps ; sans cet
  en-tête le serveur HTTP du JDK peut fermer la connexion pendant que le client y envoie sa requête suivante, qui
  expire. Ne pas le retirer, et ne rien écrire entre la réponse et `exchange.close()` dans `serve`

### Journal d'accès — qui a été autorisé à faire quoi

- L'audit du fichier d'identités dit ce qui arrive aux identifiants ; le journal d'accès dit ce à quoi ils servent.
  Ne pas fusionner les deux, ni écrire l'un dans l'autre.
- Un enregistrement porte le **gabarit** de route, jamais le chemin, et aucune forme de jeton :
  `RemoteAccessJournal` ne lit ni l'échange HTTP ni `tokenHash` (`RemoteAccessJournalArchitectureTest`).
- Un 403 est consigné, un 401 ne l'est pas : un appelant non authentifié ne doit pas pouvoir remplir le journal.
- L'issue s'écrit **une fois**, dans le `finally` de `serve`. Ne pas l'écrire branche par branche : la prochaine
  branche ajoutée serait celle qui n'en a pas.
- Une requête qui modifie quelque chose (route WRITE, ou route ADMIN hors `GET`/`HEAD` — le critère de
  `usesPrivilegedConcurrency`) et dont la ligne `accepted` ne s'écrit pas est refusée
  (`503 ACCESS_JOURNAL_UNAVAILABLE`) ; une lecture est servie ; la perte est comptée. Ne pas transformer ce refus en
  repli silencieux.

### Interdits stricts sur le proxy remote
- **Jamais** de `Access-Control-Allow-Origin` (pas de CORS)
- **Jamais** de forward du header `Authorization` vers l'amont (`request.header("Authorization"` interdit)
- **Jamais** de concaténation de token en clair (`token + "|"` interdit)
- La méthode HTTP amont doit être **préservée** : `String upstreamMethod = exchange.getRequestMethod();`
  — jamais de réécriture conditionnelle type `providerProbe ? "GET"`

## Processus MCP externes — environnement et cycle de vie bornés

- `BoundedStdioClientTransport` ne doit **jamais** transmettre implicitement tout l'environnement MORPHEUS à MINOS/NEXUS.
- L'environnement hérité est réduit à une allowlist de lancement (`PATH`, variables Windows d'exécution, temp et locale), puis complété par les variables **que MORPHEUS a explicitement configurées** pour ce pair (`McpPeerLaunch.explicitEnvironment`, construit par la passerelle) — **jamais** par ce qu'un objet de paramètres tiers aurait rempli par défaut.
- Le `ServerParameters` du SDK n'entre dans aucun chemin de lancement et `getEnv()` n'y est jamais lu : son builder injecte sa propre allowlist, et un pair recevait ainsi sur Windows huit variables hors de celle de MORPHEUS (MCP-5). `ExternalCodeTrustBoundaryArchitectureTest#noMcpLaunchPathTakesThePeerEnvironmentFromTheSdkParameters` tient la dépendance (règle) et la lecture de `getEnv(` (texte), `BoundedStdioClientTransportTest#aPeerLaunchedWithoutExplicitEnvironmentReceivesOnlyTheLaunchAllowlist` mesure l'environnement d'un **vrai** processus pair.
- Les variables sensibles comme `MORPHEUS_SERVER_TLS_PASSWORD` et les variables d'injection JVM ne sont jamais héritées implicitement.
- Le lanceur Java d'un pair est un **chemin absolu** : par défaut celui du runtime de MORPHEUS (`java.home`), sinon la valeur configurée, résolue par `toRealPath()`. **Jamais** `java` nu, que le système chercherait dans le `PATH`. Les deux pairs sont résolus par une seule implémentation, `PeerLaunchSettingsResolver` (`morpheus-application`, à côté d'`ExternalJarIntegrity`) ; l'invariant est dans le constructeur compact de `PeerLaunchSettings`, que `MinosIntegrationSettings` et `NexusIntegrationSettings` construisent dans le leur et qui ne contiennent aucune résolution (`PeerLauncherArchitectureTest`, `McpPeerSettingsResolutionArchitectureTest`).
- La sortie d'erreur d'un pair est un **diagnostic** : `BoundedStdioLineReader.diagnostics` la borne comme le reste mais y remplace un octet hors UTF-8 au lieu d'échouer. Les trames du protocole restent en UTF-8 strict (`StrictUtf8`). Ne pas réaligner les deux : un avertissement accentué écrit dans la page de codes de Windows fermait la liaison d'un pair qui répondait correctement.
- Les descendants observés d'un peer MCP sont retenus par PID/`ProcessHandle` **tant que leur processus est vivant**, afin de pouvoir les terminer même si le parent sort avant `closeGracefully()`. Une poignée n'est libérée qu'une fois son processus mort — un processus mort ne peut plus être terminé — et la racine n'est jamais libérée (ADR-0106).
- `ProviderPluginProbeWorker` (code MORPHEUS) termine **son propre sous-arbre avant de sortir** : c'est le seul endroit où ce sous-arbre est encore énumérable. Ne jamais revenir à un nettoyage assuré uniquement par le parent — l'observation périodique ne garantit rien pour un descendant créé puis orphelin dans le même intervalle.
- Côté MCP le pair n'est pas du code MORPHEUS : la terminaison des descendants reste **best-effort** et ce trou est documenté dans `SECURITY.md`. Ne pas le présenter comme une garantie.
- Cette frontière fournit une isolation de **lifecycle/environnement**, pas une sandbox OS : un peer explicitement configuré reste du code de confiance exécuté sous le compte MORPHEUS.

## Plugins providers (M22) — fail-closed

- L'activation d'un plugin **exige un pin SHA-256 de confiance**. La seule entrée publique vers du code de plugin
  est `ProviderPluginService.probe`, qui prend le pin ; `ProviderPluginActivator` et `ProviderPluginActivation` ne
  sont pas publics, donc aucun hôte n'active un plugin dans son propre processus : le code du plugin ne tourne que dans
  le worker du probe. `activate` n'a qu'une surcharge, avec pin, et aucune ne survit en `@Deprecated`
  (`ProviderPluginTrustBoundaryContractTest#theOnlyPublicEntryToPluginCodeIsThePinnedProbe`, sur les classes compilées)
- Un pin absent ou vide est refusé par nom, avant toute copie du JAR : *"provider plugin activation requires a
  trusted SHA-256 pin"* à l'activation, *"provider plugin probe requires a trusted SHA-256 pin"* au probe, avant toute
  lecture du répertoire ; un pin mal formé garde le refus de `ExternalJarIntegrity.normalizeSha256`
  (`ProviderPluginActivatorTest`, `ProviderPluginServicePinTest`, et `ProviderPluginPlatformContractTest` sur le JAR de
  référence)
- Le `URLClassLoader` ne lit que la copie vérifiée (`stageVerifiedCopy`), jamais le JAR d'origine en repli
  (`ExternalCodeTrustBoundaryArchitectureTest` refuse `orElse(candidate.jarPath())`)
- La découverte est **métadonnées uniquement** : pas de classloading, pas de scan au démarrage
- `ProviderPluginDiscovery` doit utiliser `LinkOption.NOFOLLOW_LINKS` + `Files.isSymbolicLink`
- Ce qui est **refusé** : un répertoire de plugins qui est lui-même un lien symbolique (`PLUGIN_PATH_NOT_DIRECTORY`)
  et tout JAR symbolique (ignoré à l'énumération, refusé à l'inspection). Ce qui est **résolu et déclaré** : un
  **ancêtre** lié du répertoire — `/opt` qui pointe ailleurs, un montage — est suivi ; la découverte énumère le
  chemin réel (`toRealPath()`) et ajoute `PLUGIN_DIRECTORY_PATH_RESOLVED` (chemin configuré + chemin réel) dès
  qu'ils diffèrent. Ne pas transformer ce diagnostic en refus : un ancêtre lié est un déploiement banal, la
  découverte reste métadonnées seules et l'activation exige toujours le pin — le défaut était de ne pas le dire.
  Les deux chemins restent locaux : `directory` / `resolvedDirectory` ne sont pas dans l'allowlist distante, et
  le filtre de valeurs (`ServerLocationDisclosure`) les refuserait de toute façon. Le remote apprend **qu'une**
  résolution a eu lieu — le code et le détail `pathResolved`, seul ajouté à l'allowlist — **jamais vers quoi**. Ne
  pas ajouter une clé de chemin à `REMOTE_SAFE_DETAIL_KEYS`, ni une troisième vue « semi-remote » pour la faire passer
- La copie vérifiée d'un JAR épinglé (`ExternalJarIntegrity.stageVerifiedCopy`) est créée vide et privée par `createPrivateTemporaryFile`,
  remplie sans être recréée, puis vérifiée : **jamais** `Files.copy` vers elle. Elle est marquée `deleteOnExit` et son
  nom ne porte aucune partie du pin ; le résidu après `SIGKILL`/crash est documenté dans `SECURITY.md`, **jamais**
  balayé au démarrage (impossible de le distinguer de la copie vivante d'une autre instance)
- Le probe (exécution de code tiers) est :
  - **remote-only** + **ADMIN** (`PLUGIN_SHA256_REQUIRED`), avec l'échéance amont des écritures (`upstreamDeadline()`)
  - **jamais model-facing** → `EXPLICITLY_NOT_EXPOSED` côté MCP
  - refusé en local : *"provider-plugin probe is remote-only"*
- `morpheus-cli/pom.xml` ne doit **jamais** embarquer `morpheus-provider-reference`

## Update discovery

- Un manifeste local utilise `file:`.
- Un manifeste distant utilise **uniquement `https:`** ; `http:` est refusé avant tout I/O réseau.
- La découverte reste read-only : aucun téléchargement, installation ou exécution automatique de l'artefact annoncé.

## Fichiers d'état et de journal — privés dès leur création

- Un fichier d'état ou de journal est créé **vide et privé** par `LocalWritePermissionHardener.createPrivateFile` (ou
  `createPrivateFileIfAbsent`), puis rempli. Les droits sont contrôlés à l'ouverture : **jamais** créer, écrire puis durcir.
- Un répertoire absent est créé par `hardenDirectory`, **avant** l'ouverture du verrou ou de la base ; jamais de
  `Files.createDirectories` devant lui.
- Remplir par `FileChannel.open` sans `CREATE`, jamais par `Files.copy` : il recrée la cible avec les droits de la source.
- `StateFileCreationArchitectureTest` refuse les créations du JDK dans `com.morpheus.store.sqlite`,
  `com.morpheus.application.operability`, `com.morpheus.api.remote` et `com.morpheus.api.local`. `StandardOpenOption.CREATE`
  y est réservé aux classes qui ouvrent un verrou, vide, et une connexion SQLite aux classes nommées. Dans une classe
  nommée, elle ne dit pas quel fichier est ouvert, et elle ne voit pas ceux que SQLite crée lui-même.
- Le `-journal` d'une base est créé privé par `SqliteDatabaseSecurity.preparePrivateJournal`, une fois les premières pages
  écrites : SQLite supprime un journal trouvé à côté d'une base sans page.
- Le refus d'une copie porte un motif fixe (`PrivateFileRefusal`), jamais le message du durcisseur, qui peut nommer un chemin.
- La garantie et ses limites sont dans `SECURITY.md`, section « Files that hold the state ».

## Persistance SQLite

- Schéma supporté : `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION` — lire la constante, ne jamais recopier sa valeur ici (cf. `rules/meta.md`) ; `SqliteServerMaintenance` doit la consommer, jamais restituer un littéral
- Backup : fichier créé privé, puis `VACUUM INTO` + `PRAGMA integrity_check`
- Restore : exige une **`explicit confirmation`**, reste `EXPLICITLY_OFFLINE_ONLY`, prend le bail du serveur (`tryLock`) et
  met l'ancienne base et ses fichiers annexes en quarantaine par `ATOMIC_MOVE`
- `SqliteTransactionRunner` doit gérer `catch (Error failure)` + `rollbackSuppressing(connection, failure)`
- Ouvrir les connexions via `SqliteConnectionScope.open(databasePath, recorder)` — il n'y a pas d'ouverture sans recorder, et la portée y compte sa connexion et sa vérification de schéma (plus aucun compteur statique, ADR-0115) : depuis le 15/10/2026 une seule classe,
  `SqliteOperationRuntime`, construit les stores d'une opération et ouvre la portée avant eux, pour les trois transports — une connexion et une vérification de
  schéma par opération. Une portée ne s'imbrique pas : le refus est nommé (`SqliteConnectionScope.NESTED_REFUSAL`) et
  désigne un défaut de l'appelant, jamais un état de la base — un appelant qui traduit un échec d'ouverture doit le
  laisser passer

## Signature Authenticode Windows

- Le credential de signature Windows suit la règle de `NVD_API_KEY` et du mot de passe TLS : il arrive par une
  **variable d'environnement** ou une identité fédérée, **jamais** par un argument, une directive du compilateur Inno
  Setup ou un log. Le compilateur journalise en entier la commande de son outil de signature : elle ne contient qu'un
  chemin de script et `$f`.
- `distribution/windows/sign-windows-binary.ps1` est le **seul** appelant d'un outil de signature
  (`Set-AuthenticodeSignature`, `signtool`…) ; il ne prend qu'un chemin de fichier
  (`WindowsReleaseSigningContractTest`).
- L'identité de release n'est nommée que par `release.yml` (environnement protégé, tags de version) : aucun workflow
  qu'une pull request ou une planification peut lancer ne nomme son environnement, ses variables
  `MORPHEUS_WINDOWS_SIGNING_*` ni l'état `release`. Aucun bloc `run:` d'un workflow ne développe une expression
  `secrets.` : un secret se mappe sous `env:` de l'étape.
- La signature est **demandée** (`-SigningState none|test|release`), jamais déduite de la présence d'un credential ; un
  build qui doit signer et ne le peut pas échoue (`WINDOWS_SIGNING_FAILED`).
- `distribution/windows/authenticode-signing.properties` est la **seule** source de l'éditeur attendu, de la première
  version signée et de l'autorité d'horodatage. Aucun script de qualification ou de répétition ne porte un nom d'éditeur
  MORPHEUS. La qualification vérifie l'identité (sujet exact), pas seulement la validité.
- La répétition signe avec une identité auto-signée créée pour l'exécution et retirée de **tous** les magasins
  (`New-SelfSignedCertificate` en dépose aussi une copie parmi les autorités intermédiaires) ; elle n'ajoute jamais de
  certificat à un magasin racine (`GateReachabilityArchitectureTest`).

## Autorisations d'agent partagées

- Une règle `allow` de `.claude/settings.json` vaut pour tout contributeur : elle nomme un script exact du dépôt, sans `..`, et son
  seul joker est le dernier mot, juste après le nom de ce script (`AgentConfigurationTrustTest`).
- **Jamais** un programme ou un interpréteur suivi d'un joker (`git *`, `bash *`, `powershell -Command *`) : le test le refuse aussi.
- `./mvnw *` approuve tout but Maven, et un script autorisé exécute ce que contient l'arbre de travail : ces règles réduisent ce
  qui évite la confirmation, elles ne sont pas un bac à sable. Limites : `docs/developer/specifications/agent-configuration-trust.md`.

## Chaîne d'approvisionnement CI

- Toutes les actions GitHub sont **pinnées par SHA 40 caractères**, génération Node 24+
  (`actions/checkout` ≥ v6, `actions/setup-java` ≥ v5, `actions/upload-artifact` ≥ v6, `actions/cache/{restore,save}` ≥ v6)
- **Jamais** de tag mutable `uses: actions/<x>@v...`.
- CodeQL est versionné dans `.github/workflows/codeql.yml`; `init` et `analyze` sont pinnés par SHA et exécutent les requêtes `security-extended` Java.
- OWASP : `failBuildOnCVSS = 7.0`, `-DautoUpdate=false`, clé NVD via
  `-DnvdApiKeyEnvironmentVariable=NVD_API_KEY` — **jamais** `-DnvdApiKey=${NVD_API_KEY}` (fuite en ligne de commande).
- La clé `NVD_API_KEY` est réservée aux événements de confiance ; le chemin `pull_request` exécute l'update Dependency-Check **sans secret repository**.
- Ordre imposé dans `security.yml` : restore cache → remove stale lock (`odc.update.lock`) → update-only → scan agrégé.
