# Preuve de qualification d'un plafond de couverture (`coverage-qualification-evidence`)

Spec de référence : [`openspec/specs/coverage-qualification-evidence/spec.md`](../../../openspec/specs/coverage-qualification-evidence/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`, complété le 2026-11-06 sur `a7bc8571` pour R6 et R7, ajoutées par le changement
archivé `2026-11-07-thresh-every-module-coverage-on-its-own-floor`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Un plafond de couverture qualifié repose sur une preuve gardée avec le code, mesurée sur les deux plateformes à un seul
commit, et le plafond égale ce que cette preuve montre. Les artefacts de workflow expirent ; sans preuve gardée, un plafond
ne serait qu'une valeur écrite dans un test.

- **Acteurs** : mainteneur qui requalifie un plafond ; `CoverageQualificationEvidenceTest` qui juge ; gates de couverture
  qui portent les constantes `*_QUALIFIED_*_RATIO`.
- **Inclus** : le dossier [`config/coverage-qualification/`](../../../config/coverage-qualification/evidence.tsv) (manifeste
  `evidence.tsv` et un résumé par run et par échelle), l'égalité plafond / plus basse mesure, la complétude de la
  qualification, l'unité de tête entre les deux échelles, les compteurs de chaque module dans la preuve de l'échelle
  par module et la dispersion d'un module, le guide développeur.
- **Exclus** : les valeurs des plafonds et des ratchets (relire les constantes et
  [`config/m21-quality-ratchets.properties`](../../../config/m21-quality-ratchets.properties) ; elles ne sont jamais
  recopiées ici) ; le crédit emprunté (voir [`coverage-attribution-gap.md`](coverage-attribution-gap.md)) ; la
  déclaration et l'application des seuils par module (voir [`per-module-coverage-floor.md`](per-module-coverage-floor.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | The evidence of a qualified cap SHALL be kept in the repository while the cap is in force | résumés de chaque échelle gardés avec plateforme, run et commit | `[EXIGENCE]` |
| R2 | A qualified cap SHALL equal the lowest measurement of its scale in the kept evidence | ligne et branche de chaque échelle égalent le plus bas ratio conservé | `[EXIGENCE]` |
| R3 | A qualification SHALL be complete before it backs a cap | au moins deux runs par plateforme, un commit, une population | `[EXIGENCE]` |
| R4 | The developer guide SHALL distinguish a raise by decision from a requalification without stating a margin | le guide distingue relèvement par décision et requalification, sans chiffrer la distance restante | `[EXIGENCE]` |
| R5 | Every scale of a qualification SHALL be measured at the same head | preuves agrégée et par module nomment un seul commit | `[EXIGENCE]` |
| R6 | La preuve de l'échelle par module porte les compteurs de chaque module | lignes `module.<artifactId>.*` dont les sommes font les totaux, même ensemble de modules dans chaque résumé | `[EXIGENCE]` |
| R7 | La dispersion d'un module se lit dans la preuve conservée | plus grande de l'écart observé pour le module et de la référence de l'échelle rapportée à la part du module, jamais saisie à la main | `[EXIGENCE]` |

Le crédit emprunté se conserve dans le même dossier et à la même tête, mais ses exigences sont R8 et R9 de
[`coverage-attribution-gap.md`](coverage-attribution-gap.md) : cette spec n'en porte aucune.

## Comportement détaillé

### Le dossier de preuve

`[EXISTANT VÉRIFIÉ]` [`evidence.tsv`](../../../config/coverage-qualification/evidence.tsv) a pour en-tête
`scale	platform	run	commit	file` ; chaque ligne désigne un fichier sous `per-module/` ou `aggregate/` nommé
`<plateforme>-<run>.txt`. Chaque résumé est celui qu'écrit le gate de son échelle (première ligne `coverageScope=…`,
compteurs et ratios, et, pour l'agrégé, la population).

Une ligne dont la première colonne vaut `borrowed` désigne un résumé du crédit emprunté, sous `borrowed/`, et n'est ni
une échelle ni un plafond : `readManifest` l'ignore et `readBorrowedManifest` la lit, si bien que les plafonds, les
ratchets et les seuils de module ne voient jamais ces fichiers, et `unlistedFiles` ne les refuse pas.

### Les quatre plafonds

`[EXISTANT VÉRIFIÉ]` Les constantes sont `PER_MODULE_QUALIFIED_LINE_RATIO` et `PER_MODULE_QUALIFIED_BRANCH_RATIO` dans
[`CoverageQualityGateTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/CoverageQualityGateTest.java),
`AGGREGATE_QUALIFIED_LINE_RATIO` et `AGGREGATE_QUALIFIED_BRANCH_RATIO` dans
[`AggregateCoverageGateTest`](../../../morpheus-coverage-report/src/test/java/com/morpheus/coverage/AggregateCoverageGateTest.java).
Le test de preuve lit ces constantes **dans le texte** des deux gates (elles sont privées et vivent dans deux modules
différents), les compare au plus bas ratio de leur échelle, à la précision du résumé (écart d'arrondi à six chiffres
toléré), et refuse un résumé dont le ratio ne correspond pas à ses compteurs.

