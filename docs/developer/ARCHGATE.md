# Archgate

[Archgate](https://cli.archgate.dev) lit des ADR et exécute des règles TypeScript (`*.rules.ts`) qui leur sont
rattachées. Dans MORPHEUS, il lit **le registre lui-même**, `docs/architecture/adr/`
([ADR-0190](../architecture/adr/GEN-0190-tenir-le-registre-d-adr-avec-trois-gabarits.md)) : il n'existe pas de second
registre sous `.archgate/`. Ses règles tiennent des contraintes qu'aucun test de `morpheus-architecture-tests` ne tient ;
elles complètent les tests, elles ne les dupliquent pas.

## Ce qui fait foi

| Sujet | Source de vérité |
|---|---|
| Décisions d'architecture | [`docs/architecture/adr/`](../architecture/adr/README.md), registre unique, lu par Archgate |
| Contrôle exécuté par la CI | les tests de `morpheus-architecture-tests` et des modules (ArchUnit et assertions textuelles), joués par `./mvnw clean verify` |
| Contrôle Archgate | `docs/architecture/adr/{ID}-{slug}.rules.ts`, joué à la demande, hors CI |

Quand une règle Archgate et un test divergent, le test a raison et la règle se corrige.

## Disposition

```text
.archgate/
  config.json                paths.adrs = docs/architecture/adr, domaine personnalisé security (SEC), branche de base origin/main
  adrs/.gitkeep              exigé par la CLI pour reconnaître le projet ; rien d'autre n'y vit
  lint/                      réservé par Archgate aux règles de linter (vide)
  rules.d.ts                 généré, ignoré par Git
docs/architecture/
  rules.d.ts                 généré dans le parent du dossier d'ADR, ignoré par Git
  adr/
    {ID}-{slug}.md           ADR en vigueur, {ID} = préfixe du domaine + numéro (ARCH-0162)
    {ID}-{slug}.rules.ts     règle compagnon, quand l'en-tête de l'ADR porte rules: true
    README.md                index ; sans en-tête, Archgate le signale comme non lu
    archive/                 ADR retirés, avec leur bandeau ; non lu par Archgate
    gabarit/template.md      gabarit ; non lu par Archgate
    tsconfig.json            vérification de type des règles par l'éditeur et par tsc ; Archgate ne s'en sert pas
```

Le format d'un ADR (en-tête YAML, sections `Context`, `Decision`, `Do's and Don'ts`, `Consequences`,
`Compliance and Enforcement`, `References`) est décrit dans le [gabarit](../architecture/adr/gabarit/template.md) et
dans l'[index du registre](../architecture/adr/README.md).

## Commandes

```bash
archgate adr list
```

```bash
archgate review-context
```

```bash
archgate check --verbose
```

```bash
archgate check --base HEAD --output json
```

`archgate adr list` liste les ADR reconnus ; un ADR absent de la liste a un en-tête invalide. `archgate review-context`
donne, pour les fichiers modifiés, les sections `Decision` et `Do's and Don'ts` des ADR concernés. `archgate check`
exécute les règles (`--staged` sur les fichiers indexés, `--adr <id>` pour un seul ADR, `--output json` pour un outil).

Un ADR dont l'en-tête porte `files:` n'est exécuté que si un fichier de cette portée a changé. Toutes les règles
s'exécutent seulement sur un arbre propre avec `--base HEAD` ; sur un arbre modifié, lancer la commande dans un
`git worktree` détaché. Code de sortie : 0 conforme, 1 violation, 2 erreur d'une règle ; `total: 0` dans la sortie JSON
signifie « aucune règle exécutée », pas « conforme ». Les avertissements `briefingWarnings` signalent une section
`Decision` ou `Do's and Don'ts` de plus de 2 000 caractères, que `review-context` coupe ; ils n'échouent pas. Archgate
ne reconnaît un titre de section que sur une ligne terminée par un saut de ligne seul : sur un arbre extrait en CRLF,
il ne voit aucune section et ne signale rien. La borne est tenue par `AdrBriefingBudgetTest`, dans le build.

## Règles

