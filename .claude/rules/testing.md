# Règles — Tests & Gates

## ⚠️ Coverage : ne jamais faire confiance à un chiffre codé en dur ici

**Source de vérité unique et vivante** : `config/m21-quality-ratchets.properties`.
Ce fichier a déjà changé plusieurs fois sans que cette page ne soit mise à jour — trois
sources différentes du repo (`rules/testing.md`, `rules/governance.md`, `docs/README.md`)
citaient chacune un chiffre différent au 31/08/2026. **Avant toute décision de gouvernance
ou de coverage, relire le fichier properties, pas cette page.**

Valeur constatée en lisant `config/m21-quality-ratchets.properties` (15/12/2026) :

| Clé | Valeur constatée |
|---|---|
| `testsMinimum` | 3801 (exécutions de méthodes déclarées) |
| `generatedTestsMinimum` | 1872 (exécutions générées par une fabrique) |
| `architectureTestsMinimum` | 1141 (exécutions déclarées du module d'architecture) |
| `aggregateLineCoverageMinimum` | 0.929 (92.9%) |
| `aggregateBranchCoverageMinimum` | 0.814 (81.4%) |
| `perModuleLineCoverageMinimum` | 0.914 (91.4%) |
| `perModuleBranchCoverageMinimum` | 0.783 (78.3%) |

## Deux mesures de présence : déclarées et générées

Deux questions se posent à la présence des tests : des tests ont-ils été supprimés, et la matrice d'options de la CLI
a-t-elle changé ? Un total Surefire ne peut répondre qu'à l'une des deux. Les validateurs comptent donc deux grandeurs,
**de somme égale au total Surefire** (ADR-0089) :

- une exécution **déclarée** est l'unique exécution d'une méthode de test : nom nu dans le rapport, borne `testsMinimum` ;
- une exécution **générée** vient d'une fabrique (`@TestFactory`) ou de toute source à plusieurs invocations par méthode
  (`@ParameterizedTest`, `@RepeatedTest`, `@TestTemplate`) : Surefire la nomme `méthode()[N]`, borne
  `generatedTestsMinimum`. Aucune liste de classes n'est tenue : un test paramétré ajouté plus tard est compté comme
  généré de lui-même.

`validate-m21.*` et `validate-d2.*` comparent chaque compte à **sa** clé et nomment la clé dans le refus ; aucun ne se
compare à l'autre clé ni à leur somme. `validate-m22.*` à `validate-m27.*` comparent le compte déclaré à `testsMinimum`.
`architectureTestsMinimum` borne les exécutions déclarées du module d'architecture.

**Gouvernance des deux clés.** `testsMinimum` ne fait que monter. `generatedTestsMinimum` suit la matrice d'options : il
peut baisser dans le lot qui retire l'option ou la commande qui produisait ces exécutions, et ce lot le dit dans sa
description de PR ; sinon il ne fait que monter lui aussi. Aucun test ne distingue une réduction justifiée d'une
réduction injustifiée — ce que le build garantit est qu'elle est refusée sous son propre nom. Ne jamais compter un
ratchet de présence par `grep -c '@Test'` : une annotation n'est pas une exécution.

**Une fabrique qui ne génère rien échoue.** Chaque `@TestFactory` passe son flux par `GeneratedCases.nonEmpty` (module
`morpheus-cli`, qui seul en porte), et `TestFactoryAssertsItsSourceTest` refuse une fabrique qui ne le fait pas. Une
fabrique ajoutée ailleurs porte sa propre assertion `assertFalse(…isEmpty())` : la règle la reconnaît.

## Deux échelles de couverture, deux jeux de seuils

Deux gates mesurent la couverture et ne mesurent **pas la même grandeur**. Jusqu'au 09/09/2026 ils lisaient les deux mêmes clés et écrivaient le même fichier de preuve, donc un seuil qualifié sur une échelle gouvernait l'autre :

| Gate | Rapport lu | Clés | Preuve écrite |
|---|---|---|---|
| `AggregateCoverageGateTest` (`morpheus-coverage-report`) | `jacoco-aggregate` (mesure canonique, fusionne l'exécution cross-module des tests d'architecture) | `aggregate*` | `target/m21-aggregate-coverage-summary.txt` (`coverageScope=aggregate`) |
| `CoverageQualityGateTest` (`morpheus-architecture-tests/.../m21/`) | somme des `*/target/site/jacoco/jacoco.xml`, module de tests d'architecture exclu | `perModule*` | `target/m21-per-module-coverage-summary.txt` (`coverageScope=per-module`) |

`CoverageScaleSeparationTest` fait échouer le build si un gate lit une clé, un rapport ou une preuve de l'autre échelle, et prouve que les validateurs `validate-m21.*` refusent une preuve dont la première ligne n'est pas `coverageScope=aggregate`. **Ne jamais comparer un ratio par module à un seuil agrégé, ni l'inverse.**

**Même population, attribution différente.** Les deux échelles portent sur les mêmes modules — tout module du réacteur qui porte une classe sous `src/main/java`, **outillage de vérification compris** (`morpheus-store-memory`, `morpheus-provider-synthetic`, `morpheus-provider-testkit`, `morpheus-provider-reference`) — et ne diffèrent que par les exécutions autorisées à créditer une ligne. `AggregateCoverageGateTest` dérive cette population du POM racine, refuse un rapport agrégé qui en mesure une autre, et la nomme dans sa preuve (`population=`). Garder l'outillage dans le dénominateur est un choix : mesuré le 11/09/2026, il déplace le ratio agrégé de 0,15 point, et l'en retirer laisserait `AGGREGATE_QUALIFIED_*` plafonner une population sur laquelle il n'a jamais été mesuré.

La décision et ses raisons — séparation des échelles, population commune, maintien de l'outillage, exigences d'une hausse de plafond, crédit emprunté — sont consignées dans **ADR-0167** (`docs/architecture/adr/GEN-0167-deux-echelles-de-couverture-un-seuil-par-module-tenu-dans-une-bande-et-le-credit-emprunte.md`). La lire avant de toucher à une clé, à un plafond qualifié, à la population ou au maximum du crédit emprunté.

### Un seuil propre à chaque module, à côté du cliquet total

Le cliquet `perModule*` juge la **somme** des rapports : un module qui cesse de se tester s'y dilue. `CoverageQualityGateTest#everyModuleOfThePopulationHoldsItsOwnFloor` juge donc aussi le rapport propre de chaque module de la population contre `max(plancher D2, seuil du module)`, lignes et branches séparément, et refuse en une fois tous les modules en défaut avec le remède : un test **dans ce module**. Le cliquet total reste en vigueur, dans sa propre méthode.

- **Source unique** : `config/m21-per-module-coverage-floors.properties`, deux clés par module (`<artifactId>.lineCoverageMinimum`, `<artifactId>.branchCoverageMinimum`). Ne recopier aucune valeur ailleurs.
- **Population** : celle que le gate dérive du POM. Un module ajouté arrive avec ses deux clés au plancher D2 dans le même changement ; un module retiré ou renommé emporte ses clés. `theFloorFileDeclaresEveryModuleOfThePopulationAndNoOther` refuse une clé manquante ou orpheline sans build.
- **Fenêtre** : `CoverageQualificationEvidenceTest#everyModuleFloorStaysInsideItsQualifiedWindow` admet un seuil qui laisse sous la plus basse mesure conservée du module au moins trois et au plus neuf fois sa dispersion — la plus grande de son écart entre résumés conservés et de sa référence, celle de l'échelle multipliée par la part du module dans la population de la grandeur, arrondie à l'unité supérieure. Le plancher D2 est admis quand aucun seuil plus haut ne tient dans cette bande ; un module que la preuve conservée ne porte pas reste au plancher. Un seuil abandonné sous la bande est refusé, et le refus nomme le plus petit seuil admis. Les ratchets et les plafonds d'échelle gardent la référence entière.
- **Séparation** : seul le gate par module lit ce fichier ; `CoverageScaleSeparationTest` le refuse au gate agrégé et au gate du crédit emprunté.
- **Jamais** baisser un seuil de module pour faire passer un build ; une baisse liée à du code retiré se justifie dans la PR.

### Le crédit emprunté : une troisième grandeur, pas une échelle

Pour chaque module de la population, `BorrowedCoverageGateTest` (`morpheus-coverage-report`) compte les lignes et les branches que le rapport agrégé couvre et que le rapport propre du module ne couvre pas : ce que sa couverture doit aux tests qui vivent ailleurs. Il écrit `target/m21-borrowed-coverage-summary.txt` (`coverageScope=borrowed-credit`, une ligne par module) et tient deux propriétés :

- la liste **exacte** des classes entièrement empruntées (lignes exécutables, aucune couverte par le module, au moins une par l'agrégé) : une classe non listée échoue en se nommant, une classe listée qui a gagné un test de son module échoue jusqu'à ce que son entrée parte. La liste ne fait que rétrécir ;
- un **maximum** du total, `borrowedLineCreditMaximum` / `borrowedBranchCreditMaximum`. C'est l'inverse d'un ratchet : il ne fait que **baisser**, il est qualifié sur la plus **haute** mesure exact-head des deux plateformes, et le gate refuse un maximum sous cette mesure comme un maximum à plus de trois fois la dispersion de référence au-dessus.

Ce n'est pas une échelle : aucun seuil de couverture n'en est dérivé, et elle n'est dérivée d'aucun. `CoverageScaleSeparationTest` refuse qu'un gate lise les clés ou la preuve d'une autre grandeur. Faire baisser le crédit, c'est écrire un test **dans le module qui porte la ligne** ; un test sous `morpheus-architecture-tests` le fait monter.

Chaque gate applique **deux** niveaux :

| Niveau | Line | Branch | Rôle |
|---|---|---|---|
| Plancher D2 | 0.40 | 0.35 | Minimum absolu historique, asserté texto par `D2RepositoryHardeningArchitectureTest` |
| **Ratchet qualifié (actif)** | *voir `config/m21-quality-ratchets.properties`* | *idem* | Baseline mesurée la plus récente |

Le gate applique `max(plancher, ratchet)`.

- Un ratchet ne doit **jamais** être affaibli : `assertTrue(minLineRatio >= D2_MIN_LINE_RATIO, ...)` est lui-même asserté dans `CoverageQualityGateTest`
- Un ratchet ne doit **jamais** dépasser la baseline qualifiée **de sa propre échelle** : `PER_MODULE_QUALIFIED_LINE_RATIO` / `PER_MODULE_QUALIFIED_BRANCH_RATIO` dans `CoverageQualityGateTest`, `AGGREGATE_QUALIFIED_LINE_RATIO` / `AGGREGATE_QUALIFIED_BRANCH_RATIO` dans `AggregateCoverageGateTest` (valeurs à relire dans les sources, cf. `rules/meta.md`)
- `D2RepositoryHardeningArchitectureTest#coverageRatchetCannotSilentlyReturnToTheD2Floor` vérifie que
  `CoverageQualityGateTest.java` **ne contient pas** les chaînes `LINE_RATCHET = 0.40d` / `BRANCH_RATCHET = 0.35d`
  (le ratchet ne doit jamais être recodé en dur à la valeur plancher D2) et lit bien
  `config/m21-quality-ratchets.properties`
- Le gate **dérive** la population attendue au lieu de la compter : tout module déclaré dans les
  `<modules>` du POM racine qui porte au moins une classe sous `src/main/java` doit avoir produit son
  `target/site/jacoco/jacoco.xml`. Aucun seuil n'est écrit en dur — le compte observé (**16** au
  10/09/2026, sur un `clean verify` réel) est un constat, pas une constante : déclarer un module le rend
  obligatoire du même geste, et les deux modules sans sources principales
  (`morpheus-architecture-tests`, `morpheus-coverage-report`) sont *expliqués* par la règle au lieu d'être
  exclus par leur nom. L'ancienne garde `>= 8` se trompait dans le sens permissif : retirer un module
  retire ses lignes manquées avec ses lignes couvertes, donc un module moins bien couvert que la moyenne
  **faisait monter** le ratio en disparaissant.
- Ce gate exige donc un `./mvnw clean verify` complet **préalable** — il n'a jamais su conclure d'un arbre
  fraîchement nettoyé, et il refuse désormais aussi un réacteur à moitié construit. Le refus **nomme** les
  modules manquants et sépare les deux causes : jamais construit par cette invocation (erreur
  d'invocation, relancer le réacteur) ou construit sans produire de rapport (régression du module).

### Pourquoi le ratchet plafonne sous la mesure réelle

Les constantes `*_QUALIFIED_LINE_RATIO` / `*_QUALIFIED_BRANCH_RATIO` plafonnent le ratchet de leur
échelle, et leur commentaire impose qu'ils soient qualifiés sur **la plus basse mesure
reproductible des deux plateformes**, jamais sur la meilleure : Linux et Windows exécutent le
même nombre de tests, mais certains no-opent hors de leur OS, donc Linux couvre légèrement
moins de lignes à nombre de tests identique.

Relever le plafond exige donc une preuve Linux **et** Windows, citée dans le commentaire.
Mesure du 15/09/2026 sur `develop` à `a1fc0a8d`, runners GitHub, deux runs complets par plateforme
(le run `push` de `develop` et le run `pull_request` de la PR de promotion, même SHA ; preuve lue dans
l'artefact `m21-integrity-<OS>` de chaque run) :

```text
Windows   64,5952 % / 64,5987 % lignes   56,3942 % / 56,4040 % branches
Linux     64,5143 % / 64,5495 % lignes   56,2964 % / 56,3453 % branches   <- plafond sur la plus basse
```

Les runners CI sont une source recevable : ce sont les mêmes que ceux des checks requis. Leurs artefacts expirent :
la preuve de la qualification en vigueur est donc **gardée dans `config/coverage-qualification/`** (un résumé par run
et par échelle, `evidence.tsv` pour la plateforme, le run et le commit), et `CoverageQualificationEvidenceTest`
exige que chaque plafond soit égal au plus bas ratio de son échelle dans ces fichiers. Relever un plafond remplace
cet ensemble dans le même changement. Le plafond précédent (62,5013 % / 53,7997 %, 08/09/2026) était dépassé
depuis le 09/09.

Le **ratchet** se place délibérément *sous* le plafond, pas dessus : les deux runs Linux de ce SHA ont
différé de 10 lignes et 5 branches couvertes, les deux plateformes de 24 lignes et 11 branches, donc un
ratchet collé à la mesure transformerait une variation ordinaire en échec de build. `0.640 / 0.560`, relevé le 16/09/2026 depuis
`0.620 / 0.535`, laisse **146 lignes et 30 branches** de marge sur l'échelle par module — soit 6,1 fois la
variation inter-plateforme en lignes, mais seulement 2,8 fois en branches. **C'est la branche qui est serrée,
pas la ligne** : un relèvement ultérieur dans ce plafond doit traiter les deux clés séparément, et rien
n'oblige à les faire bouger ensemble (ADR-0167 interdit seulement de les aligner sur une moyenne). L'échelle agrégée compte une autre population
de lignes et sa marge se lit dans `AggregateCoverageGateTest`.

Le 22/09/2026 la seule clé ligne passe de `0.640` à `0.642`, dans le même plafond et sans mesure nouvelle :
la marge devient **89 lignes**, 3,7 fois la dispersion inter-plateforme ; la clé branche reste à `0.560` et
garde ses **30 branches** (2,8 fois). La population par module, relue ce jour-là sur les artefacts
`m21-integrity-Linux` des deux runs de `develop` à `e8e0f0ca`, compte 28 352 lignes et 10 212 branches —
82 lignes de moins qu'au 15/09, ce qui ne déplace aucune des deux marges d'une unité.

Le même jour, le plafond par module est **requalifié** : la mesure dépassait celui du 15/09 sur les deux clés.
Quatre preuves exact-head de `e8e0f0ca` (runs `35756505624` `push` et `35756512657` `pull_request`,
`coverageScope=per-module`, `reports=16`, même population sur les quatre) :

```text
Windows   64,9831 % / 64,9831 % lignes   57,3051 % / 57,3051 % branches
Linux     64,9302 % / 64,9302 % lignes   57,2464 % / 57,2366 % branches   <- plafond sur la plus basse
```

Dispersion : 0 ligne / 1 branche entre les runs Linux, 15 lignes / 7 branches entre plateformes, dans celle
du 15/09 (24 / 11), qui reste la référence des marges. Les deux ratchets montent **séparément**, chacun au
plus haut millième qui garde trois fois cette dispersion : ligne `0.646` (**93 lignes**, 3,9 fois), branche
`0.569` (**34 branches**, 3,1 fois).

Le 09/10/2026, les **deux** plafonds sont requalifiés sur `develop` à `8e3fda5a` (runs `37925178678`
`push` et `37925186306` `pull_request`, mêmes populations sur les quatre : 29 245 lignes, 10 326 branches) :

```text
par module  Windows  69,4888 % / 69,4888 % lignes   61,6502 % / 61,6308 % branches
            Linux    69,4341 % / 69,4409 % lignes   61,5727 % / 61,5921 % branches   <- plafond
agrégée     Windows  90,3539 % / 90,3539 % lignes   76,1670 % / 76,1476 % branches
            Linux    90,3026 % / 90,3060 % lignes   76,1089 % / 76,1089 % branches   <- plafond
```

Dispersion : 16 lignes / 8 branches par module, 15 / 6 en agrégé, toutes deux dans la référence 24 / 11 du
15/09, contre laquelle les quatre clés sont dimensionnées, chacune au plus haut millième qui en garde trois
fois : par module `0.691` (**97 lignes**) et `0.612` (**38 branches**), agrégé `0.900` (**88 lignes**) et
`0.757` (**42 branches**). Les ratchets de présence montent avec eux, `3820 / 585` pour 3 830 / 590
exécutions identiques sur les quatre runs, la marge de 10 / 5 du 08/09.

Le 28/10/2026, les **deux** plafonds sont requalifiés à `61198c68`, tête de la PR #570 (run `40604205899`
`pull_request` et run `40604205079` `workflow_dispatch` de la même branche, mêmes populations sur les quatre :
29 696 lignes, 10 112 branches) :

```text
par module  Windows  71,5147 % / 71,5113 % lignes   62,9055 % / 62,8956 % branches
            Linux    71,4642 % / 71,4709 % lignes   62,8560 % / 62,8758 % branches   <- plafond
agrégée     Windows  91,5275 % / 91,5275 % lignes   77,7690 % / 77,7690 % branches
            Linux    91,4837 % / 91,4871 % lignes   77,7195 % / 77,7393 % branches   <- plafond
```

Dispersion : 15 lignes / 5 branches par module, 13 / 5 en agrégé, dans la référence 24 / 11. Chaque clé monte au plus
haut millième qui en garde trois fois : par module `0.712` (**78 lignes**) et `0.625` (**36 branches**), agrégé `0.912`
(**84 lignes**) et `0.773` (**42 branches**). `architectureTestsMinimum` passe à `813`, dix sous les 823 exécutions
identiques des quatre runs.

Le 29/10/2026, les trois ratchets de présence montent, sans toucher à la couverture : `2876 / 1819 / 836`, dix
sous les 2 886 / 1 829 / 846 exécutions identiques des quatre runs de `develop` à `63e6f1cb` (run `40875102300`
`push`, run `40870856270` `pull_request` de la PR #584, mêmes sources), Linux et Windows.

Le 07/11/2026, `testsMinimum` et `architectureTestsMinimum` passent à `3556 / 1058`, dix sous les 3 566 / 1 068
exécutions identiques des quatre runs de `dbd65062` (runs `42306627340` et `42311778667`, Linux et Windows) ;
`generatedTestsMinimum` reste à `1819`, déjà dix sous les 1 829. Le cliquet d'architecture était resté 222 exécutions
sous sa marge de dix : un plancher oublié.

Le 30/10/2026, le seul plafond **par module** est requalifié à `d3580dc9`, tête de la PR #597 (run `41107774651`
`pull_request` et run `41107784162` `workflow_dispatch`, mêmes populations sur les quatre : 29 922 lignes, 10 198
branches), après les tests que `morpheus-application` a gagnés dans son propre module (AUD-TRV-02) :

```text
par module  Windows  90,2480 % / 90,2480 % lignes   77,4760 % / 77,4858 % branches
            Linux    90,2012 % / 90,2045 % lignes   77,4564 % / 77,4564 % branches   <- plafond
```

Dispersion : 14 lignes / 3 branches, dans la référence 24 / 11. Ligne `0.899` (**90 lignes**), branche `0.771`
(**36 branches**). L'échelle agrégée n'est pas requalifiée : sa clé et son plafond restent ceux du 28/10.

Le 03/11/2026, le plafond **agrégé** est requalifié à la même tête `d3580dc9` que le par module, sur les mêmes runs
`41107774651` et `41107784162` (mêmes populations sur les quatre : 29 922 lignes, 10 198 branches). Les deux échelles
d'une qualification se mesurent à une seule tête, sans quoi leur écart additionne une dérive entre deux commits ;
`CoverageQualificationEvidenceTest` refuse deux échelles conservées à deux têtes (AUD-TST-22) :

```text
agrégée     Windows  92,9216 % / 92,9216 % lignes   81,2022 % / 81,2120 % branches
            Linux    92,8748 % / 92,8815 % lignes   81,1728 % / 81,1826 % branches   <- plafond
```

Dispersion : 14 lignes / 4 branches, dans la référence 24 / 11. Ligne `0.926` (**82 lignes**), branche `0.808`
(**38 branches**). Le par module n'est pas touché.

Le 07/11/2026, les **deux** plafonds sont requalifiés à `dbd65062`, merge de la PR #616, sur deux runs
`workflow_dispatch` de `develop` (`42306627340`, `42311778667` ; le run `push` du même SHA a été annulé par le groupe de
concurrence de `ci.yml`), mêmes populations sur les quatre : 29 900 lignes, 10 148 branches. Les résumés par module
portent pour la première fois les compteurs de chaque module, et chaque seuil de module est posé dans sa fenêtre :

```text
par module  Windows  90,4348 % / 90,4448 % lignes   77,6902 % / 77,7099 % branches
            Linux    90,4147 % / 90,4147 % lignes   77,6803 % / 77,6803 % branches   <- plafond
agrégée     Windows  93,1171 % / 93,1271 % lignes   81,4643 % / 81,4840 % branches
            Linux    93,0970 % / 93,0970 % lignes   81,4348 % / 81,4446 % branches   <- plafond
```

Dispersion : 9 lignes / 3 branches par module, 9 / 5 en agrégé, dans la référence 24 / 11. Chaque clé monte au plus
haut millième qui en garde trois fois : par module `0.901` (**94 lignes**) et `0.773` (**38 branches**), agrégé `0.928`
(**88 lignes**) et `0.811` (**33 branches**).

**Cette marge est exécutable** : `CoverageQualificationEvidenceTest#everyCoverageRatchetKeepsThreeTimesTheSpreadUnderTheLowestKeptMeasurement`
la calcule sur `config/coverage-qualification/` — plus basse mesure conservée moins ce qu'exige le ratchet, en lignes
et en branches — et refuse un ratchet qui garde moins de trois fois la plus grande des deux dispersions, celle des runs
conservés ou la référence 24 / 11. Au plus haut millième admis, la marge restante est nulle : la hausse suivante passe
par une requalification. Les champs `lineRatchet`, `branchRatchet` et `qualified*Baseline` des résumés conservés sont
ceux du commit mesuré ; aucun test ne les lit.

Le 15/12/2026, les **deux** plafonds et le crédit emprunté sont requalifiés à `e9f6ea9f`, merge de la PR #673, sur
quatre runs de `main` (`49630298449` `push` et `49636048227` `workflow_dispatch`, Linux et Windows), mêmes populations
sur les quatre : 30 263 lignes, 10 296 branches. La couverture par module vaut 91,6499 % / 78,7587 % au plus
bas (Linux), l'agrégée 93,2029 % / 81,7599 %, et le crédit emprunté tombe de 801 / 380 à 470 / 309 (le plus haut des
quatre résumés), les tests que `morpheus-store-sqlite` et ses voisins ont gagnés dans leur propre module ayant retiré
ce crédit. Les résumés des trois grandeurs sont conservés sous `config/coverage-qualification/`. Les quatre runs
exécutent 3 811 écrites, 1 882 générées et 1 151 exécutions d'architecture, identiques sur les deux plateformes.

```text
par module  Windows  91,7127 % / 91,7160 % lignes   78,8656 % / 78,8850 % branches
            Linux    91,6499 % / 91,6598 % lignes   78,7782 % / 78,7587 % branches   <- plafond
agrégée     Windows  93,2624 % / 93,2657 % lignes   81,8570 % / 81,8765 % branches
            Linux    93,2029 % / 93,2128 % lignes   81,7599 % / 81,7599 % branches   <- plafond
emprunté    Windows  469 / 469 lignes   308 / 308 branches
            Linux    470 / 470 lignes   307 / 309 branches   <- plafond (le plus haut)
```

Chaque ratchet monte au plus haut millième qui garde trois fois la plus grande dispersion : par module `0.914` et
`0.783`, agrégé `0.929` et `0.814`. Les trois ratchets de présence passent à `3801 / 1872 / 1141`, dix sous les
exécutions mesurées. Les deux maxima du crédit emprunté descendent à `542 / 342`, le haut de leur fenêtre.

Une session qui ne dispose que d'une plateforme ne peut relever que le ratchet, dans la marge
déjà qualifiée ; elle ne touche pas au plafond.

Une requalification garde tels quels les résumés écrits par les gates. Ceux de l'échelle par module portent les
compteurs de chaque module (`module.<artifactId>.*`) : `CoverageQualificationEvidenceTest` exige qu'ils fassent les
totaux et que chaque résumé porte le même ensemble de modules, puis lit dans ces compteurs la fenêtre de chaque seuil de
module. Les deux échelles se requalifient à une seule tête ; les seuils de module se posent après les plafonds, chacun
dans sa fenêtre.

**Ne jamais baisser un ratchet pour faire passer un build.** Écrire les tests manquants.

**Si tu modifies `config/m21-quality-ratchets.properties`** (hausse justifiée par une
preuve reproductible), répercute immédiatement les nouvelles valeurs dans la table en tête de ce fichier — une
ligne `` | `clé` | valeur | `` est comparée au fichier par `GovernanceSurfaceCoherenceTest`, qui échoue tant
qu'elle ne suit pas — et dans `docs/README.md`. Voir `rules/meta.md`.

## TOUJOURS

- Écrire un test de reproduction qui échoue **avant** de corriger un bug
- JUnit 5 (Jupiter) exclusivement — le projet est sur `junit-bom` (voir `rules/build.md` pour la version exacte, elle évolue)
- Utiliser `morpheus-store-memory` ou `morpheus-provider-synthetic` en test ; jamais SQLite en unitaire. Exception : dans `morpheus-application`, dont ces deux modules dépendent, une dépendance de test serait un cycle du réacteur — ses tests implémentent à la main les ports qu'ils lisent, chaque double réduit à ce que son test lit
- Utiliser les fixtures de `experiments/m0/fixtures/` (`openspec-basic`, `synthetic-basic`)
- Trouver la racine du dépôt et une fixture M0 par la classe `RepositoryRoot` du module de test (`locate()`,
  `fixture(name)`) : jamais de remontée privée depuis le répertoire de travail, quel que soit son nom.
  `RepositoryRootOwnershipTest` refuse la copie et garde identiques les propriétaires des modules
- Parcourir tout l'arbre du dépôt par `RepositoryTree.files(root)` (`morpheus-architecture-tests`), qui écarte les
  sorties générées, `.claude/worktrees/` et tout répertoire portant son propre `.git` : une copie d'espace de travail
  y faussait le compte des POM. `RepositoryTreeOwnershipTest` refuse un `Files.walk`/`find`/`walkFileTree` de la
  racine ailleurs, dans les sources de test de tous les modules
- Vérifier la parité de persistance quand un store change : les tests `*PersistenceParityTest`
  exigent un comportement identique entre `store-memory` et `store-sqlite`
- Construire `morpheus-provider-reference` **avant** les tests d'architecture — M22 charge son JAR depuis `target/`
- Tester un cas d'échec par `assertThrows` **et** une assertion sur le message ou le code de rejet — un échec
  pour une autre raison ne doit pas faire passer le test. `RefusalTestEvidenceArchitectureTest` le tient pour tout
  `assertThrows` sur un type que le dépôt ne déclare pas (`IllegalArgumentException`, `NullPointerException`,
  `AssertionError`…) : le résultat doit être passé à un appel, retourné, ou lié à un nom que la méthode relit.
  Ce que la règle prouve, c'est qu'une assertion a **pu** être écrite, pas qu'elle compare le bon message — la revue
  le lit. Un type du projet n'est pas concerné (il porte sa raison), et une exception sans message (collection
  immuable, JDK) s'assert par sa cause ou son origine, jamais par `null`