### Complétude

`[EXISTANT VÉRIFIÉ]` Plateformes attendues : `Linux` et `Windows`, au moins deux runs chacune (`MINIMUM_RUNS_PER_PLATFORM`).
Un seul commit pour toute la qualification, une seule population par échelle agrégée (population, nombre de modules et
nombre de rapports). Un fichier gardé hors manifeste, un fichier du manifeste absent, un dossier vide et un résumé de
l'autre échelle sont refusés.

### Les compteurs de chaque module

`[EXISTANT VÉRIFIÉ]` Le gate de l'échelle par module écrit, après ses totaux, quatre lignes par module de la population :
`module.<artifactId>.lineCovered`, `.lineMissed`, `.branchCovered`, `.branchMissed`. Dans la preuve conservée, le test
refuse un résumé dont les sommes par module diffèrent des totaux (il nomme le fichier et les deux valeurs), un résumé
qui omet un module qu'un autre résumé porte, deux résumés qui portent des ensembles de modules différents, et un
résumé sans lignes par module quand un autre en porte. Une preuve dont aucun résumé ne porte de lignes par module
reste acceptée : elle ne qualifie alors aucun seuil de module au-dessus du plancher D2.

### La dispersion d'un module

`[EXISTANT VÉRIFIÉ]` Pour une grandeur d'un module, la dispersion retenue est la plus grande de l'écart, en lignes ou en
branches couvertes, entre les résumés conservés pour ce module, et de sa dispersion de référence : celle de l'échelle
(`REFERENCE_LINE_SPREAD`, `REFERENCE_BRANCH_SPREAD`) multipliée par la part du module dans la population de la grandeur,
lue dans le même résumé, arrondie à l'unité supérieure. Un module stable n'a donc jamais une marge nulle : au moins
trois lignes ou trois branches. Les ratchets et les plafonds d'échelle gardent la référence entière. Le seuil d'un
module au-dessus du plancher D2 doit garder trois fois cette dispersion sous la plus basse mesure conservée du module ;
la règle et ses refus sont décrits dans [`per-module-coverage-floor.md`](per-module-coverage-floor.md).

### Une règle voisine, hors spec

`[EXISTANT VÉRIFIÉ]` La même classe porte aussi `everyCoverageRatchetKeepsThreeTimesTheSpreadUnderTheLowestKeptMeasurement` :
le ratchet de chaque clé doit rester à au moins trois fois la plus grande dispersion (celle des runs conservés, ou la
référence de 24 lignes et 11 branches) sous la plus basse mesure conservée. La spec de cette capacité ne l'exige pas ;
le guide la décrit et l'attribue à ce test. Elle est documentée dans `.claude/rules/coverage.md`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Verdict de la preuve | activité (`flowchart`, adaptation UML) | Quand un plafond est-il accepté ? | Gates et preuves | R1, R2, R3, R5, R6 | ci-dessous |
| Dispersion d'un module | activité (`flowchart`, adaptation UML) | De quoi la marge d'un module est-elle faite ? | Gates et preuves | R6, R7 | ci-dessous |
| Relever ou requalifier | activité (`flowchart`, adaptation UML) | Qui relève quoi ? | Gates et preuves ; Distribution et CI | R4 | ci-dessous |

