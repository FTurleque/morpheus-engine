# Couverture des exigences par les scénarios (`requirement-scenario-coverage`)

Spec de référence : [`openspec/specs/requirement-scenario-coverage/spec.md`](../../../openspec/specs/requirement-scenario-coverage/spec.md)
· Changement archivé `2026-12-26-report-requirements-without-a-scenario`
· Relevé du 2026-12-26.

## Objet et périmètre

Ce que le rapport qualité dit du lien entre les exigences courantes et les scénarios d'un snapshot publié, et ce qu'il
s'interdit d'en déduire.

- **Acteurs** : l'auteur de spécifications qui lance `quality` ; un client HTTP ou MCP qui lit le même rapport ; un pack
  de règles qui en compte les constats.
- **Inclus** : le constat `REQUIREMENT_WITHOUT_SCENARIO`, la part des exigences couvertes et le statut de cette mesure.
- **Exclus** : la qualité d'un scénario (ses étapes manquantes sont un diagnostic du provider) ; toute conversion d'un
  scénario en critère d'acceptation ; toute décision de cycle de vie.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une exigence courante sans scénario est un constat du rapport qualité | un constat par exigence qu'aucun scénario du même snapshot ne référence | `[EXIGENCE]` |
| R2 | La couverture par les scénarios est mesurée ou dite non mesurée | un statut avant le ratio ; aucun nombre sans mesure | `[EXIGENCE]` |
| R3 | Un scénario n'est jamais compté comme critère d'acceptation | `NO_CRITERIA` reste `NO_CRITERIA`, quels que soient les scénarios | `[EXIGENCE]` |

## Comportement détaillé

### Le constat (R1)

`[EXISTANT VÉRIFIÉ]` `ScenarioQualityService` compare les exigences `CURRENT` du snapshot aux `requirementId` de ses
scénarios. Chaque exigence sans scénario donne un constat :

| Champ | Valeur |
|---|---|
| `code` | `REQUIREMENT_WITHOUT_SCENARIO` |
| `severity`, `evidenceKind` | `INFO`, `DETERMINISTIC` |
| `subjectKind`, `subjectIdentity` | `REQUIREMENT` et l'identité de l'exigence |
| `details` | `requirementId`, `requirementTitle`, `specificationId`, `snapshotId` |
| `evidenceIds` | la preuve de provenance de l'exigence |

Les constats suivent l'ordre du rapport : sujet, code, message. Un scénario sans exigence, ou qui référence une exigence
qui n'est pas `CURRENT`, compte parmi les scénarios et ne couvre rien.

### La mesure (R2)

Quatre membres de `metrics` la portent : `totalScenarios`, `requirementsWithScenario`, `scenarioCoverageRatio` et
`scenarioCoverageStatus`. `QualityReportMetrics` seul décide du statut (ADR-0124) :

| `scenarioCoverageStatus` | Quand | `scenarioCoverageRatio` | Constats |
|---|---|---|---|
| `MEASURED` | au moins une exigence et un scénario | la part, de `0.0` à `1.0` | un par exigence sans scénario |
| `UNDEFINED_EMPTY_POPULATION` | aucune exigence courante | `null` | aucun |
| `NO_SCENARIO_OBSERVED` | des exigences, aucun scénario | `null` | aucun |

`NO_SCENARIO_OBSERVED` ne dit pas pourquoi : aucun store ne garde ce que le provider a su lire, donc une source sans
scénario et un provider qui ne les lit pas sont la même observation. Ce n'est ni 0 % ni un échec.

Les ratios `requirementCoverageRatio` et `taskCoverageRatio` valent `1.0` par convention sur une population vide ; celui-ci
vaut `null`.

### Où il est rendu

| Surface | Rendu |
|---|---|
| `quality` | `scenarioCoverage=` suivi du ratio, ou du statut quand il n'est pas mesuré |
| `quality --json`, `GET /api/v1/projects/{projectId}/diagnostics` | les quatre membres et les constats |
| `get_quality_report` | les mêmes membres ; les constats par page |
| métrique `FINDINGS` d'une règle `QUALITY_THRESHOLD` | ne le compte pas : il est de gravité `INFO` ([constats comptés par une règle](policy-findings-metric.md)) ; aucune autre métrique de règle ne change |

### Coût