| ADR | Règles |
|---|---|
| [ADR-0189](../architecture/adr/SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) | `no-llm-client-dependency` |
| [ADR-0182](../architecture/adr/DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) | `inner-layers-do-not-declare-sqlite` |
| [ADR-0174](../architecture/adr/BE-0174-la-racine-d-un-workspace-est-le-chemin-fourni-par-l-appelant.md) | `workspace-discovery-starts-no-process` |
| [ADR-0184](../architecture/adr/DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.md) | `sql-migrations-keep-lf` |
| [ADR-0183](../architecture/adr/ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) | `derivation-is-deterministic` |
| [ADR-0065](../architecture/adr/ARCH-0065-jdk-httpserver-local-api.md) | `no-server-framework-dependency`, `portable-image-adds-jdk-httpserver` |
| [ADR-0084](../architecture/adr/ARCH-0084-provider-neutral-multi-provider-composition.md) | `no-implicit-precedence-selection` |
| [ADR-0185](../architecture/adr/GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) | `path-task-is-opt-in` |
| [ADR-0188](../architecture/adr/SEC-0188-tracer-les-identites-et-les-acces-distants.md) | `operator-guide-names-the-journal-refusal`, `operator-guide-names-both-journal-files` |
| [ADR-0123](../architecture/adr/ARCH-0123-vues-compactes-et-json-canonique.md) | `inner-layers-have-no-jackson` |
| [ADR-0175](../architecture/adr/DATA-0175-detection-de-changement-des-sources-sans-watcher.md) | `sync-freshness-reads-no-clock`, `sync-state-has-no-blind-upsert` |
| [ADR-0185](../architecture/adr/GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) | `portable-image-checks-launcher-classes` |
| [ADR-0181](../architecture/adr/ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) | `portable-image-refuses-peer-engines` |
| [ADR-0173](../architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) | `embedded-runtime-keeps-native-commands` |
| [ADR-0186](../architecture/adr/GEN-0186-tenir-un-contrat-cli-scriptable-valide-avant-tout-effet.md) | `user-guide-exit-codes-match-the-enum` |
| [ADR-0190](../architecture/adr/GEN-0190-tenir-le-registre-d-adr-avec-trois-gabarits.md) | `adr-id-matches-file-name`, `adr-heading-matches-title`, `adr-index-row-names-the-title`, `adr-has-archgate-sections`, `adr-has-no-amendment-section`, `archgate-adrs-holds-only-gitkeep` |
| [ADR-0133](../architecture/adr/GEN-0133-toolchain-java-21-et-maven-wrapper.md) | `compiler-release-is-21`, `workflows-install-java-21`, `no-preview-features`, `maven-version-is-enforced`, `wrapper-distribution-is-pinned`, `no-extra-maven-repository`, `workflows-run-the-wrapper` |
| [ADR-0185](../architecture/adr/GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) | `no-container-image-definition`, `no-container-build-in-pipelines` |
| [ADR-0178](../architecture/adr/ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md) | `domain-names-no-provider`, `synthetic-provider-is-test-scoped` |
| [`docs/developer/CHANGE_ANALYSIS.md`](CHANGE_ANALYSIS.md) | `change-analysis-reads-no-clock` |
| [ADR-0180](../architecture/adr/ARCH-0180-garder-chaque-moteur-autonome-derriere-un-contrat-explicite.md) | `no-jarvis-dependency` |
| [ADR-0142](../architecture/adr/DATA-0142-references-externes.md) | `live-resolution-writes-no-reference` |
| [ADR-0146](../architecture/adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) | `no-other-slf4j-provider`, `no-logger-finder` |
| [ADR-0169](../architecture/adr/ARCH-0169-openspec-provider-de-reference-et-schemas-qui-derivent-de-spec-driven.md) | `openspec-provider-declares-no-write-capability` |

## Ajouter une règle

1. Vérifier qu'aucun test de `morpheus-architecture-tests` ni d'un module ne tient déjà la contrainte ; s'il en existe
   un, la section `Compliance and Enforcement` de l'ADR le nomme et aucune règle n'est écrite.
2. Créer `docs/architecture/adr/{ID}-{slug}.rules.ts` à côté de l'ADR (même nom de base, identifiants de règle en
   kebab-case anglais), passer son en-tête à `rules: true` et borner `files` aux fichiers que la règle lit.
3. La règle lit la source de vérité (POM, workflow, script, constante Java) ; elle ne recopie aucune liste.
4. Vérifier les types : `npx --package typescript tsc -p docs/architecture/adr/tsconfig.json` après un
   `archgate check`, qui génère `docs/architecture/rules.d.ts` ; aucune erreur attendue.
5. Prouver la règle au rouge : introduire la violation, constater l'échec de `archgate check --adr {ID}`, revenir en
   arrière.
6. Nommer la règle dans la section `Compliance and Enforcement` de l'ADR et dans la table ci-dessus.

## Limites

- Archgate n'est pas dans la CI : une contrainte n'est exigée par le build que si un test la tient.
- `ctx.ast` ne lit pas Java : une règle sur du code Java est une recherche textuelle ; une dépendance entre couches se
  tient par ArchUnit.
- `archgate adr create` n'est pas utilisé : il numérote par domaine, alors que les numéros du registre sont uniques et
  jamais réattribués.
- `README.md` vit dans le registre sans en-tête : Archgate le signale comme non lu, ce qui interdit le mode `--strict`.
- Version éprouvée : Archgate 0.60.0.
