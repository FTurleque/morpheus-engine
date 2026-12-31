# Mode équipe / serveur distant — M26

M26 ajoute un mode serveur **optionnel** à MORPHEUS. Le fonctionnement local reste le comportement par défaut.

```text
LOCAL   HTTP loopback uniquement, aucune configuration remote requise
REMOTE  HTTPS obligatoire + Bearer auth + rôles READ/WRITE/ADMIN
```

Le mode remote ne transforme pas le serveur en cloud obligatoire et ne change pas la source de vérité des spécifications : providers, snapshots, portfolios et policies conservent leurs contrats existants.

## 1. Préparer un certificat TLS

MORPHEUS attend un keystore **PKCS12** contenant la clé privée et le certificat du serveur. En production d’équipe, utilisez un certificat émis pour le nom DNS réellement utilisé par vos clients.

Exemple de développement local avec le `keytool` d’un JDK :

```bash
keytool -genkeypair \
  -alias morpheus-server \
  -keyalg RSA -keysize 3072 \
  -storetype PKCS12 \
  -keystore morpheus-server.p12 \
  -validity 365 \
  -dname "CN=morpheus.example.internal" \
  -ext "SAN=DNS:morpheus.example.internal" \
  -storepass change-me
```

Ne stockez pas le mot de passe dans une commande MORPHEUS. Injectez-le au processus :

PowerShell :

```powershell
$env:MORPHEUS_SERVER_TLS_PASSWORD = '<secret>'
```

Linux :

```bash
export MORPHEUS_SERVER_TLS_PASSWORD='<secret>'
```

Le chemin du keystore peut être passé par `--tls-keystore` ou `MORPHEUS_SERVER_TLS_KEYSTORE`.

MORPHEUS ne recopie pas ce secret. La JVM le détient déjà sous forme de `String` dès qu'il vient de l'environnement — cela, MORPHEUS ne peut pas l'effacer. Ce qu'il contrôle, c'est de ne pas en fabriquer une seconde copie : les options de lancement analysées ne portent que le moyen de le retrouver, jamais la valeur. Le mot de passe n'existe sous forme de `char[]` que le temps d'ouvrir le keystore, puis chaque tampon est écrasé. Aucune surface de diagnostic (`toString()`, log, exception, JSON, métrique) ne peut donc le rendre.

**Ce n'est pas une promesse d'effacement.** Un secret présent dans l'environnement d'un processus reste lisible par tout ce qui peut inspecter ce processus. La mesure réduit le nombre et la durée de vie des copies, elle ne remplace pas un gestionnaire de secrets ni un compte OS dédié.

L'environnement est la **seule** source acceptée. Une propriété JVM (`-Dmorpheus.server.tls.password=…`) est refusée au démarrage, avec un message qui nomme `MORPHEUS_SERVER_TLS_PASSWORD` : c'est un argument de ligne de commande, et sous Linux `/proc/<pid>/cmdline` est lisible par tous les comptes de la machine, là où `/proc/<pid>/environ` ne l'est que par le propriétaire du processus. MORPHEUS n'intègre pas de coffre de secrets ; ce qu'il protège, ce qu'il ne protège pas, et les conditions qui rouvriraient la question sont décrits dans [ADR-0105](../architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md).

## 2. Créer et administrer les identités

Créer d’abord au moins un administrateur :

```bash
morpheus server identity create \
  --principal admin \
  --role ADMIN
```

Pour borner automatiquement la durée de vie d’un credential, ajoutez une échéance ISO-8601 :

```bash
morpheus server identity create \
  --principal ci-reader \
  --role READ \
  --expires-at 2030-01-01T00:00:00Z
```

`--expires-at` est optionnel. Sans cette option, le credential est non expirant. La valeur spéciale `never` permet de rendre explicitement permanent un credential lors d’une rotation.

La commande affiche un token Bearer **une seule fois**. Copiez-le immédiatement dans votre gestionnaire de secrets.

Le fichier par défaut est :

```text
<config-dir>/remote-auth.txt
```

Il ne contient jamais le token clair. Le format courant est :

```text
principal|role|sha256(token)[|expiresAt]
```

Exemples :

```text
admin|ADMIN|7c4a8d09ca3762af...
ci-reader|READ|0123456789abcdef...|2030-01-01T00:00:00Z
```

Les anciennes entrées à trois champs restent valides et sont volontairement interprétées comme **non expirantes**. Une entrée à quatre champs porte une échéance ISO-8601. Dès que cette échéance est atteinte, le token est refusé à l’authentification suivante.

Un token perdu ne peut pas être reconstruit depuis son hash. Utilisez la rotation du credential.

### Cycle de vie administratif

```bash
morpheus server identity list
morpheus server identity rotate --principal alice
morpheus server identity rotate --principal alice --expires-at 2030-01-01T00:00:00Z
morpheus server identity rotate --principal alice --expires-at never
morpheus server identity role --principal alice --role WRITE
morpheus server identity revoke --principal alice
```

Une rotation sans `--expires-at` conserve la politique d’expiration actuelle. Une rotation avec un instant remplace l’échéance ; `--expires-at never` supprime l’échéance. `identity list` expose l’échéance et l’état `expired`, mais jamais le token ni son hash.

