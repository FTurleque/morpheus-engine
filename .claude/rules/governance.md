---
paths:
  - "contracts/**"
  - "config/*ratchets*.properties"
  - "docs/developer/reference/**"
  - ".github/pull_request_template.md"
  - "scripts/validate*"
  - "morpheus-api/src/main/**"
  - "morpheus-mcp/src/main/**"
  - "morpheus-cli/src/main/**"
  - "**/ProductMetadata.java"
  - "**/SqliteSchemaManager.java"
  - "**/released-schema-levels.properties"
---

# Règles — Gouvernance, contrats & convergence

## Le manifeste de convergence est la loi

`contracts/public-surfaces.tsv` — une ligne par capacité, format TSV :

```
capability	intent	cli	mcp	http	notes
```

- `intent` ∈ `READ` | `WRITE`
- Les colonnes `cli` / `mcp` / `http` portent soit une surface réelle, soit un **sentinelle explicite** :

| Sentinelle | Sens |
|---|---|
| `EXPLICITLY_NOT_EXPOSED` | Délibérément absent de ce transport |
| `EXPLICITLY_LOCAL_ONLY` | Local uniquement, jamais remote |
| `EXPLICITLY_REMOTE_ONLY` | Remote uniquement, jamais local |
| `EXPLICITLY_OFFLINE_ONLY` | Hors-ligne uniquement (ex. `server.restore`) |

**Une case vide est une violation.** L'absence doit être *déclarée*, jamais implicite.

### Exemple réel (`contracts/public-surfaces.tsv`)

```
capability	intent	cli	mcp	http	notes
provider.plugins.probe	WRITE	provider-plugins probe	EXPLICITLY_NOT_EXPOSED	POST /api/v1/provider-plugins/probe	Executable third-party code is not model-facing; ...
```

Ici, `mcp` porte `EXPLICITLY_NOT_EXPOSED` plutôt qu'une case vide : le probe exécute du
code tiers, donc il est délibérément absent du transport MCP (jamais model-facing), et la
colonne `notes` justifie pourquoi. C'est le patron à reproduire pour toute nouvelle
capacité qui n'expose pas les trois transports.

Ce que les gates comparent réellement — des mécanismes à ne pas confondre :

