# Coût de la lecture des liens de traçabilité (`traceability-link-read-cost`)

Spec de référence : [`spec.md`](../../../openspec/specs/traceability-link-read-cost/spec.md) · Relevé du 2026-12-17 sur `94cbe9ad`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Lire les liens sortants ou entrants d'une extrémité dans un snapshot (`TraceabilityStore.outgoing` / `incoming`) coûte un
nombre d'énoncés préparés qui ne dépend ni du nombre de liens retournés ni du nombre de preuves par lien, et retourne les
mêmes liens, les mêmes preuves et le même ordre sur les deux stores.

- **Acteurs** : tout client d'une lecture qui traverse la traçabilité (`trace-requirement`, `change-context`,
  `analyze change`, rapport qualité, état d'orchestration) ; le store `SqliteTraceabilityStore`, que les traversées
  appellent une fois par nœud visité.
- **Inclus** : la lecture d'une extrémité dans les deux sens, avec ou sans filtre de relation, par le store SQLite ; la
  parité avec le store mémoire.
- **Exclus** : le nombre de lectures que font les services (`AUD-PRF-21`, `AUD-PRF-23`) ; le filtre par type de relation,
  déjà appliqué en base (`sqlite-read-shaping`) ; `findLink`, qui lit un seul lien ; l'écriture en lot
  (`traceability-link-batch-write`) ; la fixture du gate M19 de traversée.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Reading the links of an endpoint SHALL cost a number of statements that does not depend on the links returned | deux énoncés pour une lecture qui retourne des liens, aucun par lien, pas de vérification du snapshot | `[EXIGENCE]` |
| R2 | A read of endpoint links SHALL return every link with all its evidence | tous les liens, toutes leurs preuves, ordre par identité de lien, mêmes listes sur les deux stores | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` (`SqliteTraceabilityStore.endpointQuery`,
  [source](../../../morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityStore.java)) :
  une lecture prépare la requête des liens de l'extrémité (`endpointSql`, filtre de relation en base, ordre `link_id`),
  puis, si elle a retourné au moins un lien, la requête des preuves de la même sélection (`endpointEvidenceSql`), jointe
  aux mêmes tables avec les mêmes valeurs liées. Les preuves sont regroupées en mémoire par identité de lien. Le texte des
  deux requêtes dépend de la direction et du nombre de types de relation, jamais de leurs valeurs.
- **Snapshot** `[EXISTANT VÉRIFIÉ]` : l'existence du snapshot n'est vérifiée (`SELECT 1 FROM knowledge_snapshots`) que
  lorsque la lecture des liens est vide, seul cas où un snapshot inconnu et un snapshot sans lien se confondraient. Un
  snapshot inconnu est refusé par `snapshot not found for traceability link: <id>` ; un snapshot connu sans lien donne une
  liste vide. Une lecture vide coûte donc deux énoncés, une lecture qui retourne des liens deux autres.
- **R2** `[EXISTANT VÉRIFIÉ]` : un lien porte l'ensemble complet de ses preuves ; l'ordre des lignes de preuves n'est pas
  observable (`TraceabilityLink.evidenceIds()` est un ensemble) et la requête des preuves n'est pas triée. Un lien partagé
  par deux snapshots est lu avec les mêmes preuves dans chacun. Le store mémoire vérifie le snapshot avant toute lecture ;
  le résultat observable est le même.
- **Cohérence** `[EXISTANT VÉRIFIÉ]` : les deux requêtes s'exécutent sur la connexion de l'opération, sans transaction de
  lecture. Un lien déjà défini n'est jamais réécrit : les preuves d'un lien retourné par la première requête ne changent
  pas avant la seconde.
- **Plan** `[EXISTANT VÉRIFIÉ]` : sur une base migrée, la requête des preuves cherche par l'index de l'extrémité
  (`idx_traceability_links_source` ou `_target`), par la clé de `snapshot_traceability_links` et par la clé
  `(link_id, evidence_id)` de `traceability_link_evidence` ; elle ne parcourt aucune table et ne trie pas.
  `SqliteQueryPlanGuardTest` le garde, pour les deux directions, sans filtre et avec plusieurs types.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui lit les liens d'une extrémité ? | Requêtes et analyse ; Gouvernance et portefeuille ; Persistance | R1, R2 | [ci-dessous](#qui-lit-les-liens-dune-extrémité-) |
| Séquence | sequenceDiagram | Combien d'énoncés prépare la lecture des liens d'une extrémité ? | Persistance | R1, R2 | [ci-dessous](#combien-dénoncés-prépare-la-lecture-des-liens-dune-extrémité-) |
| Persistance | erDiagram | Quelles tables un lot écrit-il ? | Persistance | R1, R2 | [`traceability-link-batch-write.md`](traceability-link-batch-write.md#diagrammes) |

Non applicables : activité (l'ordre des requêtes et les refus sont dans la séquence) ; classes (deux méthodes d'un port portent la
règle, montrées dans les composants) ; états (une lecture ne change aucun état) ; paquets (aucune frontière touchée) ; cas
d'utilisation (aucun parcours propre) ; déploiement et contexte (aucun nœud ni système externe).

### Combien d'énoncés prépare la lecture des liens d'une extrémité ?

Type : sequenceDiagram · Existant vérifié pour la partie « Après » · Exigences R1, R2.

Avant : 2 + L énoncés pour L liens retournés. Après : deux énoncés.

```mermaid
sequenceDiagram
    participant C as Appelant (traversée, qualité)
    participant S as SqliteTraceabilityStore
    participant DB as SQLite
    Note over C,DB: Avant : 2 + L énoncés
    C->>S: outgoing(snapshot, extrémité, types)
    S->>DB: SELECT 1 FROM knowledge_snapshots
    S->>DB: liens de l'extrémité (ordre link_id)
    loop chaque lien
        S->>DB: preuves du lien (link_id = ?)
    end
    Note over C,DB: Après : deux énoncés
    C->>S: outgoing(snapshot, extrémité, types)
    S->>DB: liens de l'extrémité (ordre link_id)
    alt au moins un lien
        S->>DB: preuves des liens de la même sélection
        S-->>C: liens avec leurs preuves
    else aucun lien
        S->>DB: SELECT 1 FROM knowledge_snapshots
        alt snapshot inconnu
            S-->>C: KnowledgeStoreException « snapshot not found for traceability link »
        else snapshot connu
            S-->>C: liste vide
        end
    end
