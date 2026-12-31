# Référence CLI MORPHEUS

Cette page décrit les commandes, les options, les identités et les codes de sortie de la CLI de MORPHEUS. Elle complète le [démarrage rapide](QUICKSTART.md) ; les termes sont définis dans le [glossaire](GLOSSAIRE.md).

## Quel guide pour quelle commande

`morpheus help` liste toutes les commandes, et `morpheus help <commande>` donne les options exactes de l’une d’elles.

| Famille de commandes | Usage | Guide |
|---|---|---|
| `projects`, `sync`, `sync-status` | enregistrer un projet, publier ses spécifications | §5 et §6 |
| `composition` | réunir plusieurs providers, voir leurs conflits | §7 |
| `requirements`, `changes`, `constraints`, `decisions`, `tasks`, `acceptance-criteria` | lire les spécifications publiées | §8 à §11 |
| `trace-requirement`, `change-context`, `analyze-change`, `quality` | suivre les liens, mesurer un impact, contrôler la qualité | §12 et §13 |
| `query`, `views`, `export` | requêtes, vues enregistrées, exports | [QUERY_VIEWS_REPORTING.md](QUERY_VIEWS_REPORTING.md) |
| `portfolio` | travailler sur plusieurs projets | [PORTFOLIOS.md](PORTFOLIOS.md) |
| `policy` | règles de gouvernance versionnées | [POLICY_PACKS.md](POLICY_PACKS.md) |
| `reason` | analyse assistée à partir de preuves | [ASSISTED_REASONING.md](ASSISTED_REASONING.md) |
| `provider-plugins` | découvrir et sonder un provider externe | [PROVIDER_PLUGINS.md](PROVIDER_PLUGINS.md) |
| `change-orchestration`, `lifecycle` | évaluer, puis appliquer une transition | §16 et §17 |
| `minos-status`, `external-references`, `nexus-status`, `augmented-context` | intégrations optionnelles | §14, §15 et [INTEGRATIONS.md](INTEGRATIONS.md) |
| `api` | API HTTP locale | §18 |
| `api --remote`, `server` | serveur d’équipe, identités, sauvegarde et restauration | [TEAM_REMOTE_SERVER.md](TEAM_REMOTE_SERVER.md) |
| `mcp` | connecter un assistant IA | [MCP_CLIENTS.md](MCP_CLIENTS.md) |
| `version`, `product-info`, `update-check` | version installée et recherche d’une mise à jour | [PRODUCT_INTEGRITY.md](PRODUCT_INTEGRITY.md) |
| `help`, `paths` | aide et emplacements des fichiers | §3 |

## 1. Invocation

Distribution portable :

```text
Windows  .\morpheus\morpheus.exe <commande>
Linux    ./morpheus/bin/morpheus <commande>
```

JAR autonome pour usage développeur ; `<version>` est celle que rend `morpheus --version` :

```bash
java -jar morpheus-cli-<version>-all.jar <commande>
```

Dans les exemples, `morpheus` désigne le launcher correspondant à la plateforme.

## 2. Forme générale

```text
morpheus [options-globales] <commande> [sous-commande] [options]
```

Options globales :

| Option | Rôle |
|---|---|
| `--json` | sortie machine-readable sur stdout |
| `--data-dir PATH` | remplace le répertoire de données |
| `--config-dir PATH` | remplace le répertoire de configuration |
| `--db PATH` | sélectionne explicitement la base SQLite |

Variables équivalentes :

```text
MORPHEUS_DATA_DIR
MORPHEUS_CONFIG_DIR
MORPHEUS_DB
```

Une option globale s’écrit avant ou après la commande. Les serveurs `api` et `mcp` refusent `--json`.

## 3. Utilitaires

```bash
morpheus help
morpheus help sync
morpheus sync --help
morpheus version
morpheus --version
morpheus paths
morpheus --json version
```

`help` suivi d’une commande n’imprime que ses lignes d’usage ; `--help` ou `-h` après une commande fait de même, sans
lire ses autres options ni l’exécuter. `help policy` rend toute la famille `policy`. Une commande inconnue est refusée
(code `2`). `reason help` et `reason --help` ajoutent la grammaire des preuves.

`help` range les commandes par usage : commandes de base, lecture et analyse, gouvernance, intégrations, serveurs. Les
variables d’environnement et les codes de sortie ferment le texte.

