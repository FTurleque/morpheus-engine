# Lecture des références d'un portfolio (`portfolio-reference-reads`)

Spec de référence : [`spec.md`](../../../openspec/specs/portfolio-reference-reads/spec.md) · Relevé du 2026-12-18 sur `24421f0e`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Les références inter-projets d'un portfolio se lisent par le store : une page découpée par la base, le compte, les
références des seuls conflits et la recherche d'une observation identique, dans un ordre déclaré et total, et de façon
identique sur les deux stores livrés. Aucun service ne charge toutes les références d'un portfolio pour répondre à une
page, à un compte ou à un ajout.

- **Acteurs** : `PortfolioQueryService` (page, page d'un projet, vue d'ensemble, conflits), `PortfolioRegistryService`
  (dédoublonnage d'un ajout), `QueryExecutionService` (requête DSL de portée portfolio sur les références) ; les stores
  `MemoryPortfolioStore` et `SqlitePortfolioStore`.
- **Inclus** : le port `PortfolioStore` (cinq lectures), l'index de la migration V026, la garde de plan de requête, l'ordre
  d'une page sur HTTP, MCP et CLI, la parité des deux stores.
- **Exclus** : une contrainte `UNIQUE` sur l'observation (voir Écarts), la traversée du portfolio (`outgoing`,
  `incoming`), les listes de portfolios, d'appartenances et de fraîcheur, le budget M19 de la page de références
  (changement `budget-orchestration-quality-policy-and-portfolio-reads`).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une page de références d'un portfolio est découpée par le store | le port rend la page, y compris celle d'un projet ; aucun service ne charge toute la table | `[EXIGENCE]` |
| R2 | Une page de références suit un ordre déclaré et total | ordre des identités de référence, en portée portfolio comme en portée projet ; les pages partitionnent la lecture | `[EXIGENCE]` |
| R3 | Le compte et les conflits d'un portfolio sont calculés par le store | `COUNT(*)` sans les références ; seules les références des groupes en conflit sont remises | `[EXIGENCE]` |
| R4 | Un ajout de référence se dédoublonne par une recherche ciblée | une lecture par égalité sur toute l'observation ; les autres références ne sont pas lues | `[EXIGENCE]` |
| R5 | La requête de portée portfolio sur les références lit au plus son budget plus une ligne | page de décalage 0 et de limite `MAX_SOURCE_ROWS + 1`, puis refus `QUERY_SOURCE_BUDGET_EXCEEDED` | `[EXIGENCE]` |
| R6 | Chaque store livré répond identiquement aux lectures de références | chaque store implémente ses lectures ; mêmes références, ordre, compte et conflits | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Le port est `PortfolioStore`
([source](../../../morpheus-application/src/main/java/com/morpheus/application/store/PortfolioStore.java)) :

| Opération | Rôle |
|---|---|
| `referencePage(portfolioId, offset, limit)` | la page du portfolio, dans l'ordre des identités |
| `projectReferencePage(portfolioId, projectId, offset, limit)` | la même page restreinte aux références dont le projet est la source ou la cible, chacune une fois |
| `countReferences(portfolioId)` | le nombre de références, sans les remettre |
| `conflictingReferences(portfolioId)` | les références dont la source et la relation ont plusieurs cibles distinctes, dans l'ordre des identités |
| `findObservation(candidate)` | la première référence du portfolio de même source, cible, relation, provider, localisateur et preuve |
| `listReferences(portfolioId)` | toute la table : aucun chemin de production ne l'appelle ; il reste pour les tests et la jauge M19 |

- **Ordre** : l'identité d'une référence est un UUIDv7 ; le texte minuscule d'un UUIDv7 trie comme l'identité se compare
  pour tout identifiant dont le premier chiffre est inférieur à 8, ce qui vaut pour tout UUIDv7 généré avant l'an 6429.
  L'index `idx_portfolio_reference_order(portfolio_id, id)` livre cet ordre : la page s'arrête à sa limite sans tri. L'ordre
  est le même en portée portfolio et en portée projet, dans les deux stores.
