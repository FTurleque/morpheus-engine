# Commande /security-audit

Audit des invariants de sécurité. Chaque chaîne des sections 1 à 5 a sa ligne dans une table : son fichier, ce qui est
attendu, la chaîne. Un fichier est un nom, cherché parmi les `src/main/` des modules, ou un chemin depuis la racine du
dépôt ; `\|` y vaut `|`. `SecurityAuditCommandAnchorsTest` compare ces tables aux sources : une chaîne qui suit une
extraction emporte sa ligne dans le même changement. Une ligne fausse est donc un écart réel, à corriger dans le code si
la protection a disparu, dans la table si elle a changé de fichier. Une section de 1 à 5 sans table, ou un bloc de table sans
l'en-tête attendu, est refusé.

```bash
./mvnw test -pl morpheus-architecture-tests -am -Dtest=SecurityAuditCommandAnchorsTest -Dsurefire.failIfNoSpecifiedTests=false
```

Les sections 6 et 7, les commandes `grep` et les phrases hors table se vérifient à la main.

## 1. Désérialisation JSON
```bash
grep -rn "activateDefaultTyping(\|enableDefaultTyping(" --include="*.java" .
```
→ doit être **vide** sous `src/main/java/`.

| Fichier | Attente | Chaîne |
|---|---|---|
| `MorpheusHttpServer.java` | attendue | `MAX_REQUEST_BODY_BYTES = 65_536` |
| `MorpheusHttpRequestDecoder.java` | attendue | `JsonMapper.builder()` |
| `MorpheusHttpRequestDecoder.java` | attendue | `FAIL_ON_UNKNOWN_PROPERTIES` |
| `MorpheusHttpRequestDecoder.java` | attendue | `FAIL_ON_TRAILING_TOKENS` |

`MorpheusHttpRequestDecoder` est le seul site de `JsonMapper.builder()` de `morpheus-api`.

Vérifier l'existence de `morpheus-api/src/test/java/com/morpheus/api/JacksonSecurityRegressionTest.java`.

## 2. Frontière loopback (serveur local)

| Fichier | Attente | Chaîne |
|---|---|---|
| `MorpheusLocalHttpServerBootstrap.java` | attendue | `LoopbackHostPolicy.requireLoopbackAddress` |
| `ApiLaunchOptions.java` | attendue | `LoopbackHostPolicy.requireLoopback(` |
| `LoopbackHostPolicy.java` | attendue | `isLoopbackAddress` |
| `LoopbackHostPolicy.java` | attendue | `requires explicit remote mode` |

## 3. Serveur remote

`MorpheusRemoteHttpServer` est la façade ; la construction TLS, les en-têtes, la résolution d'une cible et le proxy sont
dans ses collaborateurs. Un interdit porte sur la façade et sur le collaborateur qui pourrait l'enfreindre.

| Fichier | Attente | Chaîne |
|---|---|---|
| `MorpheusRemoteHttpServer.java` | attendue | `HttpsServer` |
| `MorpheusRemoteHttpServerBootstrap.java` | attendue | `PKCS12` |
| `MorpheusRemoteHttpServerBootstrap.java` | attendue | `TLSv1.3` |
| `MorpheusRemoteHttpServerBootstrap.java` | attendue | `TLSv1.2` |
| `MorpheusRemoteHttpServer.java` | attendue | `MorpheusRemoteRole.ADMIN` |
| `MorpheusRemoteHttpServer.java` | attendue | `TOO_MANY_REQUESTS` |
| `MorpheusRemoteResponseWriter.java` | attendue | `X-Frame-Options` |
| `MorpheusRemoteResponseWriter.java` | attendue | `Content-Security-Policy` |
| `MorpheusRemoteProxyTargetResolver.java` | attendue | `PLUGIN_SHA256_REQUIRED` |
| `MorpheusRemoteHttpServer.java` | attendue | `route.upstreamDeadline()` |
| `MorpheusRemoteProxyTransport.java` | attendue | `String upstreamMethod = exchange.getRequestMethod();` |
| `MorpheusRemoteHttpServer.java` | interdite | `Access-Control-Allow-Origin` |
| `MorpheusRemoteResponseWriter.java` | interdite | `Access-Control-Allow-Origin` |
| `MorpheusRemoteProxyTransport.java` | interdite | `Access-Control-Allow-Origin` |
| `MorpheusRemoteHttpServer.java` | interdite | `request.header("Authorization"` |
| `MorpheusRemoteProxyTransport.java` | interdite | `request.header("Authorization"` |
| `MorpheusRemoteHttpServer.java` | interdite | `providerProbe ? "GET"` |
| `MorpheusRemoteProxyTransport.java` | interdite | `providerProbe ? "GET"` |

Identités distantes : `MorpheusRemoteIdentityFile` est la façade, chaque mécanisme a sa classe.

| Fichier | Attente | Chaîne |
|---|---|---|
| `RemoteIdentityCredentialService.java` | attendue | `MessageDigest.isEqual` |
| `RemoteIdentityCredentialService.java` | attendue | `SecureRandom` |
| `RemoteIdentityCredentialService.java` | attendue | `TOKEN_BYTES = 32` |
| `RemoteIdentityCredentialService.java` | attendue | `sha256` |
| `RemoteIdentityAudit.java` | attendue | `MAX_AUDIT_RECORDS = 512` |
| `RemoteIdentityFileStore.java` | attendue | `FileChannel` |
| `RemoteIdentityFileStore.java` | attendue | `FileLock` |
| `MorpheusRemoteIdentityFile.java` | interdite | `token + "\|"` |
| `RemoteIdentityCodec.java` | interdite | `token + "\|"` |
| `RemoteIdentityCredentialService.java` | interdite | `token + "\|"` |

