# Test sauté : justification et publication (`skipped-test-justification`)

Spec de référence : [`openspec/specs/skipped-test-justification/spec.md`](../../../openspec/specs/skipped-test-justification/spec.md)
· Changement archivé : `2026-12-15-refuse-a-test-disabled-on-both-ci-platforms`
· Changement `2026-12-30-make-two-silent-tests-fail-or-skip-visibly` (R4)
· Vues relevées le 2026-12-24 sur `9edf499a` ; vue « Composants » relevée le 2026-12-30.

## Objet et périmètre

Un test du réacteur n'est sauté que pour une raison que le build sait nommer, aucune condition ne le désactive sur les
deux plateformes de CI à la fois, aucun test ne remplace un saut par un retour anticipé, et les sauts d'un build sont publiés.
Quatre contrôles se complètent : deux lisent les sources, un lit les rapports Surefire de la plateforme qui a couru, le dernier
publie le compte.

- **Acteurs** : auteur d'un test ; build (suite d'architecture, gate des sautés, validateurs de présence) ; CI.
- **Inclus** : les conditions `@EnabledOnOs` / `@DisabledOnOs` des sources de test de tous les modules, et les `if`
  de ces sources dont la condition nomme un système ; les rapports Surefire des modules déclarés ;
  la ligne de verdict et le relevé de `validate-m21.*` et de `validate-d2.*`.
- **Exclus** : retrancher les sautés des comptes de présence : le total Surefire reste la somme du déclaré et du généré
  (ADR-0089), et les sautés sont publiés à part.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A test of the reactor SHALL be skipped only by an operating-system condition | après les rapports, tout saut hors condition d'OS, hypothèse avortée comprise, fait échouer le build en nommant le test et la raison | `[EXIGENCE]` |
| R2 | An operating-system condition MUST leave its test enabled on Linux or on Windows | la combinaison des conditions de la classe et de la méthode laisse le test actif sur Linux ou sur Windows ; sinon le refus nomme classe, méthode et conditions | `[EXIGENCE]` |
| R3 | A presence validator SHALL publish the number of skipped executions | `validate-m21` et `validate-d2`, sur les deux plateformes, écrivent le compte des sautés dans leur verdict et leur relevé, zéro compris | `[EXIGENCE]` |
| R4 | Un test propre à un système le déclare par une condition, jamais par un retour anticipé | une source de test dont un `if` nomme un système fait échouer la suite, qui nomme le fichier et la ligne, quand une de ses branches finit par `return;` ou quand, sans `else`, il termine une méthode de test | `[EXIGENCE]` |

## Comportement détaillé

- **R1** (`[EXISTANT VÉRIFIÉ]`, [`SkippedTestReasonGateTest`](../../../morpheus-coverage-report/src/test/java/com/morpheus/coverage/SkippedTestReasonGateTest.java)) :
  le gate lit les rapports de la plateforme qui exécute le build. Il ne peut pas voir un test que les rapports de cette
  plateforme n'ont pas sauté parce qu'une condition d'OS l'a exclu de toutes.
