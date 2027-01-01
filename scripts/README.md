# Scripts de validation

Les implémentations de validation sont regroupées dans ce répertoire :

```text
validate-<target>.ps1   Windows / PowerShell
validate-<target>.sh    Linux / WSL
```

Un validateur existe sur les deux plateformes ou sur aucune : `GateReachabilityArchitectureTest` refuse un `.ps1` sans
`.sh`, et l'inverse.

Sous Windows, utiliser le dispatcher unique :

```powershell
.\scripts\validate.cmd <target> [arguments du validateur]
```

Lister les cibles :

```powershell
.\scripts\validate.cmd list
```

## M19 — budgets de performance

```powershell
.\scripts\validate.cmd m19
```

```bash
bash ./scripts/validate-m19.sh
```

`validate-m19` ne prend **pas** de version : `-Version` y est refusé. Il exige l'environnement de référence
(au moins 4 processeurs logiques, 8 GiB, disque local SSD ; un runner GitHub hébergé, dont le disque virtuel ne déclare
pas de type, est reconnu par `GITHUB_ACTIONS` et `RUNNER_ENVIRONMENT=github-hosted`, jamais un runner auto-hébergé), lance un `clean verify`, les six gates de performance
(`M19PerformanceGate`, `M19QueryPerformanceGate`, `M19TraceabilityPerformanceGate`, `M19CompositionPerformanceGate`,
`M19FullPublishPerformanceGate`, `M19PortfolioPerformanceGate`, dont aucun ne correspond aux motifs par défaut de Surefire), le packaging et le démarrage
packagé. Le workflow `nightly.yml` le lance chaque nuit sur les deux plateformes. Les switches PowerShell `-SkipPackaging` et `-SkipBenchmarks`
sont réservés au diagnostic et ne constituent jamais une qualification.

## M21 — gate durable exact-head

La baseline corrective active est `1.2.6` :

```powershell
.\scripts\validate.cmd m21 -Version 1.2.6
```

```bash
bash ./scripts/validate-m21.sh 1.2.6
```

M21 applique notamment :

```text
clean verify
Surefire written     >= 5079
Surefire generated   >= 2417
architecture         >= 1539
aggregate line coverage    >= 92.9%
aggregate branch coverage  >= 81.4%
per-module line coverage   >= 91.4%
per-module branch coverage >= 78.3%
CycloneDX SBOM
provenance
portable smoke
product/package version = 1.2.6
HEAD exact + workspace tracked clean
```

Sur les pull requests, `MORPHEUS CI` complète M21 avec le gate différentiel :

```text
changed executable lines >= 80%
changed branches         >= 70%
```

Une baseline M21 est durable quand le même SHA réussit avec les deux scripts. `MORPHEUS CI` n'exécute que `validate-m21.sh`, sur Linux ; `validate-m21.ps1` se lance en local et dans la lane nocturne `windows-validators`.

## D2 — Post-R3 Repository Hardening

Windows :

```powershell
.\scripts\validate.cmd d2 -Version 1.2.6 -BaseRef origin/main
```

Linux / WSL :

```bash
MORPHEUS_D2_BASE_REF=origin/main bash ./scripts/validate-d2.sh 1.2.6
```

D2 reste un gate **local spécialisé** :

```text
.github/workflows delta forbidden
clean verify required
Surefire written       >= testsMinimum of config/m21-quality-ratchets.properties
Surefire generated     >= generatedTestsMinimum of the same file
architecture written   >= architectureTestsMinimum of the same file
absolute line floor    >= 40.0%
absolute branch floor  >= 35.0%
dependency hygiene blocking
OWASP Dependency-Check local aggregate
portable smoke required
same SHA Windows/Linux required
```

Il n'est pas destiné à qualifier une PR qui modifie précisément les workflows GitHub ; le gate durable de ces PR reste M21, complété par `MORPHEUS Security` sur `main`.

Avant le scan, la base Dependency-Check est rafraîchie comme dans `security.yml`, puis le scan la lit avec
`-DautoUpdate=false` :

- `NVD_API_KEY` définie : rafraîchissement par l'API du NVD (`-DnvdApiKeyEnvironmentVariable=NVD_API_KEY`, la valeur
  n'est jamais passée en argument) ;
- `NVD_API_KEY` absente, ou rafraîchissement par l'API en échec : flux de données CVE du NVD, qui ne demandent pas de
  clé ;