## 4. Identités

MORPHEUS ne confond pas chemin local et identité métier :

```text
workspace path != projectId
DomainIdentity != EntityVersionId
DomainIdentity != SourceLocator != ExternalReference
provider identifier != DomainIdentity
```

### Projet d’une commande

Depuis le dossier d’un projet enregistré, ou l’un de ses sous-dossiers, `--project` peut être omis : la commande travaille
sur le projet dont la racine contient le dossier courant.

```bash
cd /path/to/project
morpheus sync
morpheus requirements find --query "session"
```

- Aucun projet ne contient le dossier, ou plusieurs le contiennent (racines imbriquées) : la commande est refusée (code
  `2`). Dans le second cas elle nomme les identifiants ; en passer un par `--project`.
- `--project` donné est toujours celui qui sert, quel que soit le dossier courant.
- `--project` reste obligatoire pour `lifecycle apply` et `composition sync` ; une commande qui accepte `--portfolio`
  demande toujours l’un des deux.

L’aide marque l’option facultative par des crochets : `sync [--project ID]`. `morpheus projects list` rend les
identifiants.

## 5. Projets

```bash
morpheus projects list
morpheus --json projects list
morpheus projects add --workspace /path/to/project
```

L’enregistrement ne publie pas encore de snapshot. Il choisit le provider qui supporte le répertoire (priorité la plus
haute) et le nomme dans sa sortie (`provider=`, avec `otherProviders=` pour les autres) ; un répertoire qu’aucun
provider embarqué ne supporte est refusé (`NO_PROVIDER_FOUND`) et rien n’est enregistré. `projects list` rend le
provider de chaque projet.

## 6. Synchronisation publiée

```bash
morpheus sync --project <projectId>
morpheus sync --project <projectId> --revision <revision>
morpheus sync-status --project <projectId>
```

Une synchronisation publiée est conservatrice : un candidat défaillant ne remplace pas l’ancien snapshot `ACTIVE`.

Le reçu dit ce qui a été fait. `published=true` : un snapshot vient d’être publié, `mode=FULL_REBUILD`, et
`fullRebuildReason` dit pourquoi. `published=false` : aucune source n’a changé depuis la dernière synchronisation, rien
n’est publié, `mode=INCREMENTAL`. Dans les deux cas, `snapshotId`, `requirements` et `traceLinks` décrivent le snapshot
`ACTIVE`, donc ce que les autres commandes rendent. `--force` publie même quand rien n’a changé.

`sync` lit le projet par le seul provider avec lequel il est enregistré. Quand un autre provider a contribué au snapshot `ACTIVE`
(§ 7), la commande est refusée avant toute lecture, même avec `--force` : code de sortie 4, `STATE_ERROR`. Deux remèdes :

```bash
morpheus composition sync --project <projectId>            # rafraîchir la composition
morpheus sync --project <projectId> --replace-composition  # ne garder que le provider du projet
```

`--replace-composition` publie toujours. Le contenu des autres providers quitte le projet ; le snapshot composé reste dans
l’historique.

`--revision` nomme l’état des sources, par exemple un commit Git ; MORPHEUS ne la vérifie pas. Elle est enregistrée avec le
snapshot que la commande publie. Quand rien n’est publié, le snapshot `ACTIVE` garde la sienne, `sync-status` continue de la
rendre, et `unattachedRevision` nomme la révision demandée si elle en diffère (`none` sinon, `null` en JSON). Pour l’attacher sans
changement de source : `sync --force --revision <revision>`, ou `composition sync --project <projectId> --revision <revision>` pour un projet composé. Un projet synchronisé avec une révision, puis sans, est publié une
fois de plus (`REVISION_SIGNAL_LOST`).

`archivedChangesLeftOut` est le nombre de changements archivés que ce snapshot n’a pas, parce que l’archive dépasse son budget
de lecture (voir plus bas). Zéro : l’historique est complet.

Quand une source ne peut pas être lue ou que son dossier manque, la commande est refusée (`source scan is incomplete`, code
de sortie 4, `STATE_ERROR`) avant toute lecture. L’échec est enregistré, l’ancien snapshot `ACTIVE` reste en service et la
synchronisation suivante publie en entier.

