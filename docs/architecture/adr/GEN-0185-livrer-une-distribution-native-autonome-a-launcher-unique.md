---
id: GEN-0185
title: "Livrer une distribution native autonome, à launcher unique, séparée des données"
domain: general
rules: true
files: ["distribution/windows/MORPHEUS.iss", "distribution/build-portable.ps1", "distribution/build-portable.sh", "**/*compose*.yaml", "**/*compose*.yml", "**/Dockerfile*", ".github/workflows/*.yml", "distribution/**", "distribution/**/*"]
---

# Livrer une distribution native autonome, à launcher unique, séparée des données

## Context

MORPHEUS est local-first, Windows d'abord et Linux ensuite, autonome de MINOS, NEXUS et JARVIS. Un utilisateur doit
lancer `morpheus <commande>` sans Docker Desktop, sans JDK à installer et sans service externe. Il se sert du produit
par trois transports (CLI, MCP en STDIO, API HTTP) qui doivent lire les mêmes données. Une mise à jour ou une
désinstallation ne doit jamais effacer ces données.

### Critères de décision

1. L'usage local ne demande rien d'autre que MORPHEUS. Ce critère prime.
2. Les données survivent au programme.
3. Il n'y a qu'une chaîne de packaging à qualifier.

### Alternatives

- **Conteneurs en mode secondaire** (serveur partagé, CI/CD, composition des moteurs) — MCP passe par STDIO, l'API et le
  mode serveur d'équipe par la distribution native, et chaque moteur s'installe indépendamment. Étudiée à l'époque
  (ADR-0134).
- **Paquets Linux `deb` ou `rpm`** — des prérequis propres à chaque distribution, sans changer le moteur. Étudiée à
  l'époque (ADR-0134).
- **Un second exécutable ou runtime pour MCP ou l'API** — complique l'installation et fait diverger la localisation des
  données. Étudiée à l'époque (ADR-0127).

### Emplacements par défaut

| Système | Programme | Données persistantes |
|---|---|---|
| Windows | `%LOCALAPPDATA%\Programs\MORPHEUS` | `%LOCALAPPDATA%\MORPHEUS\{data,config,logs,backups}` |
| Linux | archive portable | `morpheus` sous `$XDG_DATA_HOME` (data), `$XDG_CONFIG_HOME` (config), `$XDG_STATE_HOME` (`logs`, `backups`) ; replis `~/.local/share`, `~/.config`, `~/.local/state` |

Les options `--data-dir`, `--config-dir`, `--db` et les variables `MORPHEUS_DATA_DIR`, `MORPHEUS_CONFIG_DIR`,
`MORPHEUS_DB`, `MORPHEUS_LOGS_DIR`, `MORPHEUS_BACKUPS_DIR` priment sur ces défauts (ADR-0186).

### Chaîne de packaging

1. `morpheus-cli`, qui dépend de `morpheus-mcp` et de `morpheus-api`, produit `morpheus-cli-<version>-all.jar` (Maven
   Shade, classifier `all`), de classe principale `com.morpheus.cli.MorpheusMain`. `ServicesResourceTransformer`
   fusionne les `META-INF/services`, ce qui préserve la découverte JDBC de SQLite.
2. Le build portable exige dans ce JAR les classes de `$requiredEntries` (`distribution/build-portable.ps1`, équivalent
   dans `build-portable.sh`), dont `com/morpheus/mcp/server/MorpheusMcpServer.class`,
   `io/modelcontextprotocol/server/McpServer.class` et `com/morpheus/api/local/MorpheusHttpServer.class`.
3. `jpackage` assemble l'app-image : launcher, JAR et runtime `jlink`, auquel `jdk.httpserver` est ajouté.
4. Le launcher packagé répond à `--version`, à `--json version` et sert `GET /api/v1/health` (`200`), puis l'archive est
   écrite : `morpheus-<version>-windows-x64.zip` ou `morpheus-<version>-linux-x64.tar.gz`.
5. `distribution/build-installer.ps1` construit le setup Windows à partir de la même app-image, sans `jlink` propre.
   `distribution/ensure-inno-setup.ps1` résout Inno Setup, dépendance du build seulement.