`[EXISTANT VÉRIFIÉ]` L'analyse reçoit le contenu et les exigences que le rapport a déjà lus : elle n'ajoute aucune
lecture de store, quel que soit le nombre d'exigences.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Où la couverture par les scénarios est-elle calculée ? | surfaces, application | R1, R2, R3 | [ci-dessous](#où-la-couverture-par-les-scénarios-est-elle-calculée-) |
| Activité | flowchart (activité, adaptation UML) | Quand le constat est-il émis, et quand la mesure est-elle refusée ? | application | R1, R2 | [ci-dessous](#quand-le-constat-est-il-émis-et-quand-la-mesure-est-elle-refusée-) |
| Séquence | sequenceDiagram (UML) | Dans quel ordre un rapport lit-il son snapshot ? | application, persistance | R1 | [`quality-report-traceability-cost.md`](quality-report-traceability-cost.md#dans-quel-ordre-un-rapport-lit-il-son-snapshot-) |

Non applicables : classes, états et persistance (aucun port, cycle de vie ni table) ; paquets, déploiement et contexte
(aucune dépendance de module, processus ni système externe) ; cas d'utilisation (aucune commande propre).

### Où la couverture par les scénarios est-elle calculée ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        cli["MorpheusQualityCli"]
        api["MorpheusDiagnosticsApiService"]
        mcp["MorpheusQualityMcpTools"]
    end
    subgraph app["Application"]
        policy["PolicyRuntimeServices"]
        report["QualityReportService"]
        read["PublishedSnapshotReadings"]
        scen["ScenarioQualityService"]
        acc["AcceptanceQualityService"]
        others["Quatre autres analyses"]
    end
    content{{"SnapshotBusinessContentStore"}}
    reqs{{"VersionedRequirementStore"}}
    cli --> report
    api --> report
    mcp --> report
    policy --> report
    report --> read
    read --> content
    read --> reqs
    report --> scen
    report --> acc
    report --> others
    scen --> read
```

`ScenarioQualityService` ne tient aucun port. Rien ne le relie à `AcceptanceQualityService` : aucune des deux mesures ne lit
l'autre.

### Quand le constat est-il émis, et quand la mesure est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart TD
    start(["Snapshot publié"]) --> pop{"Au moins une exigence courante ?"}
    pop -->|"non"| empty(["UNDEFINED_EMPTY_POPULATION, aucun ratio, aucun constat"])
    pop -->|"oui"| seen{"Au moins un scénario ?"}
    seen -->|"non"| none(["NO_SCENARIO_OBSERVED, aucun ratio, aucun constat"])
    seen -->|"oui"| each{"Pour chaque exigence : un scénario la référence ?"}
    each -->|"non"| finding["Constat REQUIREMENT_WITHOUT_SCENARIO"]
    each -->|"oui"| covered["Exigence comptée couverte"]
    finding --> measured(["MEASURED, ratio"])
    covered --> measured
```

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le statut se décide sur le snapshot entier. Dans un snapshot composé de plusieurs providers dont un
  seul lit les scénarios, les exigences des autres providers reçoivent le constat : le snapshot ne garde pas de quel
  provider une catégorie est absente.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Une exigence sans scénario parmi trois | activité | `2026-12-26-report-requirements-without-a-scenario` | [`ScenarioQualityServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/quality/ScenarioQualityServiceTest.java)`#theOneRequirementOfThreeWithoutAScenarioIsTheOneFindingAndItIsNamed` ; [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#theOneRequirementOfThreeWithoutAScenarioIsNamedAndTheShareOfTheOthersIsPrinted` ; [`MorpheusApiProjectSyncIntegrationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusApiProjectSyncIntegrationTest.java)`#theDiagnosticsNameTheRequirementWithoutAScenarioAndTheShareThatHasOne` ; [`QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest.java)`#theRequirementWithoutAScenarioIsTheSameFindingInBoth` |
| R1 | Toutes les exigences ont un scénario | activité | idem | `ScenarioQualityServiceTest#aSnapshotWhoseRequirementsAllHaveAScenarioHasNoFindingAndAFullCoverage` |
| R1 | Scénario d'un autre snapshot | — | idem | `ScenarioQualityServiceTest#aScenarioOfARetiredSnapshotDoesNotCoverTheRequirementInTheActiveOne` |
| R2 | Mesure sur un snapshot OpenSpec | activité | idem | `ScenarioQualityServiceTest#threeRequirementsOfFourWithAScenarioAreThreeQuarters` |
| R2 | Aucune exigence | activité | idem | `ScenarioQualityServiceTest#withoutARequirementThePopulationIsEmptyAndNoRatioIsGiven` ; `MorpheusCliTest#aProjectWithoutRequirementsOrTasksHasNoCoverageMeasurement` |
| R2 | Aucun scénario observé | activité | idem | `ScenarioQualityServiceTest#withoutAnObservedScenarioTheCoverageIsNotMeasuredAndNoRequirementIsBlamed` ; `MorpheusCliTest#aProjectWhoseSourceHasNoScenarioPrintsAStatusAndNoShare` ; [`QualityAndChangeAnalysisMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/QualityAndChangeAnalysisMcpToolsTest.java)`#withoutAnObservedScenarioTheReportGivesNoCoverageAndBlamesNoRequirement` |
| R3 | Scénarios présents, aucun critère | composants | idem | `ScenarioQualityServiceTest#scenariosLeaveTheAcceptanceCoverageWithoutCriteria`, `#aCriterionKeepsItsOwnFindingWhetherItsRequirementHasAScenarioOrNot` |
| — | statut lu avant le ratio | — | idem | [`CoverageRatioHasOneEmptyPopulationPredicateTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CoverageRatioHasOneEmptyPopulationPredicateTest.java) |
| — | effet sur une règle de politique | — | idem | [`QualityThresholdFactTest`](../../../morpheus-application/src/test/java/com/morpheus/application/policy/QualityThresholdFactTest.java)`#aRequirementWithoutAScenarioCountsAmongTheFindingsAndInNoOtherMetric` |
| — | coût | séquence | idem | [`QualityReportReadCostTest`](../../../morpheus-application/src/test/java/com/morpheus/application/quality/QualityReportReadCostTest.java)`#theScenarioCoverageOfManyRequirementsAddsNoRead` |

## Sources

- Décision : [ARCH-0124](../../architecture/adr/ARCH-0124-qualite-findings-et-faits-tri-etat.md).
- Pages liées : [`quality-report-traceability-cost.md`](quality-report-traceability-cost.md),
  [`mcp-quality-and-analysis.md`](mcp-quality-and-analysis.md), [`../POLICY_PLATFORM.md`](../POLICY_PLATFORM.md).
