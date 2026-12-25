# Feuille de route — MORPHEUS

Statut : **MORPHEUS 1.2.4 PUBLIÉ — BASELINE DÉVELOPPEMENT 1.2.4 / HARDENING CONTINU**

Dernière mise à jour : 25 décembre 2026

MORPHEUS est piloté par des preuves : contrats stables, tests reproductibles, SHA exacts et réponse explicite à chaque question de sortie.

## Politique de branches

```text
feature / fix branch        -> main via PR
main                        -> seule branche longue, protégée
tag vX.Y.Z sur main         -> release
```

Les protections repository imposent des checks exact-head et interdisent de considérer une simple documentation comme preuve d’exécution.

## Baseline stable et historique

```text
C0 → M20      ✅ validés et intégrés
D0 + D1       ✅ validés et intégrés
R1            ✅ MORPHEUS 1.0.0 publié
M21 → M27     ✅ validés et intégrés
R2            ✅ MORPHEUS 1.1.0 publié
M28           ✅ validé, intégré et livré dans 1.2.0
R3            ✅ MORPHEUS 1.2.0 publié
D2            ✅ Post-R3 Repository Hardening qualifié et intégré
```

```text
stable version              1.2.0
stable tag                  v1.2.0
stable release commit       3ad9ebf030b58df97482e21e272c24feae6b9d86
qualified executable SHA    d08542026817f0d743766656a0197790c6809eca
R3 PR                       #118 MERGED
R3 issue                    #117 CLOSED / completed
published assets            8/8
published parity            8/8 PASS
D2 issue                    #120 CLOSED / completed
D2 PR                       #121 MERGED
D2 qualified exact head     fa54b3d6a316357b2ef79afd2243619a64a05f3b
D2 develop merge commit     c12882d6e43daab600f6580f22f8eff2fbc6f4de
```

## D2 — terminé

D2 répondait à la question de sortie suivante :

> Le HEAD post-R3 est-il sécurisé, documenté et localement qualifié sur Windows + Linux/WSL, sans dépendre d’aucune CI et sans modifier GitHub Actions ?

Résultat final : **oui**, sur le SHA exact `fa54b3d6a316357b2ef79afd2243619a64a05f3b`.

```text
Jackson 3.1.5 LTS             integrated
sqlite-jdbc 3.53.2.0          integrated
local Maven SCA               PASS
coverage floors 40% / 35%     enforced
blocking dependency hygiene   enforced
Windows exact-head local gate PASS
Linux/WSL exact-head local    PASS
same exact SHA                PASS
.github/workflows delta       NONE
CI used as D2 gate            false
```

Plan historique : [`../roadmap/D2_EXECUTION.md`](../roadmap/D2_EXECUTION.md).
Preuve historique : [`../validation/VALIDATION_D2.md`](../validation/VALIDATION_D2.md), complétée par les preuves exact-head publiées sur la PR #121.

La contrainte « aucune CI » était spécifique au protocole D2. Elle ne redéfinit pas la politique actuelle de `main`.

## NOW — baseline corrective 1.2.4

La priorité courante est de faire progresser la qualité sans inventer une nouvelle release tant qu’un vrai tag n’a pas été produit.

```text
version développement           1.2.4
MORPHEUS CI                      Windows + Ubuntu exact-head
MORPHEUS Security                OWASP Dependency-Check
MORPHEUS CodeQL                  security-extended
diff coverage PR lines           >= 80%
diff coverage PR branches        >= 70%
aggregate line ratchet           >= 92.9%
aggregate branch ratchet         >= 81.4%
per-module line ratchet          >= 91.4%
per-module branch ratchet        >= 78.3%
Surefire written ratchet         >= 3801
Surefire generated ratchet       >= 1872
architecture ratchet             >= 1141
SBOM / provenance                required
```

