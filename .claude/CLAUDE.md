# Morpheus Engine

## Règles à respecter (chargées automatiquement)

@.claude/rules/meta.md
@.claude/rules/architecture.md
@.claude/rules/testing.md
@.claude/rules/security.md
@.claude/rules/governance.md
@.claude/rules/adr.md
@.claude/rules/build.md
@.claude/rules/code-style.md
@.claude/rules/tooling.md
@.claude/rules/documentation.md
@.claude/rules/code-review.md

---

## Identité

`io.github.fturleque:morpheus-engine` **1.2.2** — Specification & Intent Intelligence Engine
Java 21 · Maven 3.10.3 · multi-module Maven (compter les `<module>` de `pom.xml` — ne jamais citer un total de mémoire) · local-first · **sans framework** · **sans Docker**

## Principe directeur

**Les règles de ce projet sont exécutables.** Une suite de tests d'architecture dans
`morpheus-architecture-tests` (compter avec un `glob`, pas de mémoire — le total évolue à
chaque milestone) assertent la structure, les contrats, la sécurité et jusqu'au contenu
textuel de fichiers précis.
`docs/architecture/adr/` documente le *pourquoi*. **Ne jamais citer un total d'ADR de mémoire** : compter
les ADR en vigueur (`docs/architecture/adr/*-[0-9][0-9][0-9][0-9]-*.md`) avec un `glob` au moment où la
réponse est écrite — le répertoire contient aussi un `README.md`, et les ADR retirés vivent dans `docs/project/history/adr/`, donc
« nombre de fichiers » et « nombre d'ADR » ne sont pas le même chiffre. Vérifier aussi le plus haut numéro attribué,
registre **et** archive, avant d'en assigner un nouveau : un doublon de numérotation a déjà existé.

> Avant de décider quoi que ce soit de structurel : **lire le test ArchUnit concerné**, puis l'ADR.
> Ne jamais deviner une règle — elle est écrite quelque part et vérifiable.
> Ne jamais deviner un **chiffre** non plus (coverage, nb de tests, nb d'ADR) — voir `rules/meta.md`.

## Skills — procédures chargées à la demande

`.claude/skills/<nom>/SKILL.md` porte les **procédures** du dépôt, chargées seulement quand
elles servent, là où `.claude/rules/` porte les invariants toujours chargés. Disponibles :
`live-numbers` (relire tout chiffre périssable depuis sa source vivante), `coverage-ratchet`
(relever un ratchet ou un plafond), `enforcement-choice` (règle ArchUnit ou assertion
textuelle), `public-capability` (livrer une surface publique et sa convergence),
`milestone-quadruplet` (les quatre artefacts d'un milestone).

Une skill ne duplique pas une règle : elle dit *comment faire*, la règle dit *ce qui est
interdit*. En cas de désaccord entre les deux, c'est le code et les tests qui tranchent.

## Garde-fous (hooks) — principe fail-open

`.claude/hooks/pre-bash.ps1` et `post-edit.ps1` avertissent ou bloquent des opérations
risquées (force-push protégé, `rm -rf` non borné, édition de couches critiques). Ils sont
conçus pour **fail-open sur un bug interne** : toute exception non prévue dans le hook
laisse passer la commande plutôt que de bloquer 100% des outils par accident — un hook qui
bloque tout est pire que l'absence de hook. Si un hook semble bloquer une commande anodine,
c'est un bug du hook à corriger, pas une règle à contourner.

Le fail-open ne protège pas d'une **erreur d'analyse** : un hook qui ne parse plus est muet
sans que rien ne le signale, et les deux hooks l'ont été pendant toute une révision à cause
d'un octet non-ASCII dans un fichier sans BOM lu par Windows PowerShell 5.1. Les `.ps1` du
dépôt restent ASCII, et un hook se teste après édition — voir `rules/tooling.md`, qui couvre
aussi les codes de sortie (seul `exit 2` bloque) et le branchement RTK.

`.claude/settings.local.json` n'est **pas versionné** : il porte sur la machine du mainteneur
des permissions additionnelles (ex. `Bash(rtk git *)`) qui complètent `.claude/settings.json`
sans le dupliquer. Une permission dont tout contributeur a besoin va dans `settings.json`.

## Paramétrage IA — une seule surface

`.claude/` est la **seule** configuration IA du dépôt. La configuration Copilot
(`.github/copilot-instructions.md`, `instructions/`, `prompts/`, `skills/`, `hooks/`) a été
retirée le 15/09/2026 : elle doublait `.claude/rules/` sans qu'aucun test ne vérifie que les
deux copies disaient la même chose. Ne pas la reconstruire — `.github/AI_GOVERNANCE.md` dit
ce qui est chargé, par quoi, et pourquoi.

## Architecture : ports & adapters

`application` définit les **ports** et ne connaît **aucun** adaptateur. Ce n'est pas une couche sans technologie
(ADR-0150) : ni SQL, ni JSON, ni processus, ni réseau, ni fils d'exécution ; l'accès fichier, à l'environnement, aux flux standard, à l'horloge et la réflexion
passent par des classes nommées dans `ApplicationTechnologyBoundaryArchitectureTest`, liste qui ne fait que rétrécir.
Les adaptateurs dépendent vers l'intérieur. Les adaptateurs sont **frères** — ils ne s'appellent pas entre eux.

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

## Commandes

```bash
./mvnw clean verify                                       # reactor complet
./mvnw test -pl morpheus-architecture-tests               # tous les gates
./mvnw test -pl morpheus-architecture-tests -Dtest=*M28*  # dernier gate milestone livré
./mvnw dependency:analyze                                 # 0 warning exigé
```

Validation milestone : `scripts/validate-m<N>.ps1` (Windows) · `scripts/validate-m<N>.sh` (Linux)
Dispatcher : `scripts/validate.cmd` → `scripts/validate.ps1`

## Milestones

Dernier milestone livré : **M28** (intégration client MCP native, livré dans 1.2.0). Aucun
milestone n'est actuellement en cours — la baseline **1.2.2**, qui porte un schéma SQLite
plus récent que la 1.2.1 publiée, est une passe corrective et de durcissement (audit,
sécurité, dette de gouvernance), pas un nouveau milestone.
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