Non applicables : séquence (un test lit des fichiers) ; classes (les records du vérificateur ne portent que des lignes lues) ; états (une qualification est remplacée en entier, sans état intermédiaire) ; persistance (fichiers versionnés, aucune table) ; paquets (aucune frontière de module) ; composants, cas d'utilisation, déploiement et contexte (un mainteneur, un dossier et un test, déjà dans les vues d'activité).

### Quand un plafond est-il accepté ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `CoverageQualificationVerifier#verify` · Exigences R1, R2, R3, R5, R6.

```mermaid
flowchart TD
    D["evidence.tsv et résumés conservés"]
    F{"manifeste présent ?"}
    S["chaque fichier du manifeste existe et<br/>s'ouvre par la portée de son échelle"]
    R["ratios d'accord avec les compteurs"]
    N["aucun fichier hors manifeste"]
    P["Linux et Windows, deux runs chacun,<br/>un commit et une population par échelle"]
    M["compteurs de module :<br/>mêmes modules, sommes égales aux totaux"]
    Q["chaque plafond égale<br/>le plus bas ratio de son échelle"]
    C["même commit pour les deux échelles"]
    L{"liste de problèmes vide ?"}
    X0["refus : les plafonds ne reposent sur rien"]
    X["refus : tous les problèmes, chacun nommé"]
    OK["qualification acceptée"]
    D --> F
    F -- "non" --> X0
    F -- "oui" --> S --> R --> N --> P --> M --> Q --> C --> L
    L -- "non" --> X
    L -- "oui" --> OK
```

`verify` cumule les problèmes et les rend en un seul refus ; seul un manifeste absent l'arrête. Un mainteneur lit donc en
une fois le fichier, la constante, la plateforme et les commits en cause.

### De quoi la marge d'un module est-elle faite ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `CoverageQualificationVerifier` · Exigences R6, R7.

```mermaid
flowchart TD
    K["compteurs module.* de chaque résumé par module"]
    O["écart observé : plus haute moins<br/>plus basse mesure du module"]
    R["référence de l'échelle<br/>REFERENCE_LINE_SPREAD ou REFERENCE_BRANCH_SPREAD"]
    S["part du module dans la population<br/>de la grandeur"]
    A["référence du module : produit<br/>arrondi à l'unité supérieure"]
    G["dispersion retenue :<br/>la plus grande des deux"]
    M["marge exigée : trois dispersions<br/>sous la plus basse mesure"]
    K --> O
    K --> S
    R --> A
    S --> A
    O --> G
    A --> G
    G --> M
```

L'arrondi à l'unité supérieure garantit qu'un module stable garde au moins trois lignes ou trois branches de marge. Les
plafonds et les ratchets d'échelle n'entrent pas dans ce calcul : ils gardent la référence entière. L'usage de la marge
est décrit dans [`per-module-coverage-floor.md`](per-module-coverage-floor.md).

### Qui relève quoi ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans [`BUILD_AND_TEST.md`](../BUILD_AND_TEST.md) (section « Relever un ratchet,
ou relever un plafond ») · Exigence R4.

```mermaid
flowchart LR
    Q["besoin de couverture"]
    R["ratchet : décision, sous le plafond de sa propre échelle<br/>marge exigée par la règle"]
    P["plafond : requalification, mesure exact-head<br/>Windows et Linux, deux runs par plateforme"]
    T["tests écrits dans le module qui porte la ligne"]
    K["résumés remplacés dans config/coverage-qualification<br/>dans le même changement"]
    Q --> R
    R -- "marge épuisée" --> P
    P --> K
    Q --> T
```

Un ratchet monte par décision tant qu'il garde sa marge sous le plafond de son échelle. Quand cette marge est épuisée,
seule une nouvelle mesure des deux plateformes relève le plafond, et la preuve est remplacée dans le même changement.

## Écarts et questions ouvertes

1. **Guide : scénarios R4 sans preuve.** `[EXISTANT VÉRIFIÉ]` Aucun test ne lit la section « Relever un ratchet, ou relever un
   plafond » de `BUILD_AND_TEST.md`. `RepositoryDocumentationCoherenceTest` compare le guide aux ratchets (valeurs
   verrouillées, règle de baisse) mais pas à ces deux scénarios. Preuve manquante pour « A developer wants to raise a
   ratchet » et « The guide holds no headroom figure ».