`create`, `rotate`, `role` et `revoke` sont sérialisés par un verrou fichier inter-processus afin que deux commandes MORPHEUS concurrentes ne puissent pas écraser silencieusement leurs modifications.

À chaque requête, le serveur remote vérifie si le fichier d’identités a changé, et le relit si c’est le cas ; il le relit aussi au moins une fois par seconde tant qu’il reçoit des requêtes. Il n’est donc pas nécessaire de le redémarrer après une mutation :

```text
create   -> le nouveau credential est utilisable dès la requête suivante
rotate   -> l'ancien token devient invalide dès la requête suivante
role     -> le nouveau rôle est appliqué dès la requête suivante
revoke   -> le token révoqué est refusé dès la requête suivante
expiry   -> le token expiré est refusé dès la requête suivante
```

MORPHEUS refuse de révoquer ou rétrograder le dernier `ADMIN` actif.

### Sortir du format d'identité sans expiration

Le format historique à **trois champs** (`principal|role|sha256`) reste accepté et décrit un credential **sans échéance**. `identity list` l'expose : chaque entrée porte `nonExpiring`, et le rapport nomme une fois le total `nonExpiringIdentities` ainsi que la commande de sortie. Aucune conversion n'est jamais implicite : faire expirer d'autorité un credential qu'aucun opérateur n'a demandé à changer est précisément la façon dont un serveur remote s'enferme dehors.

La migration explicite ajoute une échéance **sans toucher au matériel de token** — aucun client existant ne cesse de fonctionner, il acquiert seulement une date limite :

```bash
# 1. Voir l'état réel
morpheus --json server identity list

# 2. Répéter la migration sans rien écrire
morpheus --json server identity migrate-legacy --expires-at 2027-01-01T00:00:00Z --dry-run

# 3. Appliquer, éventuellement identité par identité
morpheus --json server identity migrate-legacy --expires-at 2027-01-01T00:00:00Z --principal reader
morpheus --json server identity migrate-legacy --expires-at 2027-01-01T00:00:00Z
```

Propriétés garanties :

| Propriété | Comportement |
|---|---|
| Dry-run | `--dry-run` laisse le fichier **octet pour octet identique** et retourne le rapport exact |
| Tokens | `tokensRotated: false` — aucune rotation, aucun token ni hash rendu |
| Écriture | une seule écriture atomique sous verrou fichier inter-processus, comme toute autre mutation d'identité |
| Audit | un événement `EXPIRY_MIGRATED` sans secret par identité migrée |
| Idempotence | une seconde exécution ne trouve plus rien à faire |
| Anti-lockout | **refus complet** si la migration ne laisserait aucun `ADMIN` actif après l'échéance |

Le refus anti-lockout est la contrainte structurante : un fichier dont **toutes** les identités `ADMIN` expirent à la même date est un verrouillage programmé pour cette date, pas une erreur à cette date. La procédure est donc :

1. donner à un administrateur « break-glass » une échéance plus lointaine (`server identity rotate --principal admin --expires-at <date lointaine>`), ou le laisser volontairement sans échéance ;
2. migrer tout le reste ;
3. la liste `retainedNonExpiring` du rapport nomme précisément ce qui a été laissé en l'état.

**Le format à trois champs reste supporté.** Le retirer est une évolution explicitement incompatible, pas un patch : cette commande existe pour qu'un parc soit déjà migré le jour où cette décision sera prise.

Le fichier conserve également un audit **sans secret** des mutations. Cet historique est une fenêtre roulante bornée aux **512 événements les plus récents**. Cette compaction fait partie de l'écriture atomique du snapshot : la croissance de l'audit ne peut donc pas remplir indéfiniment le fichier de 256 KiB et empêcher une rotation ou une révocation urgente.

### Journal d'accès : qui a fait quoi

L'audit ci-dessus dit ce qui est arrivé aux identités. Deux autres fichiers disent ce qu'elles ont fait, créés à côté
du fichier d'identités au démarrage du serveur : `morpheus-remote-access-writes.jsonl` pour les requêtes qui modifient
quelque chose, `morpheus-remote-access.jsonl` pour tout le reste.