- **Page d'un projet** : l'union des identités trouvées par l'index de la source et par l'index de la cible, puis la page
  dans l'ordre des identités. Le tri temporaire de l'union porte sur les références du projet, non sur celles du portfolio ;
  la garde l'excuse avec cette raison. Les index sont nommés (`INDEXED BY`) : celui de V026 s'ouvre aussi par le portfolio
  et serait choisi par le planificateur pour parcourir tout le portfolio.
- **Conflits** : une agrégation par groupe (source, relation) ne retient que les groupes dont une colonne de la cible porte
  deux valeurs ; le service garde le regroupement et le tri par ordre naturel des conflits. La relation n'étant pas une colonne
  de l'index de la source, les groupes se forment dans un arbre temporaire dimensionné par les groupes d'un portfolio.
- **Dédoublonnage** : une égalité sur toutes les colonnes de l'observation, `IS ?` pour les colonnes facultatives, servie par
  l'index de la source ; l'identité et l'instant du candidat ne sont pas comparés. Aucune contrainte d'unicité : deux ajouts
  concurrents peuvent encore écrire deux lignes (voir Écarts).
- **Requête DSL** : `QueryExecutionService` lit la page de décalage 0 et de limite `QueryBudgets.MAX_SOURCE_ROWS + 1` puis
  garde son refus ; les lignes rendues gardent leur tri naturel.
- **Portfolio inconnu** : les lectures de références ne le vérifient pas ; elles rendent une page vide ou un compte nul.
  Les services le vérifient avant de lire.