- **Route par route, dans les deux sens** : `PublicHttpRouteConvergenceTest` (paquet `com.morpheus.api` des tests
  d'architecture) compare méthode + chemin entre la table `MorpheusHttpRouteTable`, la colonne `http` du manifeste
  et les opérations de **tous** les `docs/developer/reference/openapi/*.yaml`, paramètres de chemin comparés par position (`{id}`,
  `{savedViewId}` et `{viewId}` sont le même segment). Une route servie absente de l'OpenAPI, une opération OpenAPI ou
  une ligne du manifeste qu'aucun serveur ne sert, une route servie sans ligne au manifeste font échouer le build. Il
  démarre aussi un vrai serveur local pour prouver qu'il route chaque entrée de la table, et qu'un `405` y porte un
  `Allow` égal aux méthodes de la route. Exclusions motivées dans le
  test : les routes servies par le seul serveur remote (`REMOTE_ONLY`) et les sondes d'exploitation sans ligne au
  manifeste (`NOT_IN_MANIFEST` : racine, `health`, `readiness`, `metrics`). La colonne `mcp` a son équivalent,
  `PublicSurfaceManifestCoversEveryServedToolTest`.
- **Commande par commande, dans les deux sens** : la colonne `cli` est comparée à `CliCommandPaths`, la déclaration unique
  des chemins de commande du CLI (un chemin = les mots avant la première option : `portfolio list`, `policy pack create`).
  `PublicSurfaceManifestCoversEveryServedCliCommandTest` (paquet `com.morpheus.cli` des tests d'architecture) refuse une
  cellule qui nomme une commande non déclarée, un chemin déclaré que ni une ligne ni une exclusion écrite ne nomme, un chemin
  nommé par deux lignes, et une exclusion qui ne dispense de rien ; un sentinelle ne nomme rien, donc ne cache pas une commande
  servie. `CliCommandPathsTest` (module `morpheus-cli`) lance chaque chemin déclaré sans option et exige qu'il ne soit pas
  refusé comme inconnu, qu'un chemin non déclaré le soit avant toute sous-commande, et que l'aide embarquée documente chaque
  chemin. Ajouter une action au `switch` d'une sous-commande sans la déclarer la rend inatteignable. Hors garde : les options
  d'une commande (une cellule `server restore --confirm` est comparée sur `server restore`), la justesse de l'intention et des
  notes, et le contenu d'une réponse ; ce que la table ne sait pas dire d'une commande qui échoue pour une autre raison que
  « inconnue » reste ouvert. Exclusions actuelles : relire `EXCLUSIONS` dans le test, pas cette page.
- **Lignes épinglées** : les tests `publicManifestAndOpenApiExposeSame*IntentFamilies` (M24, M25, M27) cherchent quelques
  lignes **exactes** du TSV et quelques clés de chemin de l'OpenAPI, choisies à la main. Ils épinglent une famille de
  capacités ; ils ne comparent pas les deux fichiers.
- **Contenu, type par type** : `PublicPayloadConvergenceTest` publie `openspec-basic` (et `synthetic-basic`, seul
  porteur de critères d'acceptation) dans une base temporaire, interroge les vraies surfaces HTTP, MCP et CLI, retire
  l'enveloppe que chacune nomme et compare clé par clé, par `id`, chaque type partagé de
  `SharedDomainProjectionArchitectureTest.SHARED_TYPES`. Ces formes sont écrites une fois, par `PublicPayloads`
  (`com.morpheus.application.payload`), et une méthode d'adaptateur qui projette un type partagé est refusée. Un
  résultat de l'application que HTTP et MCP montrent avec la même forme est dans `SHARED_RESULTS` : la `…PublicView`
  voisine de son type le projette, et un adaptateur qui en lit une composante est refusé hors des formes nommées. Hors
  garde : les enveloppes elles-mêmes (page, membre de détail, contenu MCP), un type montré par un seul transport, la
  forme d'un type du domaine construite dans une lambda que les fixtures n'atteignent pas. La CLI a ses propres formes de changement et de
  critère d'acceptation : leurs écarts sont nommés (`CLI_OMITTED_KEYS`, `CLI_ABSENT_AS_NULL_KEYS`), pas égalisés.

`MorpheusHttpRouteTable` est la seule liste des routes et de leurs méthodes : l'en-tête `Allow` local en est calculé,
et `MorpheusRemoteRoutePolicy` refuse de se charger si ses rôles ne couvrent pas exactement ses routes et méthodes.
Une route ajoutée au code sans sa ligne de manifeste et son opération OpenAPI casse le gate de convergence ; une route
servie qui manque à `MorpheusHttpRouteTable` n'est vue par aucun des deux (elle est refusée en remote, 404).

## TOUJOURS

- Mettre à jour **ensemble** : le code, `contracts/public-surfaces.tsv`, et `docs/developer/reference/openapi/morpheus-v1-*.yaml`
- Ranger toute page de `docs/` à l'emplacement que fixe `rules/documentation.md` — l'arborescence est figée
- Écrire un ADR dans `docs/architecture/adr/` pour toute décision structurelle qui passe le filtre de `rules/adr.md` (compter `docs/architecture/adr/*-[0-9][0-9][0-9][0-9]-*.md` avec un `glob` — ne jamais recopier un total, cf. `rules/meta.md` ; le `README.md` du répertoire n'est pas un ADR, et les ADR retirés sont dans `docs/project/history/adr/`)
- Livrer le quadruplet complet pour un nouveau milestone (suite ArchUnit + scripts dual-platform + EXECUTION + VALIDATION)
- Fournir les scripts de validation **en `.ps1` ET `.sh`** — la parité Windows/Linux est assertée pour **tout** `scripts/validate-<cible>.*` par `GateReachabilityArchitectureTest`
- Justifier dans la description de la PR toute modification de `contracts/public-surfaces.tsv`,
  `config/*ratchets*.properties`, `docs/developer/reference/openapi/*.yaml` ou d'un test sous `morpheus-architecture-tests/` —
  ce sont des fichiers de gouvernance, pas de simples fichiers de configuration. La section « Justification d'une
  modification de gouvernance » de `.github/pull_request_template.md` le demande

## JAMAIS

- Jamais contourner un gate en éditant le test pour qu'il passe à tort
- Jamais supprimer une règle ArchUnit sans la remplacer par équivalente ou plus stricte
- Jamais force-pusher sur `main`, seule branche longue : toute pull request la vise, une release est un tag `v*` posé sur elle
- Jamais introduire `docker` dans l'installeur ou l'intégration MCP (M28 l'interdit textuellement)

## Version produit — source unique

`ProductMetadata` est la **seule** source de vérité (actuellement `1.2.6`).
Toute version courante qu'une page de gouvernance énonce (gras ou span de code après « actuellement », « baseline »,
« version courante », « version produit » ou les coordonnées `morpheus-engine`) est comparée à la version du POM racine
par `GovernanceSurfaceCoherenceTest` (`CURRENT_PRODUCT_VERSION_CLAIM`) ; une release datée (« livré dans … ») ne l'est pas.

- Une version de schéma est une version de produit : dès qu'une migration entre après une release, le réacteur ouvre la
  version suivante, et le guide `docs/user/UPGRADE_<version>.md` le plus récent est le sien. Une version déclarée dans
  `released-schema-levels.properties` l'est au niveau qu'elle a livré, jamais au-dessus de la version courante
  (`UpgradeGuideCoherenceTest`, `ReleasedSchemaLevelsDeclarationTest`)
- Le passage de version est un lot indivisible : les POM du réacteur, les validateurs et `ci.yml` qui la nomment, et
  les documents épinglés que les tests de cohérence énumèrent

- Toute surface publique délègue : `ProductMetadata.version()` / `ProductMetadata.current()`
  → dans `MorpheusApiService`, `MorpheusProductCli`, `MorpheusProductMcpTools`
- **Aucun** fichier `src/main/java/` ne doit contenir `0.1.0-SNAPSHOT` ni `FALLBACK_VERSION`
- La version apparaît aussi dans `scripts/validate-m21.*` et `scripts/validate-d2.*` — la bumper implique de les mettre à jour

## Contrats OpenAPI — bornes obligatoires

Toute spec `docs/developer/reference/openapi/*.yaml` doit porter :
- `additionalProperties: false` sur les schémas d'entrée
- Des bornes explicites : `maximum`, `maxItems`, `maxLength`
  (M24 : `maximum: 500`, `maxLength: 16384` · M25 : `maxItems: 128` · M26 : `maximum: 512`, `maximum: 15` · M27 : `maxItems: 256`)
- **Jamais** de vocabulaire d'échappement : `sql query`, `sql passthrough`, `script source`, `apply mutation` sont interdits

## Sémantiques métier non négociables

- **Policy tri-state** : `UNKNOWN` n'est **jamais** implicitement `BLOCKED` (ADR-0119, ADR-0093)
- **Pas de last-write-wins silencieux** : les conflits de composition restent explicites
- **CAS obligatoire** sur les écritures de configuration (`expected revision`) — les writers périmés échouent explicitement
- **Non-destructif** : `missing`, `archive`, `deactivate` conservent identité, références et révision antérieure
- **Reasoning strictement read-only** (M27) : aucune mutation, `const: false` dans l'OpenAPI
- **Lifecycle** : `WRITE_CHANGE` + confirmation + CAS restent obligatoires
- Un **saved view n'est pas une vérité matérialisée** — il exécute contre la vérité publiée courante

## Ratchets de présence qualifiée

**Ne pas se fier aux nombres codés en dur ici** — source de vérité vivante :
`config/m21-quality-ratchets.properties`. `scripts/validate-m21.*` lisent ce fichier et
assertent le nombre de tests déclarés et le nombre de tests générés (deux clés, deux
comptes : `rules/testing.md`), le nombre de tests d'architecture, la couverture ligne/branche
et la version courante (`1.2.6`). `scripts/validate-d2.*` lisent aussi `testsMinimum`,
`generatedTestsMinimum` et `architectureTestsMinimum` (aucun littéral : `D2RepositoryHardeningArchitectureTest` le refuse),
et gardent la version courante et deux planchers absolus de couverture, nommés comme tels ;
la couverture elle-même est conclue par les gates Java que D2 exécute dans son `clean verify`.
La couverture y est déclarée
**deux fois**, une paire de clés par échelle de mesure (`aggregate*` et `perModule*`) — citer
un seuil sans nommer son échelle n'a pas de sens. Cette page ne recopie aucune valeur : la seule copie de
`.claude/rules/` est la table de `rules/coverage.md`, que
`GovernanceSurfaceCoherenceTest#everyRatchetARulePageCopiesUnderItsKeyEqualsTheKey` compare clé par clé au fichier.
Ces nombres sont des
**ratchets** — ils ne descendent pas, mais ils **montent** au fil des milestones. Relire le fichier `.properties`
avant de citer un chiffre. Voir `rules/meta.md`.
