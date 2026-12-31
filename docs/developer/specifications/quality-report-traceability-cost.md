# Coût de la lecture de traçabilité d'un rapport qualité (`quality-report-traceability-cost`)

Spec de référence : [`spec.md`](../../../openspec/specs/quality-report-traceability-cost/spec.md) · Relevé du 2026-12-17 sur `8d6e0997`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Calculer le rapport qualité d'un snapshot publié (`QualityReportService`) lit le port `TraceabilityStore` un nombre de
fois qui ne dépend ni du nombre d'exigences courantes, de tâches, de décisions et de changements, ni du nombre de
liens, et ce que le rapport établit pour chaque sujet est ce que les liens du snapshot établissent.

- **Acteurs** : la commande `quality` de la CLI (`quality.report`, `contracts/public-surfaces.tsv`) ; les règles
  `QUALITY_THRESHOLD` des packs de gouvernance (`policy.evaluate`, `policy.dry-run`), qui lisent le rapport.
- **Inclus** : le port `TraceabilityStore` et ses deux lectures par ensemble, les stores mémoire et SQLite,
  `RequirementQualityService`, `TaskQualityService`, `ChangeCompletenessService` et `DecisionReferenceQualityService`.
- **Exclus** : le coût d'une lecture par extrémité (`traceability-link-read-cost`) ; la mémoïsation du rapport entre
  règles de gouvernance (`AUD-PRF-22`) ; l'évaluation d'un seul changement pour l'orchestration (`AUD-PRF-21`) ; la
  lecture des références externes elles-mêmes (`ExternalReferenceStore.findReference`, une par lien externe trouvé) ;
  l'écriture en lot.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A quality report SHALL read the traceability of its snapshot a number of times that does not depend on its size | cinq lectures du port, quelle que soit la taille du snapshot | `[EXIGENCE]` |
| R2 | The findings of a quality report SHALL be those the links of its snapshot establish | orpheline, couverte, tracée : décidés par les liens du snapshot, identiques sur les deux stores | `[EXIGENCE]` |

## Comportement détaillé

- **Deux lectures par ensemble** `[EXISTANT VÉRIFIÉ]`
  ([port](../../../morpheus-application/src/main/java/com/morpheus/application/store/TraceabilityStore.java)) :
  `identitiesWithAnyLink(snapshot, kind)` rend les identités d'un type qui sont une extrémité d'au moins un lien du
  snapshot, ordonnées, sans modification possible ; `linksBetweenKinds(snapshot, types de source, types de relation,
  types de cible)` rend les liens du snapshot, preuves comprises, ordonnés par identité de lien. Un filtre vide garde
  toutes les valeurs, comme le filtre de relation d'`outgoing`. Un snapshot inconnu est refusé par
  `snapshot not found for traceability link: <id>` ; un snapshot connu sans lien rend un ensemble ou une liste vide.
- **Les cinq lectures** `[EXISTANT VÉRIFIÉ]` : les exigences liées (`identitiesWithAnyLink(REQUIREMENT)`, source ou
  cible, toute relation) ; les liens `AFFECTS` d'un changement vers une exigence, lus une fois pour les tâches
  (`TaskQualityService`) et une fois pour la complétude des changements (`ChangeCompletenessService`), indexés par
  changement par `ChangeAffectedRequirements` ; les liens `DECIDED_BY` d'un changement vers une décision ; les liens
  vers une référence externe, filtrés en mémoire par les racines connues (projet, spécification, scénario, changement,
  contrainte, décision, tâche, exigence courante) : un lien dont la source n'est pas une racine n'est pas compté.
- **Le contenu et les exigences courantes** `[EXISTANT VÉRIFIÉ]` : le rapport les lit une fois chacun
  (`DecisionReferenceQualityService.read`, `PublishedSnapshotReadings`) et les remet à ses six analyses. La couverture par
  les scénarios n'existe que dans le rapport ; chacune des cinq autres, appelée seule, fait ses propres lectures et rend
  le même résultat (`QualityReportReadCostTest`, `morpheus-application`).
  Les éléments de chaque changement sont indexés en un passage (`ChangeOwnedContent`).