- **R2** ([`OperatingSystemConditionLeavesACiPlatformTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/OperatingSystemConditionLeavesACiPlatformTest.java),
  classe de cohérence) : règle textuelle sur les sources de test, indépendante de la plateforme. L'ensemble des systèmes
  où un test est actif est l'intersection des conditions de sa classe, de ses classes englobantes et de sa méthode ; s'il ne
  contient ni Linux ni Windows, le test est refusé. Une condition qui n'est pas une constante littérale, et une annotation
  composée qui porte une condition, sont refusées par leur nom. Un nom d'OS écrit dans un commentaire ou un bloc de texte
  n'est pas une condition.
- **R3** (`scripts/validate-m21.*`, `scripts/validate-d2.*`, qui lisent `scripts/lib/Get-SurefireTotals.ps1` et
  `scripts/lib/surefire-totals.sh`) : la ligne de verdict des tests porte `skipped=<n>` et le relevé `validation-summary.txt`
  porte `skippedTests=<n>`, à côté de `tests=`, qui reste le total. Chaque plateforme publie le compte de son propre run.
- **R4** ([`OperatingSystemEarlyReturnTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/OperatingSystemEarlyReturnTest.java),
  classe de cohérence) : règle textuelle sur les sources de test de tous les modules. Un `if` est jugé quand sa condition nomme
  Windows, Linux, macOS, `os.name` ou une constante de `OS` ; il est refusé quand une de ses branches finit par `return;`, ou
  quand il termine une méthode de test sans `else` : ailleurs, le test finirait sans la preuve qu'il enferme. Une branche qui
  rend une valeur est admise : elle choisit, elle n'interrompt aucune preuve. Une forme citée dans un commentaire ou un
  littéral n'est pas lue. Les tests qui exécutent les hooks sous Windows PowerShell déclarent ainsi leur système
  ([`ClaudeHooksContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ClaudeHooksContractTest.java)).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | composants (`flowchart`, adaptation UML) | Quel contrôle voit un test qui ne prouve rien sur un système ? | Gates et preuves | R1, R2, R4 | ci-dessous |
| Contrôles d'un saut | activité (`flowchart`, adaptation UML) | Quelle vérification voit quoi ? | Gates et preuves ; Distribution et CI | R1, R2, R3 | ci-dessous |
| Plateformes d'un test | activité (`flowchart`, adaptation UML) | Comment la règle calcule-t-elle les plateformes d'un test ? | Gates et preuves | R2 | ci-dessous |

Non applicables : séquence (les contrôles se suivent sans s'appeler) ; paquets (aucune dépendance entre modules en jeu) ; classes (aucun type du produit) ; états (un test est exécuté ou sauté, sans cycle) ; persistance (rapports Surefire, aucune table) ; déploiement (les deux runners de CI, dans la vue « Contrôles d'un saut ») ; cas d'utilisation et contexte (aucun acteur hors de l'auteur d'un test).

### Quel contrôle voit un test qui ne prouve rien sur un système ?

Type : composants (`flowchart`, adaptation UML) · Existant vérifié, lu dans les trois classes de test · Exigences R1, R2, R4.

```mermaid
flowchart LR
    early["Test à retour anticipé"]
    condition["Test à condition de système"]
    subgraph gates["Gates et preuves"]
        reason["SkippedTestReasonGateTest"]
        platforms["OperatingSystemConditionLeavesACiPlatformTest"]
        returns["OperatingSystemEarlyReturnTest"]
    end
    report["Rapport Surefire"]
    condition -->|"sauté, raison écrite"| report
    early -->|"réussi sans preuve"| report
    report -->|R1| reason
    condition -->|R2| platforms
    early -->|"R4 : refusé sur la source"| returns
```

Le rapport ne distingue pas un retour anticipé d'une preuve : seul un contrôle sur la source peut le refuser.

### Quelle vérification voit quoi ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans les deux classes de test et `scripts/lib/` · Exigences R1, R2, R3.

```mermaid
flowchart TB
    S["sources de test, toutes plateformes"] -->|R2| A{"actif sur LINUX ou WINDOWS ?"}
    A -->|non| F1["build refusé : classe, méthode, conditions"]
    A -->|oui| R["exécution sur chaque runner"]
    R --> G["R1 : SkippedTestReasonGateTest, rapports de ce runner"]
    G -->|saut hors condition d'OS| F2["build refusé : test, raison"]
    G -->|saut d'OS ou aucun saut| V["R3 : validateurs, sautés publiés"]
```

La règle sur les sources voit ce qu'aucun rapport ne montre : un test exclu des deux plateformes. Le gate des rapports
voit ce qu'aucune source ne dit : une hypothèse avortée à l'exécution. Les validateurs publient ensuite le compte.

### Comment la règle calcule-t-elle les plateformes d'un test ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `OperatingSystemConditionLeavesACiPlatformTest` · Exigence R2.

```mermaid
flowchart TD
    M["méthode de test d'une source"]
    L["conditions de la méthode,<br/>de sa classe et des classes englobantes"]
    C{"constantes littérales,<br/>sans annotation composée ?"}
    T["partir de tous les systèmes"]
    E["EnabledOnOs : garder les systèmes nommés<br/>DisabledOnOs : retirer les systèmes nommés"]
    Q{"LINUX ou WINDOWS reste ?"}
    X0["refus : la condition illisible est nommée"]
    X1["refus : classe, méthode et conditions"]
    OK["test admis"]
    M --> L --> C
    C -- "non" --> X0
    C -- "oui" --> T --> E --> Q
    Q -- "non" --> X1
    Q -- "oui" --> OK
```

Le calcul est une intersection : deux conditions justes chacune peuvent s'exclure ensemble, et c'est leur combinaison qui
est jugée. Une condition que la règle ne sait pas lire est refusée plutôt que supposée active.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Test actif sur une plateforme seulement** : une condition qui laisse Linux ou Windows actif est
  acceptée ; le test est alors sauté sur l'autre plateforme, et ce saut est publié par R3 sans être retranché des comptes.
- `[EXISTANT VÉRIFIÉ]` **Limite de R4** : la règle lit des noms et deux formes. Lui échappent, et relèvent de la revue : une
  condition qui interroge le système par un nom neutre (booléen calculé ailleurs, séparateur de chemin, vue d'attributs de
  fichier) ; une preuve enfermée dans une condition à l'intérieur d'une boucle, d'un `try` ou d'une aide ; un `else if` sur autre
  chose dont le bloc sort après d'autres instructions ; un `switch` sur le système ; un `catch` qui sort par `return;`. La
  présence d'une raison sur une condition de système n'est pas contrôlée non plus.
- **Décision du mainteneur** : les sautés sont publiés à part, sans être retranchés des seuils de présence, ce qui évite
  de remplacer ADR-0089 ; retrancher les sautés des comptes reste une option que cette page n'adopte pas.
- **Preuve de présence sur deux plateformes** : le relevé `skipped=` de chaque plateforme se lit dans l'artefact de
  chaque run de CI. Cette page n'en a relevé aucun : **preuve manquante**.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A failed assumption is refused on the platform where it happens | activité « Contrôles d'un saut », nœud `G` | gate existant | `SkippedTestReasonGateTest#anOperatingSystemConditionIsAcceptedAndEveryOtherSkipIsNamedWithItsReason`, `#aTestedModuleWithoutReportsIsRefusedRatherThanReadAsHavingSkippedNothing` (un module testé sans rapport est refusé) |
| R1 | An operating-system condition is accepted | activité « Contrôles d'un saut », nœud `G` | idem | même méthode |
| R2 | A test enabled on macOS only is refused | activité « Plateformes d'un test » | archive `2026-12-15-refuse-a-test-disabled-on-both-ci-platforms` | `OperatingSystemConditionLeavesACiPlatformTest#aTestEnabledOnMacOnlyIsRefusedWithItsClassMethodAndCondition` ; violation plantée sur `AllowedWorkspaceRootsTest#rejectsWindowsJunctionInsideRoot` (`@EnabledOnOs(OS.MAC)`), refus qui nomme le fichier, la méthode et `[MAC]`, puis retour arrière |
| R2 | A test disabled on both CI platforms is refused | activité « Plateformes d'un test » | idem | `#aTestDisabledOnBothCiPlatformsIsRefused` |
| R2 | Two conditions that exclude each other are refused | activité « Plateformes d'un test » | idem | `#aClassConditionAndAMethodConditionThatExcludeEachOtherAreRefusedTogether` |
| R2 | A test for one CI platform is accepted | activité « Plateformes d'un test » | idem | `#aTestForOneCiPlatformOrBothIsAccepted`, `#noOperatingSystemConditionOfTheRepositoryDisablesATestOnBothCiPlatforms` |
| R3 | The summary names the skips | activité « Contrôles d'un saut », nœud `V` | idem | [`test_validator_verdicts.py`](../../../scripts/tests/test_validator_verdicts.py)`#test_skipped_executions_are_published_in_the_verdict_and_the_summary_and_not_subtracted` (`SkippedPublicationContract`, `validate-m21` et `validate-d2`, `.sh` et `.ps1`) ; relevés des deux plateformes : **preuve manquante** (Écarts) |
| R3 | A run with no skip says so | activité « Contrôles d'un saut », nœud `V` | idem | `#test_a_build_without_a_skip_publishes_a_zero` |
| R4 | Retour anticipé hors de Windows | composants, nœud `returns` | `2026-12-30-make-two-silent-tests-fail-or-skip-visibly` | `OperatingSystemEarlyReturnTest#noTestSourceOfTheRepositoryReturnsEarlyDependingOnTheSystem`, `#anEmptyReturnUnderAConditionOnTheSystemIsRefusedInEachOfItsForms`, `#theScanReadsTheTestSourcesOfEveryModuleAndNamesTheFileAndTheLine` |
| R4 | Preuve enfermée dans une condition | composants, nœud `returns` | idem | `OperatingSystemEarlyReturnTest#aTestWhoseEndIsHeldInAConditionOnTheSystemIsRefused` |
| R4 | Test déclaré pour Windows, exécuté sous Linux | composants, nœuds `condition` et `reason` | idem | `ClaudeHooksContractTest` sous Linux : deux méthodes sautées avec leur raison ; `SkippedTestReasonGateTest#everyTestThisReactorSkippedWasDisabledByAnOperatingSystemCondition` |
| R4 | Test déclaré pour Windows, exécuté sous Windows | composants, nœud `condition` | idem | `ClaudeHooksContractTest#theShellHookBlocksADestructiveCommandAndLeavesAnOrdinaryOneAlone`, `#theEditingHookTellsTheModelThatAGovernanceFileChanged` |
| R4 | Choix d'une valeur selon le système | composants, nœud `returns` | idem | `OperatingSystemEarlyReturnTest#aChoiceOrAConditionOnSomethingElseIsAccepted` |

## Sources

- Décision d'ADR liée : ADR-0089 (somme du déclaré et du généré égale au total Surefire).
- Pages liées : [`gate-verdict-currency.md`](gate-verdict-currency.md), [`gate-reachability.md`](gate-reachability.md).