### Modes du launcher

`api` démarre le serveur, bloque jusqu'à interruption et le ferme à l'arrêt. Ses défauts sont
`MorpheusHttpServer.DEFAULT_HOST` et `MorpheusHttpServer.DEFAULT_PORT`, sous la politique loopback. En MCP, un octet
hors trame sur la sortie standard casse la session du client.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

MORPHEUS se livre en application native qui embarque son runtime, avec un seul launcher et des données hors du
programme : rien d'autre n'est à installer, et remplacer le programme ne touche pas aux données.

1. **Native seulement** : une archive portable par plateforme et un setup Windows. Ni image Docker, ni composition
   multi-service, ni paquet `deb` ou `rpm` ; Docker n'est requis pour aucun usage, build compris.
2. **Un launcher** : `MorpheusMain` route la CLI, `mcp --stdio`, `api` et le serveur distant (ADR-0094). Même cœur, même
   `CliLayout`, même base SQLite ; aucune logique métier ne dépend du packaging.
3. **Flux** : en `mcp --stdio`, la sortie standard ne porte que les trames JSON-RPC, la sortie d'erreur les
   diagnostics ; `--json` est refusé. `api` écrit ses diagnostics sur la sortie d'erreur, jamais dans une réponse.
4. **Image** : `jpackage --type app-image`, runtime `jlink` avec `jdk.httpserver` et `bin/java` (ADR-0173). Classes
   d'entrée et launcher sont vérifiés avant l'archivage ; le setup part de cette image.
5. **Données** : hors du programme. Mise à jour et désinstallation ne touchent qu'aux fichiers programme ;
   supprimer les données est une opération distincte et explicite.
6. **Setup Windows** : par utilisateur, sans élévation ; `AppId` stable pour 1.x, mise à jour en place ; ajout au `PATH`
   décoché par défaut, retiré à la désinstallation s'il a été fait.
7. **Release** : depuis un tag `v<version>` sur un SHA qualifié et un espace Git propre, reconstructible par les scripts
   versionnés. Setup, archives et inventaire des composants ont chacun un `.sha256` vérifié ; liste :
   `.github/workflows/release.yml`. `scripts/validate-m20.ps1` et `scripts/validate-m20.sh` concluent le gate, jamais
   GitHub Actions.

Périmètre : `distribution/`, `morpheus-cli`, release. Hors périmètre : clients MCP (ADR-0096), schéma SQLite (ADR-0184).

## Do's and Don'ts

### Do

- Construire une release depuis un tag dont le SHA est celui de `HEAD`.
- Ajouter un mode d'exécution à `MorpheusMain` plutôt qu'un second exécutable.
- Résoudre la base, les données et la configuration de chaque mode par `CliLayout`.
- Garder dans `$requiredEntries` les classes d'entrée du serveur MCP et de l'API.
- Classer chaque outil MCP `READ` (lecture seule, ADR-0179) ou `WRITE` (il écrit) dans `contracts/public-surfaces.tsv`.
  La confirmation et la révision attendue sont exigées par la mutation du cycle de vie (ADR-0187) et là où la note du
  manifeste les demande ; `sync_project` écrit sans elles (ADR-0194).
- Figer dans `.gitattributes` `mvnw` et `*.sh` en LF, `mvnw.cmd` et `*.ps1` en CRLF.
- Versionner les plugins Maven dans le `<pluginManagement>` racine.

### Don't

- Ne rien écrire sur la sortie standard en `mcp --stdio` hors d'une trame : ni aide, ni bannière, ni log.
- Ne pas supprimer `%LOCALAPPDATA%\MORPHEUS` ni les répertoires XDG à la mise à jour ou à la désinstallation.
- Ne pas exiger Git, Maven, un JDK ou un outil d'installation chez l'utilisateur final.
- Ne pas mentionner `docker` dans l'installeur ni dans le gestionnaire des clients MCP.
- Ne pas retirer `bin/java` du runtime embarqué, ni les archives portables des artefacts supportés.
- Ne pas faire dépendre l'archive portable d'Inno Setup.

## Consequences

### Positive