- **Un changement seul** `[EXISTANT VÉRIFIÉ]` : `ChangeCompletenessService.assessChange`, que l'état d'orchestration
  appelle pour un seul changement (`AUD-PRF-21`), et `assessActiveChange`, que l'état et les conditions bloquantes d'un
  changement appellent, gardent la lecture `outgoing` de ce changement ; seul le rapport complet passe par la lecture par
  ensemble.
- **SQLite** `[EXISTANT VÉRIFIÉ]`
  ([store](../../../morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityStore.java)) :
  `linksBetweenKinds` prépare deux énoncés, les liens puis leurs preuves de la même sélection, par le mécanisme de
  `traceability-link-read-cost` (mêmes lecteurs de lignes et de preuves, filtre lié par valeurs) ; un snapshot sans
  lien coûte un énoncé de plus, la vérification d'existence. `identitiesWithAnyLink` est un seul énoncé (deux
  sélections de la même jointure, sources puis cibles, réunies par `UNION`). L'ordre des liens suit l'index
  d'appartenance du snapshot (`ORDER BY m.link_id`), donc sans tri temporaire.
- **Mémoire** `[EXISTANT VÉRIFIÉ]` : le store filtre les liens du snapshot avec les mêmes règles et le même ordre ; il
  vérifie le snapshot avant toute lecture, ce qui est le même résultat observable.
