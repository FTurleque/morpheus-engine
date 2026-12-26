# Conception : signaler les exigences sans scénario dans le rapport qualité

**Profil :** complet — le contenu d'une lecture publique change sur deux surfaces.

## Contexte

- [EXISTANT VÉRIFIÉ] `QualityReportService` compose `RequirementQualityService`, `TaskQualityService`,
  `AcceptanceQualityService`, `ChangeCompletenessService` et `DecisionReferenceQualityService`.
- [EXISTANT VÉRIFIÉ] `QualityFindingCode` : dix-sept codes, aucun sur les scénarios.
- [EXISTANT VÉRIFIÉ] `MorpheusQualityCli` imprime `requirementCoverage`, `taskCoverage` et `acceptance` par
  `CoverageRatioStatus` : un ratio sur une population vide n'est pas imprimé comme un nombre.
- [EXISTANT VÉRIFIÉ] `quality-report-traceability-cost` et `QualityReportReadCostTest` bornent les lectures du rapport.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `requirement-scenario-coverage` | Une exigence courante sans scénario est un constat du rapport qualité | D1, D2 |
| `requirement-scenario-coverage` | La couverture par les scénarios est mesurée ou dite non mesurée | D3 |
| `requirement-scenario-coverage` | Un scénario n'est jamais compté comme critère d'acceptation | D4 |

## Composants et frontières

`morpheus-application`, paquet `quality` : `ScenarioQualityService`, composé par `QualityReportService`, et son résultat
`RequirementScenarioCoverage` ; une valeur de plus dans `QualityFindingCode` et dans `CoverageRatioStatus` ; deux
décomptes de plus dans `QualityReportMetrics`, qui en déduit le statut et le ratio. Les surfaces appellent
`QualityReportService.fromStores`, l'assembleur unique : aucune ne connaît le nouveau service.
Frontières : `LayerDependencyTest`, `QualityAndAnalysisHaveOneAssemblerArchitectureTest`.

## Modèle de domaine et invariants

Sans objet pour le domaine. Invariant du rapport : statut non mesuré implique aucun constat de ce code.

## Traitements et interactions

Voir la séquence.

## États et transitions

Sans objet.

## Contrats d'interface

`quality` : `scenarioCoverage` en fin de ligne texte, suivi du ratio ou du statut. JSON de `quality --json`, de la route de
diagnostics et de `get_quality_report` : `totalScenarios`, `requirementsWithScenario`, `scenarioCoverageRatio` (`null`
sans mesure) et `scenarioCoverageStatus`. OpenAPI ne donne ni schéma ni énumération des codes pour `getDiagnostics` : son
opération reçoit une description, la version du contrat ne change pas (évolution additive, ADR-0066). Manifeste : inchangé.

## Persistance et intégrité

Sans objet : lecture de `snapshot_scenarios` par le port de contenu existant.

## Transactions, concurrence et idempotence

Lecture seule sur un snapshot publié.

## Sécurité et isolation

Le constat nomme une exigence par son identifiant et son titre, déjà publics dans les mêmes réponses.

## Gestion des erreurs et reprise

Sans objet.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Aucune lecture de plus : les scénarios sont dans le contenu que le rapport lit déjà une fois. Stratégie :
`QualityReportReadCostTest` étendu compte les lectures avec des scénarios ; budget M19 du rapport rejoué, sans seuil modifié.

## Compatibilité, migration et retour arrière