La lecture d’un workspace est bornée en volume : taille d’un document, nombre de fichiers, octets lus, lignes, blocs,
entités et évidence citée. Le contenu courant (spécifications, changements en cours et leurs deltas) et l’archive OpenSpec
(`openspec/changes/archive/`) ont chacun leur budget, aux mêmes bornes : l’archive ne prend rien au contenu courant. Une ligne citée plusieurs fois dans un même fichier (par la
spécification, son exigence et son scénario) ne compte qu’une fois. Les bornes sont fixes et ne se règlent pas.

Quand le contenu courant dépasse une borne, la synchronisation est refusée en bloc : toutes les catégories demandées sont `FAILED`, rien
n’est publié, et un diagnostic `INVALID_SOURCE` du groupe `ingestion-budget` dit quelle grandeur a dépassé sa borne.
Son message prend l’une de deux formes :

- `provider ingestion <grandeur> exceeds budget for <fichier>: <valeur> > <maximum>` : un seul document dépasse sa
  borne, et ce fichier en est la cause ;
- `provider ingestion <grandeur> for the whole read exceeds the budget: <total> > <maximum>, reached while reading <fichier>` :
  un total de toute la lecture dépasse sa borne ; tous les fichiers lus y ont contribué, et le fichier nommé est
  seulement celui qu’on lisait quand le total a été atteint.

Quand la lecture s’arrête avant de connaître la taille exacte, le message dit `more than <maximum>` au lieu de
`<valeur> > <maximum>`. Le remède est de réduire le contenu courant : archiver un changement terminé retire ses fichiers et
ses deltas du total ; une spécification trop longue se découpe si un seul document dépasse sa borne.

Quand c’est l’archive qui dépasse une borne, la synchronisation publie : le contenu courant en entier, et les changements
archivés les plus récents qui tiennent, chacun entier. Les autres sont laissés de côté et comptés dans
`archivedChangesLeftOut`, et un avertissement `PARTIAL_INGESTION` nomme la borne atteinte. Un changement qui
dépasse une borne à lui seul, par exemple par un document trop grand, est laissé de côté sans arrêter la lecture des plus anciens. Archiver un changement de plus ne réduit pas ce qui
est lu d’une archive déjà trop grande : il en fait sortir un plus ancien. Un changement laissé de côté garde son identifiant
et revient s’il tient de nouveau.

L’avertissement `INGESTION_BUDGET_HALF_USED` annonce qu’une lecture a pris plus de la moitié d’une borne. Il nomme la session
(`current` ou `archive`), la grandeur, le total et le maximum, et ne change rien à ce qui est publié. Pour `current`, le remède
est le même que pour un refus ; pour `archive`, il annonce que les changements archivés les plus anciens cesseront d’être publiés.

`sync` relève les fichiers du workspace, archive comprise, avant de les lire. Plus de 50 000 fichiers ou répertoires, un fichier de
plus de 64 Mio ou plus de 2 Gio en tout refusent toujours la synchronisation.

Quand le répertoire du projet a été déplacé, supprimé ou démonté, `sync` sort en `4` avec
`project workspace is no longer a directory: <projectId>` et la racine enregistrée ; rien n’est modifié. Remettre le répertoire à cet
emplacement, puis relancer. `analyze-change` et `composition sync` répondent de même.

## 7. Composition multi-provider

Commandes :

```bash
morpheus composition sync --project <projectId>
morpheus composition sync --project <projectId> --revision <revision>
morpheus composition status --project <projectId>
morpheus composition conflicts --project <projectId>
```

Mode JSON :

```bash
morpheus --json composition status --project <projectId>
morpheus --json composition conflicts --project <projectId>
```

`composition sync` construit la vue à partir des providers réels compatibles. **OpenSpec** et **Structured Markdown** peuvent être composés dans un même projet.

La commande publie à chaque appel et met à jour `sync-status` : la révision, et le nombre de sources de tous les providers. Elle est
refusée en entier, code de sortie 4, et le snapshot `ACTIVE` reste en service, dans trois cas :

- un provider ne prend plus en charge le répertoire alors que ses sources sont là : `openspec/config.yaml` sans schéma, au schéma non
  pris en charge, ou supprimé après une composition. Le message donne le provider et la raison, rien n’est écrit ;
- une source ne peut pas être relevée : le message donne la source et la raison ;
- un provider ne lit pas une catégorie : le message donne le provider, les catégories et l’erreur.