Mot de passe TLS :

| Fichier | Attente | Chaîne |
|---|---|---|
| `RemoteApiLaunchOptions.java` | attendue | `MORPHEUS_SERVER_TLS_PASSWORD` |
| `RemoteApiLaunchOptions.java` | interdite | `--tls-password` |

## 4. Plugins providers (fail-closed)

| Fichier | Attente | Chaîne |
|---|---|---|
| `ProviderPluginService.java` | attendue | `provider plugin probe requires a trusted SHA-256 pin` |
| `ProviderPluginActivator.java` | attendue | `provider plugin activation requires a trusted SHA-256 pin` |
| `ProviderPluginActivator.java` | interdite | `orElse(candidate.jarPath())` |
| `ProviderPluginDiscovery.java` | attendue | `LinkOption.NOFOLLOW_LINKS` |
| `ProviderPluginDiscovery.java` | attendue | `Files.isSymbolicLink` |
| `MorpheusHttpServer.java` | attendue | `providerPluginProbeEnabled` |
| `MorpheusProviderPluginHttpRoutes.java` | attendue | `provider-plugin probe is remote-only` |
| `morpheus-cli/pom.xml` | interdite | `morpheus-provider-reference` |

- `ProviderPluginService` n'a qu'une méthode publique, `probe`, seule entrée publique vers du code de plugin ; elle refuse
  un pin absent (`ProviderPluginServicePinTest`)
- `ProviderPluginActivator` et `ProviderPluginActivation` ne sont pas publics ; `activate` prend le pin et refuse un pin
  absent (`ProviderPluginActivatorTest`) ; aucune surcharge `@Deprecated`
  (`ProviderPluginTrustBoundaryContractTest#theOnlyPublicEntryToPluginCodeIsThePinnedProbe`)
- Le classloader ne lit que la copie vérifiée, jamais le JAR d'origine
- Le probe reste `EXPLICITLY_NOT_EXPOSED` côté MCP dans le TSV

## 5. SQLite
Récupérer d'abord la valeur normative — ne jamais la citer de mémoire ni la recopier ici :

```bash
grep -n "SUPPORTED_SCHEMA_VERSION = " morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqliteSchemaManager.java
```

`SqliteSchemaManager.java` **déclare** la version supportée ; `SqliteServerMaintenance.java` doit
**consommer cette constante**, jamais un littéral. Reporter dans le rapport la valeur réellement détectée.

| Fichier | Attente | Chaîne |
|---|---|---|
| `SqliteSchemaManager.java` | attendue | `int SUPPORTED_SCHEMA_VERSION =` |
| `SqliteServerMaintenance.java` | attendue | `SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION` |
| `SqliteServerMaintenance.java` | attendue | `VACUUM INTO` |
| `SqliteServerMaintenance.java` | attendue | `PRAGMA integrity_check` |
| `SqliteServerMaintenance.java` | attendue | `tryLock` |
| `SqliteServerMaintenance.java` | attendue | `ATOMIC_MOVE` |
| `SqliteServerMaintenance.java` | attendue | `explicit confirmation` |
| `SqliteTransactionRunner.java` | attendue | `catch (Error failure)` |
| `SqliteTransactionRunner.java` | attendue | `rollbackSuppressing(connection, failure)` |

## 6. Chaîne CI
```bash
grep -n "uses: actions/" .github/workflows/ci.yml .github/workflows/security.yml
```
Toutes les actions doivent être pinnées par SHA 40 caractères (génération Node 24+).
Aucun tag mutable `@v...`.

`security.yml` : `failBuildOnCVSS 7.0` · `-DautoUpdate=false`
· `-DnvdApiKeyEnvironmentVariable=NVD_API_KEY` (jamais `-DnvdApiKey=${NVD_API_KEY}`)
Ordre imposé : restore cache → remove stale lock → update-only.

## 7. Scan CVE complet
```bash
./mvnw -Pd2-security -DautoUpdate=false org.owasp:dependency-check-maven:aggregate
```

## Rapport

```
═══════════════════════════════════════════
  AUDIT SÉCURITÉ — MORPHEUS ENGINE
═══════════════════════════════════════════

JSON            ✅ typing désactivé, limites strictes
LOOPBACK        ✅ local confiné
REMOTE TLS      ✅ TLS 1.2/1.3, tokens hashés, pas de CORS
PLUGINS         ✅ pin SHA-256 requis, probe remote-only
SQLITE          ✅ schéma <valeur lue dans SqliteSchemaManager>, backup vérifié, restore atomique
CI SUPPLY CHAIN ✅ actions pinnées par SHA
CVE             ✅ 0 ≥ 7.0
```

Le gabarit ci-dessus contient un emplacement, pas une valeur : substituer le numéro de schéma
réellement lu à l’étape 5. Ne jamais recopier un numéro depuis une exécution antérieure de cette
commande — il devient faux dès la migration suivante.

Pour chaque ❌ : fichier, chaîne manquante ou interdite, test d'architecture qui la tient : au moins
`SecurityAuditCommandAnchorsTest` pour une ligne de table.
