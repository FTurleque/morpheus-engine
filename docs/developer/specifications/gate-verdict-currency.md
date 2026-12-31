# Actualité du verdict d'un gate (`gate-verdict-currency`)

Spec de référence : [`openspec/specs/gate-verdict-currency/spec.md`](../../../openspec/specs/gate-verdict-currency/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

Les exigences R8 et R9, leurs deux vues et leurs lignes de traçabilité viennent du changement
[`2026-12-31-refuse-a-forgotten-presence-floor`](../../../openspec/changes/archive/2026-12-31-refuse-a-forgotten-presence-floor/proposal.md).

## Objet et périmètre

Un validateur ou un gate ne rend jamais PASS sur une valeur plus ancienne que sa source de vérité, ni sur une mesure
plus ancienne que le code qu'elle prétend mesurer ; et un refus dit laquelle de ses causes il a touchée.

- **Acteurs** : validateurs `scripts/validate-m21.*` et `scripts/validate-d2.*` (et les validateurs de milestone qui lisent
  les mêmes minimums) ; `scripts/validate-m20.ps1`, que la répétition de release lance ; gates de couverture `CoverageQualityGateTest` et `AggregateCoverageGateTest` ; suite d'architecture.
- **Inclus** : lecture des minimums de présence dans `config/m21-quality-ratchets.properties` ; refus d'un rapport JaCoCo
  plus vieux que les sources ; comptage séparé des exécutions écrites et générées ; fabriques de tests qui ne génèrent rien ; signalement et refus d'un plancher de présence en retard.
- **Exclus** : les valeurs des seuils (cf. le fichier de ratchets, jamais recopié ici) ; la qualification des plafonds
  (voir [`coverage-qualification-evidence.md`](coverage-qualification-evidence.md)) ; le crédit emprunté (voir
  [`coverage-attribution-gap.md`](coverage-attribution-gap.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A validator SHALL read the presence ratchets from the living file and MUST NOT compare an observed count to a literal | minimums lus dans le fichier, clé nommée au refus, jamais de littéral | `[EXIGENCE]` |
| R2 | A coverage gate SHALL refuse a JaCoCo report older than the sources it measures | rapport par module et agrégé comparés aux sources et tests | `[EXIGENCE]` |
| R3 | A stale report SHALL be refused under its own named cause, measured against the sources | cause `stale` distincte, comparaison stricte, jamais le répertoire de classes | `[EXIGENCE]` |
| R4 | A validator SHALL count the executions of declared test methods apart from generated executions | deux comptes, imprimés et écrits, de somme égale au total Surefire | `[EXIGENCE]` |
| R5 | Each of the two counts SHALL have its own minimum in the living ratchet file | deux clés, chaque compte refusé sous sa clé | `[EXIGENCE]` |
| R6 | A test factory SHALL fail when it generates nothing | toute `@TestFactory` affirme que sa source n'est pas vide | `[EXIGENCE]` |
| R7 | The split between written and generated executions SHALL be implemented once per scripting language | `Get-SurefireTotals.ps1` et `surefire-totals.sh` portent seules le comptage ; aucun validateur ne le copie, un test du gate refuse la copie | `[EXIGENCE]` |
| R8 | Un plancher de présence en retard est signalé par les validateurs qui le comparent | écart maximal lu dans le fichier, avertissement sans échec qui nomme la clé, le compte, le plancher et la valeur à écrire | `[EXIGENCE]` |
| R9 | La répétition de release demandée refuse un plancher de présence en retard | refus sur une demande manuelle, avant le tag ; ni l'exécution planifiée ni le gate d'un tag n'échouent pour ce motif | `[EXIGENCE]` |

## Comportement détaillé

### Les minimums de présence (R1, R5)

`[EXISTANT VÉRIFIÉ]` Les clés vivantes de [`config/m21-quality-ratchets.properties`](../../../config/m21-quality-ratchets.properties)
pour la présence sont `testsMinimum`, `generatedTestsMinimum` et `architectureTestsMinimum`. Les validateurs les lisent
par `scripts/lib/read-quality-ratchet.sh` et `scripts/lib/Read-QualityRatchets.ps1`, qui refusent par nom une clé absente,
un fichier absent, une valeur nulle, négative, fractionnaire ou non numérique, et qui ne laissent aucun retour chariot dans
la valeur lue d'un fichier en fins de ligne Windows. `validate-d2.*` compare l'écrit, le généré et l'architecture, chacun à
**sa** clé (jamais à la somme). Les valeurs ne sont pas citées ici : relire le fichier.

### Le plancher oublié (R8, R9)

`[EXISTANT VÉRIFIÉ]` ([`test_presence_floor.py`](../../../scripts/tests/test_presence_floor.py), [`ReleaseGateRehearsalContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m20/ReleaseGateRehearsalContractTest.java)).

La clé `presenceFloorMarginMaximum` du fichier de ratchets borne l'écart entre un compte et son plancher. Après avoir
refusé toute régression, `validate-m21.*` et `validate-d2.*` jugent les trois écarts, sans s'arrêter au premier. Chaque
écart au-delà du maximum donne une ligne : la clé, le compte, le plancher, l'écart, l'écart maximal et la valeur à écrire,
qui est le compte moins cet écart maximal. La ligne est une annotation `::warning::` sous GitHub Actions et figure dans
`validation-summary.txt`. L'écart maximal se lit avant le build ; une clé absente, nulle ou non entière est refusée par
son nom. Aucun script n'écrit le fichier.

`validate-m20.ps1` juge les mêmes écarts juste après avoir lu les totaux, avant de construire les livrables. Sans option
il avertit ; avec `-RefuseForgottenFloor` il échoue après avoir nommé toutes les clés en retard. `nightly.yml` ne demande
ce refus que sur `workflow_dispatch`, et `ReleaseGateRehearsalContractTest` refuse le commutateur, ou un préfixe que
PowerShell lui lierait, partout ailleurs dans les workflows. `validate-m20.sh` ne lit aucun rapport Surefire : le refus repose sur la jambe
Windows, les deux systèmes comptant les mêmes exécutions. Les aides sont
[`presence-floor.sh`](../../../scripts/lib/presence-floor.sh), qui avertit seulement, et
[`Test-PresenceFloor.ps1`](../../../scripts/lib/Test-PresenceFloor.ps1).

### La péremption d'un rapport (R2, R3)

`[EXISTANT VÉRIFIÉ]` `CoverageQualityGateTest` compare le rapport JaCoCo de chaque module à la date de modification
**la plus récente** d'un fichier régulier de `src/main/java` ou `src/test/java` du module ; la comparaison est stricte
(un fichier de même date n'est pas plus récent). `AggregateCoverageGateTest` fait de même pour
`jacoco-aggregate/jacoco.xml` contre tous les modules de sa population et `morpheus-architecture-tests`. Le message de
refus nomme le module, la cause `older than the sources it measures` et `./mvnw clean verify`, apart de `never built` et de
`built but emitted no report`. Dans le gate agrégé, le contrôle précède l'écriture du résumé
`m21-aggregate-coverage-summary.txt`.

### Le double compte (R4)

`[EXISTANT VÉRIFIÉ]` Une exécution **écrite** est l'unique exécution d'une méthode (nom nu dans le rapport Surefire) ; une
exécution **générée** vient d'une fabrique ou de toute source à plusieurs invocations par méthode et porte le nom
`méthode()[N]`. Les deux comptes sont écrits dans `validation-summary.txt` ; leur somme égale le total Surefire. Détail
dans `.claude/rules/testing.md` (« Deux mesures de présence »).

### Un comptage, une implémentation par langage (R7)

`[EXISTANT VÉRIFIÉ]` ([`RepositoryTreeOwnershipTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RepositoryTreeOwnershipTest.java), [`test_surefire_totals.py`](../../../scripts/tests/test_surefire_totals.py)).

Les validateurs `m19` à `m27` et `d2`, `.sh` et `.ps1`, délèguent leur comptage à `scripts/lib/Get-SurefireTotals.ps1` ou
à `scripts/lib/surefire-totals.sh` et ne gardent que la comparaison aux clés du fichier de ratchets. Les deux
bibliothèques sont rejouées contre une seule liste de cas, si bien que Linux et Windows comptent de la même façon. Le
motif d'une exécution générée n'est écrit que dans elles : `RepositoryTreeOwnershipTest#onlyTheTwoCountersNameTheSuffixOfAGeneratedExecution`
refuse sa copie dans un autre script, avec le fichier et la ligne.

### Les fabriques vides (R6)

`[EXISTANT VÉRIFIÉ]` Les fabriques de `morpheus-cli` passent leur flux par `GeneratedCases.nonEmpty`. Les autres portent un
`assertFalse(….isEmpty())`. La règle reconnaît les deux formes et refuse aussi `allowZeroInvocations = true` sur un test
générateur.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Rapport périmé | activité (`flowchart`, adaptation UML) | Que fait un gate de couverture d'un rapport qu'il ne peut pas croire ? | Gates et preuves | R2, R3 | ci-dessous |
| Source des minimums | composants (`flowchart`, adaptation UML) | D'où vient chaque minimum qu'un validateur applique ? | Gates et preuves | R1, R4, R5, R7 | ci-dessous |
| Verdict de présence | activité (`flowchart`, adaptation UML) | Comment `validate-d2` arrive-t-il à un verdict de présence ? | Gates et preuves ; Distribution et CI | R1, R4, R5 | ci-dessous |
| Juge de l'écart | composants (`flowchart`, adaptation UML) | Qui juge l'écart, et avec quel mode ? | Gates et preuves ; Distribution et CI | R8, R9 | ci-dessous |
| Verdict d'un compte | activité (`flowchart`, adaptation UML) | Quel verdict un compte reçoit-il ? | Gates et preuves | R8, R9 | ci-dessous |

Non applicables : séquence (le validateur enchaîne des étapes, montrées en activité) ; classes (aucun type du produit) ; états (un rapport est cru ou refusé, sans cycle) ; persistance (fichiers de preuve, aucune table) ; paquets (aucune frontière de module) ; cas d'utilisation, déploiement et contexte (un appelant, un script). R6 tient en une assertion par fabrique, sans vue.

### Que fait un gate de couverture d'un rapport qu'il ne peut pas croire ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `CoverageQualityGateTest` et `AggregateCoverageGateTest` · Exigences R2, R3.

```mermaid
flowchart TD
    A["module de la population"]
    B{"target/classes existe ?"}
    C{"rapport JaCoCo présent ?"}
    D{"un fichier de src/main/java ou src/test/java<br/>est plus récent que le rapport ?"}
    X1["refus : never built"]
    X2["refus : built but emitted no report"]
    X3["refus : stale, avec le module et ./mvnw clean verify"]
    OK["rapport accepté, ratios appliqués"]
    A --> B
    B -- "non" --> X1
    B -- "oui" --> C
    C -- "non" --> X2
    C -- "oui" --> D
    D -- "oui" --> X3
    D -- "non" --> OK
```

Trois causes, trois messages, dans un même refus quand plusieurs modules sont en cause. La référence est la date des
sources, jamais celle de `target/classes` (R3).

### D'où vient chaque minimum qu'un validateur applique ?

Type : composants (`flowchart`, adaptation UML) · Existant vérifié, lu dans `validate-d2.*`, `validate-m21.*` et `scripts/lib/` · Exigences R1, R4, R5, R7.

```mermaid
flowchart LR
    P["config/m21-quality-ratchets.properties"]
    L["lecteurs de ratchets<br/>read-quality-ratchet.sh · Read-QualityRatchets.ps1"]
    V["validate-d2 · validate-m21"]
    S["rapports Surefire"]
    B["compteurs partagés<br/>surefire-totals.sh · Get-SurefireTotals.ps1"]
    W["compte écrit"]
    G["compte généré"]
    A["compte architecture"]
    P --> L
    L -- "testsMinimum" --> V
    L -- "generatedTestsMinimum" --> V
    L -- "architectureTestsMinimum" --> V
    S --> B
    B --> W
    B --> G
    B --> A
    W -- "comparé à sa clé" --> V
    G -- "comparé à sa clé" --> V
    A -- "comparé à sa clé" --> V
```

Aucun compte n'est comparé à l'autre clé ni à la somme ; une clé absente ou invalide arrête le validateur avant le build.

### Comment `validate-d2` arrive-t-il à un verdict de présence ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `scripts/validate-d2.sh` · Exigences R1, R4, R5.

```mermaid
flowchart TD
    A["retirer validation-summary.txt<br/>du run précédent"]
    K{"trois minimums et écart maximal<br/>lisibles dans le fichier de ratchets ?"}
    T{"arbre de travail propre ?"}
    B["./mvnw clean verify"]
    S["surefire_totals : écrit, généré,<br/>échecs, erreurs, sautés"]
    F{"échec ou erreur ?"}
    W{"écrit au moins égal<br/>à testsMinimum ?"}
    G{"généré au moins égal<br/>à generatedTestsMinimum ?"}
    R{"architecture au moins égale<br/>à architectureTestsMinimum ?"}
    N["contrôles suivants du validateur,<br/>puis validation-summary.txt"]
    X0["refus avant le build,<br/>fichier, clé ou arbre nommé"]
    X1["refus nommant le compte et sa clé"]
    A --> K
    K -- "non" --> X0
    K -- "oui" --> T
    T -- "non" --> X0
    T -- "oui" --> B --> S --> F
    F -- "oui" --> X1
    F -- "non" --> W
    W -- "non" --> X1
    W -- "oui" --> G
    G -- "non" --> X1
    G -- "oui" --> R
    R -- "non" --> X1
    R -- "oui" --> E["avertir pour chaque plancher oublié"] --> N
```

Le relevé d'un run précédent est retiré en premier : un refus n'en laisse donc aucun. Les minimums sont lus avant le
build, si bien qu'une configuration illisible ne coûte pas un `clean verify`. Chaque compte a son propre refus. Le
validateur contrôle aussi, avant le build, la base du diff, les workflows et les POM : la vue les omet, aucune exigence de
cette capacité ne les porte.

### Qui juge l'écart, et avec quel mode ?

Type : composants (`flowchart`, adaptation UML) · Existant vérifié, lu dans `validate-m21.*`, `validate-d2.*`, `validate-m20.ps1`, `ci.yml` et `nightly.yml` · Exigences R8, R9.

```mermaid
flowchart LR
    ratchets["config/m21-quality-ratchets.properties"]
    reports["rapports Surefire"]
    subgraph gates["Gates et preuves"]
        m21["validate-m21 · validate-d2"]
        m20["validate-m20.ps1"]
        floor["aides de plancher<br/>presence-floor.sh · Test-PresenceFloor.ps1"]
    end
    subgraph ci["Distribution et CI"]
        pr["ci.yml"]
        cron["nightly.yml, schedule"]
        manual["nightly.yml, workflow_dispatch"]
    end
    pr --> m21
    cron --> m21
    cron -- "sans option" --> m20
    manual -- "-RefuseForgottenFloor" --> m20
    ratchets --> m21
    ratchets --> m20
    reports --> m21
    reports --> m20
    m21 -- "avertir" --> floor
    m20 -- "avertir ou refuser" --> floor
```

Un seul chemin refuse : la demande manuelle, celle que la procédure impose avant un tag. `nightly.yml` lance aussi `d2`
et `m21` à la demande, qui avertissent seulement.

### Quel verdict un compte reçoit-il ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans les validateurs et leurs aides · Exigences R8, R9.

```mermaid
flowchart TD
    A["compte observé et plancher"] --> B{"compte sous le plancher,<br/>dans validate-m21 ou validate-d2 ?"}
    B -- "oui" --> X["refus : régression"]
    B -- "non" --> C{"écart au-delà du maximum ?"}
    C -- "non" --> P["réussi"]
    C -- "oui" --> D{"refus demandé ?"}
    D -- "non" --> W["avertissement, valeur à écrire"]
    D -- "oui" --> Y["refus : plancher oublié, valeur à écrire"]
```

La régression garde la priorité : `validate-m21` et `validate-d2` s'arrêtent sur elle avant de juger les écarts.
`validate-m20.ps1` ne juge que l'écart : un compte sous son plancher n'y est pas refusé.

## Écarts et questions ouvertes

1. **« A removed … test also makes the report stale ».** `[EXISTANT VÉRIFIÉ]` Le titre du scénario dit « removed or
   edited », mais la comparaison porte sur la date des fichiers réguliers : un fichier de test **supprimé** ne laisse
   aucune date à comparer, et la date du répertoire n'est pas lue. Le test fabrique une édition (`Files.setLastModifiedTime`),
   pas une suppression. Une suppression seule n'est pas détectée ; preuve manquante pour la suppression.
2. **Même règle, trois copies.** `[EXISTANT VÉRIFIÉ]` La comparaison « rapport plus récent que les sources » est écrite
   dans `CoverageQualityGateTest`, dans `AggregateCoverageGateTest` et dans `BorrowedCoverageGateTest` (module
   `morpheus-coverage-report`, voir [`coverage-attribution-gap.md`](coverage-attribution-gap.md)). La spec ne parle
   que des deux premières ; la troisième est hors de cette capacité.
3. **« The tests set the times explicitly ».** `[EXISTANT VÉRIFIÉ]` Les deux tests de péremption fabriquent leurs dates
   par `Files.setLastModifiedTime`. Aucun test n'interdit un `sleep` dans ces tests : la propriété tient par écriture, pas
   par une règle.
4. **Version en littéral dans le test D2.** `[EXISTANT VÉRIFIÉ]` `D2RepositoryHardeningArchitectureTest#d2ScriptsReadThePresenceMinimumsFromTheLivingRatchetsAndKeepTheProductVersion`
   écrit le numéro de version du produit comme littéral du test (pas via `ProductMetadata`) : elle doit être mise à jour
   à chaque passage de version (règle de gouvernance : passage de version = lot indivisible).
5. **Refus planté des minimums littéraux.** Les scénarios « A literal minimum is refused… » et « A literal updated to the
   correct value is still refused » sont tenus par une règle qui lit les **vrais** scripts ; aucun test ne fabrique un
   script fautif. La règle porte sur la forme de l'opérande (`[0-9][0-9._]*`), donc la propriété « refuse le littéral
   et non un nombre précis » est vraie par construction. Preuve manquante pour le refus joué.
6. **Parité sur le partage.** « Both platforms agree on the split » : le contrat de verdicts est joué contre le `.sh` et le
   `.ps1` de chaque cible, mais aucun test ne compare **les deux comptes** que les deux plateformes impriment sur les
   mêmes rapports. Preuve partielle.

## Traçabilité

Les scénarios sont nommés par leur titre exact. Archives : `2026-10-10-make-gate-verdicts-follow-living-sources` (R1, R2,
R3), `2026-10-21-count-written-tests-apart-from-generated-ones` (R4, R5, R6) et
`2026-12-16-count-presence-once-from-the-declared-modules` (R7).

| Exigence | Scénario | Conception ou diagramme | Preuve |
|---|---|---|---|
| R1 | D2 refuses a repository that lost most of its tests | activité « Verdict de présence » | [`test_validator_verdicts.py`](../../../scripts/tests/test_validator_verdicts.py)`#test_a_test_count_below_the_minimum_is_refused_with_both_counts` (cible `d2` incluse) |
| R1 | A raised ratchet is followed without editing the script | idem | `#test_raising_the_tests_minimum_in_the_file_turns_the_passing_build_into_a_refusal`, `#test_raising_the_architecture_minimum_in_the_file_turns_the_passing_build_into_a_refusal`, `#test_lowering_the_minimums_in_the_file_lets_a_build_it_refused_pass` |
| R1 | A missing or invalid key is not replaced by a default | idem | `#test_a_missing_minimum_is_refused_by_its_key_before_the_build`, `#test_a_minimum_that_is_not_a_count_is_refused_by_its_key_before_the_build` |
| R1 | A properties file with Windows line endings is read correctly | idem | [`test_read_quality_ratchet.py`](../../../scripts/tests/test_read_quality_ratchet.py)`#test_every_shared_case` (cas « windows line endings … », exécuté contre le `.sh` et le `.ps1`) |
| R1 | A literal minimum is refused by the architecture suite | idem | [`D2RepositoryHardeningArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/d2/D2RepositoryHardeningArchitectureTest.java)`#d2ScriptsReadThePresenceMinimumsFromTheLivingRatchetsAndKeepTheProductVersion` ; refus joué : **preuve manquante** (Écart 5) |
| R1 | A literal updated to the correct value is still refused | idem | même méthode (l'opérande est refusé par sa forme) ; refus joué : **preuve manquante** |
| R1 | The version assertion survives the replacement | idem | même méthode (littéral de la version courante, voir Écart 4) |
| R1 | The source and the keys must be present | idem | même méthode (chemin du fichier, `testsMinimum`, `generatedTestsMinimum`, `architectureTestsMinimum`) |
| R1 | A missing ratchet file is refused before the build | idem | `test_validator_verdicts.py#test_a_missing_ratchet_file_is_refused_before_the_build` |
| R2 | A source edited after the report is refused | activité « Rapport périmé » | [`CoverageQualityGateTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/CoverageQualityGateTest.java)`#aReportOlderThanTheSourcesItMeasuresIsRefusedUnderItsOwnCause` (module `stale-main`) |
| R2 | A removed or edited test also makes the report stale | idem | même méthode (module `stale-test`, édition seule ; **preuve manquante** pour la suppression, Écart 1) |
| R2 | A fresh report is accepted | idem | même méthode (module `fresh`, puis retour à quatre rapports sommés) |
| R2 | A stale aggregate report is refused | idem | [`AggregateCoverageGateTest`](../../../morpheus-coverage-report/src/test/java/com/morpheus/coverage/AggregateCoverageGateTest.java)`#anAggregateReportOlderThanTheSourcesItMeasuresIsRefused` ; l'ordre « avant d'écrire le résumé » tient par l'ordre des appels de `aggregateCoverageIncludesCrossModuleExecutionAndMeetsRatchets`, aucun test ne l'affirme |
| R2 | The tests set the times explicitly | idem | écriture des deux tests ci-dessus (`Files.setLastModifiedTime`) ; aucune règle ne l'impose (Écart 3) |
| R3 | A nested edit is detected although the class directory did not move | activité « Rapport périmé » | `CoverageQualityGateTest#aReportOlderThanTheSourcesItMeasuresIsRefusedUnderItsOwnCause` (module `stale-nested`, `target/classes` plus ancien que le rapport) |
| R3 | The three causes stay distinguishable | idem | même méthode (`never built`, `built but emitted no report`, `older than the sources it measures` dans un même message) |
| R4 | The summary carries both counts | composants « Source des minimums » et activité « Verdict de présence » | `test_validator_verdicts.py#test_the_summary_states_both_counts_and_their_sum_is_the_total` |
| R4 | A parameterised test introduced later is counted as generated | idem | `#test_a_parameterised_test_added_later_counts_as_generated_without_a_change_to_the_validators` |
| R4 | Both platforms agree on the split | idem | contrat de verdicts joué contre le `.sh` et le `.ps1` de chaque cible ; **preuve partielle** (Écart 6) |
| R5 | Removing an option is refused under the generated minimum only | composants « Source des minimums » et activité « Verdict de présence » | `#test_a_shrunk_option_matrix_is_refused_under_the_generated_minimum_alone` |
| R5 | Deleting written tests is refused under the written minimum | idem | `#test_a_test_count_below_the_minimum_is_refused_with_both_counts` |
| R5 | Generated executions cannot make up for written ones | idem | `#test_generated_executions_do_not_make_up_for_written_ones` |
| R5 | A missing generated key is not replaced by a default | idem | `#test_a_generated_minimum_that_is_not_above_zero_is_refused_by_its_key_before_the_build` |
| R5 | The architecture minimum counts written executions | idem | `#test_the_architecture_minimum_counts_written_executions_and_a_factory_there_counts_as_generated`, `#test_a_factory_in_the_architecture_module_raises_the_generated_count_only` |
| R6 | A factory whose source returns nothing | sans diagramme | [`GeneratedCasesTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/GeneratedCasesTest.java)`#aFactoryThatBuiltNoTestFailsAndNamesItself` |
| R6 | A new factory without the assertion is refused | idem | [`TestFactoryAssertsItsSourceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/TestFactoryAssertsItsSourceTest.java)`#everyTestFactoryOfTheRepositoryAssertsItsSourceIsNotEmpty`, `#aFactoryThatDoesNotAssertItsSourceIsReportedByName`, `#noGeneratingTestAllowsZeroInvocations` |
| R7 | Every validator delegates its count | composants « Source des minimums » | `RepositoryTreeOwnershipTest#onlyTheTwoCountersNameTheSuffixOfAGeneratedExecution` ; `#theScriptScansSeeTheCountersAndTheValidators` |
| R7 | A copy of the rule in a validator is refused | idem | même méthode ; violation plantée dans `validate-m22.sh` et `validate-d2.ps1`, refus qui nomme le script et la ligne, puis retour arrière |
| R7 | Both libraries agree on one list of cases | idem | [`test_surefire_totals.py`](../../../scripts/tests/test_surefire_totals.py) (`ShellCounterTest`, `PowerShellCounterTest`) |
| R7 | The summary carries the same counts as before | idem | `test_validator_verdicts.py` (cas existants, attentes inchangées) ; relevé réel d'un `validate-*` sur Windows : **preuve manquante** avant un run de CI |
| R8 | Écart égal au maximum | activité « Verdict d'un compte » | [`test_presence_floor.py`](../../../scripts/tests/test_presence_floor.py)`#test_a_gap_equal_to_the_margin_passes_without_a_warning` |
| R8 | Écart juste au-delà | idem | `#test_a_gap_one_beyond_the_margin_warns_for_that_key_alone_and_writes_nothing`, `#test_every_forgotten_floor_is_named_at_once_as_an_annotation_under_github_actions` |
| R8 | Compte sous son plancher | idem | `#test_a_count_below_its_floor_is_refused_as_a_regression` |
| R8 | Écart maximal absent ou invalide | composants « Juge de l'écart » | `#test_a_missing_margin_is_refused_by_its_key_without_a_default`, `#test_a_margin_of_zero_is_refused_by_its_key`, `#test_a_margin_that_is_not_an_integer_is_refused_by_its_key` ; `validate-m20.ps1` : [`test_validator_entry_refusals.py`](../../../scripts/tests/test_validator_entry_refusals.py)`#test_a_missing_margin_is_refused_by_its_key_before_the_build` |
| R8 | Même verdict sur les deux systèmes | idem | les lignes attendues de `test_presence_floor.py`, écrites une fois et jouées contre le `.sh` et le `.ps1` |
| R9 | Plancher en retard avant un tag | composants « Juge de l'écart » | `test_validator_entry_refusals.py#test_a_forgotten_floor_is_refused_on_request_before_anything_is_built` ; `ReleaseGateRehearsalContractTest#theRequestedRehearsalAloneAsksTheReleaseBuildToRefuseAForgottenFloor` ; le run réel d'une répétition demandée : **preuve manquante** avant la CI |
| R9 | Plancher en retard pendant la nocturne | idem | `test_validator_entry_refusals.py#test_without_the_option_a_forgotten_floor_is_a_warning_and_the_run_goes_on` ; `ReleaseGateRehearsalContractTest#theRequestedRehearsalAloneAsksTheReleaseBuildToRefuseAForgottenFloor` |
| R9 | Planchers à jour | activité « Verdict d'un compte » | `test_validator_entry_refusals.py#test_floors_within_the_margin_are_not_refused_on_request` |
| R9 | Le refus cesse d'être demandé | composants « Juge de l'écart » | `ReleaseGateRehearsalContractTest#aFloorRefusalThatIsNoLongerAskedOrIsAskedElsewhereIsRefused` |

## Sources

- Règles du dépôt : `.claude/rules/testing.md` (deux mesures de présence), `.claude/rules/coverage.md` (deux échelles de couverture),
  `.claude/rules/meta.md` (chiffres périssables).
- Décision : [`docs/developer/QUALITY_BUDGETS.md`](../QUALITY_BUDGETS.md) ; comptage
  écrit / généré : ADR-0089 (cité par `.claude/rules/testing.md`).
- Pages liées : [`validator-self-test.md`](validator-self-test.md), [`gate-reachability.md`](gate-reachability.md),
  [`coverage-qualification-evidence.md`](coverage-qualification-evidence.md).
- Archives OpenSpec : `2026-10-10-make-gate-verdicts-follow-living-sources`,
  `2026-10-21-count-written-tests-apart-from-generated-ones`,
  `2026-12-16-count-presence-once-from-the-declared-modules`.
