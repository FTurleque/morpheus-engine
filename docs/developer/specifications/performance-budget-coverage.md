# Budget d'un coût avant sa correction (`performance-budget-coverage`)

Spec de référence : [`openspec/specs/performance-budget-coverage/spec.md`](../../../openspec/specs/performance-budget-coverage/spec.md)
· Relevé du 2026-12-15 sur `6d062450`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Un coût qui croît avec les données n'est « budgété » que s'il a une ligne datée dans le document des budgets M19,
écrite avant le code qui le borne, et si un gate le mesure sur une fixture qui tient les lignes dont il croît.

- **Acteurs** : le mainteneur qui écrit la ligne ; les gates `M19*PerformanceGate` que `validate-m19` lance ; la lane
  nocturne `M19 performance budgets` ; le changement qui corrige le coût jugé.
- **Inclus** : la ligne de budget, sa date, sa fixture, sa borne, la mesure du code non corrigé, la garde de fixture
  d'un gate.
- **Exclus** : la correction d'un coût (chacune est un changement à part, avec son test de comptage dans la suite
  ordinaire) ; le protocole de mesure et le gel du profil `M19-LARGE-GATE-1`, qui restent dans
  [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A cost a correction claims to bound SHALL have a budget declared before the correction | ligne datée, avant la correction, tenue par un gate de `validate-m19` | `[EXIGENCE]` |
| R2 | A budget SHALL be measured on a fixture that holds the rows the cost grows with | fixture au profil gelé, tables enfants remplies, parcours au budget de nœuds | `[EXIGENCE]` |
| R3 | A new budget SHALL NOT move an existing one | aucune ligne, aucune taille de fixture, aucune métrique existante ne bouge | `[EXIGENCE]` |
| R4 | L'orchestration, le rapport qualité, l'évaluation de gouvernance et le portfolio ont un budget déclaré avant leur correction | quatre lignes du 15 décembre 2026 | `[EXIGENCE]` |
| R5 | Chacun des quatre budgets est mesuré sur une fixture qui tient les lignes avec lesquelles son coût croît | pack à 128 règles, portfolio de plusieurs pages, snapshot du profil | `[EXIGENCE]` |

R1 à R3 viennent du changement archivé `2026-11-05-declare-a-budget-before-bounding-a-cost`, R4 et R5 du changement
archivé `2026-12-15-budget-orchestration-quality-policy-and-portfolio-reads`.

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Quatre gates jugent les quatre opérations. Chacun mesure par `M19LargeFixtureSupport.measure` :
un échauffement, puis cinq itérations, p95 au rang le plus proche ; un échauffement qui prend dix fois le budget conclut
le manque sans les cinq itérations, et son chiffre est celui qui est consigné (métrique `<nom>_first_ms`, puis
`<nom>_p95_ms` quand les itérations ont eu lieu).

| Opération | Gate | Fixture | Borne |
|---|---|---|---|
| état d'orchestration d'un change | `M19FullPublishPerformanceGate` | snapshot du profil, base `profile-reads-large.db` | p95 <= 2 000 ms |
| rapport qualité d'un snapshot | `M19FullPublishPerformanceGate` | le même snapshot | p95 <= 1 000 ms |
| évaluation d'un pack | `M19FullPublishPerformanceGate` | pack de 128 règles, base `policy-pack-large.db` | p95 <= 2 000 ms |
| page de références d'un portfolio | `M19PortfolioPerformanceGate` | 25 000 références réparties sur cinq membres, base `portfolio-large.db` | p95 <= 1 000 ms |

`[EXISTANT VÉRIFIÉ]` Garde de fixture : `M19LargeFixtureSupport.requireAtLeast(quantité, réel, déclaré)` lève une
`AssertionError` qui nomme la grandeur avant toute mesure ; le pack doit tenir `PolicyBudgets.MAX_RULES_PER_PACK`
règles, le portfolio plus d'une page de références, et la page mesurée n'est pas la première.

`[EXISTANT VÉRIFIÉ]` Aucune ligne existante du document des budgets ne change : les quatre lignes sont une sous-section
de la section 4 bis, et les trois fixtures nouvelles sont des bases à elles, donc la taille SQLite, le temps de
publication et les métriques des gates existants sont ceux d'avant.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Ordre budget puis correction | activité (`flowchart`, adaptation UML) | Dans quel ordre arrivent les budgets et leurs corrections ? | Gates et preuves | R1, R4 | ci-dessous |
| Verdict d'un gate | activité (`flowchart`, adaptation UML) | Que fait un gate M19 avant de rendre son verdict ? | Gates et preuves ; Distribution et CI | R2, R5 | ci-dessous |

Non applicables : séquence (un gate appelle l'opération mesurée, sans autre participant) ; composants et paquets (le tableau des gates et de leurs fixtures suffit) ; classes (les gates partagent une aide statique) ; états (une ligne de budget ne change pas) ; persistance (les fixtures suivent le schéma SQLite du produit, décrit ailleurs) ; cas d'utilisation, déploiement et contexte (aucun acteur hors du mainteneur et de la lane nocturne).

### Dans quel ordre arrivent les budgets et leurs corrections ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans la section 4 bis de `M19_PERFORMANCE_BUDGETS.md` · Exigences R1, R4.

```mermaid
flowchart LR
    A["lignes du 15/12/2026 en section 4 bis"] --> B["gates et gardes de fixture"]
    B --> C["première mesure sur le code non corrigé, consignée"]
    C --> D["corrections de l'orchestration, de la qualité et de la gouvernance"]
    C --> E["correction de la page de portfolio"]
    D --> F["mesure après correction et test de comptage"]
    E --> F
```

La mesure du code non corrigé précède toute correction : elle prouve que le budget était manqué, donc que la correction
bornait un coût réel. Le test de comptage de la suite ordinaire garde ensuite la correction sans dépendre d'un temps.

### Que fait un gate M19 avant de rendre son verdict ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `M19LargeFixtureSupport` et les gates `M19*PerformanceGate`
· Exigences R2, R5.

```mermaid
flowchart TD
    F["fixture écrite dans la base du gate"]
    G{"fixture au moins aussi grande<br/>que sa ligne de budget ?"}
    W["un échauffement chronométré"]
    T{"plus de dix fois le budget ?"}
    I["cinq itérations, p95 au rang<br/>le plus proche"]
    M["lignes M19_METRIC imprimées"]
    B{"budget tenu ?"}
    X0["AssertionError nommant la grandeur,<br/>aucune mesure"]
    X1["gate en échec, validate-m19 en échec,<br/>lane nocturne en échec"]
    OK["gate passé"]
    F --> G
    G -- "non" --> X0
    G -- "oui" --> W --> T
    T -- "oui" --> M
    T -- "non" --> I --> M
    M --> B
    B -- "non" --> X1
    B -- "oui" --> OK
```

La mesure est imprimée avant d'être jugée : un budget manqué laisse son chiffre dans le journal. Un échauffement qui
dépasse dix fois le budget conclut seul, et sa métrique `_first_ms` est alors la seule publiée.

## Écarts et questions ouvertes

- **Ordre des commits** : R1 demande que la ligne soit un ancêtre de la correction. Le livrable de ce lot est un seul
  commit qui porte les lignes, les gates et la première mesure ; l'ordre « lignes d'abord » tient parce que ce commit
  précède toute correction, mais l'historique ne le montre pas à l'intérieur du commit.
- `[EXISTANT VÉRIFIÉ]` **Preuve Linux** : [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md)
  consigne les mesures Linux et Windows prises après correction (run `51344224333` sur `3126f313`) ; les bornes tiennent sur
  les deux plateformes. `QualityReportReadCostTest` (`morpheus-application`) garde le rapport qualité par un compte de
  lectures, sans dépendre d'un temps.
- `[ÉCART]` **Spec principale** : `openspec/specs/gate-reachability/spec.md` parle de « cinq gates » ; le gate du portfolio est
  le sixième, et `GateReachabilityArchitectureTest` le tient par le `-Dtest=` des deux validateurs.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The budget precedes the correction | activité « Ordre budget puis correction » | archive `2026-11-05-declare-a-budget-before-bounding-a-cost` | lignes datées de la section 4 bis de [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md) ; ordre des commits tenu par la revue |
| R1 | The uncorrected code is measured | idem | idem | mesures consignées dans le même document |
| R1 | A missed budget fails the lane | activité « Verdict d'un gate » | idem | gates nommés par `scripts/validate-m19.ps1` et `.sh`, lancés par la lane nocturne ; dépassement rejoué : **preuve manquante** |
| R2 | The content fixture fills every child table | idem | idem | `M19FullPublishPerformanceGate#readingTheContentOfALargeSnapshotStaysWithinItsDeclaredBudget` |
| R2 | The analysis fixture reaches the node budget | idem | idem | `M19TraceabilityPerformanceGate#changeAnalysisOverDependencyMeshesAtTheNodeBudgetStaysWithinBudget` |
| R3 | The publication gate publishes what it published | sans diagramme | idem | `M19FullPublishPerformanceGate#fiveLargePublishedSnapshotsStayWithinFrozenPublicationRetentionAndReopenBudgets` |
| R3 | The heap budget is not raised to make room | idem | idem | `-DargLine=-Xmx768m` dans `scripts/validate-m19.*` ; aucun test ne le compare, tenu par la revue |
| R4 | Le budget précède la correction | activité « Ordre budget puis correction » | archive `2026-12-15-budget-orchestration-quality-policy-and-portfolio-reads` | quatre lignes de la section 4 bis de [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md) |
| R4 | Le code non corrigé est mesuré | idem | idem | lignes `M19_METRIC` consignées dans le même document |
| R4 | Un budget manqué fait échouer la lane | idem | idem | [`M19FullPublishPerformanceGate`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/M19FullPublishPerformanceGate.java), [`M19PortfolioPerformanceGate`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/M19PortfolioPerformanceGate.java), nommés par `scripts/validate-m19.ps1` et `.sh` |
| R5 | Le pack de gouvernance est au nombre maximal de règles | activité « Verdict d'un gate » | idem | garde de fixture de `M19FullPublishPerformanceGate` |
| R5 | Le portfolio dépasse une page | idem | idem | garde de fixture de `M19PortfolioPerformanceGate` |
| R5 | Une fixture de portfolio ne déplace pas les mesures existantes | idem | idem | base `portfolio-large.db` propre au gate ; `GateReachabilityArchitectureTest` |

## Sources

- Décision : `docs/developer/QUALITY_BUDGETS.md`, décision 9 (budget ajouté après le gel).
- Changements OpenSpec : `openspec/changes/archive/2026-11-05-declare-a-budget-before-bounding-a-cost/`,
  `openspec/changes/archive/2026-12-15-budget-orchestration-quality-policy-and-portfolio-reads/`.
- Pages liées : [`gate-reachability.md`](gate-reachability.md), [`change-analysis-traversal-cost.md`](change-analysis-traversal-cost.md).