Corriger la source, puis relancer. Pour retirer un provider de la composition, supprimer son répertoire (`openspec/` ou `morpheus/`) : la
commande publie alors sans lui, et la sortie liste les providers publiés. Ensuite, `sync` ne remplace pas la composition sans `--replace-composition` (§ 6).

La composition conserve toutes les observations nécessaires et rend explicites :

```text
provider ownership
source precedence
provenance
content conflicts
ownership conflicts
type / identity conflicts
ambiguous continuity
```

Invariants :

```text
provider identifier != DomainIdentity
source path != identity
precedence != provenance erasure
conflict != silent last-write-wins
optional provider absence != project failure when optional
```

L’état de composition est enregistré dans la base et reste attaché au snapshot qu’il décrit. `composition sync` et `composition status` rendent aussi `archivedChangesLeftOut`, le nombre de changements archivés que ce snapshot n’a pas (§ 6).

## 8. Requirements

```bash
morpheus requirements find --project <projectId> --query "texte"
morpheus --json requirements find --project <projectId> --query "session"
```

`--query` est une suite de termes séparés par des espaces, que chaque exigence retenue contient tous. Un terme est cherché
dans la clé, le titre et l'énoncé de l'exigence, et dans le titre, l'action et le résultat attendu de ses scénarios ; les
termes d'une même recherche peuvent être répartis entre ces textes. La casse et les accents sont ignorés : `specification`
trouve « spécification », et inversement ; le texte rendu garde ses accents.

Pour savoir quels changements archivés disent avoir écrit une exigence :

```bash
morpheus requirements history --project <projectId> --requirement <requirementId> [--offset N] [--limit N]
```

Les écritures vont de la plus ancienne à la plus récente, à travers les renommages déclarés. La ligne `origin=` nomme le
changement d'origine seulement quand l'archive le prouve ; sinon elle vaut `UNKNOWN` avec une raison. Une ligne de renommage
ajoute `from=<ancien titre>`, et une écriture que les dates d'archivage ne placent pas avec certitude ajoute `position=UNKNOWN`.
`HISTORY_NOT_READ` veut dire que la dernière publication n'a pas lu d'historique pour le provider de l'exigence. Pour une
publication antérieure à la 1.2.6, lancer `morpheus sync --project <projectId> --force`, ou
`morpheus composition sync --project <projectId>` pour un projet composé. Un provider sans archive, comme Structured Markdown,
n'en lit jamais : resynchroniser n'y change rien.
Une écriture est ce qu'un changement déclare, pas une preuve qu'il a été appliqué.

Une recherche rend d'abord les exigences dont le titre ou la clé contient tous les termes, puis celles qui ont aussi besoin
de leur énoncé, puis celles qui ont besoin de leurs scénarios. À l'intérieur de chaque groupe, et quand `--query` est absent
ou vide, l'ordre est celui des identités, toujours le même pour un même instantané. Aucun réglage
ne change cet ordre. Les serveurs HTTP et MCP rendent le même.

La recherche accepte au
plus 32 termes distincts : un terme répété compte une fois, et une recherche plus longue est refusée par une erreur d'usage
qui nomme cette limite, sans rien lire. Les serveurs HTTP et MCP appliquent la même limite.

Pagination lorsque disponible :

```text
--offset N
--limit N   # 1..100
```

## 9. Changements et artefacts

```bash
morpheus changes list --project <projectId>
morpheus changes get --project <projectId> --change <changeId>
morpheus constraints list --project <projectId> --change <changeId>
morpheus decisions list --project <projectId> --change <changeId>
morpheus tasks list --project <projectId> --change <changeId>
```

`changes list` ne rend que les changements en cours. `--archived` rend à la place ceux que la source range parmi ses archives, chacun avec sa date d’archivage quand elle en donne une (pour OpenSpec, les répertoires de `openspec/changes/archive/`) :

```bash
morpheus changes list --project <projectId> --archived
```

Avec `--archived`, l’en-tête de la page et sa forme JSON portent aussi `archivedChangesLeftOut`, le nombre de changements archivés que le snapshot n’a pas (§ 6) ; `total` ne les compte pas. Un changement introuvable est refusé (code de sortie 3) ; dans un tel snapshot, le message dit combien de changements archivés manquent : le changement demandé peut être l’un d’eux. Les listes `constraints`, `decisions`, `tasks` et `acceptance-criteria` d’un changement introuvable, et `constraints evaluate`, sont refusées de même : une page vide veut dire que le changement existe et ne porte rien.

