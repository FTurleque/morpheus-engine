# Constats comptés par une règle de politique (`policy-findings-metric`)

Spec de référence : [`openspec/specs/policy-findings-metric/spec.md`](../../../openspec/specs/policy-findings-metric/spec.md)
· Changement archivé `2026-12-26-count-only-warnings-and-errors-in-the-findings-policy-metric`
· Relevé du 2026-12-26.

## Objet et périmètre

La métrique `FINDINGS` d'une règle `QUALITY_THRESHOLD` compte les constats du rapport qualité qui demandent une action. Un
constat qui informe reste dans le rapport et ne bloque personne.

- **Acteurs** : `QualityReportMetrics#findingsAboveInformation`, seul propriétaire du compte ; `DefaultPolicyFactResolver`,
  qui le lit pour les règles évaluées par la CLI, MCP et HTTP.
- **Inclus** : la valeur observée de `FINDINGS`.
- **Exclus** : la gravité de chaque code de constat ; les autres métriques, qui nomment leur population ; le coût d'une
  évaluation ([`policy-evaluation-cost`](policy-evaluation-cost.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | La métrique FINDINGS ne compte que les avertissements et les erreurs | `WARNING`, `ERROR` et `FATAL` comptent, `INFO` jamais | `[EXIGENCE]` |

## Comportement détaillé

- `[DÉCISION]` Le compte est `totalFindings` moins les constats `INFO` de `findingsBySeverity`. Il ne dépend d'aucun code :
  un code informatif ajouté au rapport ne change le verdict d'aucune règle.
- `[EXISTANT VÉRIFIÉ]` Codes de gravité `INFO` : `ACCEPTANCE_CRITERION_UNKNOWN`, `CHANGE_COMPLETENESS_PARTIALLY_OBSERVABLE`,
  `DECISION_JUSTIFICATION_UNAVAILABLE`, `REQUIREMENT_WITHOUT_SCENARIO`.
- `[EXISTANT VÉRIFIÉ]` `totalFindings`, les constats et leurs répartitions, rendus par `quality`, `get_quality_report` et la
  route de diagnostics, comptent toutes les gravités.
- Un compte de zéro est une mesure. Sans snapshot `ACTIVE`, le fait est `UNKNOWN`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui compte les constats qu'une règle juge ? | Gouvernance et portefeuille ; Requêtes et analyse | R1 | [ci-dessous](#qui-compte-les-constats-quune-règle-juge-) |
| Activité | flowchart (activité, adaptation UML) | Quel constat une règle FINDINGS compte-t-elle ? | Gouvernance et portefeuille | R1 | [ci-dessous](#quel-constat-une-règle-findings-compte-t-elle-) |

### Qui compte les constats qu'une règle juge ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence : La métrique FINDINGS ne compte que les
avertissements et les erreurs

```mermaid
flowchart LR
    subgraph gouvernance["Gouvernance et portefeuille"]
        evaluation["PolicyEvaluationService"]
        resolver["DefaultPolicyFactResolver"]
    end
    subgraph analyse["Requêtes et analyse"]
        report["QualityReportService"]
        metrics["QualityReportMetrics"]
    end
    evaluation --> resolver
    resolver -->|"assess"| report
    report --> metrics
    resolver -->|"findingsAboveInformation"| metrics
```

`QualityReportMetrics` déduit le compte de sa répartition par gravité. Le résolveur le lit et ne connaît aucune gravité.

### Quel constat une règle FINDINGS compte-t-elle ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence : La métrique FINDINGS ne compte que les
avertissements et les erreurs

```mermaid
flowchart TD
    snapshot{"snapshot ACTIVE ?"} -- "non" --> inconnu["UNKNOWN"]
    snapshot -- "oui" --> constat["constat du rapport qualité"]
    constat --> total["compté dans totalFindings"]
    total --> gravite{"gravité INFO ?"}
    gravite -- "oui" --> ignore["absent de FINDINGS"]
    gravite -- "non : WARNING et au-delà" --> compte["compté dans FINDINGS"]
    compte --> seuil{"seuil de la règle tenu ?"}
    ignore --> seuil
    seuil -- "oui" --> passe["PASS"]
    seuil -- "non" --> echec["FAIL"]
```

Un compte de zéro est une mesure : seule l'absence de snapshot `ACTIVE` rend le fait inconnu.

## Traçabilité

| Exigence | Scénario | Preuve |
|---|---|---|
| R1 | Le seul constat est une information | [`QualityThresholdFactTest`](../../../morpheus-application/src/test/java/com/morpheus/application/policy/QualityThresholdFactTest.java)`#aSnapshotWhoseOnlyFindingIsInformationalPassesTheNoFindingsRule` |
| R1 | Un avertissement compte | `QualityThresholdFactTest#aRequirementWithoutAScenarioIsReportedAndCountsInNoMetric` |
| R1 | Aucun constat | `QualityThresholdFactTest#everyCountMetricIsMeasuredOnAnEmptySnapshot` |

## Sources

- ADR : [ADR-0124](../../architecture/adr/ARCH-0124-qualite-findings-et-faits-tri-etat.md), constats de qualité et faits
  tri-état.
- Pages liées : [couverture des exigences par les scénarios](requirement-scenario-coverage.md),
  [plateforme de politiques](../POLICY_PLATFORM.md).
