# Historique des écritures d'une exigence (`requirement-change-history`)

Contrat : [`openspec/specs/requirement-change-history/spec.md`](../../../openspec/specs/requirement-change-history/spec.md) ·
changement `2026-12-30-link-a-requirement-to-the-changes-that-wrote-it` · Relevé du 2026-12-30.
Décision : [ADR-0195](../../architecture/adr/ARCH-0195-lire-dans-l-archive-les-ecritures-declarees-d-une-exigence.md).

## Objet et périmètre

Un snapshot enregistre ce que chaque changement archivé **déclare** avoir écrit des exigences. Une lecture rend, pour une
exigence courante du snapshot `ACTIVE`, ces écritures et, quand l'historique le prouve, le changement d'origine. Une
déclaration n'est pas une preuve d'application : une archive close sans appliquer ses deltas ne se distingue pas dans la
source.

- **Acteurs** : `RequirementHistory` (`morpheus-domain`) ; le provider OpenSpec, qui lit les titres des deltas archivés ;
  les deux stores ; `RequirementHistoryQueryService` (`morpheus-application`) ; la CLI, MCP et HTTP.
- **Exclus** : les énoncés et scénarios archivés ; toute exigence proposée, tout lien de traçabilité et tout état temporel
  tiré d'une archive ; le rapprochement de titres sans renommage déclaré, ou entre deux providers.

## Exigences

| Alias | Exigence (titre exact) | Preuve principale |
|---|---|---|
| R1 | Une publication enregistre ce que chaque changement archivé déclare avoir écrit | `OpenSpecArchivedRequirementReaderTest`, `SqliteRequirementHistoryPersistenceTest`, `ReleasedSchemaUpgradeTest` |
| R2 | Un changement rejoint une exigence par sa clé exacte ou par un renommage déclaré | `RequirementHistoryQueryServiceTest` |
| R3 | L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée | `RequirementHistoryQueryServiceTest` |
| R4 | L'historique d'une exigence se lit de la même façon sur chaque surface | `RequirementHistoryIsAnsweredAlikeTest` |
| R5 | Lire les écritures archivées ne juge ni les énoncés ni les scénarios | `OpenSpecArchivedRequirementReaderTest` |

## Ce que la publication enregistre (R1, R5)

- Le provider lit, pour chaque changement archivé que le budget de l'archive admet, les titres d'exigence des sections
  d'ajout, de modification et de retrait, et les paires `FROM:` / `TO:` d'une section de renommage, hors blocs de code. Un
  retrait peut aussi être un élément de liste ; les puces `-`, `*` et `+` sont admises pour un retrait et un renommage.
  L'identité d'une écriture est celle que la clé du titre donne à une exigence courante de même capacité.
- Une déclaration non attribuée (titre hors section, renommage incomplet ou sans effet sur la clé, bloc jamais fermé) est
  laissée de côté avec un avertissement, et l'historique du provider est `PARTIAL`. Dans une section de delta, c'est aussi le
  cas de toute ligne non lue qui contient `Requirement:`, quelle que soit sa casse ; seule une mention citée en code en ligne
  au milieu d'une phrase d'une section d'ajout ou de modification n'en est pas une. Un titre de liste entre backticks suivi
  d'un texte n'est pas lu. L'historique est `PARTIAL` aussi quand un changement archivé est laissé de côté ou
  rejeté. Un fichier illisible refuse la publication, comme le reste de l'archive.
- Une couverture est enregistrée par provider qui a lu un historique. Un provider absent n'en a pas lu : c'est le cas de
  Structured Markdown, du provider synthétique et de tout snapshot publié avant la migration V031.

## Ce que la lecture affirme (R2, R3)

- L'historique suit les renommages déclarés vers les anciens titres, sur 20 anciennes identités au plus. D'un ancien titre,
  les écritures qui suivent le renommage avec certitude ne sont pas de cet historique : ce titre a pu être redonné. Quand
  plusieurs renommages mènent au même ancien titre, une écriture est de l'historique dès que l'un d'eux ne la précède pas avec
  certitude.
- Ordre : date d'archivage croissante, les changements sans date à la fin, puis clé du changement et rang dans le
  changement. La position d'une écriture est `UNKNOWN` quand son changement n'a pas de date ou la partage.
- L'origine est le changement de l'unique ajout, quand l'historique a été lu en entier et que les dates placent cet ajout
  avant toute écriture d'un autre changement. Sinon elle est `UNKNOWN`, avec la première raison applicable :
  `HISTORY_NOT_READ`, `HISTORY_PARTIALLY_READ`, `RENAMING_DEPTH_REACHED`, `NO_WRITING_FOUND`, `ADDITION_NOT_FOUND`,
  `SEVERAL_ADDITIONS`, `ADDITION_NOT_FIRST`. Elle porte sur l'historique entier, jamais sur la page.

