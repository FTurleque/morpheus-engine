# MORPHEUS Engine — consignes communes aux agents IA

`io.github.fturleque:morpheus-engine` **1.2.6** — Specification & Intent Intelligence Engine
Java 21 · Maven 3.10.3 · multi-module Maven (compter les `<module>` de `pom.xml` — ne jamais citer un total de mémoire) · local-first · **sans framework** · **sans Docker**

Ce fichier est la **source unique** de ce que tout agent (Claude Code, Codex, autre) doit savoir avant d'agir.
`CLAUDE.md` l'importe et n'ajoute que ce qui est propre à Claude Code. Le détail par domaine est dans
`.claude/rules/*.md`, le *pourquoi* dans `docs/architecture/adr/`. Aucun texte n'existe en deux copies.

## Principe directeur

**Les règles de ce projet sont exécutables.** La suite `morpheus-architecture-tests` asserte la structure, les contrats,
la sécurité et jusqu'au contenu textuel de fichiers précis. Avant de décider quoi que ce soit de structurel : **lire le
test concerné, puis l'ADR**. Ne jamais deviner une règle ni un **chiffre** (couverture, nombre de tests, nombre d'ADR,
version) : il se relit à sa source (`bash .claude/skills/live-numbers/numbers.sh`). En cas de désaccord entre une page et
le code, le code et les tests tranchent, et l'écart se signale.

## Lire la page du domaine avant d'y toucher

Claude Code charge ces pages quand un fichier de leur domaine est lu (en-tête `paths`). **Tout autre agent, ou un travail
qui commence sans ouvrir de fichier (plan, revue, question), les ouvre lui-même.**

| Avant de toucher à… | Lire dans `.claude/rules/` |
|---|---|
| du Java, un POM, une frontière de module | `architecture.md`, `code-style.md` |
| `morpheus-domain`, `morpheus-application` | `architecture-application.md` |
| `morpheus-api` | `architecture-api.md`, `security.md` |
| `morpheus-cli`, `morpheus-mcp`, le transport MCP, les intégrations MINOS/NEXUS | `architecture-cli-mcp.md`, `security.md` |
| un store, SQLite | `architecture-store.md`, `security.md` |
| le SDK provider, un plugin | `architecture-provider-sdk.md`, `security.md` |
| un test d'architecture | `architecture-enforcement.md`, `testing.md` |
| un test, un validateur, un gate, un budget de performance | `testing.md` |
| un ratchet, un seuil, une preuve de couverture | `coverage.md`, `meta.md` |
| une dépendance, un plugin Maven, un workflow | `build.md`, `security.md` |
| une surface publique, un contrat, la version produit | `governance.md` |
| une page de `docs/` | `documentation.md` |
| une décision d'architecture | `adr.md` |
| un script `.ps1` ou `.sh`, un hook, `rtk` | `tooling.md` |
| une revue de code | `code-review.md` |

## Architecture : ports & adapters

`application` définit les **ports** et ne connaît **aucun** adaptateur. Ce n'est pas une couche sans technologie
(ADR-0150) : ni SQL, ni JSON, ni processus, ni réseau, ni fils d'exécution ; l'accès fichier, à l'environnement, aux flux standard, à l'horloge et la réflexion
passent par des classes nommées dans `ApplicationTechnologyBoundaryArchitectureTest`, liste qui ne fait que rétrécir.
Les adaptateurs dépendent vers l'intérieur et sont **frères** — ils ne s'appellent pas entre eux.

```
                  ┌──────────────────────────────┐
                  │      morpheus-domain         │  ← modèle pur
                  └──────────────▲───────────────┘
                  ┌──────────────┴───────────────┐
                  │   morpheus-application       │  ← ports + use cases
                  └──▲────▲────▲────▲────▲────▲──┘
      ┌──────────────┘    │    │    │    │    └──────────────┐
┌─────┴─────┐ ┌───────────┴┐ ┌─┴────┴─┐ ┌┴──────────┐ ┌──────┴──────┐
│ provider-*│ │  store-*   │ │api│mcp │ │integration│ │provider-sdk │
└───────────┘ └────────────┘ └───▲────┘ └───────────┘ └─────────────┘
                                 │
                          ┌──────┴──────┐
                          │ morpheus-cli│  ← câblage explicite du processus
                          └─────────────┘
```

Exception écrite et bornée (ADR-0162) : `api` et `mcp` construisent le runtime de chaque requête HTTP ou appel
d'outil MCP à partir de `store-sqlite` (les providers leur sont remis par le câblage du processus, jamais construits par eux), **uniquement** par
les racines de composition nommées dans `AdapterCompositionRootArchitectureTest`. Cette liste ne fait que rétrécir ;
une nouvelle classe qui veut un store concret passe par une racine existante, ou par un ADR consolidé qui remplace ADR-0162 et la nomme.