- **Plan** `[EXISTANT VÉRIFIÉ]` : les deux énoncés de liens, celui des preuves et celui des identités cherchent par
  `snapshot_id` sur l'index d'appartenance, sans parcourir de table ni trier ; `SqliteQueryPlanGuardTest` le garde.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui demande un rapport qualité, et quels ports lit-il ? | Requêtes et analyse ; Gouvernance et portefeuille ; Persistance ; CLI et câblage ; API HTTP locale et distante | R1, R2 | [ci-dessous](#qui-demande-un-rapport-qualité-et-quels-ports-lit-il-) |
| Activité | flowchart (activité, adaptation UML) | Comment le rapport sait-il quels sujets sont liés ? | Requêtes et analyse ; Persistance | R1, R2 | [ci-dessous](#comment-le-rapport-sait-il-quels-sujets-sont-liés-) |
| Séquence | sequenceDiagram | Dans quel ordre un rapport lit-il son snapshot ? | Requêtes et analyse ; Persistance | R1, R2 | [ci-dessous](#dans-quel-ordre-un-rapport-lit-il-son-snapshot-) |
| Persistance | erDiagram | Quelles tables un lot écrit-il ? | Persistance | R1, R2 | [`traceability-link-batch-write.md`](traceability-link-batch-write.md#diagrammes) |

Non applicables : classes (la règle porte sur deux lectures du port, montrées dans la vue d'activité) ; états (un rapport ne persiste
rien) ; paquets (aucune frontière touchée) ; cas d'utilisation (un seul besoin) ; déploiement et contexte (aucun nœud ni
système externe).

### Comment le rapport sait-il quels sujets sont liés ?

Type : flowchart (activité, adaptation UML) · Existant vérifié pour la partie « Après » · Exigences R1, R2.

Avant : 2R + T + D + C + racines lectures. Après : cinq lectures.

```mermaid
flowchart LR
    subgraph Avant
        R1[RequirementQualityService] -->|2 x R lectures| S1[(TraceabilityStore.outgoing / incoming)]
        T1[TaskQualityService] -->|T lectures| S1
        D1[DecisionReferenceQualityService] -->|D + racines lectures| S1
        C1[ChangeCompletenessService] -->|C lectures| S1
    end
    subgraph Après
        R2[RequirementQualityService] -->|1 lecture| I[identitiesWithAnyLink REQUIREMENT]
        T2[TaskQualityService] -->|1 lecture| L[linksBetweenKinds CHANGE, AFFECTS, REQUIREMENT]
        C2[ChangeCompletenessService] -->|1 lecture, même forme| L
        D2[DecisionReferenceQualityService] -->|2 lectures| L2[linksBetweenKinds CHANGE, DECIDED_BY / tous, tous, EXTERNAL_REFERENCE]
    end
```

### Qui demande un rapport qualité, et quels ports lit-il ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    H["API : MorpheusDiagnosticsApiService<br/>GET diagnostics"]
    L["CLI : MorpheusQualityCli"]
    POL["Gouvernance : DefaultPolicyFactResolver"]
    subgraph application["Application : cas d'usage et ports"]
        QR["QualityReportService"]
        AN["Requirement, Scenario, Task, Acceptance,<br/>DecisionReference QualityService<br/>et ChangeCompletenessService"]
        PT{{"port TraceabilityStore"}}
        PR{{"port VersionedRequirementStore"}}
        PC{{"port SnapshotBusinessContentStore"}}
        PE{{"port ExternalReferenceStore"}}
    end
    subgraph persistance["Persistance"]
        ST["stores de store-memory<br/>et de store-sqlite"]
    end
    H --> QR
    L --> QR
    POL --> QR
    QR --> AN
    AN -->|"cinq lectures"| PT
    AN --> PR
    AN --> PC
    AN --> PE
    ST -->|"implémente"| PT
    ST -->|"implémente"| PR
    ST -->|"implémente"| PC
    ST -->|"implémente"| PE
```

Trois appelants partagent un seul service. La borne de R1 porte sur le port de traçabilité ; la lecture d'une référence
externe par lien externe passe par un autre port.

### Dans quel ordre un rapport lit-il son snapshot ?

Type : sequenceDiagram · Existant vérifié (`QualityReportService`) · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant A as Appelant
    participant Q as QualityReportService
    participant S as SpecificationKnowledgeStore
    participant D as DecisionReferenceQualityService
    participant N as Cinq autres analyses
    participant T as TraceabilityStore
    A->>Q: assessSnapshot(snapshot)
    Q->>S: findSnapshot
    alt snapshot inconnu
        Q-->>A: KnowledgeStoreException « unknown knowledge snapshot »
    else snapshot ni ACTIVE ni RETIRED
        Q-->>A: refus « quality report requires an ACTIVE or RETIRED snapshot »
    else snapshot publié
        Q->>D: read(snapshot), contenu et exigences CURRENT une fois
        D-->>Q: PublishedSnapshotReadings
        Q->>N: assess(lectures)
        N->>T: identitiesWithAnyLink(REQUIREMENT), linksBetweenKinds(AFFECTS) deux fois
        Q->>D: assess(lectures)
        D->>T: linksBetweenKinds(DECIDED_BY), linksBetweenKinds(vers EXTERNAL_REFERENCE)
        Q-->>A: QualityReport, constats et métriques
    end
```

`assessActive` part du snapshot `ACTIVE` et rend une réponse vide s'il n'y en a pas. Le contenu et les exigences sont lus une
fois puis remis aux six analyses ; ni les critères d'acceptation ni la couverture par les scénarios
([page](requirement-scenario-coverage.md)) ne lisent la traçabilité.

## Écarts et questions ouvertes

- `[ÉCART]` L'audit `AUD-PRF-23` nomme quatre sites ; `ChangeCompletenessService` lisait aussi la traçabilité par
  changement dans le même rapport. Il est traité ici pour que le rapport entier tienne R1.
- `[ÉCART]` La conception rendait un ensemble trié ; le port le déclare `SortedSet` pour que l'ordre fasse partie du
  contrat.
- `[EXISTANT VÉRIFIÉ]` `DecisionReferenceQualityService` lit toujours une référence externe par lien externe trouvé
  (`ExternalReferenceStore.findReference`) : c'est un autre port, hors de cette exigence.
- `[EXISTANT VÉRIFIÉ]` **Gate M19.** Le budget du rapport qualité (`quality_report_first_ms`, `quality_report_p95_ms`,
  borne 1,000 ms) est déclaré par `AUD-PRF-30` dans
  [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md), section « Première mesure, code non
  corrigé » : 8 262 ms de p95 sur Windows et 3 385 ms sur la lane Linux avant les sprints 5 et 6. La mesure après
  correction est dans la section « Rapport qualité : borne encore manquée, puis correction » du même document.
- Pas d'ADR : méthodes de port internes, aucun format persisté (`.claude/rules/adr.md`).
- `[EXISTANT VÉRIFIÉ]` **Deux capacités du manifeste, un seul rapport.** `contracts/public-surfaces.tsv` nomme
  `project.diagnostics` (HTTP) et `quality.report` (CLI, et MCP par page de constats) ; leurs notes disent que c'est le même
  rapport, assemblé par `QualityReportService.fromStores` et projeté par `CompactQualityReportService`. `[QUESTION]` Le
  manifeste doit-il les réunir en une seule capacité ?

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A larger snapshot costs the same traceability reads | activité, séquence | `find-linked-quality-subjects-in-one-traceability-read` | [`QualityReportTraceabilityCostTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/QualityReportTraceabilityCostTest.java)`#aLargerSnapshotCostsTheSameTraceabilityReads` (8 puis 64 de chaque sujet, mémoire, port compté par proxy) ; SQLite : [`SqliteTraceabilityReadCostTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityReadCostTest.java)`#theSetReadsPrepareTheSameStatementsWhateverTheNumberOfLinksAndOfEvidence` |
| R1 | The count is checked on every build | activité | idem | le même test, suite ordinaire ; rouge quand les lectures par exigence reviennent (`9 times {…}` contre `37 times {…}`, violation plantée, Javadoc du test) ; plan : [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` |
| R2 | A requirement linked in one direction only is not orphan | activité | idem | `QualityReportTraceabilityCostTest#theFindingsAreThoseTheLinksOfTheSnapshotEstablish` (source seule, cible seule, sans lien) ; [`RequirementQualityContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RequirementQualityContractTest.java) |
| R2 | A link of another snapshot does not count | activité, séquence | idem | [`TraceabilitySetReadParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/TraceabilitySetReadParityTest.java)`#aRequirementLinkedInAnEarlierSnapshotIsOrphanInThePublishedOneOnBothStores` ; `SqliteTraceabilityStorePersistenceTest#anIdentityIsListedOnceWhateverTheDirectionAndTheNumberOfItsLinksAndOnlyInTheSnapshotThatHoldsThem` |
| R2 | Both stores give the same report | composants | idem | `TraceabilitySetReadParityTest#theQualityReportIsTheSameOnBothStoresAndIsTheOneTheLinksEstablish` et `#bothStoresAnswerTheSameIdentitiesAndTheSameLinksInTheSameOrder` ; [`AggregateQualityReportContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AggregateQualityReportContractTest.java), [`QualityReportSnapshotCoherenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/QualityReportSnapshotCoherenceTest.java) |
| R2 | An unknown snapshot is refused by name | activité | idem | [`MemoryTraceabilityStoreTest`](../../../morpheus-store-memory/src/test/java/com/morpheus/store/memory/MemoryTraceabilityStoreTest.java)`#theSetReadsOfAnUnknownSnapshotAreRefusedByName` ; [`SqliteTraceabilityStorePersistenceTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityStorePersistenceTest.java)`#theSetReadsOfAnUnknownSnapshotAreRefusedByNameAndAKnownSnapshotWithoutLinkAnswersEmpty` ; `TraceabilitySetReadParityTest#anUnknownSnapshotIsRefusedWithTheSameMessageAndAnotherSnapshotsLinksDoNotCount` |

## Sources

- Pages liées : [`traceability-link-read-cost.md`](traceability-link-read-cost.md) (lecture par extrémité, mécanisme
  réutilisé), [`sqlite-read-shaping.md`](sqlite-read-shaping.md) (filtre et ordre des lectures),
  [`sqlite-index-coverage.md`](sqlite-index-coverage.md) (garde de plan).
- Budgets de coût : [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md).