Chaque requête autorisée y laisse une ligne JSON : l'instant, l'identifiant de requête (celui que la réponse renvoie
dans l'en-tête `X-Request-Id`), le principal, le rôle qu'il détient, le rôle que la route exige, la méthode, la route
et le statut de la réponse.

```json
{"timestamp":"2026-10-13T09:12:44.512Z","level":"INFO","code":"REMOTE_ACCESS","attributes":{"method":"POST","phase":"completed","principal":"ci-writer","requestId":"0b6c…","roleHeld":"WRITE","roleRequired":"WRITE","route":"projects/{projectId}/sync","status":"200"}}
```

Ce qu'il faut savoir pour s'en servir :

- **Écritures et administration : deux lignes.** Une ligne `accepted` avant le traitement, une ligne `completed` avec
  le statut. Une requête dont on ne trouve que la première n'a pas reçu de réponse. Une lecture ne laisse que la
  ligne `completed`. Consulter une route d'administration avec `GET`, par exemple les métriques, compte comme une
  lecture : c'est par elle qu'on lit le nombre d'enregistrements perdus quand le journal ne s'écrit plus.
- **Un refus de rôle est consigné**, avec le statut 403 et le principal qui a essayé.
- **Un jeton invalide ne l'est pas.** Une requête sans jeton valide n'a pas de principal : elle est comptée dans
  `server/status`, pas journalisée.
- **Aucun secret, aucun identifiant.** La route est écrite sous sa forme générique (`projects/{projectId}/sync`) ; le
  journal ne contient ni jeton, ni empreinte de jeton, ni corps de requête.
- **Deux rétentions, bornées chacune.** 4 Mio par fichier, quatre anciens fichiers gardés (`.1` à `.4`), le plus vieux
  supprimé. Les deux lignes de chaque écriture ou administration autorisée, `accepted` puis `completed`, vont dans le
  fichier des écritures ; les lectures et les refus de rôle (403) vont dans l'autre. Un principal de rôle `READ` ne
  fait tourner que le fichier des lectures, quel que soit le nombre de ses requêtes : il ne peut pas faire disparaître
  l'enregistrement d'une écriture. Un principal autorisé à écrire peut faire tourner le fichier des écritures en
  écrivant, et chacune de ces écritures est attribuée à lui.
- **Collecter les deux fichiers en continu.** Aucune des deux rétentions ne garde une trace au-delà de sa borne : pour
  qu'une écriture reste attribuable plus longtemps, copiez les deux fichiers (par exemple avec un agent de collecte
  de journaux) avant que la rotation ne les chasse.
- **Sensible.** Il nomme des principaux et ce qu'ils ont fait ; le fichier n'est lisible que par le compte du serveur.

Si le fichier des écritures ne peut pas être écrit — disque plein, fichier rendu inaccessible — le serveur refuse les
écritures et l'administration avec `503 ACCESS_JOURNAL_UNAVAILABLE` plutôt que de laisser passer une mutation sans
trace. Les lectures restent servies ; celles que le fichier des lectures ne peut pas enregistrer sont comptées dans
`remote.access.journal.lost`. Un serveur dont l'un des deux fichiers ne peut pas être créé ne démarre pas.

**Limite connue de 1.2.4 et 1.2.5.** Quand le disque qui porte le journal est lent, le serveur distant peut cesser de
répondre à toutes les requêtes jusqu'à ce que l'écriture aboutisse. Placer le fichier
d'identités, et donc le journal, sur un disque local rapide réduit le risque. 1.2.6 corrige ce défaut.

Pour retrouver ce qu'un client a fait, lui demander l'`X-Request-Id` de sa réponse et le chercher dans le journal.
La ligne `completed` est écrite juste après l'envoi de la réponse : elle peut apparaître un instant après que le
client a reçu la sienne.

### Rôles et autorisation distante

| Rôle | Autorisations |
|---|---|
| `READ` | endpoints explicitement déclarés read-only, Query DSL, exports, policy evaluate/dry-run, transition-check |
| `WRITE` | READ + mutations métier/configuration explicitement déclarées + analyse d’un changement en cours |
| `ADMIN` | WRITE + métriques remote + création de backups serveur + probe de plugin externe |

`READ != WRITE != ADMIN`. Un `principal` fourni dans un JSON n’est jamais une authentification.

La façade distante applique une **table exhaustive `(méthode HTTP, route) -> rôle minimum`**. Il n’existe plus de règle implicite du type « tout GET vaut READ » ou « tout POST vaut WRITE » :

```text
route inconnue                 -> 404 NOT_FOUND
route connue, méthode inconnue -> 405 METHOD_NOT_ALLOWED
route + méthode connues        -> rôle minimum déclaré explicitement
```

**L’analyse d’un changement demande `WRITE` sans rien écrire.** `GET /api/v1/projects/{projectId}/changes/{changeId}/analysis` fait lire au serveur les fichiers non publiés du workspace, ce qui coûte bien plus qu’une lecture de la base. Elle compte donc dans la capacité privilégiée, a l’échéance de 300 secondes et laisse les traces d’une écriture dans le journal d’accès. Un principal `READ` garde toutes les lectures du snapshot publié.

Ainsi, l’ajout futur d’un endpoint GET ne l’expose jamais automatiquement à un principal READ. Toute nouvelle route distante doit être ajoutée explicitement à la politique d’autorisation et couverte par les tests.

## 3. Démarrer le serveur remote

```bash
morpheus api --remote \
  --host 0.0.0.0 \
  --port 8765 \
  --tls-keystore /secure/morpheus-server.p12 \
  --workspace-root /srv/morpheus/workspaces
```

Options utiles :

```text
--auth-file PATH         fichier d'identités, défaut <config-dir>/remote-auth.txt
--max-concurrent N       1..512, défaut 64
--workspace-root PATH    racine workspace autorisée, option répétable
--provider-plugin-dir    répertoire de plugins externe configuré côté serveur
```

Variables :

```text
MORPHEUS_SERVER_TLS_PASSWORD       obligatoire (jamais un argument de ligne de commande, ni une propriété -D)
MORPHEUS_SERVER_TLS_KEYSTORE       alternative à --tls-keystore
MORPHEUS_SERVER_AUTH_FILE          alternative à --auth-file
MORPHEUS_SERVER_MAX_CONCURRENT     limite de concurrence
MORPHEUS_SERVER_WORKSPACE_ROOTS    racines séparées par le séparateur de chemins OS
MORPHEUS_SERVER_PROVIDER_PLUGIN_DIR alternative à --provider-plugin-dir
```