## Interdits permanents

- **Tests et gates** : jamais affaiblir un test, baisser un ratchet ou un seuil, ni éditer un gate pour qu'il passe ;
  écrire les tests manquants. Jamais `@Disabled` sans justification et ticket. Un bug se reproduit par un test qui échoue
  avant d'être corrigé.
- **Secrets** : aucun en dur, en log, en message de commit ni en argument de ligne de commande ; variable d'environnement
  seulement (`NVD_API_KEY`, `MORPHEUS_SERVER_TLS_PASSWORD`).
- **Sécurité** : jamais `activateDefaultTyping` ; loopback imposé hors mode remote explicite ; aucun code de plugin sans
  pin SHA-256 ; aucune variable d'environnement héritée hors allowlist par un processus externe ; actions GitHub pinnées
  par SHA.
- **Code** : ni framework, ni injection, ni réflexion ou chargement de classes hors des classes nommées pour cela ; ni code
  mort, ni shim, ni feature flag ; `UNKNOWN` n'est jamais converti en `BLOCKED` ou `PASS` ; toute sortie est ordonnée
  explicitement et toute traversée bornée ; un conflit se signale, jamais de last-write-wins silencieux.
- **Surfaces publiques** : code, `contracts/public-surfaces.tsv` et `docs/developer/reference/openapi/*.yaml` bougent
  **ensemble** ; une case vide du manifeste est une violation.
- **Dépendances** : aucune `<version>` dans un POM de module, `dependency:analyze` à zéro warning.
- **Documentation** : l'arborescence de `docs/` est figée ; un relevé daté ne se réécrit pas ; une décision structurelle
  passe le filtre de `adr.md`, un numéro d'ADR n'est jamais réutilisé.
- **Git** : jamais de push direct ni forcé sur `main`, seule branche longue ; commiter en nommant les chemins ; créer un
  worktree sous `.claude/worktrees/`. Un fichier de gouvernance modifié (contrats, `config/*ratchets*.properties`,
  OpenAPI, test d'architecture, configuration IA) se justifie dans la description de la PR.

## Commandes

Toujours le wrapper `./mvnw`, jamais `mvn` nu.

```bash
./mvnw clean verify                                       # reactor complet ; ne rien éditer pendant qu'il tourne
./mvnw test -pl morpheus-architecture-tests               # tous les gates
./mvnw test -pl morpheus-architecture-tests -Dtest=*M28*  # dernier gate milestone livré
./mvnw dependency:analyze                                 # 0 warning exigé
```

Validation milestone : `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/validate-m<N>.ps1` (Windows) ·
`bash scripts/validate-m<N>.sh` (Linux), version courante passée en argument sauf pour `m19`.
Dispatcher : `scripts/validate.cmd` → `scripts/validate.ps1`. Lire le relevé écrit dans `validation-output/<cible>/validation-summary.txt` plutôt que la sortie.

## Milestones

Dernier milestone livré : **M28** (intégration client MCP native, livré dans 1.2.0). Aucun milestone n'est en cours : la
baseline **1.2.6** est une passe corrective et de durcissement.
Gates actifs : **M19** (perf, lane nocturne — pas dans `clean verify`) · **M20** (release, répétition en lane nocturne — pas dans `clean verify`) · **M21** (coverage + intégrité) · **M22** (plugins)
· **M23** (portfolio) · **M24** (query DSL) · **M25** (policy) · **M26** (remote) · **M27** (reasoning) · **M28** (MCP clients) · **D2** (hardening repo)

## Points d'entrée clés

| Fichier | Rôle |
|---|---|
| `morpheus-cli/.../MorpheusMain.java` | Câblage du processus (les runtimes par requête : racines nommées d'ADR-0162) |
| `morpheus-cli/.../command/` | Classes de capacité de la CLI, une par famille du manifeste (ADR-0149) |
| `morpheus-mcp/.../server/MorpheusMcpServer.java` | Serveur MCP STDIO ; ses outils sont les classes de capacité de `com.morpheus.mcp` |
| `morpheus-api/.../MorpheusHttpServer.java` | Serveur local (loopback obligatoire) |
| `morpheus-api/.../MorpheusRemoteHttpServer.java` | Serveur remote (TLS + RBAC) |
| `morpheus-application/.../product/ProductMetadata.java` | Source unique de la version |
| `contracts/public-surfaces.tsv` | Manifeste de convergence CLI/MCP/HTTP |
| `morpheus-architecture-tests/.../LayerDependencyTest.java` | Règles de couches |