- **Migration** : V026 ajoute l'index d'ordre ; aucune ligne n'est modifiée.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quels services lisent les références d'un portfolio, et par quelle lecture du port ? | Gouvernance et portefeuille ; Requêtes et analyse ; Persistance ; transports | R1, R3, R4, R5, R6 | [ci-dessous](#quels-services-lisent-les-références-dun-portfolio-et-par-quelle-lecture-du-port-) |
| Séquence | sequenceDiagram | Que fait la page d'un projet, avant et après ? | Gouvernance et portefeuille ; Persistance | R1, R2 | [ci-dessous](#que-fait-la-page-dun-projet-avant-et-après-) |
| Séquence | sequenceDiagram | Quand un ajout écrit-il une nouvelle référence ? | Gouvernance et portefeuille ; Persistance | R4 | [ci-dessous](#quand-un-ajout-écrit-il-une-nouvelle-référence-) |
| Persistance | erDiagram | Quelles lectures la table sert-elle, et par quel index ? | Persistance | R1, R3, R4 | [ci-dessous](#quelles-lectures-la-table-sert-elle-et-par-quel-index-) |

Non applicables : activité (les refus sont dans les séquences) ; classes (la règle porte sur les lectures du port, listées dans la vue
de composants) ; états (une référence n'est ni modifiée ni retirée) ; paquets (aucune frontière touchée) ; cas
d'utilisation (aucun parcours propre) ; déploiement et contexte (aucun nœud ni système externe).

### Que fait la page d'un projet, avant et après ?

Type : sequenceDiagram · Existant vérifié, seul l'état après correction est dessiné · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant Q as PortfolioQueryService
    participant S as PortfolioStore
    participant DB as SQLite
    Q->>S: findPortfolio, findMembership
    alt projet non membre
        S-->>Q: vide
        Q-->>Q: refus « project is not a portfolio member »
    else projet membre
        Q->>S: projectReferencePage(portfolioId, projectId, offset, limit)
        S->>DB: identités par idx source UNION idx cible, ORDER BY id LIMIT ? OFFSET ?
        DB-->>S: au plus limit références du projet
        S-->>Q: page
    end
```

### Quelles lectures la table sert-elle, et par quel index ?

Type : erDiagram · Existant vérifié (migrations V013, V026) · Exigences R1, R3, R4.

```mermaid
erDiagram
    portfolios ||--o{ portfolio_memberships : "portfolio_id"
    portfolios ||--o{ portfolio_cross_project_references : "portfolio_id"
    portfolio_memberships ||--o{ portfolio_cross_project_references : "projet source"
    portfolio_memberships ||--o{ portfolio_cross_project_references : "projet cible"
    portfolio_memberships {
        TEXT portfolio_id PK, FK
        TEXT project_id PK
        TEXT provider_ids "identifiants joints par saut de ligne"
        TEXT status
    }
    portfolio_cross_project_references {
        TEXT id PK
        TEXT portfolio_id
        TEXT source_project_id
        TEXT target_project_id
        TEXT relation
        TEXT provider_id
    }
```

| Lecture | Forme | Index |
|---|---|---|
| page de portfolio | `WHERE portfolio_id = ? ORDER BY id LIMIT ? OFFSET ?` | `idx_portfolio_reference_order (portfolio_id, id)` |
| page de projet | identités `UNION` par source et par cible, puis `ORDER BY id LIMIT ? OFFSET ?` | `idx_portfolio_reference_source`, `idx_portfolio_reference_target` (tri borné aux références du projet) |
| compte | `SELECT COUNT(*) WHERE portfolio_id = ?` | `idx_portfolio_reference_order`, couvrant |
| conflits | groupes `(source…, relation)` à plusieurs cibles, puis leurs références | `idx_portfolio_reference_source` (groupes dans un arbre temporaire) |
| dédoublonnage | égalité sur toute l'observation, `IS ?` pour les colonnes facultatives | `idx_portfolio_reference_source` |

### Quels services lisent les références d'un portfolio, et par quelle lecture du port ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R3, R4, R5, R6.

```mermaid
flowchart LR
    T["MorpheusPortfolioApiService<br/>MorpheusPortfolioCli<br/>MorpheusPortfolioMcpTools"]
    TQ["surfaces du langage de requête<br/>API, CLI, MCP"]
    subgraph application["Application : cas d'usage et ports"]
        Q["PortfolioQueryService"]
        R["PortfolioRegistryService"]
        X["QueryExecutionService"]
        PP{{"PortfolioStore : referencePage,<br/>projectReferencePage"}}
        PC{{"PortfolioStore : countReferences,<br/>conflictingReferences"}}
        PF{{"PortfolioStore : findObservation"}}
    end
    subgraph persistance["Persistance"]
        M["MemoryPortfolioStore"]
        S["SqlitePortfolioStore"]
    end
    T --> Q
    T --> R
    TQ --> X
    Q -->|"page"| PP
    Q -->|"vue d'ensemble, conflits"| PC
    X -->|"décalage 0, budget + 1"| PP
    R -->|"ajout"| PF
    M -->|"implémente"| PP
    M -->|"implémente"| PC
    M -->|"implémente"| PF
    S -->|"implémente"| PP
    S -->|"implémente"| PC
    S -->|"implémente"| PF
```

Les trois hexagones sont des groupes de méthodes d'un même port, `PortfolioStore`. Chaque besoin a sa lecture ciblée :
aucun de ces chemins ne charge toutes les références pour en garder quelques-unes.

### Quand un ajout écrit-il une nouvelle référence ?

Type : sequenceDiagram · Existant vérifié (`PortfolioRegistryService.addReference`) · Exigence R4.

```mermaid
sequenceDiagram
    participant A as Transport
    participant R as PortfolioRegistryService
    participant S as PortfolioStore
    A->>R: addReference(portfolio, source, cible, relation, provider, preuve)
    R->>S: findPortfolio, findMembership pour la source puis la cible
    alt portfolio inconnu
        R-->>A: EntityNotFoundException « unknown portfolio »
    else projet non membre
        R-->>A: EntityStateException « project is not a portfolio member »
    else les deux projets sont membres
        R->>S: findObservation(candidate)
        alt même observation, preuve comprise
            S-->>R: référence existante
            R-->>A: référence existante, rien n'est écrit
        else aucune
            R->>S: putReference(candidate)
            R-->>A: nouvelle référence
        end
    end
```

La recherche compare toute l'observation sauf son identité et son instant. La recherche et l'écriture sont deux appels : deux
ajouts concurrents peuvent chacun ne rien trouver puis écrire (voir la question ouverte sur les doublons).

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le design du changement tenait que le store SQLite rendait déjà l'ordre d'identité en portée
  portfolio. Ce n'était pas le cas : `SqlitePortfolioStore.queryReferences` retriait par l'ordre naturel de
  `CrossProjectReference` (clé sémantique, provider, identité) ce que `ORDER BY id` venait de rendre. L'ordre change donc
  pour les deux portées, sur HTTP, MCP et CLI, et non pour la seule portée projet ; l'OpenAPI et les notes de version le
  disent. `listReferences`, `outgoing` et `incoming` gardent l'ordre naturel.
- `[EXISTANT VÉRIFIÉ]` Le texte d'un UUIDv7 ne trie comme son identité que pour un premier chiffre inférieur à 8 : au-delà,
  les moitiés signées de `UUID.compareTo` inversent l'ordre. Aucun identifiant généré avant l'an 6429 n'est concerné ; une
  référence écrite à la main avec une telle identité ferait diverger la page SQLite de la page mémoire. Aucune clé d'ordre
  calculée (comme celle de `requirement-page-reads`) n'est ajoutée.
- Écart avec l'audit : l'audit cite une contrainte `UNIQUE` sur la clé sémantique. Elle est écartée : une base existante peut
  porter des doublons écrits par deux ajouts concurrents, et la migration échouerait chez l'opérateur.
- Question ouverte : les doublons qu'un ajout concurrent peut écrire (« chercher puis écrire » sans verrou) appellent-ils leur
  propre changement ? Ils n'affectent pas celui-ci.
- Preuve manquante : le budget M19 de la page de références est déclaré et mesuré par un autre changement
  (`budget-orchestration-quality-policy-and-portfolio-reads`) ; la voie nocturne n'a pas été relancée pour celui-ci.
- `[EXISTANT VÉRIFIÉ]` Le refus d'une limite hors bornes vient après la lecture du portfolio, et de l'appartenance en portée
  projet (`PortfolioQueryService.references`) : une limite fausse sur un portfolio inconnu est refusée comme portfolio
  inconnu quand l'appelant n'a pas déjà borné la limite. Le scénario « Une limite hors bornes » ne dit pas cet ordre.

## Traçabilité

Tests d'architecture sous `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/`.

| Exigence | Scénario | Conception ou diagramme | Tâche | Preuve |
|---|---|---|---|---|
| R1 | Une page d'un grand portfolio | composants, persistance | 3.1, 3.2 | [`PortfolioQueryServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/portfolio/PortfolioQueryServiceTest.java)`#aPageOfAPortfolioIsCutByTheStoreAndNeverLoadsEveryReference` |
| R1 | Une page restreinte à un projet | séquence de page | 3.1, 3.2 | `PortfolioQueryServiceTest#aPageOfAProjectIsCutByTheStoreAndNeverLoadsEveryReference`, `#aProjectSeesTheReferencesItIsAnEndOfAndOnlyThose` ; [`SqlitePortfolioStorePersistenceTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqlitePortfolioStorePersistenceTest.java)`#theReferencesOfAProjectAreItsOwnOnesOnceEachInIdentityOrder` |
| R1 | Un projet qui n'est pas membre | séquence de page | existant | `PortfolioQueryServiceTest#aProjectSeesTheReferencesItIsAnEndOfAndOnlyThose` |
| R1 | Une limite hors bornes | — | existant | `PortfolioQueryServiceTest#anOffsetOrLimitOutsideTheBoundsIsRefusedByName` |
| R1 | Le plan de la page SQLite | persistance | 4.2 | [`SqliteQueryPlanGuardTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)`#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase` (entrées `portfolio-references.*`) |
| R2 | Les pages d'une lecture partitionnent ses références | séquence de page, persistance | 2.4 | [`PortfolioReferenceReadParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m23/PortfolioReferenceReadParityTest.java)`#thePagesOfAPortfolioAreTheSameInBothStoresAndPartitionItsReferences`, `#thePagesOfAProjectAreTheSameInBothStoresAndKeepOnlyTheReferencesItIsAnEndOf` |
| R2 | Un décalage au-delà du total | — | 2.4 | `PortfolioReferenceReadParityTest#theLastPageIsPartialAndAnOffsetBeyondTheTotalIsEmptyInBothStores` |
| R3 | La vue d'ensemble d'un grand portfolio sans conflit | composants, persistance | 3.2 | `PortfolioQueryServiceTest#theOverviewOfAPortfolioWithoutConflictCountsItsReferencesWithoutLoadingThem` |
| R3 | Deux observations contradictoires | composants | 3.2 | `PortfolioQueryServiceTest#theConflictsAreBuiltFromTheReferencesOfTheConflictingGroupsOnly` ; `PortfolioReferenceReadParityTest#theConflictingReferencesAreTheSameInBothStoresAndAreOnlyThoseOfASourceThatPointsAtTwoTargets` ; [`PortfolioIntelligenceContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m23/PortfolioIntelligenceContractTest.java) |
| R4 | Une observation déjà enregistrée | séquence d'ajout | 2.2, 3.3 | [`PortfolioRegistryServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/portfolio/PortfolioRegistryServiceTest.java)`#anObservationAlreadyRecordedIsFoundByASearchAndNeverByReadingThePortfolio` |
| R4 | Une observation qui diffère par sa preuve | séquence d'ajout | 2.2, 3.3 | `PortfolioRegistryServiceTest#anObservationOfAnotherProofIsRecordedBesideTheFirstWithoutReadingThePortfolio` ; `PortfolioReferenceReadParityTest#anIdenticalObservationIsFoundInBothStoresAndOneThatDiffersByItsProofIsNot` |
| R5 | Un portfolio au-delà du budget | composants | 2.3, 3.4 | [`QuerySourceBudgetTest`](../../../morpheus-application/src/test/java/com/morpheus/application/query/dsl/QuerySourceBudgetTest.java)`#portfolioReferencesAreReadForNoMoreThanTheBudgetPlusOneRow`, `#portfolioReferencesAboveTheSourceBudgetAreRefusedAtTheirOwnPath` |
| R5 | Un portfolio sous le budget | composants | 3.4 | `QuerySourceBudgetTest#everyPortfolioReferenceWithinTheBudgetIsReturned` ; [`QueryExecutionContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m24/QueryExecutionContractTest.java) |
| R6 | Parité sur un portfolio difficile | composants | 2.4, 3.1 | `PortfolioReferenceReadParityTest` (sept méthodes) ; [`MemoryPortfolioStoreTest`](../../../morpheus-store-memory/src/test/java/com/morpheus/store/memory/MemoryPortfolioStoreTest.java)`#thePagesOfAPortfolioAreInIdentityOrderAndEveryReferenceIsInExactlyOne` |

## Sources

- Changement OpenSpec : `page-portfolio-references-in-the-store` (constat `AUD-PRF-25` de l'audit du 17/11/2026).
- Précédent : [`requirement-page-reads.md`](requirement-page-reads.md) (page découpée par le port, ordre total, parité, garde de plan).
- Index et garde de plan : [`sqlite-index-coverage.md`](sqlite-index-coverage.md).
- Mise à niveau : [`UPGRADE_1_2_4.md`](../../user/UPGRADE_1_2_4.md) (migration V026).