- aucune des deux sources : le gate refuse et ne scanne pas. Contrairement au workflow, il n'y a pas de repli sur la
  base en place, qu'un poste ne sait pas dater.

Les switches/variables de skip D2 sont réservés au diagnostic et ne constituent jamais une qualification finale.

## Qualification d'une release publiée

Les validateurs `validate-*` qualifient un **commit**. Une release publiée demande une vérification
distincte, exécutée après coup et depuis une machine qui n'est pas le runner :

```bash
bash ./scripts/verify-release-provenance.sh v1.2.6
```

```powershell
.\scripts\verify-release-provenance.ps1 -Tag v1.2.6
```

Les deux variantes lisent ce que GitHub a réellement publié et échouent fermé sur : tag inatteignable
depuis `main`, asset manquant **ou inattendu**, checksum divergent, manifeste incohérent avec le tag ou
le commit, attestation de provenance non vérifiable, bundle d'attestation vide. Elles ne créent jamais
un tag, une release ni un asset.

Procédure complète et critère de clôture de l'issue #185 :
[docs/project/validation/RELEASE_QUALIFICATION.md](../docs/project/validation/RELEASE_QUALIFICATION.md).

Le dispatcher Windows sélectionne `scripts/validate-<target>.ps1`, lui transmet les arguments tels quels, et sort en échec dès que le validateur sort en échec (toujours avec le code 1, quel que soit celui du validateur).

### Essai de l'installeur publié

`verify-published-windows-installer.ps1` installe, emploie et désinstalle le Setup qu'une release a publié. Il ne construit rien.
`published-installer-trial.yml` le lance à la demande, une fois sous PowerShell 7 et une fois sous Windows PowerShell 5.1 :

```bash
gh workflow run published-installer-trial.yml --ref main -f tag=vX.Y.Z
```

Lancé à la main, il écrit dans le profil de la machine : il ne sert que sur une machine jetable, et refuse avant tout téléchargement
celle où MORPHEUS est enregistré ou a laissé un répertoire. `-UninstallRegistryKey`, `-ProfileRoot` et `-TestTimeLimits` sont réservés à ses tests :
avec eux, il ne lance que leur double, jamais un installeur réel
([page](../docs/developer/specifications/published-installer-trial.md)).

## Voie d'une pull request

`classify-pull-request-lane.py` dit si une pull request ne change que de la documentation, d'après
`config/documentation-only-paths.txt` tel que le commit de base le porte. `MORPHEUS CI` le lance sur sa jambe Windows, la
seule dont une étape en dépend ; écrit en Python, il n'a qu'une version pour les deux systèmes. Il sort toujours en
succès et écrit `lane=documentation-only` ou `lane=full` dans `GITHUB_OUTPUT` : tout doute est `full`, avec sa raison dans
le journal ([page](../docs/developer/specifications/documentation-only-change-lane.md)).

## Reprise d'une nocturne

`classify-nightly-failure.py` donne une cause à chaque job en échec de `nightly.yml` et décide si l'exécution est relancée.
`nightly-retry.yml` le lance, après avoir écrit dans un dossier ce que GitHub lui a rendu ; le script ne parle pas au réseau.
`failed` imprime les identifiants des jobs en échec ; `decide` écrit `decision=retry` ou `decision=leave` dans
`GITHUB_OUTPUT`, et la raison dans le résumé. Il sort en 0 quand il a pu juger, en 2 quand les fichiers ne le permettent pas
([page](../docs/developer/specifications/nightly-infrastructure-retry.md)).

## Tests des scripts

Les scripts de ce répertoire sont ce par quoi le dépôt tient ses gates ; ils sont eux-mêmes testés, sans construire
le produit :

```bash
python -m unittest discover -s scripts/tests
```

`MORPHEUS CI` lance cette commande sur ses deux jambes (`GateReachabilityArchitectureTest` refuse une jambe qui
cesse de le faire). Chaque jambe exécute les cas de son interpréteur : les cas `.ps1` exigent Windows PowerShell 5.1,
celui avec lequel le workflow lance les validateurs, et ne tournent donc que sous Windows ; les cas `.sh` tournent sur
les deux. En CI, un outil manquant (`bash`, `jq`, `powershell`) fait **échouer** le cas ; sur un poste de
développement il est sauté, avec sa raison.

