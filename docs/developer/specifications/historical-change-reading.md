# Lecture des changements historiques (`historical-change-reading`)

Spec de référence : [`openspec/specs/historical-change-reading/spec.md`](../../../openspec/specs/historical-change-reading/spec.md)
· Changement archivé `2026-12-26-read-archived-openspec-changes-as-history`
· Relevé du 2026-12-26.

## Objet et périmètre

Un changement que sa source range parmi ses archives est publié dans le snapshot, marqué archivé, et n'est rendu que sur
demande. Il ne compte dans aucune mesure ni décision qui porte sur le travail en cours.

- **Acteurs** : `ChangeSourceFiling` sur `ChangeProposal` (`morpheus-domain`) ; le provider OpenSpec, qui lit
  `openspec/changes/archive/` ; `SnapshotBusinessContentStore.findUnarchivedContent` et
  `SnapshotBusinessContent.withoutArchivedChanges` (`morpheus-application`) ; `BusinessContentQueryService` ; la CLI
  (`MorpheusChangeCli`), MCP (`MorpheusChangeMcpTools`) et HTTP (`MorpheusChangesHttpRoutes`).
- **Inclus** : la lecture de l'archive, la persistance du rangement, l'exclusion par défaut, le filtre `archived`.
- **Exclus** : les deltas d'exigences archivés et le lien d'une exigence vers le changement qui l'a introduite ; l'état
  temporel et le cycle de vie, qu'aucun rangement ne détermine (ADR-0121, ADR-0136, ADR-0141) ; les règles de lecture d'un
  répertoire, décrites dans [le provider OpenSpec](../OPENSPEC_PROVIDER.md#changements-actifs-et-archivés).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Un changement archivé est publié comme historique | titre, intention, contraintes, décisions, tâches et date facultative ; aucun delta | `[EXIGENCE]` |
| R2 | Une lecture de changements ne rend l'historique que sur demande | exclusion par défaut, filtre `archived` sur trois surfaces | `[EXIGENCE]` |
| R3 | Un changement historique ne compte pas comme travail en cours | qualité, politiques, requêtes et transitions partent du contenu non archivé | `[EXIGENCE]` |

## Comportement détaillé

### Ce qui est publié (R1)

- `ChangeSourceFiling` dit si la source archive le changement et, quand elle la donne, à quelle date. Une date sans archivage
  est refusée au constructeur. Le provider le déclare ; aucun consommateur ne lit un chemin pour le savoir.
- `NormalizedProjectContent` refuse un delta d'exigence dont le changement est archivé, et la dérivation de traçabilité ne
  crée aucun lien depuis un changement archivé ni depuis ce qu'il possède.
- `ProjectContentIngestion` demande les mêmes catégories à tous les providers : l'archive OpenSpec est lue avec les
  changements, et la catégorie `ARCHIVES` n'est pas exigée d'un provider qui n'en a pas.
- Une archive illisible refuse la publication en nommant le fichier ; le snapshot `ACTIVE` reste en place.

### Ce qu'une lecture rend (R2, R3)

`findUnarchivedContent` est le seul endroit où l'historique est écarté : les changements archivés, leurs contraintes,
décisions, tâches et critères, et les preuves qu'eux seuls citent. `ArchivedChangesReaderArchitectureTest` refuse tout autre
lecteur du contenu complet que ceux-ci :

| Lecteur du contenu complet | Pourquoi |
|---|---|
| `BusinessContentQueryService` | le filtre `archived`, et le contenu d'un changement que l'appelant désigne |
| `ChangeContextQueryService` | le contexte d'un changement que l'appelant désigne |
| `CompactQueryViewService` | les preuves d'une réponse qui peut porter sur un changement archivé |

| Surface | Sans filtre | Avec le filtre | Valeur refusée avant toute lecture |
|---|---|---|---|
| CLI `changes list` | changements en cours | `--archived` | une valeur après le drapeau (`unexpected positional argument`) |
| MCP `list_changes` | changements en cours | `archived: true` | tout ce qui n'est pas un booléen JSON |
| HTTP `GET …/changes` | changements en cours | `archived=true` | tout sauf `true` et `false` (`400`) |

Chaque changement rendu porte `archived` et `archivedOn` : chaîne vide sans date en HTTP et MCP, `null` en CLI, selon la
convention de chaque forme (`PublicPayloads`). Une transition de cycle de vie demandée sur un changement archivé est refusée
comme celle d'un changement inconnu, et rien n'est persisté.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles parties voient passer l'historique ? | Providers et plugins ; Ingestion et publication ; Persistance | R1, R2, R3 | [ci-dessous](#quelles-parties-voient-passer-lhistorique-) |
| Séquence | sequenceDiagram | Comment une liste demande-t-elle l'historique ? | CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Requêtes et analyse ; Persistance | R2 | [ci-dessous](#comment-une-liste-demande-t-elle-lhistorique-) |
| Classes | classDiagram | Quel type porte le rangement, et avec quel invariant ? | Domaine | R1 | [ci-dessous](#quel-type-porte-le-rangement-et-avec-quel-invariant-) |
| Persistance | erDiagram | Que porte la ligne d'un changement ? | Persistance | R1 | [ci-dessous](#que-porte-la-ligne-dun-changement-) |

La vue d'activité, qui classe un répertoire à la lecture, est dans la page du provider. Non applicables : états (chaque
publication relit le rangement, aucune transition n'est persistée) ; paquets (aucune arête) ; cas d'utilisation (un filtre
sur des lectures existantes) ; déploiement et contexte (aucun nœud ni système externe).

### Quelles parties voient passer l'historique ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart LR
    subgraph ws["Workspace OpenSpec"]
        actifs["openspec/changes/*"]
        archive["openspec/changes/archive/*"]
    end
    subgraph provider["Providers et plugins"]
        listing["OpenSpecWorkspaceListing"]
        meta["OpenSpecChangeMetadataReader"]
        delta["OpenSpecRequirementDeltaReader"]
    end
    subgraph app["Application"]
        ingestion["ProjectContentIngestion"]
        vue["findUnarchivedContent"]
        lectures["Qualité, politiques, requêtes,<br/>analyse, transitions, listes"]
        filtre["BusinessContentQueryService<br/>filtre archived"]
    end
    changes[("snapshot_changes")]
    actifs --> listing
    archive --> listing
    listing -->|"actifs et archivés"| meta
    listing -->|"actifs seulement"| delta
    meta --> ingestion
    delta --> ingestion
    ingestion --> changes
    changes --> vue --> lectures
    changes --> filtre
```

- Le lecteur de deltas ne reçoit que les racines actives : c'est ce qui tient l'exclusion des deltas archivés.

### Comment une liste demande-t-elle l'historique ?

Type : sequenceDiagram · Existant vérifié · Exigence R2.

```mermaid
sequenceDiagram
    autonumber
    actor A as CLI, MCP ou HTTP
    participant S as Surface des changements
    participant Q as BusinessContentQueryService
    participant St as SnapshotBusinessContentStore
    A->>S: liste des changements, filtre facultatif
    alt filtre invalide
        S-->>A: entrée invalide, aucune lecture
    else sans filtre
        S->>Q: listActiveChanges(projet, false, page)
        Q->>St: findUnarchivedContent
        St-->>Q: contenu sans changement archivé
        Q-->>A: page des changements en cours
    else filtre archived
        S->>Q: listActiveChanges(projet, true, page)
        Q->>St: findSnapshotContent
        St-->>Q: contenu complet
        Q-->>A: page des changements archivés, rangement et date
    end
```

### Quel type porte le rangement, et avec quel invariant ?

Type : classDiagram · Existant vérifié · Exigence R1.

```mermaid
classDiagram
    class ChangeProposal {
        <<record>>
        +ChangeId id
        +ChangeSourceFiling filing
        +notArchived(...) ChangeProposal
    }
    class ChangeSourceFiling {
        <<record>>
        +boolean archived
        +Optional~LocalDate~ archivedOn
        +notArchived() ChangeSourceFiling
        +archived(Optional~LocalDate~) ChangeSourceFiling
    }
    class RequirementDelta {
        <<record>>
        +ChangeId changeId
    }
    ChangeProposal --> "1" ChangeSourceFiling
    RequirementDelta ..> ChangeProposal : jamais archivé
```

- `archivedOn` n'est présent que si `archived` est vrai.

### Que porte la ligne d'un changement ?

Type : erDiagram · Existant vérifié · Exigence R1.

```mermaid
erDiagram
    snapshot_changes {
        TEXT snapshot_id PK
        TEXT change_id PK
        INTEGER archived_in_source "NOT NULL DEFAULT 0 (V029)"
        TEXT archived_on "facultatif, seulement si archivé (V029)"
    }
```

- `V029__change_source_filing.sql` ajoute les deux colonnes par `ALTER TABLE` : aucune table n'est reconstruite, et une
  ligne écrite avant elle se lit comme non archivée. Un projet dont les sources n'ont pas changé ne publie son archive
  qu'à la prochaine publication ; `sync --force` la provoque.

## Écarts connus

- L'archive compte dans le budget d'ingestion. La borne d'évidence est qualifiée archives comprises ; celle des lignes ne
  l'est pas, et le plus gros corpus mesuré en occupe 72 % ([budget d'un provider](provider-ingestion-budget.md)).
- Un changement qui passe à l'archive reçoit une identité nouvelle : son nom de répertoire change avec la date.

## Mesures du 2026-12-26

Ce dépôt (1 052 sources, 177 changements archivés, 7 en cours), publié dans une base jetable sous Windows par le jar du
changement et par celui de `ad52f10d2`, l'un après l'autre sur le même arbre :

| Grandeur | Sans l'archive (`ad52f10d2`) | Avec l'archive |
|---|---|---|
| première synchronisation, base vide | 16,1 s | 43,3 s |
| synchronisation `--force`, deux passages | 4,7 s et 4,7 s | 8,2 s et 8,4 s |
| base après trois publications | 16 613 376 octets | 30 748 672 octets |
| `changes list` | 7 | 7 |
| `changes list --archived` | sans objet | 177 |
| `quality` | 196 constats, 493 exigences, 120 tâches | 196 constats, 493 exigences, 120 tâches |

La première synchronisation attribue une identité à chaque entité de l'archive ; les suivantes les relisent. Ces durées sont
celles d'un poste partagé avec d'autres travaux : elles donnent un ordre de grandeur, pas un seuil.

## Traçabilité

| Exigence | Preuves |
|---|---|
| R1 | `OpenSpecArchivedChangesTest`, `ChangeSourceFilingTest`, `NormalizedProjectContentTest`, `AcceptanceTraceabilityDerivationTest`, `ProviderAntiLockInTest`, `BusinessContentQueryBackendParityTest`, `ReleasedSchemaUpgradeTest`, `MorpheusApiProjectSyncIntegrationTest` |
| R2 | `ArchivedChangesStayOutOfCurrentWorkTest`, `ArchivedChangesReaderArchitectureTest`, `PublicPayloadsTest`, `PublicPayloadConvergenceTest`, `CliCommandTranscriptTest`, `CliOptionRefusalTableTest`, `CatalogueToolsAnswerTest`, `MorpheusChangesHttpRoutesContractTest`, `MorpheusHttpQueryTest` |
| R3 | `ArchivedChangesStayOutOfCurrentWorkTest`, `ControlledChangeLifecycleMutationServiceTest` |

Références : [`openspec-provider-reading`](openspec-provider-reading.md),
[`project-ingestion-port`](project-ingestion-port.md), [`released-schema-upgrade`](released-schema-upgrade.md) ; ADR-0121,
ADR-0136, ADR-0141, ADR-0184.