`constraints evaluate` ne porte que sur un changement en cours. Un changement archivé y est refusé avec le code `4` et `change is archived: <changeId>; only changes in progress are assessed`, sans page. Ses contraintes se lisent par `constraints list`. Archiver un changement OpenSpec lui donne un nouvel identifiant : l’ancien est introuvable (code `3`), et le nouveau se lit par `changes list --archived`.

`--archived` est un drapeau : il ne prend pas de valeur. `changes get` et les listes `constraints`, `decisions`, `tasks` acceptent aussi l’identifiant d’un changement archivé. En JSON, chaque changement porte `archived` et `archivedOn` (`null` sans date). Le rapport `quality`, `policy evaluate`, `query execute` et `analyze-change` ne comptent jamais un changement archivé, et évaluer une transition de cycle de vie sur l’un d’eux est refusé comme sur un changement inconnu. `lifecycle apply` rend d’abord ses propres refus (`NOT_AUTHORIZED`, `REQUIRES_CONFIRMATION`, `CONFLICT`, code `4`), puis `change not found` (code `3`).

`Scenario != AcceptanceCriterion`.

Le champ `completed` d’une tâche est celui que la source a déclaré. Côté Structured Markdown, un bloc `morpheus task` sans `completed=true|false` est refusé à la synchronisation au lieu d’être publié comme inachevé (format du bloc : [QUICKSTART](QUICKSTART.md#3-préparer-un-workspace-compatible)).

## 10. Critères d’acceptation

```bash
morpheus acceptance-criteria list --project <projectId>
morpheus acceptance-criteria list --project <projectId> --change <changeId>
morpheus acceptance-criteria list --project <projectId> --requirement <requirementId>
```

MORPHEUS n’infère jamais `VERIFIED` de la simple présence d’un test.

## 11. Contraintes

```bash
morpheus constraints list --project <projectId> --change <changeId>
morpheus --json constraints evaluate \
  --project <projectId> \
  --change <changeId> \
  --target VERIFYING
```

```text
applicable != blocking
severity != blocking policy
UNKNOWN != BLOCKED
constraint text != executable policy
```

## 12. Traçabilité et analyse

```bash
morpheus trace-requirement \
  --project <projectId> \
  --requirement <requirementId> \
  --depth 2

morpheus change-context \
  --project <projectId> \
  --change <changeId> \
  --depth 2

morpheus analyze-change \
  --project <projectId> \
  --change <changeId> \
  --depth 2
```

```text
ANALYZE != APPLY
ANALYZE != PROMOTE
ANALYZE != ACTIVATE
```

Une trace ou un contexte de change observe au plus 1 000 nœuds et 5 000 liens. Quand la traversée s'arrête avant
d'avoir tout vu dans la profondeur demandée, la réponse le dit : `truncationReason` (`NODE_BUDGET_REACHED:1000`,
`LINK_BUDGET_REACHED:5000` ou `DEPTH_BUDGET_REACHED:<depth>`) et `truncated: true` en JSON, une ligne
`truncationReason=…` en sortie texte. `analyze-change` émet alors l'avertissement `TRACEABILITY_TRAVERSAL_TRUNCATED`.
En sortie texte, `analyze-change` imprime aussi une ligne `warningCodes=…` — un code par avertissement
compté par `warnings=`, dans l'ordre du résultat — puis une ligne `truncationReason=…` par raison distincte. Toute
analyse porte au moins `ACCEPTANCE_CRITERIA_UNAVAILABLE` : cette analyse ne lit pas les critères d'acceptation, que
rend `morpheus acceptance-criteria list`. Une traversée tronquée n'est pas un refus : le code de sortie reste `0`.

## 13. Qualité

```bash
morpheus quality --project <projectId>
```

Les diagnostics sont dérivés et ne mutent pas le snapshot publié.

Les deux couvertures (`requirementCoverage`, `taskCoverage`) sont des ratios. Quand le snapshot actif ne publie aucune
exigence, ou aucune tâche, le ratio correspondant n'est pas une mesure : la sortie texte imprime
`UNDEFINED_EMPTY_POPULATION` à la place du nombre. Le JSON garde le ratio (`1.0` par convention) et le qualifie par
`requirementCoverageStatus` / `taskCoverageStatus`, qui valent `MEASURED` ou `UNDEFINED_EMPTY_POPULATION`. Une garde de
CI écrite sur un ratio doit lire son statut d'abord.

`scenarioCoverage` est la part des exigences qu'au moins un scénario référence. Chaque exigence sans scénario est un
constat d'information `REQUIREMENT_WITHOUT_SCENARIO`, que le JSON nomme par son titre. À la place du nombre, la sortie
texte imprime `UNDEFINED_EMPTY_POPULATION` quand le snapshot n'a aucune exigence, et `NO_SCENARIO_OBSERVED` quand il n'a
aucun scénario : la source n'en contient pas, ou le provider ne les lit pas, et MORPHEUS ne sait pas lequel des deux.
Aucun constat n'est alors émis, et le JSON porte `"scenarioCoverageRatio": null` avec ce statut dans
`scenarioCoverageStatus`. Un scénario n'est jamais compté comme critère d'acceptation : `acceptance` n'en dépend pas.

## 14. MINOS — références de code

```bash
morpheus --json minos-status
morpheus --json external-references list --project <projectId> --owner <domainIdentity>
morpheus --json external-references resolve --project <projectId> --reference <externalReferenceId>
```

MINOS reste optionnel. Une résolution live ne réécrit pas l’historique publié.

## 15. NEXUS — contexte technique augmenté

```bash
morpheus --json nexus-status

morpheus --json augmented-context requirement \
  --project <projectId> \
  --requirement <requirementId> \
  --nexus-project <id-or-name> \
  [--budget N] [--source TYPE] [--constraint k=v] [--explain]

morpheus --json augmented-context change \
  --project <projectId> \
  --change <changeId> \
  --nexus-project <id-or-name> \
  [--budget N] [--source TYPE] [--constraint k=v] [--explain]
```

Sources admises :

```text
FILE | SYMBOL | TEST | DOCUMENTATION | INSTRUCTION | SKILL | GIT
```

NEXUS reste propriétaire de la sélection, du ranking, de la fusion, de la compression et du budget technique.

## 16. JARVIS — orchestration read-only

Observer :

```bash
morpheus --json change-orchestration state \
  --project <projectId> \
  --change <changeId> \
  [--lifecycle <state>] \
  [--abandonment-reason <reason>]
```

Évaluer :

```bash
morpheus --json change-orchestration transition-check \
  --project <projectId> \
  --change <changeId> \
  --from <state> \
  --to <state> \
  [--from-abandonment-reason <reason>] \
  [--abandonment-reason <reason>] \
  [--allow-backward] \
  [--allow-completed-reopen]
```

Décisions :

```text
ALLOWED
BLOCKED
UNKNOWN
REQUIRES_INPUT
```

Cette commande ne mute rien.

## 17. Appliquer une transition lifecycle contrôlée

```bash
morpheus --json lifecycle apply \
  --project <projectId> \
  --change <changeId> \
  --expected-revision 0 \
  --to PROPOSED \
  --idempotency-key release-42-change-7-proposed \
  --actor jarvis \
  --confirm
```

Garde-fous :

```text
READ_CHANGES != WRITE_CHANGE
ALLOWED != applied
WRITE_CHANGE explicite
confirmation explicite
expectedRevision / CAS
idempotencyKey
transition réellement ALLOWED
audit persistant
```

Résultats :

```text
APPLIED
ALREADY_APPLIED
CONFLICT
NOT_AUTHORIZED
REQUIRES_CONFIRMATION
REJECTED
```

`ALREADY_APPLIED` ne crée ni seconde révision ni second audit.

## 18. API HTTP et MCP

```bash
morpheus api [--host HOST] [--port PORT]
morpheus mcp --stdio [--tools core|all]
```

Defaults API : `127.0.0.1:8765`, base `/api/v1`, contrat OpenAPI **1.8.0**.

### Qui peut appeler l'API locale

L'API locale sert **le compte qui exécute `morpheus api`, et lui seul**. Écouter sur `127.0.0.1` dit d'où vient une
requête, pas quel compte l'envoie : tout processus de la machine atteint le port. À chaque démarrage, `morpheus api`
tire donc une capacité aléatoire et l'écrit dans le fichier `local-api-capability` du répertoire de données
(`--data-dir`, ou le répertoire de données par défaut), lisible par le seul propriétaire ; le fichier est retiré à
l'arrêt, et le serveur ne démarre pas s'il ne peut pas l'écrire ou en restreindre les droits.

Un client du même compte lit ce fichier et envoie son contenu dans l'en-tête `X-Morpheus-Local-Capability` :

```bash
CAPABILITY="$(cat "$MORPHEUS_DATA_DIR/local-api-capability")"
curl -H "X-Morpheus-Local-Capability: $CAPABILITY" http://127.0.0.1:8765/api/v1/version
```

```powershell
$capability = (Get-Content -Raw "$env:MORPHEUS_DATA_DIR\local-api-capability").Trim()
Invoke-RestMethod -Headers @{ 'X-Morpheus-Local-Capability' = $capability } http://127.0.0.1:8765/api/v1/version
```

Sans cet en-tête, ou avec la capacité d'un démarrage précédent, la réponse est `401` avec le code
`LOCAL_CAPABILITY_REQUIRED` : rien n'est servi et la base ne change pas. Seuls `GET /api/v1/health` et
`GET /api/v1/readiness` répondent sans capacité. La capacité change à chaque démarrage : relisez le fichier après un
redémarrage, ne le copiez pas, ne la passez pas sur une ligne de commande. Un processus du même compte, ou un
administrateur, peut lire le fichier comme vous : la frontière est le compte, comme pour la base de données. Voir
`SECURITY.md`, section « Local API ».

Composition et observation sur chaque surface :

```text
CLI  composition sync/status/conflicts
HTTP GET .../composition
HTTP GET .../composition/conflicts
MCP  get_composition_status
MCP  list_composition_conflicts
HTTP GET /api/v1/readiness
HTTP GET /api/v1/metrics
```

La plupart des outils MCP sont en lecture seule ; chacun annonce par `readOnlyHint` s'il lit ou s'il écrit. Le catalogue
est celui de la colonne `mcp` du manifeste des surfaces publiques
([`contracts/public-surfaces.tsv`](../../contracts/public-surfaces.tsv)).

En mode MCP, `--json` n’est pas applicable : `stdout` est réservé au protocole MCP.

`--tools core` sert un catalogue d'outils plus court, dont la [liste des outils
absents](MCP_CLIENTS.md#outils-absents-de-core) donne les noms ; `--tools all`, le défaut, sert tous les outils. Une autre
valeur est une erreur d'usage (code 2). Ce que chaque valeur sert et comment la demander dans un client :
[MCP_CLIENTS.md](MCP_CLIENTS.md#servir-un-catalogue-doutils-plus-court).

Codes de sortie de `morpheus mcp --stdio` (ADR-0106), alignés sur la table du §19 :

| Code | Nom | Signification |
|---:|---|---|
| 0 | `SUCCESS` | le client a fermé `stdin` : fin de session normale |
| 2 | `USAGE` | la ligne de lancement est mal formée ; rien n'est écrit sur `stdout` |
| 5 | `IO_ERROR` | le transport a fermé la session en échec (trame entrante hors borne, JSON-RPC invalide, `stdout` rompu, file sortante saturée, traitement d’un message resté bloqué au-delà de sa borne de sécurité de neuf minutes), ou l’attente a été interrompue avant la fin de `stdin` |

Une **réponse** qui dépasserait la borne de trame (1 Mio) ne ferme pas la session : le client reçoit à la place
une erreur JSON-RPC portant le même `id` et l’état `MCP_RESPONSE_TOO_LARGE`, avec la taille produite et la borne.
Le conseil qui l’accompagne est générique : les outils de lecture paginés acceptent `offset` et `limit`, et la
première chose à faire est de relancer avec un `limit` plus petit, puis de paginer avec `offset`.
`get_current_specification` en fait partie : sa page de spécifications est l'objet `specifications`, qui porte les
mêmes clés que toute page (`offset`, `limit`, `totalMatches`, `hasMore`, `items` — ADR-0151).
La requête suivante est servie normalement.

## 19. Codes de sortie

| Code | Nom | Signification | Action typique |
|---:|---|---|---|
| 0 | `SUCCESS` | commande réussie | consommer la sortie |
| 2 | `USAGE` | option, identité ou argument invalide | corriger l’appel |
| 3 | `NOT_FOUND` | projet ou entité absente : ce que l’appel nomme n’existe pas | corriger l’identifiant, vérifier la base |
| 4 | `STATE_ERROR` | état incompatible, dont un projet sans snapshot `ACTIVE`, ou résultat métier non applicable | lancer `sync` si le message dit `no ACTIVE snapshot`, remettre le répertoire en place s'il dit `no longer a directory`, désigner un changement en cours s'il dit `change is archived`, sinon inspecter le JSON |
| 5 | `IO_ERROR` | erreur d’I/O classifiée | vérifier chemins, droits, processus externe |
| 10 | `INTERNAL_ERROR` | erreur inattendue | conserver stderr et contexte |

Un échec qu'aucun refus de la commande ne prévoit sort avec le code `10` sur toutes les commandes, jamais avec `4`, qui
reste celui d'un état refusé ; l'échec est compté dans le journal opérationnel sous `cli-internal-error`.

Un code `4` peut s'accompagner d'un JSON valide : `policy evaluate` et `policy dry-run` rendent `4` sur une décision `BLOCK` ou `UNKNOWN` (`0` sur `PASS` et `WARN`) et impriment toujours la décision.

Une règle `CONSTRAINT_GUARD` ou `LIFECYCLE_GUARD` dont le changement est absent ou archivé rend `UNKNOWN`, donc le code `4` sans override : le rapport est imprimé avec la raison. Que faire : [POLICY_PACKS.md](POLICY_PACKS.md#une-garde-dont-le-changement-est-absent-ou-archivé).

Un projet enregistré jamais synchronisé n'a pas de snapshot `ACTIVE` : chaque commande qui lit ce snapshot sort en `4`, avec
`project has no ACTIVE snapshot`. `sync-status` sort en `0` avec l'état `UNKNOWN`, `sync` publie le premier snapshot, et `policy evaluate`
imprime son rapport, dont les règles qui auraient lu ce snapshot rendent `UNKNOWN`. `lifecycle apply` sort en `4` et imprime son propre
état de résultat, par exemple `NOT_AUTHORIZED`.

Un projet enregistré dont le répertoire n'existe plus sort aussi en `4` sur `sync`, `analyze-change` et `composition sync`, avec
`project workspace is no longer a directory` et la racine enregistrée. `projects add --workspace` avec un répertoire absent sort en `2` :
c'est l'appel qui est faux.

`analyze-change` sort en `4` quand le changement écrit la même exigence sous deux sections, par exemple `ADDED` et `MODIFIED` :
`change <changeId> has more than one delta for the requirement <clé> (ADDED, MODIFIED); write one`. Garder une seule des deux sections, puis
relancer.

`policy evaluate` et `policy dry-run` sur un projet qui n'existe pas sortent en `3` sans rapport : sans politique active, la décision serait
`PASS`, et une faute de frappe passerait pour un succès.

`2` est réservé à un appel mal formé, et passe avant la recherche du projet : une option malformée sort en `2` même quand le projet n'existe pas. Un refus qui porte sur l'état rend `3` ou `4` : `3` quand un identifiant passé
en argument ne désigne rien (projet, changement, exigence, référence externe, policy pack ou version de pack, override, règle absente de la version active, saved view,
portefeuille, fichier d'identités distant, principal) ; `4` quand ce qui est désigné existe mais que la relation ou
l'état résultant exigé par l'opération est refusé (pack non actif dans le scope, projet non membre du portefeuille,
principal déjà présent, dernier `ADMIN` actif révoqué, rétrogradé ou laissé expiré par `migrate-legacy`).

## 20. Patron PowerShell robuste

```powershell
$result = & morpheus --json composition status --project $projectId
if ($LASTEXITCODE -ne 0) {
    throw "MORPHEUS failed with exit code $LASTEXITCODE"
}
$data = $result | ConvertFrom-Json
```

Le contrat d’automatisation est : **code de sortie + JSON structuré**, pas la formulation humaine des messages.

## 21. Voir aussi

- [Guide utilisateur](README.md)
- [Démarrage rapide](QUICKSTART.md)
- [Intégrations optionnelles](INTEGRATIONS.md)
- [API HTTP](../developer/API.md)
- [MCP](../developer/MCP.md)
- [ADR-0187](../architecture/adr/SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md)
- [ADR-0084](../architecture/adr/ARCH-0084-provider-neutral-multi-provider-composition.md)