Le répertoire de plugins est celui où le serveur cherche du code tiers à exécuter une fois son empreinte SHA-256
vérifiée : il fait partie de la surface à contrôler lors d'un durcissement. Il est résolu dans cet ordre, la première
source renseignée l'emporte :

```text
1. --provider-plugin-dir
2. MORPHEUS_SERVER_PROVIDER_PLUGIN_DIR
3. propriété JVM morpheus.server.providerPluginDirectory
4. <config-dir>/provider-plugins
```

La propriété protégée équivalente est `morpheus.server.workspaceRoots`. Les racines sont configurées uniquement au démarrage du serveur. Elles doivent exister, être des répertoires réels et ne pas être des liens symboliques. Le mode remote refuse de démarrer sans racine valide, keystore, mot de passe TLS ou identité ADMIN.

Un rôle `WRITE` peut enregistrer, synchroniser ou analyser uniquement la racine exacte ou un descendant réel de cette allowlist. MORPHEUS refuse les traversals, sorties de racine et chemins utilisant un symlink/junction. La même politique est réappliquée aux workspaces déjà persistés avant chaque synchronisation et chaque analyse d’un changement. Les erreurs remote ne renvoient pas les chemins serveur refusés.

Aucun rôle ne synchronise à distance un projet composé de plusieurs providers : `409 STATE_CONFLICT`. L’exploitant lance `morpheus composition sync --project <projectId>` sur la machine du serveur, avec la base du serveur ([CLI.md, § 7](CLI.md#7-composition-multi-provider)).

Le scan de synchronisation est borné **avant** fingerprint SHA-256. Les valeurs par défaut sont :

```text
profondeur             128 segments
répertoires traversés  50 000
fichiers                50 000
taille individuelle    64 MiB
volume agrégé           2 GiB
```

Un workspace qui dépasse l’un de ces budgets produit un scan incomplet et ne devient pas une nouvelle baseline. Ces plafonds protègent aussi le cas pathologique d’une arborescence contenant énormément de répertoires vides.

À l’inverse, le mode local :

```bash
morpheus api
```

reste disponible sans configuration remote mais **refuse tout bind non-loopback**. Pour exposer MORPHEUS sur le réseau, `api --remote` est obligatoire.

## 4. Appeler l’API

```bash
curl \
  -H "Authorization: Bearer $MORPHEUS_TOKEN" \
  https://morpheus.example.internal:8765/api/v1/health
```

Status remote :

```bash
curl \
  -H "Authorization: Bearer $MORPHEUS_TOKEN" \
  https://morpheus.example.internal:8765/api/v1/server/status
```

La réponse contient uniquement des informations process-local : uptime, requêtes actives/totales, échecs d’authentification/autorisation et throttling. Elle n’expose ni token, ni hash de token, ni mot de passe TLS.

`server/status` est servi **hors du budget de requêtes qu'il décrit**, sur une voie bornée qui lui est propre. C'est délibéré : la question « pourquoi le serveur est-il à son plafond ? » doit rester posable quand il y est. Le champ `activeRequests` compte donc le travail en vol, jamais l'appel de status lui-même.

Trois champs servent au diagnostic d'une mutation bloquée :

| Champ | Lecture |
|---|---|
| `activePrivilegedRequests` / `maxConcurrentPrivilegedRequests` | occupation de la voie WRITE/ADMIN |
| `oldestActivePrivilegedRequestMillis` | âge de l'opération privilégiée la plus ancienne encore en cours |
| `throttledPrivilegedRequests` | refus imputables à la pression WRITE/ADMIN (sous-ensemble de `throttledRequests`) |

Un `activePrivilegedRequests` saturé avec un `oldestActivePrivilegedRequestMillis` de quelques secondes est de la charge. Le même compteur saturé avec un âge qui approche cinq minutes est une mutation que le traitement interne ne termine pas : la façade l'abandonnera à son échéance (voir ci-dessous), mais l'opération interne peut continuer, et c'est le signal d'intervention.

Lorsque le budget de concurrence est atteint, MORPHEUS répond explicitement :

```text
HTTP 429 TOO_MANY_REQUESTS
HTTP 429 PRIVILEGED_CONCURRENCY_LIMIT
```

Aucune file non bornée n’est créée. Toute requête relayée au traitement interne a une échéance amont, fixée par le rôle que la route exige :

| Rôle de la route | Échéance amont | Réponse à l'échéance |
|---|---|---|
| READ | 60 secondes | `504 UPSTREAM_TIMEOUT` |
| WRITE et ADMIN | 300 secondes | `504 UPSTREAM_WRITE_TIMEOUT`, ou `504 RESPONSE_BUDGET_WRITE_TIMEOUT` si le traitement interne a répondu mais qu'aucun créneau de réponse ne s'est libéré à temps |

Les 300 secondes des écritures se lisent contre la seule durée que MORPHEUS fixe pour le travail le plus long qu'une écriture peut déclencher : le budget figé d'une publication complète sur sa grande fixture de performance, 60 secondes au 95e centile. L'échéance des écritures lui en laisse cinq fois.

**Une écriture expirée a un résultat inconnu, pas un échec.** Le traitement interne ne sait pas annuler une opération commencée : à l'échéance, la façade abandonne l'attente, mais l'opération peut encore aboutir, voire avoir déjà abouti. C'est pourquoi `UPSTREAM_WRITE_TIMEOUT` est distinct de `UPSTREAM_TIMEOUT` : une lecture expirée se rejoue sans risque, une écriture expirée se **relit avant d'être rejouée**. Le message de la réponse le dit. L'analyse d'un changement est l'exception : elle reçoit la même réponse et le même message, mais n'écrit rien et se rejoue sans risque.

**Une écriture répondue sans créneau de réponse a aussi un résultat inconnu.** Le serveur distant ne garde en mémoire qu'un nombre borné de réponses à la fois. Une lecture qui n'en trouve pas est refusée avant tout travail (`429 RESPONSE_BUDGET_EXHAUSTED`) ; une écriture, elle, attend son créneau une fois que le traitement interne a répondu, dans la même échéance de 300 secondes, comptée depuis son envoi. Si aucun créneau ne se libère à temps, elle reçoit `504 RESPONSE_BUDGET_WRITE_TIMEOUT` : l'opération a pu aboutir, la réponse interne n'est pas relayée, et la règle est la même que pour `UPSTREAM_WRITE_TIMEOUT` — **relire l'état avant de rejouer**. Un client ou un répartiteur placé devant le serveur se règle donc sur cette borne : la réponse à une écriture commence au plus tard 300 secondes après son envoi au traitement interne et se termine au plus tard 420 secondes après cet envoi, l'échéance des écritures puis la durée totale d'écriture d'une réponse (120 secondes, voir plus bas).

**Le slot privilégié est rendu quand la façade abandonne.** La requête expirée libère son slot de requête et son slot privilégié, alors que l'opération interne peut tourner encore et tenir la base. Le plafond privilégié borne donc les requêtes que la façade attend, pas le travail en cours ; c'est le contrôle d'admission du serveur interne qui borne ce travail. Une mutation lancée derrière une mutation expirée mais encore active se trouve en concurrence avec elle sur la base, exactement comme deux mutations simultanées.

La capacité privilégiée est plafonnée au quart du budget de requêtes (`maxConcurrentPrivilegedRequests`, 16 par défaut). Au-delà, une mutation ou une analyse de plus est refusée en `429`, sans être mise en file, et la façade garde des places pour les lectures. Ce plafond ne leur réserve rien dans le traitement interne, qui a huit exécutants de base de données pour toutes les requêtes : une lecture est servie tant que l'un d'eux est libre. Huit synchronisations ou analyses en cours les prennent tous ; une lecture attend alors au plus dix secondes, puis reçoit `429 LOCAL_SERVER_BUSY` avec `Retry-After`.

Le probe de plugin externe est une route ADMIN : il a l'échéance des écritures. Son processus de sondage est par ailleurs borné à 45 secondes et terminé par MORPHEUS au-delà ; l'échéance de la façade n'est atteinte que si ce mécanisme lui-même ne répond pas. Un administrateur doit alors considérer le plugin comme défectueux et intervenir sur le processus si nécessaire.

Un client doit traiter toute rupture réseau pendant une mutation comme un résultat à réconcilier avant retry.

### Profil de charge et critères de remplacement de `jdk.httpserver`

MORPHEUS utilise le serveur HTTP du JDK (ADR-0065). C'est un choix assumé, pas un provisoire : il n'a aucune dépendance, aucun cycle de vie à gérer et aucune surface de configuration à sécuriser. Le remplacer par Jetty/Netty/Undertow doit donc être une **décision prise sur mesure**, jamais sur intuition.

Ce que le serveur **garantit** sous charge n'est délibérément pas une latence : un chiffre absolu dépend de la machine qui héberge le serveur, pas de MORPHEUS. Les garanties portent sur les propriétés qui tiennent à n'importe quelle vitesse, et qu'un exploitant constate depuis un client et sur `GET /api/v1/server/status` :

- toute requête reçoit une réponse, dans les délais d'écriture décrits [plus bas](#clients-lents-et-clients-qui-cessent-de-lire) : un client qui cesse de la lire voit sa connexion fermée ;
- un plafond de requêtes ou d'écritures atteint s'exprime en `429` explicite, jamais en `500` ni en requête perdue. Seule une écriture déjà exécutée qui ne trouve aucun créneau de réponse à temps reçoit `504 RESPONSE_BUDGET_WRITE_TIMEOUT` (voir plus haut) ;
- les autres `5xx` disent notamment une échéance dépassée (`504`), un journal d'accès ou un fichier d'identités inutilisable, un traitement interne interrompu ou une base qui n'est pas prête (`503`), une réponse interne trop grande ou sans longueur annoncée (`502`), une erreur imprévue (`500`) ;
- `server/status` reste répondable pendant toute une charge mixte lecture + mutation ;
- un corps surdimensionné (`413`) ne laisse **aucun** slot derrière lui : `activeRequests` revient à sa valeur d'avant ;
- arrêter le serveur libère réellement son port d'écoute.

Les latences (`p50`, `p95`, `max`) ne font l'objet d'aucun engagement : elles se mesurent sur le déploiement, depuis ses clients, et alimentent la décision suivante.

**Critères objectifs de remplacement.** Tant qu'aucun de ces seuils n'est franchi sur une charge représentative mesurée sur le déploiement, la solution simple est conservée :

| Critère | Seuil déclencheur |
|---|---|
| Latence | `p95` d'une lecture servie > 500 ms alors que `activeRequests` < `maxConcurrentRequests` (la latence ne vient donc pas du plafond) |
| Refus | taux de `429` durablement > 20 % sur une charge que l'exploitation considère nominale, `maxConcurrentRequests` déjà porté à 512 |
| Connexions | besoin avéré de plus de 512 requêtes réellement concurrentes |
| Mémoire | pression mémoire imputée aux réponses tamponnées alors que `maxProxyInFlightBytes` est déjà la contrainte active |
| Contention | `sqlite.contention.busy_or_locked` reste nul pendant que la latence HTTP monte — le goulot est alors le transport, pas la persistance |

Le dernier critère est le plus important : il distingue « le serveur HTTP est trop lent » de « la base est le goulot ». Remplacer `jdk.httpserver` alors que la contention est en réalité SQLite ne changerait rien et ajouterait une dépendance. Le franchissement d'un seuil appelle un ADR dédié, pas un changement direct.

Le comportement de refus s'observe de la même façon : la façade préfère refuser vite plutôt que mettre en file. Face à 240 lectures concurrentes sur un serveur lancé avec `--max-concurrent 8`, l'essentiel des requêtes reçoit un `429` en quelques millisecondes. Un client remote doit donc implémenter un retry avec backoff ; c'est un choix de conception, pas une limite du serveur HTTP.

### Clients lents et clients qui cessent de lire

Tous les budgets de la façade — permits de concurrence, budget mémoire des réponses proxifiées, deadline de
lecture du corps — sont pris **avant** l'écriture de la réponse et rendus **après** elle. Un client qui négocie
TLS, s'authentifie, envoie une requête valide puis **cesse simplement de lire** n'a donc rien de malformé à
envoyer : l'écriture bloque sur une socket pleine et tout ce qui est derrière reste pris aussi longtemps que le
client reste connecté. Borner la taille d'une réponse n'y change rien — le coût est du temps, pas de la mémoire.

La réponse porte donc deux budgets, appliqués dans `TimedBoundedResponseWriter` :

| Budget | Valeur | Ce qu'il borne |
|---|---|---|
| Stall | 15 s | temps **sans progression** ; réarmé à chaque bloc réellement écrit vers le client |
| Total | 120 s | durée complète d'une réponse, quelle que soit la progression |

Un client lent mais qui continue de consommer est donc servi intégralement ; un client qui s'arrête, ou qui
n'accepte qu'un bloc par fenêtre indéfiniment, voit sa connexion récupérée.

**Comment la deadline est appliquée.** `jdk.httpserver` n'expose aucun timeout d'écriture, et sa seule deadline
de réponse est la propriété système non documentée `sun.net.httpserver.maxRspTime` — MORPHEUS ne s'y appuie
pas. En revanche il écrit à travers un `SocketChannel` bloquant, et cela est spécifié : interrompre le thread
bloqué sur un canal `InterruptibleChannel` **ferme le canal** et lève `ClosedByInterruptException`. La deadline
interrompt donc le thread écrivain, et la garantie est le contrat documenté de `java.nio.channels`.

**Limite résiduelle assumée.** La réponse est *avortée*, pas terminée proprement : le client voit un corps
tronqué sur une connexion fermée, et aucune enveloppe d'erreur ne peut lui parvenir puisque la connexion qui la
transporterait est précisément la ressource récupérée. L'événement est compté dans
`GET /api/v1/server/status` sous `responseWriteTimeouts`, distinct de `requestTimeouts` : le premier est un
client qui a cessé de **recevoir**, le second un client qui a cessé d'**envoyer**, et seul le premier retient un
slot tant que le client reste connecté.

Ces règles valent pour les trois façons dont un client TLS peut cesser de coopérer : lire les seuls en-têtes
puis s'arrêter, lire lentement avec des pauses, et disparaître brutalement en cours de réponse.

### Connexions qui s'arrêtent avant leur requête

Les budgets ci-dessus commencent une fois les en-têtes de la requête lus. Un client qui s'arrête au milieu de sa
poignée TLS, ou au milieu de ses en-têtes, n'est pas encore une requête : il occupe un descripteur, un moteur SSL et un
fil d'exécution. `morpheus api --remote` borne cette phase au démarrage, sans option à passer :

| Borne | Valeur | Effet |
|---|---|---|
| Durée avant la fin des en-têtes | 20 secondes | une connexion qui n'a pas fini sa poignée TLS ou ses en-têtes dans ce délai est fermée |
| Connexions ouvertes | quatre fois `--max-concurrent` | une connexion au-delà n'est pas tenue ouverte |

Le serveur refuse de démarrer, avec un message qui nomme la propriété, si une de ces bornes est absente ou desserrée
par une option `-D` ; une valeur plus stricte donnée avec `-D` est conservée. Les propriétés sont celles de
`jdk.httpserver` : `jdk.httpserver.maxConnections`, `sun.net.httpserver.maxReqTime`, `sun.net.httpserver.idleInterval`
et `sun.net.httpserver.clockTick`.

**Limite résiduelle.** Les bornes valent pour le processus entier, pas par adresse : un client peut garder la limite de
connexions occupée pendant la durée de la borne de temps, et les nouvelles connexions sont alors refusées. Si le serveur
est exposé au-delà d'un réseau que vous maîtrisez, placez devant lui un terminateur TLS ou un reverse proxy qui limite
les connexions par adresse et applique ses propres délais de poignée TLS et d'en-têtes.

### Détecter la contention SQLite

SQLite sérialise les écrivains. Une base contendue est d'abord une base **plus lente**, puis, une fois le busy timeout épuisé, une base qui **refuse** explicitement. Entre les deux il n'y avait aucun signal ; `GET /api/v1/metrics` (ADMIN en remote) en expose désormais quatre :

| Compteur | Lecture |
|---|---|
| `sqlite.transaction.started` / `sqlite.transaction.committed` | volume de transactions explicites |
| `sqlite.transaction.rolled_back` | transactions annulées, toutes causes confondues |
| `sqlite.contention.busy_or_locked` | transactions perdues sur `SQLITE_BUSY`/`SQLITE_LOCKED` |
| `sqlite.contention.connection_open` | ouvertures de connexion physique perdues sur la même cause |

Trois compteurs disent la pression que les opérations mettent sur la base, une opération ouvrant une seule connexion physique et une seule vérification de schéma :

| Compteur | Lecture |
|---|---|
| `sqlite.scope.connection.opened` / `sqlite.scope.connection.closed` | connexions physiques ouvertes et libérées par les opérations ; un écart qui grandit est une connexion retenue |
| `sqlite.scope.schema.checked` | vérifications de schéma, une par opération |

La durée est également agrégée sous `sqlite.transaction.duration` (`count`, `totalNanos`, `maxNanos`). C'est ce `maxNanos` qui bouge en premier : il monte bien avant que `sqlite.contention.busy_or_locked` ne commence à s'incrémenter.

**Portée exacte du compteur** : sont comptées les transactions explicites — c'est-à-dire toute mutation multi-instructions de MORPHEUS, celles qui tiennent réellement un verrou d'écriture — et les ouvertures de connexion physique. Une écriture mono-instruction en autocommit n'est pas comptée : l'observer imposerait de proxifier chaque `Statement` JDBC à travers le garde de lease, et ce garde est ce qui libère le lease de la base. Un compteur ne justifie pas d'y toucher.

Ces compteurs sont process-local : aucun exporter, aucun transport réseau. Ils ne pilotent rien — aucun retry, aucun refus n'en dépend.

### Probe de plugin externe en remote

La discovery reste read-only et **metadata-only**. Elle refuse un répertoire de plugins symbolique ainsi que les candidats JAR symboliques ; une discovery ne peut donc pas suivre un lien `*.jar` vers un fichier externe au répertoire configuré.

Le **probe qui charge du code JAR est ADMIN et exige un pin SHA-256** :

```bash
curl -X POST \
  -H "Authorization: Bearer $MORPHEUS_ADMIN_TOKEN" \
  "https://morpheus.example.internal:8765/api/v1/provider-plugins/probe?pluginId=my-plugin&workspace=/srv/morpheus/workspaces/project&sha256=<64-hex>"
```

Le client ne choisit pas le répertoire de plugins : le serveur le tire uniquement de sa propre configuration de lancement — `--provider-plugin-dir`, à défaut `MORPHEUS_SERVER_PROVIDER_PLUGIN_DIR`, puis la propriété JVM `morpheus.server.providerPluginDirectory`, puis `<config-dir>/provider-plugins` — jamais d'une requête. Le JAR épinglé est copié dans un staging privé, le digest est vérifié sur cette copie puis seule cette copie est chargée ; le chemin mutable d’origine n’est jamais utilisé après la vérification d’intégrité.

## 5. Backups

### CLI locale

```bash
morpheus server backup create
morpheus server backup verify --file /path/to/backup.db
```

Par défaut, les backups sont écrits dans le `backupsDirectory` du layout MORPHEUS.

Chaque backup :

- est privé dès sa création : seul le compte qui exécute MORPHEUS peut l'ouvrir ;
- est rempli par SQLite `VACUUM INTO` ;
- reçoit un SHA-256 ;
- passe `PRAGMA integrity_check` ;
- contient un ledger `schema_migrations` reconnu ;
- est rejeté si sa version de schéma est plus récente que celle supportée par le runtime.

L'ouverture normale de la base applique la même règle : une base créée par un runtime plus récent est refusée avant l'exécution des migrations connues, afin d'empêcher un downgrade implicite.

### HTTP remote

Un ADMIN peut créer un backup :

```bash
curl -X POST \
  -H "Authorization: Bearer $MORPHEUS_ADMIN_TOKEN" \
  https://morpheus.example.internal:8765/api/v1/server/backups
```

`WRITE` et `READ` reçoivent `403`.

## 6. Restauration — offline uniquement

Il n’existe volontairement **aucun endpoint HTTP/MCP de restore**.

1. arrêtez le serveur remote ;
2. vérifiez le backup ;
3. exécutez la restauration avec confirmation explicite :

```bash
morpheus server backup verify --file /path/to/backup.db
morpheus server restore --file /path/to/backup.db --confirm
```

Si un serveur M26 détient encore le lease de la base, la restauration échoue.

Une base future n’est jamais downgradée. Une base historique compatible peut être restaurée ; le mécanisme normal de migration MORPHEUS s’appliquera lors de l’ouverture suivante.

Une sauvegarde créée par MORPHEUS sous Windows se restaure sous Linux, et inversement. En revanche, une sauvegarde dont l’historique de migrations n’est pas celui que cette version connaît est refusée **avant** que la base en place ne soit touchée, avec le message `backup migration history is not accepted by this runtime for version N` : la base actuelle reste intacte et utilisable.

## 7. Cohérence des synchronisations

La publication d'un snapshot et la persistance de la baseline d'inventaire restent deux mutations distinctes, mais l'orchestration ne transforme plus un résultat déjà commité en faux échec :

1. après une exception de persistance, MORPHEUS relit l'état et accepte un commit déjà visible ;
2. si le commit n'est pas visible, un **unique retry idempotent** de la baseline est tenté ;
3. si une publication a pu réussir mais que la baseline reste impossible à persister, l'état est marqué `BASELINE_INCONSISTENT` plutôt que `EXECUTION_FAILED` ;
4. le prochain plan force alors un full rebuild conservateur ;
5. `SCAN_INCOMPLETE` reste une cause spécifique et n'est pas écrasée par `EXECUTION_FAILED`.

Cette stratégie est une réconciliation bornée et explicite ; elle ne prétend pas transformer deux transactions physiques en une transaction distribuée atomique.

## 8. Permissions locales sensibles

Les fichiers d'authentification, bases, sidecars, locks et staging contrôlés par MORPHEUS sont durcis en permissions propriétaire lorsque le filesystem expose POSIX ou ACL. Sur POSIX, un répertoire sensible préexistant qui est modifiable par le groupe ou les autres utilisateurs est refusé au lieu d'être utilisé silencieusement.

### Fichier d'identités et keystore : aucun autre compte ne doit pouvoir les écrire

Le fichier d'identités et le keystore TLS ne sont lus que si aucun autre compte de la machine ne peut les écrire :
fichier ordinaire, propriétaire le compte qui exécute MORPHEUS (ou un administrateur de confiance), aucun droit
d'écriture pour le groupe ni pour les autres sous Linux et macOS, aucune entrée d'ACL qui accorde l'écriture à un autre
compte sous Windows. Le serveur ne corrige jamais ces droits en lisant : un autre compte aurait pu y écrire une ligne
avant la correction, et la correction l'aurait acceptée.

- Au démarrage, un fichier qui ne répond pas à ces conditions est refusé par un message qui nomme le fichier
  (`remote auth file` ou `remote TLS keystore`) sans le lire.
- Pendant que le serveur tourne, le fichier d'identités est revérifié à chaque rechargement : s'il devient inscriptible
  par un autre compte, plus aucune identité n'est authentifiée tant que ses droits ne sont pas rétablis.
- Remède : rétablir `rw-------` (`chmod 600`) ou une ACL réservée au propriétaire, ou réécrire le fichier d'identités par
  `server identity rotate`.

Un déploiement qui provisionne ces fichiers avec un groupe inscriptible (par exemple un répertoire à bit `setgid` et
un `umask` de groupe) ne démarre plus tant qu'il n'a pas retiré ce droit.

## 9. Headers et CORS

Le frontal remote ajoute notamment :

```text
Cache-Control: no-store
X-Content-Type-Options: nosniff
X-Frame-Options: DENY
Referrer-Policy: no-referrer
Content-Security-Policy: default-src 'none'; frame-ancestors 'none'
Strict-Transport-Security: max-age=31536000
X-Request-Id: <uuid>
```

`Strict-Transport-Security` demande au navigateur de n'utiliser que HTTPS pour ce nom d'hôte pendant un an. Il vaut
pour le nom sous lequel le serveur est exposé, pas pour ses sous-domaines. Conséquence à connaître : un navigateur qui
a reçu cette réponse refusera, pendant cette durée, un service en HTTP simple publié plus tard sous le même nom.

Le serveur local, lui, n'écoute que sur loopback en HTTP simple : ses réponses portent les cinq premiers en-têtes et
pas celui-ci.

M26 n’active **aucun CORS implicite**.

## 10. Frontière de confiance et limites M26

Les plugins provider approuvés et les pairs MCP configurés bénéficient de contrôles d’intégrité, de limites de ressources, d’un environnement hérité réduit et d’un nettoyage de processus. Ces mécanismes constituent une isolation de cycle de vie et de secrets ambiants, **pas un sandbox de sécurité OS**.

Un plugin ou pair MCP explicitement approuvé s’exécute avec les droits fichier/réseau du compte système MORPHEUS. Pour exécuter du code tiers réellement non fiable, utilisez une isolation système supplémentaire : compte dédié à privilèges minimaux, conteneur ou mécanisme de sandbox adapté à la plateforme.

M26 fournit un serveur d’équipe auto-hébergeable de référence ; il ne prétend pas fournir :

- un SaaS MORPHEUS opéré ;
- OIDC/SAML/LDAP natif ;
- KMS/HSM ;
- réplication multi-nœuds ;
- haute disponibilité automatique ;
- scheduler distribué ;
- restauration à chaud ;
- exposition MCP réseau.

Le mode MCP reste STDIO local. Les futures intégrations d’identité ou de secrets devront rester derrière des frontières explicites et ne pourront pas affaiblir le mode local-first.