À reprendre dans les notes de la version qui livre ce changement (la 1.2.4 est publiée, aucune note suivante n'est ouverte) :

- un lecteur strict des codes de constat ou des membres de `metrics` voit des valeurs nouvelles ;
- une règle `QUALITY_THRESHOLD` sur `FINDINGS` compte les nouveaux constats et peut passer de `PASS` à `BLOCK`.

Retour arrière sans perte.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Où le nouveau service s'insère-t-il ? | Requêtes et analyse, surfaces | les trois | page durable |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : le parcours du rapport ne change pas, un service de plus est composé ; la vue d'activité porte la règle | | | |
| Activité ou décision | flowchart (activité) | Quand le constat est-il émis, et quand la mesure est-elle refusée ? | Requêtes et analyse | les trois | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : une valeur d'énumération et un champ, sans relation nouvelle | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma | | | |
| Paquets et modules | flowchart (paquets) | Non applicable | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Où le nouveau service s'insère-t-il ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les trois exigences de `requirement-scenario-coverage`

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        cli["MorpheusQualityCli"]
        api["MorpheusDiagnosticsApiService"]
        policy["PolicyRuntimeServices"]
    end
    subgraph quality["Requêtes et analyse : paquet quality"]
        report["QualityReportService"]
        req["RequirementQualityService"]
        acc["AcceptanceQualityService"]
        scen["ScenarioQualityService (cible)"]
        read["PublishedSnapshotReadings"]
    end
    content{{"port du contenu publié"}}
    cli --> report
    api --> report
    policy --> report
    report --> req
    report --> acc
    report --> read
    report -.->|"cible"| scen
    scen -.-> read
    read --> content
```

Aucune flèche ne relie le nouveau service à `AcceptanceQualityService` : les deux mesures ne se lisent pas l'une l'autre.

### Quand le constat est-il émis, et quand la mesure est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les trois exigences de `requirement-scenario-coverage`

```mermaid
flowchart TD
    d(["Snapshot publié"]) --> pop{"Au moins une exigence courante ?"}
    pop -->|"non"| vide(["Statut : population vide, aucun constat"])
    pop -->|"oui"| lus{"Au moins un scénario ?"}
    lus -->|"non"| nd(["Statut : aucun scénario observé, aucun constat"])
    lus -->|"oui"| each{"Pour chaque exigence : un scénario la référence ?"}
    each -->|"non"| f["Constat REQUIREMENT_WITHOUT_SCENARIO"]
    each -->|"oui"| ok["Comptée couverte"]
    f --> m(["Ratio mesuré"])
    ok --> m
```

## Décisions

### D1 : un service distinct dans le paquet `quality`
- **Nature** : [DÉCISION]
- **Exigences servies** : Une exigence courante sans scénario est un constat du rapport qualité
- **Choix** : service propre, sans port ni état, que `QualityReportService` tient lui-même et à qui il remet les lectures
  déjà faites du snapshot.
- **Alternatives écartées** : l'ajouter à `AcceptanceQualityService` (mêlerait deux notions que l'exigence 3 sépare) ; un
  sixième paramètre du constructeur (rien à injecter : le service ne lit aucun store).
- **Compromis** : contrairement à ses voisins, il ne s'évalue pas seul sur un snapshot ; aucun appelant ne le demande.
- **ADR** : non concerné.

### D2 : constat informatif
- **Nature** : [DÉCISION]
- **Exigences servies** : Une exigence courante sans scénario est un constat du rapport qualité
- **Choix** : constat de gravité `INFO`, hors de toute décision de transition.
- **Alternatives écartées** : constat bloquant (une absence d'information deviendrait un verdict) ; gravité `WARNING`, celle
  d'`ORPHAN_REQUIREMENT` (le constat informe) ; l'exclure de la métrique de règle `FINDINGS` (elle compte `totalFindings`,
  et une exception par code la rendrait fausse).
- **Compromis** : un projet peut l'ignorer, sauf s'il a écrit une règle sur `FINDINGS`, qui compte toute gravité ; la page
  des packs de règles le dit.
- **ADR** : non concerné.

### D3 : « non lue » se distingue de « zéro »
- **Nature** : [DÉCISION]
- **Exigences servies** : La couverture par les scénarios est mesurée ou dite non mesurée
- **Choix** : une valeur nouvelle de `CoverageRatioStatus` dit qu'aucun scénario n'est observé dans le snapshot ; elle vaut
  dès que le snapshot a des exigences et aucun scénario, et aucun constat n'est alors émis. [EXISTANT VÉRIFIÉ] aucun store
  ne garde le `ReadCategoryReport` : `ProjectContentIngestion` s'en sert pour refuser une lecture incomplète, puis l'oublie.
- **Alternatives écartées** : persister le rapport de catégories (migration pour une seule mesure) ; afficher 0 % (faux pour
  un provider qui ne lit pas les scénarios).
- **Compromis** : un projet OpenSpec dont aucune exigence n'a de scénario lit « non mesuré » au lieu de zéro ; le libellé dit
  que l'absence et la non-lecture ne se distinguent pas.
- **ADR** : ADR-0124, points 4 et 9.

### D4 : aucune lecture croisée avec l'acceptation
- **Nature** : [DÉCISION]
- **Exigences servies** : Un scénario n'est jamais compté comme critère d'acceptation
- **Choix** : tenu par un test de comportement (scénarios présents, `NO_CRITERIA` inchangé).
- **Alternatives écartées** : règle ArchUnit entre deux classes d'un même paquet (trop fine pour valoir son coût).
- **Compromis** : aucun.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le statut se décide sur le snapshot entier ; un snapshot composé peut mêler un provider qui lit les scénarios et un qui ne les lit pas | `QualityReportMetrics` | composition multi-provider | les exigences du second reçoivent le constat ; limite écrite dans la page durable |
| La description MCP de `get_quality_report` ne nomme pas cette couverture | `MorpheusQualityMcpTools` | réponse de l'outil | aucun ici : `serve-a-declared-mcp-tool-profile` modifie ces définitions au même moment |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une exigence courante sans scénario est un constat du rapport qualité | Une exigence sans scénario parmi trois | `ScenarioQualityServiceTest#theOneRequirementOfThreeWithoutAScenarioIsTheOneFindingAndItIsNamed` ; `MorpheusCliTest#theOneRequirementOfThreeWithoutAScenarioIsNamedAndTheShareOfTheOthersIsPrinted` ; `MorpheusApiProjectSyncIntegrationTest#theDiagnosticsNameTheRequirementWithoutAScenarioAndTheShareThatHasOne` ; `QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest#theRequirementWithoutAScenarioIsTheSameFindingInBoth` | vert |
| idem | Toutes les exigences ont un scénario | `ScenarioQualityServiceTest#aSnapshotWhoseRequirementsAllHaveAScenarioHasNoFindingAndAFullCoverage` | vert |
| idem | Scénario d'un autre snapshot | `ScenarioQualityServiceTest#aScenarioOfARetiredSnapshotDoesNotCoverTheRequirementInTheActiveOne` | vert |
| La couverture par les scénarios est mesurée ou dite non mesurée | Mesure sur un snapshot OpenSpec | `ScenarioQualityServiceTest#threeRequirementsOfFourWithAScenarioAreThreeQuarters` | vert |
| idem | Aucune exigence | `ScenarioQualityServiceTest#withoutARequirementThePopulationIsEmptyAndNoRatioIsGiven` ; `MorpheusCliTest#aProjectWithoutRequirementsOrTasksHasNoCoverageMeasurement` | vert |
| idem | Aucun scénario observé | `ScenarioQualityServiceTest#withoutAnObservedScenarioTheCoverageIsNotMeasuredAndNoRequirementIsBlamed` ; `MorpheusCliTest#aProjectWhoseSourceHasNoScenarioPrintsAStatusAndNoShare` ; `QualityAndChangeAnalysisMcpToolsTest#withoutAnObservedScenarioTheReportGivesNoCoverageAndBlamesNoRequirement` | vert |
| Un scénario n'est jamais compté comme critère d'acceptation | Scénarios présents, aucun critère | `ScenarioQualityServiceTest#scenariosLeaveTheAcceptanceCoverageWithoutCriteria`, `#aCriterionKeepsItsOwnFindingWhetherItsRequirementHasAScenarioOrNot` | vert |
| coût | — | `QualityReportReadCostTest#theScenarioCoverageOfManyRequirementsAddsNoRead` | vert |
| effet sur les règles de politique | — | `QualityThresholdFactTest#aRequirementWithoutAScenarioCountsAmongTheFindingsAndInNoOtherMetric` | vert |

## Documentation durable et diagrammes à mettre à jour

Page durable `requirement-scenario-coverage.md` ; `quality-report-traceability-cost.md` (six analyses) ; `docs/user/CLI.md` ;
`docs/user/POLICY_PACKS.md` et `docs/developer/POLICY_PLATFORM.md` (métrique `FINDINGS`) ; OpenAPI ; budgets M19 (mesure).

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Champ de la mesure : le provider Markdown lit les scénarios. Un snapshot qui n'en porte aucun vaut « non mesuré », sans
  persistance nouvelle (D3).