- Une installation sert la CLI, les clients MCP et les clients HTTP, sur les mêmes données.
- Le programme se remplace ou se retire sans perdre le knowledge store.
- Une archive portable s'emploie en automatisation, à côté d'une autre version.
- Les intégrations MINOS et NEXUS restent externes, opt-in et réversibles.

### Negative

- L'image embarque le serveur MCP, son SDK, l'API et `jdk.httpserver` même pour la seule CLI.
- Aucune image n'est fournie pour un orchestrateur ; composer les moteurs se fait par configuration des pairs.
- Une archive par système, et Inno Setup sur la machine de packaging.

### Risks

- Une écriture sur la sortie standard dans un chemin du mode MCP casse les sessions sans échec de compilation.
- `$requiredEntries` se tient à la main et peut manquer une nouvelle classe d'entrée.
- Les données restent après la désinstallation : les supprimer revient à l'utilisateur.
- Un besoin de conteneur exige une nouvelle décision, avec packaging, qualification et politique de données.

### Réversibilité

Ajouter une forme de livraison ne touche pas au cœur. Changer l'`AppId` ou les emplacements par défaut est coûteux : les
installations existantes ne seraient plus reconnues et leurs données devraient être déplacées.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.rules.ts` : `path-task-is-opt-in`,
  `portable-image-checks-launcher-classes`, `no-container-image-definition`, `no-container-build-in-pipelines`. Celle
  d'ADR-0173, `embedded-runtime-keeps-native-commands`, garde `bin/java`.
- Dans `morpheus-architecture-tests` :
  - `ProductReleaseContractTest` : programme séparé de l'état sous Windows et XDG sous Linux, installation par
    utilisateur, tâche `addtopath`, désinstallation limitée à `{app}`, tag exact, espace propre, checksums ;
  - `ReleaseQualificationContractTest` : même liste d'artefacts dans `release.yml` et
    `scripts/verify-release-provenance.*`, attributions tierces ;
  - `InnoSetupToolchainTrustArchitectureTest` : compilateur d'installeur épinglé et signé ;
  - `McpClientIntegrationArchitectureTest` : `AppId` de production inchangé, gestionnaire sans `docker`, aucune tâche
    `mcp_docker` ;
  - `D2RepositoryHardeningArchitectureTest#noModulePomStatesAVersionTheRootPomShouldDecide` : versions de plugin.
- Dans `morpheus-cli` : `MorpheusMainTest` (modes, défauts loopback, refus de `--json` en MCP, aucune sortie parasite)
  et `MorpheusMcpStdioIntegrationTest` (échange MCP réel).
- `distribution/build-portable.*` : classes exigées, `bin/java` présent, launcher et API packagés exécutés.
- `scripts/validate-m20.ps1` (installation, mise à jour, désinstallation), `scripts/validate-m20.sh` (archive Linux,
  checksum, XDG sans JDK), `scripts/validate-m28.*` (aucune mention de Docker).

### Manual Enforcement

- La revue vérifie le type `app-image` dans les scripts, qu'aucun test ne lit, l'absence d'écriture sur la sortie
  standard en mode MCP et le classement `READ` / `WRITE` des outils.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 2, contraintes](../arc42/02-contraintes.md) (CT-9),
  [section 4, stratégie](../arc42/04-strategie-solution.md), [section 7, déploiement](../arc42/07-vue-deploiement.md).
- Étude ou PR : preuves [M9](../../project/validation/VALIDATION_M9.md), [M10](../../project/validation/VALIDATION_M10.md),
  [M11](../../project/validation/VALIDATION_M11.md) et [M20](../../project/validation/VALIDATION_M20.md) ; ADR-0065 (API
  locale), ADR-0133 (toolchain), ADR-0146 (journal), ADR-0179 (serveur MCP), ADR-0189 (local-first).
- Remplace : [ADR-0088](../../project/history/adr/GEN-0088-product-release-installation-and-persistent-data-separation.md),
  [ADR-0127](../../project/history/adr/GEN-0127-un-launcher-natif-unique.md),
  [ADR-0134](../../project/history/adr/GEN-0134-distribution-native-autonome.md) · Remplacé par : —