## Surfaces (R4)

`morpheus requirements history --requirement <id> [--project <id>] [--offset N] [--limit N]`, l'outil MCP
`get_requirement_history` (profils `core` et `all`) et
`GET /api/v1/projects/{projectId}/requirements/{requirementId}/history` (rôle `READ`) rendent `snapshotId`,
`requirementId`, `title`, `origin`, `archivedChangesLeftOut`, puis la page `offset`, `limit`, `totalMatches`, `hasMore`,
`items`. Une valeur que la source ne donne pas est la chaîne vide ; `source` est relatif au workspace. Un projet ou une
exigence absents sont refusés comme « introuvable », un projet sans snapshot `ACTIVE` comme un conflit d'état.

## Matrice des cas

| Situation | Publication | Lecture |
|---|---|---|
| fichier de delta illisible | refusée, fichier nommé | — |
| déclaration non attribuée | publiée, avertissement, `PARTIAL` | `HISTORY_PARTIALLY_READ` |
| archive au-delà de son budget | publiée, avertissement, `PARTIAL` | `HISTORY_PARTIALLY_READ` |
| sources inchangées depuis la mise à niveau | rien n'est publié | `HISTORY_NOT_READ` jusqu'à `sync --force`, ou `composition sync` pour un projet composé |

## Mesure (relevé du 2026-12-30)

Poste Windows 10, JAR `morpheus-cli` 1.2.6 avant et après ce changement, sur la copie de travail de ce dépôt au commit
`d08e02f88` : 216 changements archivés, 242 fichiers de delta, 14 992 lignes de delta. Durées en temps mural d'un processus,
démarrage de la JVM compris, après une première synchronisation. Le poste n'était pas réservé à la mesure.

| Mesure | Avant | Après |
|---|---|---|
| `sync --force`, médiane de 4 exécutions alternées (étendue) | 27,8 s (24,5 à 31,0) | 37,0 s (35,7 à 40,6) |
| Base après une publication | 17 317 888 octets | 17 715 200 octets (+2,3 %) |
| Base après 7 publications | 84 111 360 octets | 86 695 936 octets (+3,1 %) |
| `requirements find --limit 1`, médiane de 5 | 893 ms | 870 ms |
| `requirements history`, médiane de 5, 2 écritures | — | 744 ms |

La publication est plus longue d'environ un tiers. La cause n'est pas mesurée : le lecteur liste et ouvre en plus les
fichiers de delta de chaque changement archivé. Les budgets de M19 n'ont pas été rejoués.

## Vues

### Par où passent les écritures, de l'archive à la réponse ?

```mermaid
flowchart LR
    archive["openspec/changes/archive"]
    subgraph provider["Providers et plugins"]
        contenu["OpenSpecSpecificationContentReader"]
        ecritures["OpenSpecArchivedRequirementReader"]
    end
    subgraph publication["Ingestion et publication"]
        normalise["NormalizedProjectContent"]
        import["ProjectSnapshotImportService"]
    end
    subgraph persistance["Persistance"]
        port{{"port SnapshotBusinessContentStore"}}
        tables[("snapshot_requirement_writings")]
    end
    subgraph requetes["Requêtes et analyse"]
        service["RequirementHistoryQueryService"]
    end
    surfaces["CLI, MCP, HTTP"]
    archive --> contenu
    contenu -->|"racines archivées"| ecritures
    ecritures -->|"RequirementHistory"| normalise
    normalise --> import --> port
    port --> tables
    surfaces --> service
    service -->|"requirementWritings"| port
```

### Que fait une lecture d'historique, refus compris ?

```mermaid
sequenceDiagram
    autonumber
    actor A as CLI, MCP ou HTTP
    participant H as RequirementHistoryQueryService
    participant V as VersionedRequirementStore
    participant S as SnapshotBusinessContentStore
    A->>H: active(projet, exigence, page)
    alt projet ou exigence absent
        H-->>A: refus NOT_FOUND, 404
    else aucun snapshot ACTIVE
        H-->>A: refus STATE_ERROR, 409
    else exigence courante
        H->>V: currentRequirement(snapshot, exigence)
        H->>S: requirementWritings(snapshot, identité)
        loop chaque renommage déclaré, sous la borne
            H->>S: requirementWritings(snapshot, ancienne identité)
        end
        H->>H: ordre, positions, origine
        H-->>A: origine ou raison, page d'écritures
    end
```

### Quand l'origine est-elle prouvée ?