2. **Le guide cite 24 lignes, 11 branches et « trois fois ».** Ce sont les paramètres de la règle (dispersion de référence),
   pas la distance restante sous un plafond. `[QUESTION]` La lecture stricte de « states no number of lines, of branches or
   of points remaining under a cap » les tolère-t-elle ? Le texte du guide dit explicitement que la distance « ne s'écrit
   pas dans cette page ».
3. **« A requalification replaces the evidence in the same change ».** C'est une règle de procédure d'un changement. La suite
   en voit la conséquence (plafond et preuve concordants, un commit unique) mais ne peut pas voir qu'un relèvement et le
   remplacement ont lieu dans le même diff. Preuve par la revue.
4. **Constantes lues dans le texte.** `[EXISTANT VÉRIFIÉ]` Le lien plafond / preuve passe par une lecture textuelle des
   constantes des gates ; un renommage d'une constante sans mise à jour de `Scale` dans le test échoue en nommant la
   constante. Intention : la propriété porte sur des constantes privées de deux modules et sur des données, que ArchUnit ne
   voit pas.
5. **Preuve conservée avec compteurs par module.** `[EXISTANT VÉRIFIÉ]` La qualification en vigueur mesure les deux
   échelles et le crédit emprunté à une seule tête, lue dans `evidence.tsv` (`e9f6ea9f`) : les résumés de
   `config/coverage-qualification/per-module/` portent les compteurs de chaque module, et R6 et R7 s'appliquent à la
   mesure réelle.
6. **Précision de comparaison.** `[EXISTANT VÉRIFIÉ]` L'égalité tolère `RATIO_PRECISION` et l'arrondi à six chiffres des
   résumés ; la spec dit « to the precision the summaries carry ».

## Traçabilité

