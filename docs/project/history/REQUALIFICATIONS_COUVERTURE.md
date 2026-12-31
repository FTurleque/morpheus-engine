# Requalifications de couverture — relevé daté

Mesures et raisonnements de chaque hausse de ratchet ou de plafond, du 15/09/2026 au 15/12/2026, transcrits tels qu'ils ont
été écrits à leur date dans les règles de test. Ce relevé ne se met pas à jour et ne fait pas autorité : les valeurs en
vigueur sont dans `config/m21-quality-ratchets.properties`, leur preuve dans `config/coverage-qualification/`, les règles
dans `.claude/rules/coverage.md`. Un « plafond précédent » ou un « dans le même plafond » se lit à la date du paragraphe.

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
n'oblige à les faire bouger ensemble (docs/developer/QUALITY_BUDGETS.md interdit seulement de les aligner sur une moyenne). L'échelle agrégée compte une autre population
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

Le 31/12/2026, les seuls ratchets de présence sont relevés de `3801 / 1872 / 1141` à `5071 / 2417 / 1538`, dix sous la
mesure. Un `clean verify` vert sous Windows et un sous Linux (WSL), sur le commit b0e1555af d'une branche de campagne,
exécutent les mêmes comptes : 5 081 écrites, 2 427 générées et 1 548 exécutions d'architecture ; sautés, 30 sous Windows
et 31 sous Linux, dont 0 et 2 dans le module d'architecture. Aucun ratchet de couverture, aucun plafond et aucun maximum
du crédit emprunté ne change.

À la même date, les planchers des exécutions déclarées montent de `5071 / 1538` à `5079 / 1539`, dix sous la mesure d'un
`clean verify` vert sous Windows sur la branche fix/post-merge-1227 : 5 089 écrites, 2 427 générées et 1 549 exécutions
d'architecture. La mesure Linux est celle de la CI. `generatedTestsMinimum` reste à `2417`.