## JAMAIS

- Jamais de champ `static` mutable partagé entre tests
- Jamais affaiblir un ratchet de coverage ni un budget de performance
- Jamais mocker SQLite — utiliser le store mémoire
- Jamais JUnit 4 (`org.junit.Test`, `@RunWith`, `@Rule`)
- Jamais `@Disabled` sans commentaire justificatif + ticket
- Jamais casser un gate passant (M19–M28, D2) — c'est un bloqueur prioritaire

## Anatomie d'un gate milestone

Chaque milestone livre un quadruplet **obligatoire** (asserté par le test lui-même) :

```
morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m<N>/   ← suite ArchUnit
scripts/validate-m<N>.ps1  +  scripts/validate-m<N>.sh                     ← dual-platform
docs/project/roadmap/M<N>_EXECUTION.md                                             ← plan
docs/project/validation/VALIDATION_M<N>.md                                         ← preuve
```

Un milestone sans ses 4 artefacts est incomplet — `McpClientIntegrationArchitectureTest#validationAndUserDocumentationArePartOfTheContract` le vérifie explicitement.

## Budgets de performance (M19)

`M19PerformanceGate`, `M19QueryPerformanceGate`, `M19CompositionPerformanceGate`,
`M19TraceabilityPerformanceGate`, `M19FullPublishPerformanceGate` sont des budgets **prédéclarés**
sur fixtures larges déterministes (ADR-0085). Leurs noms ne correspondent à aucun motif Surefire : `clean verify` ne les
exécute **pas**. Une régression de perf casse la lane nocturne `M19 performance budgets` de `nightly.yml` (Linux et Windows,
via `validate-m19`), qui ne tourne seule qu'une fois ce workflow sur `main` — avant cela, `workflow_dispatch` ou
`scripts\validate.cmd m19` (sans `-Version`). `GateReachabilityArchitectureTest` refuse une classe de test hors sélection
Surefire qu'aucun validateur lancé par un workflow ne nomme.

## Fixtures disponibles

`experiments/m0/fixtures/` contient les jeux de données déterministes utilisés par les tests :
`openspec-basic`, `openspec-partial`, `openspec-state-matrix`, `openspec-unsupported-schema`,
`synthetic-basic`, plus `identity-scenarios.json` pour les cas d'identité scopée par provider.
Réutiliser ces fixtures plutôt qu'en inventer de nouvelles ad hoc — elles sont déjà
référencées par plusieurs suites et servent de baseline de non-régression.

## Commandes

```bash
./mvnw clean verify                                              # reactor complet + coverage
./mvnw test -pl morpheus-architecture-tests                      # tous les gates
./mvnw test -pl morpheus-architecture-tests -Dtest=*M28*         # gate M28
./mvnw test -pl morpheus-architecture-tests -Dtest=CoverageQualityGateTest    # échelle par module (après un clean verify : refuse un rapport plus ancien que les sources)
./mvnw verify                                                                 # échelle agrégée : son gate est lié à verify, default-test est ignoré dans morpheus-coverage-report
```