```mermaid
flowchart TD
    debut(["Écritures réunies"]) --> lu{{"Couverture du provider ?"}}
    lu -->|"aucune ligne"| r1["UNKNOWN, HISTORY_NOT_READ"]
    lu -->|"PARTIAL"| r2["UNKNOWN, HISTORY_PARTIALLY_READ"]
    lu -->|"COMPLETE"| borne{{"Borne de renommages atteinte ?"}}
    borne -->|"oui"| r3["UNKNOWN, RENAMING_DEPTH_REACHED"]
    borne -->|"non"| ajouts{{"Nombre d'ajouts ?"}}
    ajouts -->|"aucune écriture"| r4["UNKNOWN, NO_WRITING_FOUND"]
    ajouts -->|"zéro"| r5["UNKNOWN, ADDITION_NOT_FOUND"]
    ajouts -->|"plusieurs"| r6["UNKNOWN, SEVERAL_ADDITIONS"]
    ajouts -->|"un"| premier{{"Tout autre changement est-il daté après lui ?"}}
    premier -->|"non"| r7["UNKNOWN, ADDITION_NOT_FIRST"]
    premier -->|"oui"| ok(["KNOWN, changement de l'ajout"])
```

### Quels types portent une écriture et sa couverture ?

```mermaid
classDiagram
    class RequirementHistory {
        +List~RequirementWriting~ writings
        +Map~ProviderId, RequirementHistoryCoverage~ coverageByProvider
        +none() RequirementHistory
    }
    class RequirementWriting {
        +ChangeId changeId
        +int ordinal
        +RequirementWritingKind kind
        +RequirementId requirementId
        +Optional~RequirementId~ previousRequirementId
        +Optional~String~ previousTitle
        +String title
        +SourceLocator source
    }
    class RequirementWritingKind {
        <<enumeration>>
        ADDED
        MODIFIED
        REMOVED
        RENAMED
    }
    class RequirementHistoryCoverage {
        <<enumeration>>
        COMPLETE
        PARTIAL
    }
    class NormalizedProjectContent {
        +RequirementHistory requirementHistory
    }
    class SnapshotBusinessContent {
        +RequirementHistory requirementHistory
        +withoutArchivedChanges() SnapshotBusinessContent
    }
    class SnapshotBusinessContentStore {
        <<interface>>
        +requirementWritings(KnowledgeSnapshotId, RequirementId) List~FiledRequirementWriting~
        +findRequirementHistoryCoverage(KnowledgeSnapshotId, ProviderId) Optional~RequirementHistoryCoverage~
    }
    class FiledRequirementWriting {
        +RequirementWriting writing
        +Optional~String~ changeKey
        +String changeTitle
        +Optional~LocalDate~ archivedOn
    }
    FiledRequirementWriting --> RequirementWriting
    NormalizedProjectContent *-- RequirementHistory
    SnapshotBusinessContent *-- RequirementHistory
    RequirementHistory *-- RequirementWriting
    RequirementHistory --> RequirementHistoryCoverage
    RequirementWriting --> RequirementWritingKind
    SnapshotBusinessContentStore ..> FiledRequirementWriting
```

### Que gagne le schéma ?

```mermaid
erDiagram
    snapshot_business_content ||--o{ snapshot_changes : contient
    snapshot_business_content ||--o{ snapshot_requirement_history_coverage : "couverture"
    snapshot_changes ||--o{ snapshot_requirement_writings : "déclare"
    snapshot_changes {
        TEXT snapshot_id PK
        TEXT change_id PK
        INTEGER archived_in_source
        TEXT archived_on
    }
    snapshot_requirement_writings {
        TEXT snapshot_id PK
        TEXT change_id PK
        INTEGER ordinal PK
        TEXT kind
        TEXT requirement_id
        TEXT previous_requirement_id
        TEXT previous_title
        TEXT title
        TEXT source_scheme
        TEXT source_value
    }
    snapshot_requirement_history_coverage {
        TEXT snapshot_id PK
        TEXT provider_id PK
        TEXT coverage
    }
```

### Qui peut demander l'historique, et par où ?

```mermaid
flowchart LR
    operateur(["Opérateur"])
    modele(["Client MCP, profils core et all"])
    distant(["Client HTTP distant, rôle READ"])
    subgraph morpheus["MORPHEUS"]
        lire(["Lire l'historique d'une exigence"])
        ouvrir(["Lire le changement archivé désigné"])
    end
    operateur -->|"requirements history"| lire
    modele -->|"get_requirement_history"| lire
    distant -->|"GET …/history"| lire
    lire -->|"identité du changement"| ouvrir
```