Archives : `2026-10-21-keep-the-evidence-a-coverage-cap-was-qualified-on`,
`2026-11-04-record-the-sprint-15-medium-decisions` (R5),
`2026-11-07-thresh-every-module-coverage-on-its-own-floor` (R6, R7) et
`2026-11-11-scale-the-module-floor-margin-to-the-module-size` (R7). Fichier de test :
[`CoverageQualificationEvidenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/CoverageQualificationEvidenceTest.java)
(classe `@CoherenceCheck`), qui juge avec
[`CoverageQualificationVerifier`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/CoverageQualificationVerifier.java).

| Exigence | Scénario | Conception ou diagramme | Preuve |
|---|---|---|---|
| R1 | The evidence outlives the workflow artifact | activité « Verdict de la preuve » | `#everyCapEqualsTheLowestMeasurementOfItsScaleInTheKeptEvidence` (lit le dossier versionné) |
| R1 | A requalification replaces the evidence in the same change | idem | procédure de revue (Écart 3) ; concordance plafond / preuve : `#evidenceReplacedWithoutTheConstantIsRefusedAndNamesTheConstant` |
| R1 | A summary of the other scale is refused | idem | `#aSummaryOfTheOtherScaleKeptAsEvidenceIsRefusedAndNamesTheFile` |
| R2 | A cap typed above the measurement | idem | `#aCapAboveTheLowestKeptMeasurementIsRefusedAndNamed` |
| R2 | A cap qualified on the best platform | idem | `#aCapQualifiedOnTheBestPlatformIsRefused` |
| R2 | Evidence replaced without the cap | idem | `#evidenceReplacedWithoutTheConstantIsRefusedAndNamesTheConstant` |
| R2 | The caps in force pass | idem | `#everyCapEqualsTheLowestMeasurementOfItsScaleInTheKeptEvidence` |
| R3 | A qualification from one platform | idem | `#aQualificationThatLacksAPlatformIsRefusedAndNamesIt` |
| R3 | Summaries of two commits | idem | `#summariesOfTwoCommitsAreRefusedAndNameBoth` |
| R3 | Two populations | idem | `#twoPopulationsOnTheAggregateScaleAreRefused` |
| R3 | A platform measured only once | idem | `#aPlatformMeasuredOnlyOnceIsRefused` |
| R4 | A developer wants to raise a ratchet | activité « Relever ou requalifier » | [`BUILD_AND_TEST.md`](../BUILD_AND_TEST.md) ; **preuve manquante** (Écart 1) |
| R4 | The guide holds no headroom figure | idem | idem ; **preuve manquante** (Écarts 1 et 2) |
| R5 | The scales were qualified at two heads | activité « Verdict de la preuve » | `#twoScalesQualifiedAtDifferentHeadsAreRefusedAndNameBothHeads` |
| R5 | A requalification of one scale only | idem | même méthode (deux échelles à deux têtes refusées) |
| R6 | Un résumé conservé sans les compteurs d'un module | activité « Verdict de la preuve » | `#aKeptSummaryThatOmitsAModuleIsRefusedAndNamesTheFileAndTheModule` |
| R6 | Des compteurs par module qui ne font pas le total | activité « Verdict de la preuve » | `#keptModuleCountersThatMakeTheTotalsAreAcceptedAndOnesThatDoNotAreRefusedWithBothValues` |
| R6 | Deux résumés d'une qualification nomment des modules différents | activité « Verdict de la preuve » | `#twoKeptSummariesThatNameDifferentModulesAreRefusedAndNameTheDifference` |
| R6 | La preuve écrite par le gate porte ses lignes par module | séquence de [`per-module-coverage-floor.md`](per-module-coverage-floor.md) | écriture dans `CoverageQualityGateTest#perModuleCoverageDoesNotRegressBelowQualifiedBaseline` ; lignes `module.*` de la preuve réelle relues par `CoverageQualificationEvidenceTest#everyModuleFloorStaysInsideItsQualifiedWindow` (Écart 5) |
| R7 | Un module plus instable que la référence | activité « Dispersion d'un module » | `#aModuleLessStableThanTheReferenceIsSizedAgainstItsOwnSpread` |
| R7 | Un module stable | activité « Dispersion d'un module » | `#aStableModuleIsSizedAgainstItsShareOfTheReferenceSpreadNeverAgainstZero` |
| R7 | Un petit module stable | activité « Dispersion d'un module » | `#aSmallStableModuleKeepsAMarginOfThreeUnitsAndARefusalNamesItsShare` |
| R7 | Les plafonds et les ratchets ne changent pas de marge | activité « Dispersion d'un module » | `#everyCoverageRatchetKeepsThreeTimesTheSpreadUnderTheLowestKeptMeasurement` |

Contrôles du test hors scénarios de la spec : `#aSummaryWhoseRatioDisagreesWithItsCountsIsRefused`,
`#aFileKeptOutsideTheManifestAndAManifestedFileThatIsAbsentAreRefused`, `#anEmptyEvidenceDirectoryIsRefusedBecauseTheCapsRestOnNothing`,
`#everyCoverageRatchetKeepsThreeTimesTheSpreadUnderTheLowestKeptMeasurement`,
`#aRatchetAtExactlyThreeTimesTheSpreadIsAcceptedAndOneThousandthMoreIsRefused`,
`#aSpreadNarrowerThanTheReferenceIsSizedAgainstTheReference`.

## Sources

- Règles du dépôt : `.claude/rules/coverage.md` (« Le ratchet se place sous le plafond, le plafond sous la mesure »),
  `.claude/rules/meta.md`.
- Décision : [`docs/developer/QUALITY_BUDGETS.md`](../QUALITY_BUDGETS.md).
- Guide développeur : [`BUILD_AND_TEST.md`](../BUILD_AND_TEST.md).
- Pages liées : [`per-module-coverage-floor.md`](per-module-coverage-floor.md),
  [`coverage-attribution-gap.md`](coverage-attribution-gap.md),
  [`gate-verdict-currency.md`](gate-verdict-currency.md).
- Archives OpenSpec : `2026-10-21-keep-the-evidence-a-coverage-cap-was-qualified-on`,
  `2026-11-04-record-the-sprint-15-medium-decisions`,
  `2026-11-07-thresh-every-module-coverage-on-its-own-floor`,
  `2026-11-11-scale-the-module-floor-margin-to-the-module-size`.