Suivis clôturés : #154 (SonarCloud + réglages GitHub Security administrateur), #184
(réduction progressive de la dette de couverture historique), #185 (workflow de release
attestée, qualifié sur la release v1.2.1 :
[`VALIDATION_RELEASE_1.2.1.md`](../validation/VALIDATION_RELEASE_1.2.1.md)).

Les suivis encore ouverts sont tenus dans
[`DOCUMENTATION_STATUS.md`](DOCUMENTATION_STATUS.md#suivis-encore-ouverts). Aucune
qualification de release n’est simulée pour obtenir artificiellement un état vert.

## R3 — MORPHEUS 1.2.0

R3 reste la preuve de publication stable :

```text
qualified executable      d08542026817f0d743766656a0197790c6809eca
main release commit       3ad9ebf030b58df97482e21e272c24feae6b9d86
tag                       v1.2.0
Windows exact-head        PASS
Linux/WSL exact-head      PASS
exact-tag builds          PASS
GitHub Release            stable / latest
published assets          8/8
published parity          8/8 PASS
```

Référence : [`../validation/VALIDATION_R3.md`](../validation/VALIDATION_R3.md).

## M28 — MCP Client Integration & Installer Wiring

M28 est livré dans 1.2.0 :

```text
native MCP command       morpheus mcp --stdio
Copilot JetBrains        supported
Copilot CLI              supported
Claude Code              supported
Claude Desktop           supported
OpenAI Codex             supported
configuration            explicit opt-in
foreign overwrite        prohibited
uninstall                state-driven
Docker required          false
```

## Invariants

```text
DomainIdentity != source path
SpecificationVersion != KnowledgeSnapshot
PROPOSED never leaks into CURRENT
READ != WRITE
ALLOWED != applied
facts != inference
reasoning != mutation
MCP local remains native-first
Docker is not required
third-party client modification is opt-in
foreign `morpheus` entry is never overwritten
manual client changes are preserved
uninstall is state-driven
stable tag is immutable
release tag target == exact main release commit
published assets == exact-tag assets
historical validation evidence is never rewritten
current documentation must match repository facts
```

## NEXT — lot « premier contact » (proposé, non numéroté)

Proposition du 25 décembre 2026, à valider par le mainteneur. Ni numéro de milestone ni release cible ne sont déclarés :
les deux restent à décider, et un milestone appellerait son quadruplet (suite d'architecture, validateurs, plan, preuve).

Question de sortie :

> Un utilisateur qui vient d'installer MORPHEUS, et l'assistant qu'il y branche, peuvent-ils trouver leur projet, le
> rafraîchir, y chercher une exigence et en lire l'histoire sans recopier un identifiant ni lire la documentation ?

Constat de départ, relevé sur le dépôt MORPHEUS lui-même avec le jar 1.2.4 (étude du 25 décembre 2026, consignée hors
dépôt) : aucun outil MCP ne liste les projets ni ne synchronise ; la réponse d'initialisation MCP ne porte aucune
instruction et la plupart des paramètres d'outils n'ont pas de description ; la recherche d'exigences ne lit pas les
scénarios et ne replie pas les accents ; `--help` après une commande est une erreur d'usage et chaque commande exige
`--project` ; les changements archivés ne sont pas lus ; deux tags n'ont produit aucune release.

Quatorze changements OpenSpec actifs portent ce lot, sous `openspec/changes/`. Les changements 13 et 14 sont réalisés ;
l'avancement des autres se lit dans leur `tasks.md`. Chaque proposition porte ses questions ouvertes ; elles se tranchent
avant l'apply.

### Un assistant autonome

| Ordre | Changement | Ce qu'il livre | Dépend de |
|---|---|---|---|
| 1 | `synchronize-a-project-through-one-application-use-case` | une seule séquence de synchronisation, dans l'application ; reçu sans changement exact | — |
| 2 | `let-an-mcp-client-list-projects-and-synchronize-one` | outils MCP `list_projects` et `sync_project` | 1, et un ADR consolidé remplaçant DATA-0144 |
| 3 | `describe-the-mcp-catalogue-to-its-client` | instructions MCP, description de chaque paramètre, annotation de lecture seule | — |
| 4 | `serve-the-quality-report-and-change-analysis-to-mcp-clients` | outils MCP `get_quality_report` et `analyze_change` ; un assembleur par lecture | 2 |
| 5 | `serve-a-declared-mcp-tool-profile` | option `--tools` à deux profils, `core` et `all` | 3 ; le profil par défaut reste à décider |

### Trouver et comprendre

| Ordre | Changement | Ce qu'il livre | Dépend de |
|---|---|---|---|
| 6 | `find-requirements-through-scenarios-and-without-accents` | scénarios dans le corpus de recherche, repli des accents | — |
| 7 | `order-requirement-search-results-by-relevance` | résultats d'une recherche par rang lisible | 6 pour le troisième rang |
| 8 | `report-requirements-without-a-scenario` | constat et mesure de couverture par les scénarios dans le rapport qualité | — |
| 9 | `read-archived-openspec-changes-as-history` | changements archivés publiés comme historiques, lus sur demande | cadrage du modèle temporel, ADR et migration SQLite |

### Premiers gestes en ligne de commande

| Ordre | Changement | Ce qu'il livre | Dépend de |
|---|---|---|---|
| 10 | `answer-help-for-one-command-and-resolve-the-project-from-the-directory` | aide par commande, projet résolu depuis le répertoire courant | — |
| 11 | `group-the-embedded-help-by-use` | aide rangée par usage, sans identifiant de jalon | après 10, pour ne réécrire la transcription de l'aide qu'une fois de plus |
| 12 | `keep-the-installer-names-of-user-guides-current` | guide de démarrage à la version courante, et un gate qui l'y tient | — |

### Livrer sans perdre de tag ni de temps

| Ordre | Changement | Ce qu'il livre | Dépend de |
|---|---|---|---|
| 13 | `rehearse-the-tag-time-installer-gate-before-tagging` | le gate d'installeur du tag exécuté par la répétition, et un contrat qui les tient alignés | — |
| 14 | `run-a-short-lane-for-documentation-only-pull-requests` | voie CI courte pour une pull request de documentation seule, classement qui échoue fermé | — |

Le changement 9 est le plus lourd : il touche le domaine, les deux stores et trois surfaces, et porte une migration. Le
changement 12 n'attend rien et peut partir le premier.

## LATER — relevé, sans changement OpenSpec

Ces sujets viennent de la même étude. Ils ne sont pas spécifiés, pour la raison écrite à côté de chacun.

```text
signature Windows          décision de licence ou de coût, pas de comportement à spécifier tant qu'elle n'est pas prise
                           (étude du 30 octobre 2026 sous docs/project/research/)
installeur publié          installation de l'asset publié sur une machine propre, installeur lancé depuis PowerShell 7 :
                           demande une machine ou un runner dédiés
lien exigence-changement   dire de quel changement archivé vient une exigence : après le changement 9
nom de projet              un alias demanderait une colonne ; la résolution par le répertoire courant couvre le besoin
analyse en HTTP            change.analysis n'a pas de route HTTP : à décider après le changement 4
outil MCP sans usage       check_product_update est servi comme bouchon d'erreur
pages d'état               DOCUMENTATION_STATUS.md et le bloc « Baseline stable et historique » ci-dessus nomment encore
                           1.2.0 : à trier entre archive datée et état courant
lane nocturne              reprise automatique d'un échec d'infrastructure
```

## Prochaine sortie

Aucun numéro de release supplémentaire n’est déclaré publié avant une vraie exécution du pipeline de release.

```text
NEXT
  maintenir les ratchets exact-head sans régression
  qualifier la prochaine vraie release attestée par le même workflow
```
