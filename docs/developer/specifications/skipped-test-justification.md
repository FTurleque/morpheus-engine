# Test sauté : justification et publication (`skipped-test-justification`)

Spec de référence : delta [`openspec/changes/refuse-a-test-disabled-on-both-ci-platforms/specs/skipped-test-justification/spec.md`](../../../openspec/changes/refuse-a-test-disabled-on-both-ci-platforms/specs/skipped-test-justification/spec.md),
consolidé dans `openspec/specs/` à l'archivage · Changement : `refuse-a-test-disabled-on-both-ci-platforms`.

## Objet et périmètre

Un test du réacteur n'est sauté que pour une raison que le build sait nommer, aucune condition ne le désactive sur les
deux plateformes de CI à la fois, et les sauts d'un build sont publiés. Trois contrôles se complètent : le premier lit les
sources, le deuxième lit les rapports Surefire de la plateforme qui a couru, le troisième publie le compte.

- **Acteurs** : auteur d'un test ; build (suite d'architecture, gate des sautés, validateurs de présence) ; CI.
- **Inclus** : les conditions `@EnabledOnOs` / `@DisabledOnOs` des sources de test de tous les modules ; les rapports
  Surefire des modules déclarés ; la ligne de verdict et le relevé de `validate-m21.*` et de `validate-d2.*`.
- **Exclus** : retrancher les sautés des comptes de présence : le total Surefire reste la somme du déclaré et du généré
  (ADR-0089), et les sautés sont publiés à part.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A test of the reactor SHALL be skipped only by an operating-system condition | après les rapports, tout saut hors condition d'OS, hypothèse avortée comprise, fait échouer le build en nommant le test et la raison | `[EXISTANT VÉRIFIÉ]` |
| R2 | An operating-system condition MUST leave its test enabled on Linux or on Windows | la combinaison des conditions de la classe et de la méthode laisse le test actif sur Linux ou sur Windows ; sinon le refus nomme classe, méthode et conditions | `[EXIGENCE]` |
| R3 | A presence validator SHALL publish the number of skipped executions | `validate-m21` et `validate-d2`, sur les deux plateformes, écrivent le compte des sautés dans leur verdict et leur relevé, zéro compris | `[EXIGENCE]` |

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

## Diagrammes

Question : quelle vérification voit quoi ?

```mermaid
flowchart TB
    S[sources de test, toutes plateformes] -->|R2| A{actif sur LINUX ou WINDOWS ?}
    A -->|non| F1[build refusé : classe, méthode, conditions]
    A -->|oui| R[exécution sur chaque runner]
    R --> G[R1 : SkippedTestReasonGateTest, rapports de ce runner]
    G -->|saut hors condition d'OS| F2[build refusé : test, raison]
    G -->|saut d'OS| V[R3 : validateurs, sautés publiés]
```

Existant : le contrôle `G`. Nouveau : `A` et `V`.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Test actif sur une plateforme seulement** : une condition qui laisse Linux ou Windows actif est
  acceptée ; le test est alors sauté sur l'autre plateforme, et ce saut est publié par R3 sans être retranché des comptes.
- **Décision du mainteneur** : les sautés sont publiés à part, sans être retranchés des seuils de présence, ce qui évite
  de remplacer ADR-0089 ; retrancher les sautés des comptes reste une option que cette page n'adopte pas.
- **Preuve de présence sur deux plateformes** : le relevé `skipped=` de chaque plateforme se lit sur un run de CI ; aucun
  run n'a eu lieu pour ce changement.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A failed assumption is refused on the platform where it happens | `G` | gate existant | `SkippedTestReasonGateTest#anOperatingSystemConditionIsAcceptedAndEveryOtherSkipIsNamedWithItsReason` |
| R1 | An operating-system condition is accepted | `G` | idem | même méthode |
| R2 | A test enabled on macOS only is refused | `A` | `refuse-a-test-disabled-on-both-ci-platforms` | `OperatingSystemConditionLeavesACiPlatformTest#aTestEnabledOnMacOnlyIsRefusedWithItsClassMethodAndCondition` ; violation plantée sur `AllowedWorkspaceRootsTest#rejectsWindowsJunctionInsideRoot` (`@EnabledOnOs(OS.MAC)`), refus qui nomme le fichier, la méthode et `[MAC]`, puis retour arrière |
| R2 | A test disabled on both CI platforms is refused | `A` | idem | `#aTestDisabledOnBothCiPlatformsIsRefused` |
| R2 | Two conditions that exclude each other are refused | `A` | idem | `#aClassConditionAndAMethodConditionThatExcludeEachOtherAreRefusedTogether` |
| R2 | A test for one CI platform is accepted | `A` | idem | `#aTestForOneCiPlatformOrBothIsAccepted`, `#noOperatingSystemConditionOfTheRepositoryDisablesATestOnBothCiPlatforms` |
| R3 | The summary names the skips | `V` | idem | `scripts/tests/test_validator_verdicts.py` (`SkippedPublicationContract`, `validate-m21` et `validate-d2`, `.sh` et `.ps1`) ; relevés des deux plateformes : **preuve manquante** avant un run de CI |
| R3 | A run with no skip says so | `V` | idem | même classe de tests, cas « zéro » |

## Sources

- Décision d'ADR liée : ADR-0089 (somme du déclaré et du généré égale au total Surefire).
- Pages liées : [`gate-verdict-currency.md`](gate-verdict-currency.md), [`gate-reachability.md`](gate-reachability.md).
