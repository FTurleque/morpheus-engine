# Budget d'un coût avant sa correction (`performance-budget-coverage`)

Spec de référence : [`openspec/specs/performance-budget-coverage/spec.md`](../../../openspec/specs/performance-budget-coverage/spec.md)
· Relevé du 2026-12-15 sur `6d062450`.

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

R4 et R5 sont les exigences ajoutées par le changement `budget-orchestration-quality-policy-and-portfolio-reads` ;
tant qu'il n'est pas archivé, la spec de référence ne porte que R1 à R3.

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

### Dans quel ordre arrivent les budgets et leurs corrections ?

Cible, décrite par la conception du changement. Exigences R1 et R4.

```mermaid
flowchart LR
    A["lignes du 15/12/2026 en section 4 bis"] --> B["gates et gardes de fixture"]
    B --> C["première mesure sur le code non corrigé, consignée"]
    C --> D["corrections de l'orchestration, de la qualité et de la gouvernance"]
    C --> E["correction de la page de portfolio"]
    D --> F["mesure après correction et test de comptage"]
    E --> F
```

## Écarts et questions ouvertes

- **Ordre des commits** : R1 demande que la ligne soit un ancêtre de la correction. Le livrable de ce lot est un seul
  commit qui porte les lignes, les gates et la première mesure ; l'ordre « lignes d'abord » tient parce que ce commit
  précède toute correction, mais l'historique ne le montre pas à l'intérieur du commit.
- **Preuve Linux** : la première mesure a été prise sur Windows, sur les classes de gate lancées seules ; la mesure
  Linux n'arrive que par la lane nocturne.
- **Durée du gate de gouvernance sur du code non corrigé** : l'échauffement de l'évaluation d'un pack de 128 règles a
  pris environ 25,8 minutes (chaque règle relit le rapport qualité du snapshot), et le gate qui porte les trois
  premières mesures environ 27 minutes ; la lane `M19 performance budgets` de `nightly.yml` a un délai de 90 minutes.
  Le coût disparaît avec la correction de la gouvernance ; d'ici là la marge du délai est celle qui reste après ces
  vingt-sept minutes.
- **Spec principale** : `openspec/specs/gate-reachability/spec.md` parle de « cinq gates » ; le gate du portfolio est
  le sixième, et `GateReachabilityArchitectureTest` le tient par le `-Dtest=` des deux validateurs.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R4 | Le budget précède la correction | diagramme d'ordre | `budget-orchestration-quality-policy-and-portfolio-reads` | quatre lignes de la section 4 bis de [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md) |
| R4 | Le code non corrigé est mesuré | idem | idem | lignes `M19_METRIC` consignées dans le même document |
| R4 | Un budget manqué fait échouer la lane | idem | idem | [`M19FullPublishPerformanceGate`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/M19FullPublishPerformanceGate.java), [`M19PortfolioPerformanceGate`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/M19PortfolioPerformanceGate.java), nommés par `scripts/validate-m19.ps1` et `.sh` |
| R5 | Le pack de gouvernance est au nombre maximal de règles | idem | idem | garde de fixture de `M19FullPublishPerformanceGate` |
| R5 | Le portfolio dépasse une page | idem | idem | garde de fixture de `M19PortfolioPerformanceGate` |
| R5 | Une fixture de portfolio ne déplace pas les mesures existantes | idem | idem | base `portfolio-large.db` propre au gate ; `GateReachabilityArchitectureTest` |

## Sources

- Décision : `docs/developer/QUALITY_BUDGETS.md`, décision 9 (budget ajouté après le gel).
- Changement OpenSpec : `openspec/changes/archive/2026-12-15-budget-orchestration-quality-policy-and-portfolio-reads/`.
- Pages liées : [`gate-reachability.md`](gate-reachability.md), [`change-analysis-traversal-cost.md`](change-analysis-traversal-cost.md).
