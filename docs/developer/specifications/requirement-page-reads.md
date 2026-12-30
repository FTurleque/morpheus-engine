# Lecture paginée des exigences d'un snapshot (`requirement-page-reads`)

Spec de référence : [`openspec/specs/requirement-page-reads/spec.md`](../../../openspec/specs/requirement-page-reads/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-25 sur les commits des changements archivés
`2026-12-26-find-requirements-through-scenarios-and-without-accents` et
`2026-12-26-order-requirement-search-results-by-relevance`.

## Objet et périmètre

Une page des exigences CURRENT d'un snapshot publié est découpée par le store, dans un ordre déclaré et total, avec son
total, et de façon identique sur les deux stores livrés.

- **Acteurs** : les trois services qui rendent une partie des exigences (`RequirementQueryService`,
  `SpecificationContextQueryService`, `HistoricalRequirementQueryService`) ; l'outil MCP `get_current_specification`
  (compte seulement) ; les stores mémoire et SQLite.
- **Inclus** : la lecture par page et son total, le tri, la parité, les lecteurs de toute la population nommés avec leur
  raison, le budget de performance de la recherche.
- **Exclus** : les lectures qui calculent sur toutes les exigences CURRENT (comparaison de snapshots, qualité), qui restent
  sur la lecture non bornée ; la forme publique des réponses (inchangée, voir R2).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A page of requirements SHALL be cut by the store port | le port offre page + total + compte ; les services et adaptateurs ne coupent pas | `[EXIGENCE]` |
| R2 | Moving the page SHALL NOT change what a paged read returns | mêmes éléments, ordre, total et `hasMore` qu'avant ; casse pliée comme l'application ; joker SQL littéral ; tous les termes requis | `[EXIGENCE]` |
| R3 | The order of a requirement page SHALL be declared and total | ordre nommé par l'appelant, départagé par une seconde clé unique | `[EXIGENCE]` |
| R4 | Every shipped store SHALL answer a requirement page identically | chaque store implémente sa lecture ; parité ; repli par défaut refusé | `[EXIGENCE]` |
| R5 | A page and its total SHALL describe the same state | éléments et total d'un même état ; refus nommé d'un snapshot non publié | `[EXIGENCE]` |
| R6 | A reader of every CURRENT requirement SHALL be named with its reason | liste exacte des lecteurs de toute la population, qu'ils l'appellent ou la transmettent en référence de méthode | `[EXIGENCE]` |
| R7 | The cost of a deep page SHALL be held by a performance budget that runs | première page, dernière page, requête sans résultat, budget non relevé | `[EXIGENCE]` |
| R8 | The number of terms of a requirement search SHALL be bounded | 32 termes distincts au plus, un terme répété compte une fois, refus nommé `400` avant toute lecture | `[EXIGENCE]` |
| R9 | The cost of matching a requirement SHALL NOT grow with each term beyond one corpus per row | un seul appel de fonction par ligne lue, tous les termes dans un paramètre | `[EXIGENCE]` |
| R10 | Le corpus de recherche d'une exigence inclut ses scénarios | clé, titre, énoncé, et titre, action, résultat attendu de chaque scénario du même snapshot qui la référence ; un scénario sans exigence n'entre dans aucun corpus | `[EXIGENCE]` |
| R11 | Un terme correspond sans tenir compte des signes diacritiques | casse et accents repliés des deux côtés, à l'identique sur chaque store ; le texte rendu garde ses accents | `[EXIGENCE]` |
| R12 | Une recherche avec termes ordonne ses résultats par rang de pertinence | rang 1 : tous les termes dans le titre ou la clé ; rang 2 : dans le titre, la clé ou l'énoncé ; rang 3 : les autres correspondances ; puis l'ordre d'identité ; sans terme, l'ordre d'identité seul | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Le port est `VersionedRequirementStore`
([source](../../../morpheus-application/src/main/java/com/morpheus/application/store/VersionedRequirementStore.java)) :

| Opération | Rôle |
|---|---|
| `pageCurrentRequirementVersions(snapshotId, criteria, order, offset, limit)` | page + total du même état (`RequirementPage`) ; défaut qui répond depuis la population entière, pour les autres implémentations |
| `countCurrentRequirementVersions(snapshotId)` | nombre, sans remettre les exigences |
| `listCurrentRequirementVersions(snapshotId)` | lecture non bornée, réservée aux lecteurs nommés |
| `requireValidPage(offset, limit)` | refus nommés : « requirement page offset must be greater than or equal to zero », « requirement page limit must be positive » |

- **Critères** (`RequirementPageCriteria`) : `all()`, `lexical(terms)`, ou les exigences d'une spécification. Le corpus d'une
  exigence est sa clé, son titre et son énoncé, puis le texte de chacun de ses scénarios (`scenarioText` : titre, action,
  résultat attendu ; les préconditions n'y sont pas), joints par une espace et normalisés par `normalize` ; un terme est un
  mot normalisé sans espace, cherché comme sous-chaîne ; tous les termes doivent être trouvés, dans n'importe lequel de ces
  textes.
- **Normalisation** (`normalize`) : décomposition Unicode NFD, marques combinantes retirées, minuscules `Locale.ROOT`, blancs
  de bord retirés. Elle ne sert qu'à comparer. Une lettre qu'Unicode ne décompose pas en une lettre de base et une marque
  garde sa forme (`œ`, `ß`, `ø`) : `oeuvre` ne trouve pas « œuvre ». `DiacriticFolding` lit les caractères courants dans une
  table construite depuis cette définition, et lui remet le texte qui en contient un autre.
- **Rang** (`RequirementPageCriteria.rank`) : la seule définition d'une correspondance et de son rang. `1` quand le titre et
  la clé tiennent tous les termes, `2` quand il faut aussi l'énoncé, `3` quand il faut les scénarios, `NO_MATCH` (`0`) sinon.
  Il dit où les termes sont écrits, jamais combien de fois : ce n'est pas un score. Chaque partie du corpus est normalisée au
  plus une fois, et seulement tant qu'un terme reste à trouver. Sans terme, toutes les exigences ont le même rang.
- **Ordre** (`RequirementPageOrder`) : `REQUIREMENT_ID`, `ENTITY_IDENTITY`, ou `RELEVANCE` (le rang, puis `REQUIREMENT_ID`),
  chacun départagé par l'identité de la version d'entité. `RequirementPage.select` l'applique pour un store qui tient ses
  versions en mémoire et pour le défaut du port. Les identités se comparent sur leurs moitiés signées, comme `UUID.compareTo` ; l'ordre textuel de la forme
  canonique diffère de celui du domaine dès qu'un premier chiffre vaut 8 ou plus.
- **Store SQLite** : un seul énoncé lit le total et la page (jointure à gauche pour garder le total d'une page vide) ; la
  correspondance appelle la fonction `morpheus_requirement_rank` enregistrée sur la connexion avant chaque lecture de page :
  une seule fois par ligne lue, avec les textes de ses scénarios et tous les termes chacun dans un paramètre, elle rend le
  rang que donne `RequirementPageCriteria.rank`. Aucune colonne, aucun index, aucune migration n'est ajouté (archive citée en Sources). Les scénarios du
  snapshot sont lus une seule fois, par le préfixe de leur clé primaire, et groupés par exigence dans l'énoncé lui-même :
  jamais une lecture par exigence, et aucune sans terme. Une recherche décide chaque ligne une seule fois : le total et la
  page lisent la même évaluation. Par pertinence, les correspondances sont triées sur leur rang et leurs clés d'ordre
  seules, puis les versions de la page sont lues par leur clé primaire ; dans un ordre d'identité, la page parcourt l'index
  de son ordre en gardant les lignes retenues.
- **Store mémoire** : `MemorySnapshotBusinessContentStore` remet les scénarios d'un contenu à
  `MemorySpecificationKnowledgeStore`, qui les cherche ; dans la base SQLite, les deux stores partagent les tables. Le défaut
  du port ne connaît que les versions d'exigences : il ne cherche aucun scénario.
- **Termes d'une recherche** (`RequirementSearchQuery`) : au plus `MAX_TERMS` (32) termes distincts, comptés après
  normalisation ; un terme répété compte une fois et `terms()` les rend dans l'ordre de leur première apparition. Une
  recherche au-delà est refusée par le constructeur du record, avant toute lecture, par « a requirement search accepts at
  most 32 distinct terms » : `400 BAD_REQUEST` en HTTP, code d'usage de la CLI, résultat d'erreur de l'outil MCP
  `find_requirements`. Avant le plafond, une recherche de deux mille termes (répétés) épuisait la profondeur d'expression de SQLite et la route
  répondait `409 STATE_CONFLICT`, un échec de base présenté comme un conflit.
- **Appelants** : `RequirementQueryService` (critères lexicaux ; ordre `RELEVANCE` quand la recherche porte un
  terme, `REQUIREMENT_ID` sinon), `SpecificationContextQueryService`
  (exigences d'une spécification), `HistoricalRequirementQueryService.requirements` (ordre `ENTITY_IDENTITY`, `all()`), que
  `MorpheusHistoryApiService.historicalRequirements` passe tel quel sans le trancher, et `MorpheusSpecificationMcpTools`
  (`get_current_specification`, qui lit `countCurrentRequirementVersions`).
- **Refus d'un snapshot** : `RequirementQueryService` refuse un snapshot ni `ACTIVE` ni `RETIRED` par
  « requirement query requires an ACTIVE or RETIRED snapshot: <id> is <état> ».
- **Budget** : `QUERY_BUDGET_NANOS` dans `M19QueryPerformanceGate`, jauge `requirement_query_p95_ms`,
  `requirement_query_last_page_p95_ms`, `requirement_query_scenario_match_last_page_p95_ms` (un terme que seuls les scénarios
  portent, donc toutes les lignes lues en entier puis triées) et `requirement_query_no_match_p95_ms` ; la valeur est celle de cette constante
  (voir aussi [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md)).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui coupe la page, et où la population entière est-elle encore lue ? | Requêtes et analyse ; Ingestion et publication ; Socle applicatif ; Persistance | R1, R4, R6 | [ci-dessous](#qui-coupe-la-page-et-où-la-population-entière-est-elle-encore-lue-) |
| Composants | flowchart (composants, adaptation UML) | Qui définit la correspondance et le rang, et qui les applique ? | Requêtes et analyse ; Socle applicatif ; Persistance | R2, R4, R10, R11, R12 | [ci-dessous](#qui-définit-la-correspondance-et-le-rang-et-qui-les-applique-) |
| Activité | flowchart (activité, adaptation UML) | Comment un terme et un corpus sont-ils normalisés puis comparés ? | Socle applicatif | R2, R10, R11 | [ci-dessous](#comment-un-terme-et-un-corpus-sont-ils-normalisés-puis-comparés-) |
| Activité | flowchart (activité, adaptation UML) | Comment le rang d'une exigence est-il décidé ? | Socle applicatif | R12 | [ci-dessous](#comment-le-rang-dune-exigence-est-il-décidé-) |
| Séquence | sequenceDiagram | Que fait un appel de page sur le store SQLite ? | Requêtes et analyse ; Persistance | R2, R3, R5, R9, R10, R12 | [ci-dessous](#que-fait-un-appel-de-page-sur-le-store-sqlite-) |
| Séquence | sequenceDiagram | Où une recherche refusée s'arrête-t-elle ? | Requêtes et analyse ; Persistance ; transports | R5, R8 | [ci-dessous](#où-une-recherche-refusée-sarrête-t-elle-) |
| Classes | classDiagram | Quels types portent la page, le critère et l'ordre ? | Socle applicatif ; Requêtes et analyse ; Persistance | R1, R2, R3, R5, R8, R12 | [ci-dessous](#quels-types-portent-la-page-le-critère-et-lordre-) |
| Persistance | erDiagram | Quelles colonnes et quels index servent une page ? | Persistance | R3, R7, R10 | [ci-dessous](#quelles-colonnes-et-quels-index-servent-une-page-) |

Non applicables : états (une lecture ne change aucun état) ; paquets
(aucune frontière touchée) ; cas d'utilisation (un seul besoin) ; déploiement et contexte (aucun nœud ni système externe).

### Qui coupe la page, et où la population entière est-elle encore lue ?

Type : flowchart (composants, adaptation UML) · Existant vérifié par les appels de `VersionedRequirementStore` · Exigences
R1, R4, R6.

```mermaid
flowchart LR
    subgraph services["services d'application"]
        RQ["RequirementQueryService"]
        SC["SpecificationContextQueryService"]
        HQ["HistoricalRequirementQueryService"]
        MC["get_current_specification"]
        WH["cinq lecteurs de toute la population<br/>comparaison, complétude, qualité"]
    end
    subgraph port["port VersionedRequirementStore"]
        P{{"pageCurrentRequirementVersions"}}
        C{{"countCurrentRequirementVersions"}}
        L{{"listCurrentRequirementVersions (non borné)"}}
    end
    RQ --> P
    SC --> P
    HQ --> P
    MC --> C
    WH --> L
    M["MemorySpecificationKnowledgeStore"] -->|"implémente"| port
    Q["SqliteVersionedRequirementStore"] -->|"implémente"| port
```

### Qui définit la correspondance et le rang, et qui les applique ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R2, R4, R10, R11, R12.

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        s["requirements find, find_requirements, GET requirements"]
    end
    subgraph application["Application"]
        service["RequirementQueryService"]
        criteria["RequirementPageCriteria : normalize, scenarioText, rank"]
        order["RequirementPageOrder : RELEVANCE ou REQUIREMENT_ID"]
        select["RequirementPage.select"]
        port{{"port VersionedRequirementStore"}}
    end
    subgraph persistance["Persistance"]
        sqlite["SqliteVersionedRequirementStore : morpheus_requirement_rank"]
        memory["MemorySpecificationKnowledgeStore"]
        scen[("snapshot_scenarios")]
        content["MemorySnapshotBusinessContentStore"]
    end
    s --> service
    service --> port
    service -->|"RELEVANCE si la recherche a un terme"| order
    sqlite -->|"implémente"| port
    memory -->|"implémente"| port
    sqlite -->|"appelle la définition"| criteria
    memory --> select
    select -->|"appelle la définition"| criteria
    sqlite -->|"lit les scénarios du snapshot, une fois"| scen
    content -->|"remet les scénarios"| memory
```

La définition est unique, dans l'application ; un store ne fournit que les textes.

### Comment un terme et un corpus sont-ils normalisés puis comparés ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R2, R10, R11.

```mermaid
flowchart TD
    entree(["Texte : recherche ou corpus"]) --> nfd["Décomposer (NFD)"]
    nfd --> marques["Retirer les marques combinantes"]
    marques --> casse["Mettre en minuscules, Locale.ROOT"]
    casse --> strip["Retirer les blancs de bord"]
    strip --> sortie(["Texte normalisé"])
    sortie --> tous{"Chaque terme est une sous-chaîne du corpus ?"}
    tous -->|"oui"| ok(["Correspond"])
    tous -->|"non"| ko(["Ne correspond pas"])
```

Les blancs de bord partent en dernier : retirer une marque isolée peut en découvrir un, et un texte normalisé une seconde
fois reste le même.

### Comment le rang d'une exigence est-il décidé ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R12.

```mermaid
flowchart TD
    d(["Exigence et termes normalisés"]) --> t{"Chaque terme dans le titre ou la clé ?"}
    t -->|"oui"| r1["Rang 1"]
    t -->|"non"| s{"Chaque terme restant dans l'énoncé ?"}
    s -->|"oui"| r2["Rang 2"]
    s -->|"non"| c{"Chaque terme restant dans les scénarios ?"}
    c -->|"oui"| r3["Rang 3"]
    c -->|"non"| zero["Pas de correspondance"]
```

Un terme n'a pas d'espace et les textes sont joints par une espace : il ne chevauche jamais deux textes.

### Que fait un appel de page sur le store SQLite ?

Type : sequenceDiagram · Existant vérifié · Exigences R2, R3, R5, R9, R10, R12.

```mermaid
sequenceDiagram
    participant S as Service
    participant D as SqliteVersionedRequirementStore
    participant F as morpheus_requirement_rank
    participant B as Base SQLite
    S->>D: pageCurrentRequirementVersions(snapshot, criteria, order, offset, limit)
    alt décalage négatif ou limite nulle
        D-->>S: IllegalArgumentException « requirement page offset / limit … »
    else bornes valides
        D->>B: enregistrer la fonction sur la connexion
        D->>B: un énoncé (total et page, ORDER BY rang s'il est demandé, clé nommée, identité de version)
        opt la recherche a des termes
            B->>B: lire une fois les scénarios du snapshot, groupés par exigence
            B->>F: une fois par exigence CURRENT lue, textes de ses scénarios et tous les termes
            F-->>B: rang, ou 0 si un terme manque
        end
        B-->>D: lignes de la page et total du même état
        D-->>S: RequirementPage(items, totalMatches)
    end
```

Le total et la page viennent d'un seul énoncé : ils décrivent le même état. Une recherche sans terme est servie sans appel
de fonction.

### Où une recherche refusée s'arrête-t-elle ?

Type : sequenceDiagram · Existant vérifié · Exigences R5, R8.

```mermaid
sequenceDiagram
    participant C as Client
    participant T as Transport
    participant K as RequirementSearchQuery
    participant S as RequirementQueryService
    participant St as VersionedRequirementStore
    C->>T: recherche (texte, offset, limit)
    T->>K: normaliser et compter les termes distincts
    alt plus de MAX_TERMS termes
        K-->>T: refus « a requirement search accepts at most … distinct terms »
        T-->>C: 400 en HTTP, usage en CLI, erreur d'outil en MCP
    else nombre admis
        T->>T: ouvrir le runtime, et lire le projet en HTTP
        T->>S: findActive ou findSnapshot
        alt snapshot nommé, ni ACTIVE ni RETIRED
            S-->>T: refus qui nomme le snapshot et son état
        else snapshot publié
            S->>St: pageCurrentRequirementVersions
            St-->>S: RequirementPage
            S-->>T: RequirementSearchPage
            T-->>C: page et total
        end
    end
```

La borne de termes vit dans le constructeur du record : aucune exigence n'est lue quand elle est dépassée. Les trois
transports la construisent avant d'ouvrir leur runtime : un refus n'ouvre aucune connexion.

### Quels types portent la page, le critère et l'ordre ?

Type : classDiagram · Existant vérifié · Exigences R1, R2, R3, R5, R8, R12.

```mermaid
classDiagram
    class VersionedRequirementStore {
        <<interface>>
        +pageCurrentRequirementVersions(...) RequirementPage
        +countCurrentRequirementVersions(snapshotId) int
        +listCurrentRequirementVersions(snapshotId) List
        +requireValidPage(offset, limit)$
    }
    class RequirementPage {
        <<record>>
        +List~RequirementVersionRecord~ items
        +int totalMatches
        +hasMoreAfter(offset) boolean
        +select(...)$ RequirementPage
    }
    class RequirementPageCriteria {
        <<record>>
        +Optional~SpecificationId~ specificationId
        +terms
        +int NO_MATCH$
        +rank(requirement, scenarioTexts) int
        +rank(...)$ int
        +scenarioText(scenario)$ String
        +normalize(value)$ String
    }
    class RequirementPageOrder {
        <<enumeration>>
        REQUIREMENT_ID
        ENTITY_IDENTITY
        RELEVANCE
        +byRank() boolean
        +comparator() Comparator
    }
    class RequirementSearchQuery {
        <<record>>
        +String text
        +int MAX_TERMS$
        +terms()
    }
    class RequirementQueryService
    class MemorySpecificationKnowledgeStore
    class SqliteVersionedRequirementStore
    VersionedRequirementStore <|.. MemorySpecificationKnowledgeStore
    VersionedRequirementStore <|.. SqliteVersionedRequirementStore
    VersionedRequirementStore ..> RequirementPage
    VersionedRequirementStore ..> RequirementPageCriteria
    VersionedRequirementStore ..> RequirementPageOrder
    RequirementQueryService --> VersionedRequirementStore
    RequirementQueryService ..> RequirementSearchQuery
```

`RequirementPage` refuse un total inférieur au nombre d'éléments. `RequirementPageCriteria` définit une seule fois ce qu'est
une correspondance et son rang ; la fonction SQLite l'appelle. Chaque ordre se départage par l'identité de version, donc aucun n'est
partiel.

### Quelles colonnes et quels index servent une page ?

Type : erDiagram · Existant vérifié (migrations V004, V007, V024) · Exigences R3, R7, R10.

```mermaid
erDiagram
    knowledge_snapshots ||--o{ requirement_versions : "snapshot_id, par la version de spécification"
    requirement_versions ||--o{ snapshot_scenarios : "requirement_id, même snapshot, sans clé étrangère"
    requirement_versions {
        TEXT entity_version_id PK
        TEXT snapshot_id FK
        TEXT entity_identity_id
        TEXT requirement_id
        TEXT specification_id
        TEXT temporal_state "seul CURRENT est paginé"
        TEXT requirement_order_key "virtuelle, ordre REQUIREMENT_ID"
        TEXT identity_order_key "virtuelle, ordre ENTITY_IDENTITY"
        TEXT version_order_key "virtuelle, départage"
    }
    snapshot_scenarios {
        TEXT snapshot_id PK
        TEXT scenario_id PK
        TEXT requirement_id "facultatif"
        TEXT title
        TEXT action
        TEXT expected_outcome
    }
```

`idx_requirement_versions_current_by_requirement` et `idx_requirement_versions_current_by_identity` sont partiels sur
`temporal_state = 'CURRENT'` : une page par identité suit l'index de son ordre et ne trie rien. Les clés virtuelles reproduisent l'ordre
signé de `UUID.compareTo`. Une recherche atteint `snapshot_scenarios` par le préfixe `snapshot_id` de sa clé primaire ; aucun
index ne porte `requirement_id`, donc leurs textes sont groupés dans un arbre temporaire. Le rang dépend des termes : aucun
index ne le porte, et une page par pertinence trie les correspondances dans un second arbre, qui ne tient que le rang et les
clés d'ordre. Aucun autre tri n'existe dans l'énoncé.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` La spec (R6, scénario « The paged services are not in the list ») nomme « the MCP tool service ».
  Cette classe n'existe plus : l'appelant est `MorpheusSpecificationMcpTools`, qui compte et n'est pas dans la liste. Écart
  de vocabulaire de la spec, sans effet sur le code.
- `[EXISTANT VÉRIFIÉ]` Aucun test ne vérifie directement que les trois services ne figurent pas dans la liste ; la garantie
  est indirecte : `WHOLE_CURRENT_READERS` ne contient que cinq autres classes et toute autre classe qui appelle la lecture
  non bornée, ou la référence, échoue.
- `[EXISTANT VÉRIFIÉ]` La correspondance lexicale parcourt toutes les lignes CURRENT (fonction appelée une fois par ligne) : le
  coût d'une page profonde est borné en lignes retournées, pas en lignes examinées ; une recherche lit aussi tous les scénarios
  du snapshot. La requête vide est
  répondue en SQL sans fonction.
- Preuve manquante : le scénario R7 « The budget is not weakened » (budget égal ou inférieur à l'état précédent) n'a pas de
  test ; il relève de la revue.
- Preuve manquante : le scénario R1 « A search page is not built from the whole snapshot » (au plus `limit` exigences remises
  à l'application) n'a pas de test qui compte les lignes remises par le store ; le test de parité compare des pages mais pas
  le nombre de lignes lues.
- Le gate de performance n'est pas exécuté par `clean verify` : sa classe ne correspond à aucun motif Surefire (voie nocturne
  décrite dans `.claude/rules/testing.md`). Il mesure sur le store SQLite.

## Traçabilité

Archives : `2026-10-30-page-requirement-reads-in-the-store`,
`2026-12-26-find-requirements-through-scenarios-and-without-accents`,
`2026-12-26-order-requirement-search-results-by-relevance`. Tests d'architecture sous
`morpheus-architecture-tests/src/test/java/com/morpheus/architecture/`.

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A search page is not built from the whole snapshot | composants, classes | tâches 3.1 à 3.4 | `RequirementPageReadsCharacterisationTest#theSearchPagesPartitionTheMatchesInRequirementIdentityOrder` (pages) ; **preuve manquante** sur le nombre de lignes remises |
| R1 | The requirements of one published version are paged by the application | composants | tâche 3.4 | [`RequirementPageReadsCharacterisationTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RequirementPageReadsCharacterisationTest.java)`#theRequirementsOfOnePublishedVersionArePagedInEntityIdentityOrder` ; [`MorpheusHistoryApiServiceContractTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusHistoryApiServiceContractTest.java)`#preservesPublishedLineagePaginationComparisonAndProjectIsolation` |
| R1 | A count is asked as a count | composants, classes | tâche 3.4 | [`CatalogueToolsAnswerTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/CatalogueToolsAnswerTest.java)`#aBoundedSliceOfSpecificationsIsReturnedForAnOffsetAndALimit` (valeur de `requirementCount`) ; [`RequirementPagePortTest`](../../../morpheus-application/src/test/java/com/morpheus/application/store/RequirementPagePortTest.java)`#theDefaultPageKeepsTheCurrentVersionsOfTheSnapshotThatMatchInTheDeclaredOrder` |
| R2 | An accented upper-case term | séquence de page | tâche 3.7 (a) | `RequirementPageReadsCharacterisationTest#theLexicalSearchFoldsEveryLetterTheApplicationFoldsAndOnlyThose` ; [`SqliteRequirementPageTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteRequirementPageTest.java)`#theRankFunctionAnswersWithTheApplicationsDefinitionOfAMatchAndOfItsRank` |
| R2 | A percent sign is a percent sign | séquence de page | — | `RequirementPageReadsCharacterisationTest#aSqlWildcardOrABackslashMatchesOnlyItself` |
| R2 | A percent sign is a percent sign (dans un scénario) | séquence de page | changement `find-requirements-through-scenarios-and-without-accents`, tâche 3.4 | `RequirementPageReadsCharacterisationTest#aSqlWildcardOrABackslashMatchesOnlyItself` ; `RequirementScenarioSearchContractTest#aWildcardWrittenOnlyInAScenarioMatchesOnlyItself` |
| R2 | An offset beyond the total | séquence de page | — | `RequirementPageReadsCharacterisationTest#theRequirementsOfOnePublishedVersionArePagedInEntityIdentityOrder` (offset 9 sur 9) et `#theRequirementsOfOneSpecificationArePagedWithTheChangesThatAffectAnyOfThem` (offset 5 sur 5) |
| R2 | (exigence : « every term MUST be found ») | — | — | `RequirementPageReadsCharacterisationTest#everyTermMustBeFoundAndATermNeverSpansTwoFields` |
| R2 | The public contract is untouched | — | tâche 4.2 | [`PublicHttpRouteConvergenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/api/PublicHttpRouteConvergenceTest.java), [`PublicSurfaceManifestCoversEveryServedToolTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/mcp/PublicSurfaceManifestCoversEveryServedToolTest.java) (aucun chemin, paramètre ni schéma de l'OpenAPI ne change, seule une description le peut) |
| R3 | The pages of a read partition its matches | classes, persistance | tâche 2.3 | [`RequirementPagePersistenceParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RequirementPagePersistenceParityTest.java)`#everyPageOfEveryReadIsTheSameOnBothStores` ; `RequirementPagePortTest#eachOrderComparesIdentitiesOnTheirSignedHalvesLikeTheDomain` |
| R3 | The store's order is the application's order | classes, persistance | tâche 3.3 | `RequirementPagePersistenceParityTest#theFixtureHoldsWhatTellsTheOrdersApart` ; `SqliteRequirementPageTest#theStoreMatchesWithTheApplicationsFoldingAndOrdersIdentitiesLikeTheDomain` |
| R4 | Parity over the difficult fixture | classes | tâche 2.3 | `RequirementPagePersistenceParityTest#everyPageOfEveryReadIsTheSameOnBothStores` ; [`MemoryRequirementPageTest`](../../../morpheus-store-memory/src/test/java/com/morpheus/store/memory/MemoryRequirementPageTest.java)`#theStorePagesTheCurrentVersionsThatMatchInTheDeclaredOrder` |
| R4 | A shipped store without its own paged read is refused | composants | tâche 3.5 | [`ShippedRequirementStoresPageThemselvesArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ShippedRequirementStoresPageThemselvesArchitectureTest.java)`#everyShippedRequirementStoreDeclaresThePageAndTheCountItself`, `#theListOfShippedStoresIsEveryProductionImplementationOfThePort` |
| R5 | The total agrees with the pages | séquence de page | tâche 3.3 | `RequirementPagePersistenceParityTest` (total constant sur toutes les pages, concaténation = ensemble) ; `RequirementPagePortTest#aPageCountsAtLeastItsItemsAndSaysWhetherMoreFollow` |
| R5 | A snapshot that is not published | séquence de refus | — | `RequirementPageReadsCharacterisationTest#theSearchOfASnapshotThatIsNotPublishedKeepsItsNamedRefusal` |
| R6 | A new unbounded reader is refused | composants | tâche 2.2 | [`CurrentRequirementReaderArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/CurrentRequirementReaderArchitectureTest.java)`#onlyTheNamedReadersLoadEveryCurrentRequirementOfASnapshot`, `#everyNamedWholeCurrentReaderStillReadsTheWholePopulation` |
| R6 | The paged services are not in the list | composants | tâche 2.2 | même classe, indirectement (voir Écarts) |
| R6 | An unbounded read handed on as a method reference is refused | composants | changement `2026-12-30-see-method-references-in-snapshot-reader-rules`, tâche 1.2 | `CurrentRequirementReaderArchitectureTest#onlyTheNamedReadersLoadEveryCurrentRequirementOfASnapshot` (violation plantée, consignée dans sa Javadoc) |
| R6 | A listed reader rewritten with a method reference stays listed | composants | même changement, tâche 1.3 | `CurrentRequirementReaderArchitectureTest#everyNamedWholeCurrentReaderStillReadsTheWholePopulation` (même prédicat d'accès que l'interdit) |
| R7 | The last page is measured | persistance | tâche 3.6 | [`M19QueryPerformanceGate`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/M19QueryPerformanceGate.java)`#tenThousandRequirementSqliteQueryStaysWithinFrozenBudgetAndOrderingIsStable` (voie nocturne) |
| R7 | The budget is not weakened | — | tâche 3.6 | **Preuve manquante** (revue) |
| R8 | A search at the bound | séquence de refus | changement `bound-the-search-terms-of-a-requirement-page`, tâches 2.1 à 2.3 | [`RequirementQueryServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/query/RequirementQueryServiceTest.java)`#aSearchAtTheBoundIsAccepted` ; [`MorpheusRequirementSearchBoundIntegrationTest`](../../../morpheus-api/src/test/java/com/morpheus/api/MorpheusRequirementSearchBoundIntegrationTest.java)`#aSearchBeyondTheBoundIsRefusedWith400AndNamesTheBound` |
| R8 | Repeated terms count once | séquence de refus | changement `bound-the-search-terms-of-a-requirement-page`, tâche 2.1 | `RequirementQueryServiceTest#repeatedTermsCountOnceAndKeepTheOrderOfTheirFirstAppearance` ; `MorpheusRequirementSearchBoundIntegrationTest#aTermRepeatedManyTimesCountsOnceAndAnswersLikeTheTermAlone` |
| R8 | A search beyond the bound over HTTP | séquence de refus | même changement, tâches 2.2, 2.3 | `MorpheusRequirementSearchBoundIntegrationTest#aSearchBeyondTheBoundIsRefusedWith400AndNamesTheBound`, `#aSearchBeyondTheBoundOpensNoDatabaseConnectionAndOneAtTheBoundOpensOne` |
| R8 | A search beyond the bound through the CLI and MCP | séquence de refus | même changement, tâche 2.2 | `RequirementQueryServiceTest#aSearchBeyondTheBoundIsRefusedByNameBeforeAnyStoreIsRead` ; [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#aRequirementSearchBeyondTheTermBoundIsRefusedByNameBeforeAnyRead` ; [`CatalogueToolsAnswerTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/CatalogueToolsAnswerTest.java)`#aRequirementSearchBeyondTheTermBoundIsRefusedByNameAndOneAtTheBoundIsNot` |
| R9 | A search of many terms on the SQLite store | séquence de page | même changement, tâches 3.1, 3.2 | [`SqliteRequirementPageTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteRequirementPageTest.java)`#theStatementCallsTheRankFunctionOncePerRowWhateverTheNumberOfTerms` (un appel par ligne, structure de l'énoncé), `#aSearchOfTheMaximumNumberOfTermsReadsTheSamePageAsTheDefinitionOfAMatch`, `#theRankFunctionAnswersWithTheApplicationsDefinitionOfAMatchAndOfItsRank` ; parité mémoire et SQLite : `RequirementPageReadsCharacterisationTest` |
| R10 | Un terme présent seulement dans un scénario | composants, séquence de page | changement `find-requirements-through-scenarios-and-without-accents`, tâches 3.1 à 3.3 | [`RequirementScenarioSearchContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RequirementScenarioSearchContractTest.java)`#aTermWrittenOnlyInAScenarioFindsItsRequirement` ; `RequirementPagePortTest#theCorpusOfARequirementHoldsTheTitleTheActionAndTheOutcomeOfItsScenarios` |
| R10 | Deux termes répartis entre l'énoncé et un scénario | activité | même changement, tâche 3.1 | `RequirementScenarioSearchContractTest#theTermsMayBeSpreadOverTheRequirementAndItsScenarios`, `#aTermNeverSpansTwoScenariosNorTwoFieldsOfOne` |
| R10 | Un scénario sans exigence | persistance | même changement, tâche 3.1 | `RequirementScenarioSearchContractTest#aScenarioThatReferencesNoRequirementFindsNone` |
| R10 | Un scénario d'un autre snapshot | persistance | même changement, tâche 3.1 | `RequirementScenarioSearchContractTest#aScenarioOfAnotherSnapshotIsNotSearched` ; parité : `RequirementPagePersistenceParityTest#everyPageOfEveryReadIsTheSameOnBothStores` |
| R11 | Requête sans accent, texte accentué | activité | même changement, tâches 2.1, 2.2 | `RequirementQueryServiceTest#aSearchFindsATextWhateverTheAccentsOfEitherAndTheTextKeepsItsOwn` ; `RequirementPageReadsCharacterisationTest#theLexicalSearchFoldsEveryLetterTheApplicationFoldsAndOnlyThose` ; `RequirementScenarioSearchContractTest#theRequirementFoundThroughAScenarioKeepsItsText` |
| R11 | Requête accentuée, texte sans accent | activité | même changement, tâches 2.1, 2.2 | `RequirementQueryServiceTest#aSearchFindsATextWhateverTheAccentsOfEitherAndTheTextKeepsItsOwn` ; `RequirementPagePortTest#theNormalizationFoldsCaseAndDiacriticsAndNothingElse`, `#theNormalizationOfANormalizedTextIsThatText` ; sur les deux stores : `RequirementPageReadsCharacterisationTest#theLexicalSearchFoldsEveryLetterTheApplicationFoldsAndOnlyThose` |
| R11 | Le nombre de termes reste borné après repli | séquence de refus | même changement, tâche 2.1 | `RequirementQueryServiceTest#termsThatDifferOnlyByAnAccentOrTheCaseCountAsOne` |
| R12 | Titre avant énoncé | activité, composants | changement `order-requirement-search-results-by-relevance`, tâches 2.1, 2.2 | [`RequirementSearchRelevanceContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RequirementSearchRelevanceContractTest.java)`#aTitleOrAKeyComesBeforeAStatementAndAStatementBeforeAScenario` ; `RequirementPagePortTest#theCriteriaRankWhereEveryTermIsWrittenInTheNormalizedCorpusAndKeepTheSpecification` |
| R12 | Plusieurs termes répartis | activité | même changement, tâches 2.1, 2.2 | `RequirementSearchRelevanceContractTest#aRequirementThatHoldsEveryTermInItsTitleComesBeforeOneThatSpreadsThem` |
| R12 | Égalité de rang | séquence de page | même changement, tâches 2.1, 2.2 | `RequirementSearchRelevanceContractTest#theRequirementsOfOneRankFollowEachOtherByIdentityOnePerPage`, `#thePagesOfASearchPartitionItsMatchesAndShareItsTotal` ; parité : `RequirementPagePersistenceParityTest#everyPageOfEveryReadIsTheSameOnBothStores` |
| R12 | Lecture sans terme | séquence de page | même changement, tâches 2.1, 2.2 | `RequirementSearchRelevanceContractTest#aReadWithoutATermKeepsTheOrderOfTheIdentities` ; `RequirementQueryServiceTest#aSearchWithATermIsOrderedByRelevanceAndAReadWithoutOneByIdentity` ; `SqliteRequirementPageTest#withoutATermTheOrderByRelevanceIsTheReadByRequirementIdentity` |

Compléments non rattachés à un scénario : `SqliteQueryPlanGuardTest#everyGuardedStatementIsServedByAnIndexOnAMigratedDatabase`
([source](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteQueryPlanGuardTest.java)) garde
les énoncés de page ; `#aSearchReadsTheScenariosOnceAndSortsNothingButTheirGroupsAndTheRanks` tient la lecture unique des scénarios,
l'ordre de l'index et le tri unique des rangs ; `SqliteRequirementPageTest#theRowsADatabaseHeldBeforeTheOrderKeysAreReadInThePageOrderOnceMigrated`.

## Sources

- ADR : [ARCH-0192](../../architecture/adr/ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) (où la page est coupée, comment SQLite évalue la correspondance).
- Archive OpenSpec : `2026-10-30-page-requirement-reads-in-the-store`.
- Budgets : [`M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md).
- Vocabulaire de page des transports : [`append-only-journal-reads.md`](append-only-journal-reads.md).
