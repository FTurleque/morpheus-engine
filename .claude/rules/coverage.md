---
paths:
  - "config/m21-*.properties"
  - "config/coverage-qualification/**"
  - "morpheus-coverage-report/**"
  - "**/m21/Coverage*.java"
  - "docs/developer/QUALITY_BUDGETS.md"
---

# Règles — Couverture et ratchets de présence

La procédure pour relever une valeur est la skill `coverage-ratchet` ; les décisions et leurs raisons sont dans
`docs/developer/QUALITY_BUDGETS.md` ; les requalifications passées dans
`docs/project/history/REQUALIFICATIONS_COUVERTURE.md`.

## La source vivante, et sa seule copie ici

**Source unique** : `config/m21-quality-ratchets.properties`. **Avant toute décision de gouvernance ou de couverture,
relire ce fichier, pas cette page.** La table ci-dessous est comparée clé par clé au fichier par
`GovernanceSurfaceCoherenceTest#everyRatchetARulePageCopiesUnderItsKeyEqualsTheKey`.

| Clé | Valeur constatée |
|---|---|
| `testsMinimum` | 3801 (exécutions de méthodes déclarées) |
| `generatedTestsMinimum` | 1872 (exécutions générées par une fabrique) |
| `architectureTestsMinimum` | 1141 (exécutions déclarées du module d'architecture) |
| `aggregateLineCoverageMinimum` | 0.929 (92.9%) |
| `aggregateBranchCoverageMinimum` | 0.814 (81.4%) |
| `perModuleLineCoverageMinimum` | 0.914 (91.4%) |
| `perModuleBranchCoverageMinimum` | 0.783 (78.3%) |

## Deux échelles de couverture, deux jeux de seuils

Deux gates mesurent la couverture et ne mesurent **pas la même grandeur**. Un seuil qualifié sur une échelle ne gouverne jamais l'autre :

| Gate | Rapport lu | Clés | Preuve écrite |
|---|---|---|---|
| `AggregateCoverageGateTest` (`morpheus-coverage-report`) | `jacoco-aggregate` (mesure canonique, fusionne l'exécution cross-module des tests d'architecture) | `aggregate*` | `target/m21-aggregate-coverage-summary.txt` (`coverageScope=aggregate`) |
| `CoverageQualityGateTest` (`morpheus-architecture-tests/.../m21/`) | somme des `*/target/site/jacoco/jacoco.xml`, module de tests d'architecture exclu | `perModule*` | `target/m21-per-module-coverage-summary.txt` (`coverageScope=per-module`) |

`CoverageScaleSeparationTest` fait échouer le build si un gate lit une clé, un rapport ou une preuve de l'autre échelle, et prouve que les validateurs `validate-m21.*` refusent une preuve dont la première ligne n'est pas `coverageScope=aggregate`. **Ne jamais comparer un ratio par module à un seuil agrégé, ni l'inverse.**

**Même population, attribution différente.** Les deux échelles portent sur les mêmes modules — tout module du réacteur qui porte une classe sous `src/main/java`, **outillage de vérification compris** (`morpheus-store-memory`, `morpheus-provider-synthetic`, `morpheus-provider-testkit`, `morpheus-provider-reference`) — et ne diffèrent que par les exécutions autorisées à créditer une ligne. `AggregateCoverageGateTest` dérive cette population du POM racine, refuse un rapport agrégé qui en mesure une autre, et la nomme dans sa preuve (`population=`). Garder l'outillage dans le dénominateur est un choix : mesuré le 11/09/2026, il déplace le ratio agrégé de 0,15 point, et l'en retirer laisserait `AGGREGATE_QUALIFIED_*` plafonner une population sur laquelle il n'a jamais été mesuré.

La décision et ses raisons — séparation des échelles, population commune, maintien de l'outillage, exigences d'une hausse de plafond, crédit emprunté — sont consignées dans `docs/developer/QUALITY_BUDGETS.md`. La lire avant de toucher à une clé, à un plafond qualifié, à la population ou au maximum du crédit emprunté.

## Un seuil propre à chaque module, à côté du cliquet total

Le cliquet `perModule*` juge la **somme** des rapports : un module qui cesse de se tester s'y dilue. `CoverageQualityGateTest#everyModuleOfThePopulationHoldsItsOwnFloor` juge donc aussi le rapport propre de chaque module de la population contre `max(plancher D2, seuil du module)`, lignes et branches séparément, et refuse en une fois tous les modules en défaut avec le remède : un test **dans ce module**. Le cliquet total reste en vigueur, dans sa propre méthode.

- **Source unique** : `config/m21-per-module-coverage-floors.properties`, deux clés par module (`<artifactId>.lineCoverageMinimum`, `<artifactId>.branchCoverageMinimum`). Ne recopier aucune valeur ailleurs.
- **Population** : celle que le gate dérive du POM. Un module ajouté arrive avec ses deux clés au plancher D2 dans le même changement ; un module retiré ou renommé emporte ses clés. `theFloorFileDeclaresEveryModuleOfThePopulationAndNoOther` refuse une clé manquante ou orpheline sans build.
- **Fenêtre** : `CoverageQualificationEvidenceTest#everyModuleFloorStaysInsideItsQualifiedWindow` admet un seuil qui laisse sous la plus basse mesure conservée du module au moins trois et au plus neuf fois sa dispersion — la plus grande de son écart entre résumés conservés et de sa référence, celle de l'échelle multipliée par la part du module dans la population de la grandeur, arrondie à l'unité supérieure. Le plancher D2 est admis quand aucun seuil plus haut ne tient dans cette bande ; un module que la preuve conservée ne porte pas reste au plancher. Un seuil abandonné sous la bande est refusé, et le refus nomme le plus petit seuil admis. Les ratchets et les plafonds d'échelle gardent la référence entière.
- **Séparation** : seul le gate par module lit ce fichier ; `CoverageScaleSeparationTest` le refuse au gate agrégé et au gate du crédit emprunté.
- **Jamais** baisser un seuil de module pour faire passer un build ; une baisse liée à du code retiré se justifie dans la PR.

## Le crédit emprunté : une troisième grandeur, pas une échelle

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
  `target/site/jacoco/jacoco.xml`. Aucun compte n'est
  écrit en dur : déclarer un module le rend obligatoire du même geste, et les modules sans sources principales
  (`morpheus-architecture-tests`, `morpheus-coverage-report`) sont *expliqués* par la règle au lieu d'être exclus par
  leur nom. Un module manquant ne peut pas être toléré : le retirer retire ses lignes manquées avec ses lignes
  couvertes, donc la disparition d'un module moins bien couvert que la moyenne **ferait monter** le ratio.
- Ce gate exige donc un `./mvnw clean verify` complet **préalable** — il ne conclut ni d'un arbre
  fraîchement nettoyé, ni d'un réacteur à moitié construit. Le refus **nomme** les
  modules manquants et sépare les deux causes : jamais construit par cette invocation (erreur
  d'invocation, relancer le réacteur) ou construit sans produire de rapport (régression du module).

## Le ratchet se place sous le plafond, le plafond sous la mesure

Les constantes `*_QUALIFIED_LINE_RATIO` / `*_QUALIFIED_BRANCH_RATIO` plafonnent le ratchet de leur échelle. Un plafond est
qualifié sur **la plus basse mesure reproductible des deux plateformes**, jamais sur la meilleure : Linux et Windows
exécutent le même nombre de tests, mais certains no-opent hors de leur OS, donc Linux couvre légèrement moins de lignes à
nombre de tests identique. Relever le plafond exige donc une preuve Linux **et** Windows, citée dans le commentaire.

Les runners CI sont une source recevable : ce sont les mêmes que ceux des checks requis. Leurs artefacts expirent : la
preuve de la qualification en vigueur est donc **gardée dans `config/coverage-qualification/`** (un résumé par run et par
échelle, `evidence.tsv` pour la plateforme, le run et le commit), et `CoverageQualificationEvidenceTest` exige que chaque
plafond soit égal au plus bas ratio de son échelle dans ces fichiers. Relever un plafond remplace cet ensemble dans le même
changement.

Le **ratchet** se place délibérément *sous* le plafond : collé à la mesure, il transformerait une variation ordinaire de
runner en échec de build. La clé ligne et la clé branche se traitent **séparément** : rien n'oblige à les faire bouger
ensemble, et `docs/developer/QUALITY_BUDGETS.md` interdit de les aligner sur une moyenne. La dispersion de référence est
celle des constantes `REFERENCE_LINE_SPREAD` et `REFERENCE_BRANCH_SPREAD`. Les ratchets de présence se posent dix sous les exécutions identiques des runs qualifiés.

**Cette marge est exécutable** : `CoverageQualificationEvidenceTest#everyCoverageRatchetKeepsThreeTimesTheSpreadUnderTheLowestKeptMeasurement`
la calcule sur `config/coverage-qualification/` — plus basse mesure conservée moins ce qu'exige le ratchet, en lignes
et en branches — et refuse un ratchet qui garde moins de trois fois la plus grande des deux dispersions, celle des runs
conservés ou la référence. Au plus haut millième admis, la marge restante est nulle : la hausse suivante passe
par une requalification. Les champs `lineRatchet`, `branchRatchet` et `qualified*Baseline` des résumés conservés sont
ceux du commit mesuré ; aucun test ne les lit.

Une session qui ne dispose que d'une plateforme ne peut relever que le ratchet, dans la marge
déjà qualifiée ; elle ne touche pas au plafond.

Une requalification garde tels quels les résumés écrits par les gates. Ceux de l'échelle par module portent les
compteurs de chaque module (`module.<artifactId>.*`) : `CoverageQualificationEvidenceTest` exige qu'ils fassent les
totaux et que chaque résumé porte le même ensemble de modules, puis lit dans ces compteurs la fenêtre de chaque seuil de
module. Les deux échelles se requalifient à une seule tête ; les seuils de module se posent après les plafonds, chacun
dans sa fenêtre.

**Ne jamais baisser un ratchet pour faire passer un build.** Écrire les tests manquants.

**Si tu modifies `config/m21-quality-ratchets.properties`** (hausse justifiée par une
preuve reproductible), répercute immédiatement les nouvelles valeurs dans la table en tête de cette page — une
ligne `` | `clé` | valeur | `` est comparée au fichier par `GovernanceSurfaceCoherenceTest`, qui échoue tant
qu'elle ne suit pas — et dans `docs/README.md`. Voir `rules/meta.md`.