### Comment les validateurs sont testés

`scripts/tests/validator_harness.py` fabrique un checkout : un dépôt Git temporaire qui contient les vrais
`scripts/`, les vrais POM, un faux `mvnw` qui enregistre ses arguments et ne construit rien, et les fichiers qu'un
`./mvnw clean verify` laisse derrière lui (rapports Surefire, preuve de couverture agrégée, SBOM). Un validateur trouve
le dépôt comme le parent de son propre répertoire : lancé depuis ce checkout, c'est lui qu'il valide. Chaque cas
altère **un** fichier d'un checkout qui passe, lance le vrai validateur, et vérifie le refus : code de sortie non nul,
message qui nomme la cause, aucune ligne `PASS` pour le contrôle refusé, aucun `validation-summary.txt`.

| Fichier | Ce qu'il tient |
|---|---|
| `test_validator_verdicts.py` | le contrat commun de `m21`, `d2` et `m22` à `m27`, sur le `.sh` et le `.ps1` ; pour chacun, le verdict suit les minimums écrits dans le `config/m21-quality-ratchets.properties` du checkout fabriqué (`m22` à `m27` comparaient jusqu'au 15/10/2026 aux planchers littéraux de leur date) |
| `test_validator_entry_refusals.py` | ce que `m19`, `m20`, `m28` et `r3` refusent avant d'avoir besoin d'un produit, le verdict complet de `r2`, et pour `r2` et `r3` le compte de POM qu'ils dérivent des `<module>` du POM racine |
| `test_presence_floor.py` | l'avertissement de `m21` et `d2`, `.sh` et `.ps1`, quand un compte dépasse son plancher de présence de plus de `presenceFloorMarginMaximum` (`lib/presence-floor.sh`, `lib/Test-PresenceFloor.ps1`) ; le refus que demande `validate-m20.ps1 -RefuseForgottenFloor` est dans `test_validator_entry_refusals.py` |
| `test_program_tree.py` | la photo du répertoire du programme (`lib/Get-ProgramTree.ps1`) que la fumée de l'installeur compare autour d'un refus : deux photos d'un arbre intact sont égales, tout ajout, suppression ou réécriture est refusé et nommé |
| `test_validate_dispatcher.py` | `validate.ps1` et `validate.cmd` : cibles listées, cibles refusées, arguments transmis, échec propagé |
| `test_write_build_provenance.py` | l'écrivain de provenance, `.sh` et `.ps1`, sur les mêmes cas : une branche, une tête détachée sans étiquette (`detached`), une étiquette, un SBOM absent |
| `test_surefire_totals.py` | les deux bibliothèques de comptage (`lib/Get-SurefireTotals.ps1`, `lib/surefire-totals.sh`) sur **une** liste de cas : déclarées, générées `méthode()[N]`, échecs, erreurs, sautées, module sans rapports, copie sous `.claude/worktrees` |
| `test_read_quality_ratchet.py`, `test_require_aggregate_coverage_evidence.py` | les bibliothèques de `lib/` écrites en deux langages, sur **une** liste de cas |
| `test_classify_pull_request_lane.py` | le classement d'une pull request, sur un dépôt Git temporaire : ce qui obtient la voie courte, et chaque doute qui donne la voie complète |
| `test_published_windows_installer.py` | l'essai de l'installeur publié, sous les deux PowerShell, avec un faux `gh`, un installeur factice, une clé de registre et un profil d'essai |
| `test_script_inventory.py` | l'inventaire : tout script est lancé par quelque chose, et exécuté par un test ou excusé par son nom |

Ce qu'un faux build peut prouver est borné : rien ici ne dit que Maven, le packaging ou l'installeur fonctionnent. Le
packaging est sauté par le switch de chaque validateur ; `test_script_inventory.py` dit, cible par cible, la partie
qu'aucun test n'atteint (`NOT_REACHED_BY_A_TEST`).

### Compter les exécutions Surefire

Les comptes de présence d'un validateur viennent d'**une** implémentation par langage, jamais d'une copie :
`lib/Get-SurefireTotals.ps1` (`Get-SurefireTotals`, `Get-SurefireReportFiles`, `Get-DeclaredReactorModules`) et
`lib/surefire-totals.sh` (`surefire_totals`, qui appelle un seul programme Python par `morpheus_python`). Elles ne lisent
que `<racine>/<module déclaré>/target/surefire-reports/TEST-*.xml`, les `<module>` du POM racine : une copie de travail
sous `.claude/worktrees/` n'est donc jamais comptée. Elles rendent les exécutions écrites, générées (`méthode()[N]`),
les échecs, erreurs, sautées et le nombre de suites. `validate-m21.*` et `validate-d2.*` publient en plus le nombre de
sautées sans le retrancher des comptes. Le compte des POM de `validate-d2.*`, `validate-r2.*` et `validate-r3.*` compare
les POM que Git suit aux modules déclarés. `RepositoryTreeOwnershipTest` refuse, dans `scripts/`, une copie du motif
`\[[0-9]+\]` hors de ces deux bibliothèques et le parcours récursif de la racine du dépôt.

### Ajouter un cas

Dans `VerdictContract` (ou la classe propre à une cible), ajouter un scénario `given_<nom>(checkout, validate)` qui
altère le checkout, et un test qui appelle `self.refused("<nom>", "<le message attendu>")`. Le cas tourne alors contre
le `.sh` et le `.ps1` de chaque cible du contrat, sans autre changement. Les scénarios d'une classe sont joués une
fois, en parallèle, chacun dans son checkout.

Pour une bibliothèque de `lib/` écrite en deux langages, ajouter une ligne à la table `CASES` : elle est exécutée
contre les deux implémentations.

### Ajouter, retirer ou excuser un script

Tout fichier de test déclare ce qu'il exécute dans `SCRIPTS_UNDER_TEST`. Un script ajouté sans test, ou que plus
rien ne lance, fait échouer `test_script_inventory.py`, qui le nomme. Il n'y a pas d'exception silencieuse :

- est lancé ce que nomme un workflow, ou un script lui-même lancé ; une page de documentation ne lance rien ;
- un point d'entrée qu'une personne lance à la main (la vérification de provenance d'une release publiée) est
  inscrit dans `LAUNCHED_BY_HAND`, avec la raison, et doit être nommé par une page courante ; ce qu'il nomme est
  lancé à son tour ;
- un script qu'aucun workflow, script lancé ou point d'entrée manuel ne nomme est inscrit dans `NOT_LAUNCHED`, avec
  la raison pour laquelle il est conservé ;
- un script qu'aucun test n'exécute est inscrit dans `NOT_RUN_BY_A_TEST`, avec la raison ;
- une entrée qui vise un script désormais lancé, testé ou supprimé fait échouer le test : elle se retire.

Une mention dans un commentaire ne lance rien, et un test qui lit un script sans l'exécuter ne le teste pas. La
déclaration `SCRIPTS_UNDER_TEST` est confrontée au code du test : un validateur doit être la cible d'une classe que le
harnais génère, une bibliothèque doit être nommée par un validateur que le module exécute, et tout autre script doit
apparaître dans une chaîne du code, hors de la déclaration et des docstrings. Que cette chaîne atteigne un processus
dans chaque cas, ce sont les cas eux-mêmes qui l'assertent.

Chaque validateur est conservé et lancé par un workflow sur sa propre plateforme. Ceux qu'aucun autre workflow ne
lance tournent chaque nuit dans `nightly.yml` : la lane `validators-without-a-lane` exécute les `.sh` (`d2`, `m22` à
`m26`, `r3`, et par la chaîne de `r3`, `m28`, `r2`, `m27`), la lane `windows-validators` les `.ps1` de `d2`, `m21`,
`m22` à `m26` et `r3`, par le dispatcher `validate.cmd`, qui tourne ainsi pour de vrai lui aussi.
`validate-m21.ps1` est dans cette lane et non sur la jambe Windows de `MORPHEUS CI` : cette jambe fait déjà un
`clean verify` complet, par la chaîne de `validate-m28.ps1` ou, pour une pull request de documentation seule, à sa place,
et la jambe Linux y tient le contrat de `m21` sur chaque
PR. `GateReachabilityArchitectureTest` refuse un validateur qu'aucun workflow ne lance.

```bash
python scripts/tests/test_script_inventory.py     # imprime la table : lancé par, exécuté par, non atteint
```

Les documents et validateurs de preuve historiques (R2/R3/milestones) peuvent conserver les versions réellement exécutées à l’époque. Les guides et gates actifs utilisent `1.2.6`.