```

### Qui lit les liens d'une extrémité ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph application["Application : cas d'usage et ports"]
        TT["TraceabilityTraversalService<br/>une lecture par nœud visité"]
        CA["ChangeAnalysisService"]
        TR["TraceRequirementService"]
        CC["ChangeContextQueryService"]
        SC["SpecificationContextQueryService"]
        CO["ChangeCompletenessService<br/>un seul changement"]
        OR["ChangeOrchestrationStateService"]
        P{{"port TraceabilityStore<br/>outgoing, incoming"}}
    end
    subgraph persistance["Persistance"]
        M["MemoryTraceabilityStore"]
        S["SqliteTraceabilityStore"]
    end
    CA --> TT
    TR --> TT
    CC --> TT
    TT --> P
    SC --> P
    OR --> CO --> P
    OR --> P
    M -->|"implémente"| P
    S -->|"implémente"| P
```

Une traversée multiplie cette lecture par le nombre de nœuds visités : c'est ce qui rend son coût unitaire important. Le
rapport qualité n'y passe plus ; il lit la traçabilité par ensembles (voir
[`quality-report-traceability-cost.md`](quality-report-traceability-cost.md)).

## Écarts et questions ouvertes

- `[ÉCART]` La conception proposait d'ordonner la requête des preuves par `(link_id, evidence_id)`. Le tri n'est pas
  livré : l'ordre des preuves n'est pas observable et, sans filtre ou avec plusieurs types, l'index de l'extrémité rend les
  liens groupés par type de relation, ce qui aurait imposé un tri temporaire (`USE TEMP B-TREE FOR ORDER BY`) que le
  garde de plan refuse.
- `[EXISTANT VÉRIFIÉ]` **Gate M19 de traversée.** `M19TraceabilityPerformanceGate` met exactement une preuve par lien et
  sous-estime donc un projet à plusieurs preuves par lien ; sa fixture n'est pas modifiée (`performance-budget-coverage` ›
  A new budget SHALL NOT move an existing one). La croissance en preuves est couverte par le test de coût
  (4 preuves par lien dans la grande lecture), pas par un chronomètre. La métrique avant / après du gate se lit la nuit qui
  suit la livraison.
- `[EXISTANT VÉRIFIÉ]` `findLink` et la lecture d'une définition lors d'une écriture lisent encore les preuves d'un seul
  lien par un énoncé à part : un énoncé par appel, pas par lien retourné.
- Pas d'ADR : forme de requête interne au store, retour arrière sans coût (`.claude/rules/adr.md`).
- `[EXISTANT VÉRIFIÉ]` La section « Objet et périmètre » cite le rapport qualité parmi les acteurs. Il ne lit plus les liens
  d'une extrémité : il passe par `identitiesWithAnyLink` et `linksBetweenKinds`.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A small and a large read prepare the same statements | séquence, composants | `read-traceability-links-in-a-fixed-number-of-statements` | [`SqliteTraceabilityReadCostTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityReadCostTest.java)`#aSmallAndALargeReadPrepareTheSameStatements` (3 liens × 1 preuve contre 300 × 4, sortant et entrant, rien d'écrit) et `#aRelationFilterAndAnEmptyReadCostTheSameWhateverTheSize` |
| R1 | The count is checked on every build | séquence | idem | les mêmes tests, suite ordinaire de `morpheus-store-sqlite` ; rouges quand la lecture des preuves revient dans la boucle (`outgoing: 3 links=5 statements, 300 links=302 statements`, violation plantée, Javadoc du test) ; plan : [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` |
| R2 | Several evidence per link are all returned | persistance | idem | `SqliteTraceabilityReadCostTest#everyLinkReadComesBackWithTheEvidenceItWasStoredWith` ; [`TraceabilityLinkReadParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/TraceabilityLinkReadParityTest.java)`#everyLinkIsReadInBothDirectionsWithTheWholeOfItsEvidenceInTheSameOrder` et `#aLinkSharedByTwoSnapshotsIsReadInEachWithItsEvidenceAndNothingElseLeaks` |
| R2 | An unknown snapshot is still refused | séquence | idem | [`SqliteTraceabilityStorePersistenceTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityStorePersistenceTest.java)`#readingTheLinksOfAnUnknownSnapshotIsRefusedByNameInBothDirections` ; `TraceabilityLinkReadParityTest#anUnknownSnapshotIsRefusedWithTheSameMessageAndAKnownSnapshotWithoutLinkReadsEmpty` |
| R2 | A known snapshot without link answers empty | séquence | idem | `SqliteTraceabilityStorePersistenceTest#aKnownSnapshotWithoutLinkAnswersEmptyInBothDirections` ; même test de parité |

## Sources

- Pages liées : [`traceability-link-batch-write.md`](traceability-link-batch-write.md) (écriture en lot, même classe),
  [`sqlite-read-shaping.md`](sqlite-read-shaping.md) (filtre et ordre des lectures),
  [`sqlite-index-coverage.md`](sqlite-index-coverage.md) (garde de plan).
- Budgets de coût : [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md).
