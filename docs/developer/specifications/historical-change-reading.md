# Lecture des changements historiques (`historical-change-reading`)

Spec de référence : [`openspec/specs/historical-change-reading/spec.md`](../../../openspec/specs/historical-change-reading/spec.md)
· Changement archivé `2026-12-26-read-archived-openspec-changes-as-history`
· R1 modifiée, R4 et R5 ajoutées par le changement `2026-12-29-give-the-archive-its-own-ingestion-budget`
· R6 et R7 ajoutées par le changement `2026-12-30-answer-unknown-when-a-guarded-change-is-absent-or-archived`
· R8 ajoutée par le changement `2026-12-30-say-that-a-named-change-is-archived`
· R9 ajoutée par le changement `2026-12-30-see-method-references-in-snapshot-reader-rules`
· Relevé du 2026-12-26, complété les 2026-12-29 et 2026-12-30.

## Objet et périmètre

Un changement que sa source range parmi ses archives est publié dans le snapshot, marqué archivé, et n'est rendu que sur
demande. Il ne compte dans aucune mesure ni décision qui porte sur le travail en cours.

- **Acteurs** : `ChangeSourceFiling` sur `ChangeProposal` (`morpheus-domain`) ; le provider OpenSpec, qui lit
  `openspec/changes/archive/` ; `SnapshotBusinessContentStore.findUnarchivedContent` et
  `SnapshotBusinessContent.withoutArchivedChanges` (`morpheus-application`) ; `NamedChangeStanding`, que lisent les gardes de
  politique, l'évaluation des contraintes, l'état et les conditions bloquantes d'un changement ; `BusinessContentQueryService` ; la CLI
  (`MorpheusChangeCli`), MCP (`MorpheusChangeMcpTools`) et HTTP (`MorpheusChangesHttpRoutes`).
- **Inclus** : la lecture de l'archive, la persistance du rangement, l'exclusion par défaut, le filtre `archived`, le
  décompte des changements archivés laissés de côté et l'identité d'un changement qui sort de la fenêtre lue.
- **Exclus** : les écritures que les deltas archivés déclarent, et le changement d'où vient une exigence, décrits dans
  [l'historique des écritures d'une exigence](requirement-change-history.md) ; l'état
  temporel et le cycle de vie, qu'aucun rangement ne détermine (ADR-0121, ADR-0136, ADR-0141) ; les règles de lecture d'un
  répertoire, décrites dans [le provider OpenSpec](../OPENSPEC_PROVIDER.md#changements-actifs-et-archivés).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Un changement archivé est publié comme historique | titre, intention, contraintes, décisions, tâches et date facultative ; aucun delta d'exigence ; dans la limite du budget de l'archive | `[EXIGENCE]` |
| R2 | Une lecture de changements ne rend l'historique que sur demande | exclusion par défaut, filtre `archived` sur trois surfaces | `[EXIGENCE]` |
| R3 | Un changement historique ne compte pas comme travail en cours | qualité, politiques, requêtes et transitions partent du contenu non archivé | `[EXIGENCE]` |
| R4 | Un historique laissé de côté est annoncé partout où il se lit | décompte enregistré avec le snapshot ; reçu, état de composition, liste filtrée et refus d'un changement introuvable le disent | `[EXIGENCE]` |
| R5 | Un changement archivé garde son identité hors de la fenêtre lue | la liaison d'identité survit ; le changement qui revient est le même | `[EXIGENCE]` |
| R6 | Une garde de politique dont le changement est absent ou archivé rend UNKNOWN | ni `PASS` ni erreur ; la raison nomme le changement et dit lequel des deux cas | `[EXIGENCE]` |
| R7 | Une garde dont le changement manque n'arrête pas l'évaluation des autres règles | un résultat par règle ; l'agrégat suit les priorités existantes | `[EXIGENCE]` |
| R8 | Une lecture du travail en cours qui désigne un changement archivé dit qu'il est archivé | refus d'état : 4, 409 ou erreur d'outil ; ni page vide, ni « introuvable » | `[EXIGENCE]` |
| R9 | Un lecteur du contenu archivé est nommé avec sa raison | appel ou référence de méthode ; liste exacte dans les deux sens | `[EXIGENCE]` |

## Comportement détaillé

### Ce qui est publié (R1)

- `ChangeSourceFiling` dit si la source archive le changement et, quand elle la donne, à quelle date. Une date sans archivage
  est refusée au constructeur. Le provider le déclare ; aucun consommateur ne lit un chemin pour le savoir.
- `NormalizedProjectContent` refuse un delta d'exigence dont le changement est archivé, et la dérivation de traçabilité ne
  crée aucun lien depuis un changement archivé ni depuis ce qu'il possède.
- `ProjectContentIngestion` demande les mêmes catégories à tous les providers : l'archive OpenSpec est lue avec les
  changements, et la catégorie `ARCHIVES` n'est pas exigée d'un provider qui n'en a pas.
- Une archive illisible refuse la publication en nommant le fichier ; le snapshot `ACTIVE` reste en place.
- L'archive est lue sous [un budget à elle](provider-ingestion-budget.md#une-session-pour-larchive-r4), du changement le plus
  récent au plus ancien. Ce qui n'y tient pas n'est pas publié, même en partie ; un document mal formé n'est vu que dans un
  changement lu.

### Un historique tronqué le dit (R4, R5)

- `archivedChangesLeftOut` est le nombre de répertoires archivés présents et non publiés. Il est écrit avec le contenu du
  snapshot, dans la même transaction, et fait partie de son immutabilité. Un avertissement ne suffirait pas : les diagnostics
  ne sont pas enregistrés, et le reçu d'une synchronisation sans changement n'en porte aucun.
- Trois copies internes le conservent : `ProjectContentIngestion` quand elle nomme une catégorie non supportée,
  `withoutArchivedChanges`, et `MultiProviderCompositionService`, qui additionne les décomptes des providers.

| Lecture | Ce qu'elle dit |
|---|---|
| reçu de `sync`, publié ou non, trois surfaces | `archivedChangesLeftOut`, zéro compris |
| `composition sync` (CLI) | la même clé, zéro compris, prise du contenu que la commande vient de publier |
| état de composition, trois surfaces | la même clé, zéro compris, lue du snapshot (`CompositionQueryService`) |
| liste avec le filtre `archived`, trois surfaces | la même clé à côté de `snapshotId` ; `totalMatches` ne compte que ce qui est publié |
| liste sans filtre | rien : elle n'est pas tronquée |
| changement introuvable, partout où il est nommé | `; archived changes left out of this snapshot: <n>` après le message quand `n` n'est pas nul (`AbsentChange`) ; code de sortie 3, statut 404 et erreur MCP inchangés |

- Un changement qui sort de la fenêtre garde sa liaison dans `entity_identity_bindings` : il revient sous la même identité,
  et les snapshots qui le portaient le rendent toujours. Pour une référence qui le vise, il se comporte comme un changement
  retiré du workspace.

### Ce qu'une lecture rend (R2, R3)

`findUnarchivedContent` est la seule lecture qui écarte l'historique, en SQL dans le store SQLite : les changements archivés, leurs contraintes,
décisions, tâches et critères, et les preuves qu'eux seuls citent. `ArchivedChangesReaderArchitectureTest` refuse tout autre
lecteur du contenu complet que ceux-ci, qu'il appelle `findSnapshotContent` ou la transmette en référence de méthode, et
refuse un lecteur nommé qui ne fait plus ni l'un ni l'autre (R9) :

| Lecteur du contenu complet | Pourquoi |
|---|---|
| `BusinessContentQueryService` | le filtre `archived`, et le contenu d'un changement que l'appelant désigne |
| `ChangeContextQueryService` | le contexte d'un changement que l'appelant désigne |

`CompactQueryViewService` lit par identifiant (`findEvidence`) les preuves que cite sa réponse, celles d'un changement archivé comprises.

| Surface | Sans filtre | Avec le filtre | Valeur refusée avant toute lecture |
|---|---|---|---|
| CLI `changes list` | changements en cours | `--archived` | une valeur après le drapeau (`unexpected positional argument`) |
| MCP `list_changes` | changements en cours | `archived: true` | tout ce qui n'est pas un booléen JSON |
| HTTP `GET …/changes` | changements en cours | `archived=true` | tout sauf `true` et `false` (`400`) |

Chaque changement rendu porte `archived` et `archivedOn` : chaîne vide sans date en HTTP et MCP, `null` en CLI, selon la
convention de chaque forme (`PublicPayloads`). Une transition de cycle de vie demandée sur un changement archivé est refusée
comme celle d'un changement inconnu, et rien n'est persisté.

### Une garde qui nomme un changement absent ou archivé (R6, R7)

`NamedChangeStanding` dit où en est, dans un snapshot publié, le changement qu'un appelant nomme :

| Valeur | Sens | Ce qu'un lecteur peut en conclure |
|---|---|---|
| `UNARCHIVED` | le snapshot porte le changement et sa source ne l'archive pas | une absence de contrainte, de tâche ou de décision est un fait observé |
| `ARCHIVED` | le snapshot porte le changement et sa source l'archive | il existe ; rien ne s'en déduit sur le travail en cours |
| `ABSENT` | le snapshot ne porte pas ce changement | l'identifiant est inconnu ici : faute de frappe, changement supprimé, laissé de côté, ou identité d'avant l'archivage |

- `NamedChangeStanding.of` reçoit le contenu que l'appelant a déjà lu. Si ce contenu porte le changement, il répond sans autre
  lecture ; sinon il appelle `SnapshotBusinessContentStore.standingOf` avec **le snapshot de ce contenu** : une publication
  concurrente entre les deux lectures ne change pas la réponse.
- `standingOf` lit le contenu complet dans le port ; SQLite le remplace par une lecture de la clé primaire de
  `snapshot_changes`, et d'une seconde, sur `snapshot_business_content`, seulement quand le changement n'y est pas. Un snapshot
  inconnu ou sans contenu, un store fermé ou illisible refusent par `KnowledgeStoreException` : aucun ne répond `ABSENT`.
- Un store qui répond `UNARCHIVED` pour un changement absent du contenu qu'il vient de rendre se contredit : `NamedChangeStanding.of`
  lève une `KnowledgeStoreException` qui nomme le snapshot et le changement, et aucune garde ne conclut.
- `ConstraintEvaluationQueryService` rend le rangement avec chaque page (`ChangeConstraintEvaluations`). Une garde parcourt toutes les pages
  dans un seul snapshot, celui que l'évaluation a lu `ACTIVE` : une publication pendant le parcours ne change pas la décision.
- `SnapshotTransitionEvaluations.standingOf` garde le rangement par changement ; `evaluate` refuse toujours un changement absent ou
  archivé.

| Garde | Absent | Archivé |
|---|---|---|
| `CONSTRAINT_GUARD` | `change <id> is absent from the ACTIVE snapshot: its constraints were not observed` | `change <id> is archived in the ACTIVE snapshot: an archived change is not evaluated as current work` |
| `LIFECYCLE_GUARD` | `change <id> is absent from the ACTIVE snapshot: its transition was not evaluated` | la même raison |

Quand la publication a laissé des changements archivés de côté, la raison `absent` finit par `; archived changes left out of this
snapshot: <n>` : le changement peut être l'un d'eux. Le décompte vient du contenu déjà lu.

La décision d'origine est `UNKNOWN`, sans preuve ; un override explicite change la décision effective et garde cette origine. La CLI
sort en 4, HTTP répond `200` et l'outil MCP rend le rapport.

### Une lecture du travail en cours qui désigne un changement archivé (R8)

`NamedChangeStanding.requireUnarchived` traduit le rangement en refus pour un lecteur qui n'évalue que le travail en cours :

| Rangement | Refus | Message | CLI, HTTP, MCP |
|---|---|---|---|
| `UNARCHIVED` | aucun | — | la lecture ; une page vide veut dire que le changement n'a pas de contrainte |
| `ARCHIVED` | `ArchivedChangeException`, une `KnowledgeStoreException` | `change is archived: <id>; only changes in progress are assessed` | 4, 409 `STATE_CONFLICT`, `isError: true` |
| `ABSENT` | `ProjectEntityNotFoundException` | `change not found: <id>`, suivi du décompte des archivés laissés de côté | 3, 404 `NOT_FOUND`, `isError: true` |

| Lecture | Qui refuse |
|---|---|
| `constraints evaluate` | la commande, sur le rangement que rend `ConstraintEvaluationQueryService` ; le service ne lève pas, parce que les gardes de politique lisent le même résultat |
| état et conditions bloquantes, HTTP et MCP | `ChangeCompletenessService.assessActiveChange` ; les adaptateurs n'ont rien à décider |

- Un changement en cours ne coûte aucune lecture de plus : le contenu déjà lu répond. Le store n'est interrogé, sur le même snapshot,
  que pour un changement que ce contenu ne porte pas.
- L'état d'orchestration, l'évaluation d'une transition et la mutation qui a passé ses gardes répondent toujours « introuvable » (R3).
- L'identifiant d'avant l'archivage reste introuvable : l'archivage donne une identité nouvelle.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles parties voient passer l'historique ? | Providers et plugins ; Ingestion et publication ; Persistance | R1, R2, R3 | [ci-dessous](#quelles-parties-voient-passer-lhistorique-) |
| Séquence | sequenceDiagram | Comment une liste demande-t-elle l'historique ? | CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Requêtes et analyse ; Persistance | R2 | [ci-dessous](#comment-une-liste-demande-t-elle-lhistorique-) |
| Séquence | sequenceDiagram | Que se passe-t-il quand l'archive, puis le courant, dépasse une borne ? | surfaces ; Ingestion et publication ; Providers et plugins ; Persistance | R4 | [ci-dessous](#que-se-passe-t-il-quand-larchive-puis-le-courant-dépasse-une-borne-) |
| Classes | classDiagram | Quels types portent le décompte ? | Ingestion et publication ; Persistance | R4 | [ci-dessous](#quels-types-portent-le-décompte-) |
| Classes | classDiagram | Quel type porte le rangement, et avec quel invariant ? | Domaine | R1 | [ci-dessous](#quel-type-porte-le-rangement-et-avec-quel-invariant-) |
| Composants | flowchart (composants, adaptation UML) | Qui dit le rangement d'un changement nommé, et qui le lit ? | Gouvernance et portefeuille ; Requêtes et analyse ; Socle applicatif ; Persistance | R6 | [ci-dessous](#qui-dit-le-rangement-dun-changement-nommé-et-qui-le-lit-) |
| Séquence | sequenceDiagram | Que lit une garde, du pack au rapport ? | surfaces ; Gouvernance et portefeuille ; Requêtes et analyse ; Persistance | R6, R7 | [ci-dessous](#que-lit-une-garde-du-pack-au-rapport-) |
| Activité | flowchart (activité, adaptation UML) | Comment une garde de contraintes conclut-elle ? | Gouvernance et portefeuille | R6 | [ci-dessous](#comment-une-garde-de-contraintes-conclut-elle-) |
| Classes | classDiagram | Quel type porte le rangement d'un changement nommé, et avec quel invariant ? | Socle applicatif ; Requêtes et analyse ; Persistance | R6 | [ci-dessous](#quel-type-porte-le-rangement-dun-changement-nommé-et-avec-quel-invariant-) |
| Composants | flowchart (composants, adaptation UML) | Qui traduit le rangement en réponse ? | CLI et câblage ; Serveur MCP ; API HTTP locale et distante ; Requêtes et analyse ; Socle applicatif | R8 | [ci-dessous](#qui-traduit-le-rangement-en-réponse-) |
| Séquence | sequenceDiagram | Que reçoit l'appelant selon le rangement ? | surfaces ; Requêtes et analyse ; Persistance | R8 | [ci-dessous](#que-reçoit-lappelant-selon-le-rangement-) |
| Classes | classDiagram | Quel refus naît de quel rangement ? | Socle applicatif | R8 | [ci-dessous](#quel-refus-naît-de-quel-rangement-) |
| Persistance | erDiagram | Où le rangement et le décompte sont-ils enregistrés ? | Persistance | R1, R4 | [ci-dessous](#où-le-rangement-et-le-décompte-sont-ils-enregistrés-) |

L'activité qui classe un répertoire à la lecture est dans la page du provider. Non applicables : états (chaque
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

### Que se passe-t-il quand l'archive, puis le courant, dépasse une borne ?

Type : sequenceDiagram · Existant vérifié · Exigence R4.

```mermaid
sequenceDiagram
    autonumber
    actor A as Appelant CLI, MCP ou HTTP
    participant S as ProjectSynchronization
    participant I as ProjectContentIngestion
    participant P as Provider OpenSpec
    participant B as SnapshotBusinessContentStore
    A->>S: sync du projet
    alt aucune source changée
        S->>B: décompte du snapshot ACTIVE
        S-->>A: published=false, archivedChangesLeftOut=n
    else publication
        S->>I: read
        I->>P: lecture, session du courant puis session de l'archive
        alt courant au-delà d'une borne ou archive lue mal formée
            P-->>I: INVALID_SOURCE
            I-->>S: IncompleteProjectReadException
            S-->>A: refus nommé, ACTIVE inchangé
        else archive au-delà d'une borne
            P-->>I: contenu, n laissés de côté, avertissement
            I-->>S: contenu et n
            S->>B: contenu et n, avant activation
            S-->>A: published=true, archivedChangesLeftOut=n, avertissement
        end
    end
```

- Le décompte est écrit avant l'activation : aucun lecteur ne voit un historique tronqué sans son décompte. HTTP publie
  toujours, donc ne prend jamais la première branche.

### Quels types portent le décompte ?

Type : classDiagram · Existant vérifié · Exigence R4. Seuls les membres qui portent le décompte sont montrés.

```mermaid
classDiagram
    class NormalizedProjectContent {
        <<record>>
        +int archivedChangesLeftOut
        +withDiagnostics(List) NormalizedProjectContent
    }
    class SnapshotBusinessContent {
        <<record>>
        +int archivedChangesLeftOut
        +withoutArchivedChanges() SnapshotBusinessContent
    }
    class SnapshotBusinessContentStore {
        <<interface>>
        +putSnapshotContent(SnapshotBusinessContent)
        +findArchivedChangesLeftOut(KnowledgeSnapshotId) int
    }
    class ProjectSynchronizationReceipt {
        <<record>>
        +int archivedChangesLeftOut
    }
    class CompositionStateView {
        <<record>>
        +int archivedChangesLeftOut
    }
    class CompositionQueryService {
        +findFor(KnowledgeSnapshotId) Optional~CompositionStateView~
    }
    class AbsentChange {
        +refusal(String, SnapshotBusinessContentStore, KnowledgeSnapshotId) String
    }
    NormalizedProjectContent ..> SnapshotBusinessContent : publié en
    SnapshotBusinessContentStore --> SnapshotBusinessContent
    ProjectSynchronizationReceipt ..> SnapshotBusinessContentStore : décompte lu
    CompositionQueryService --> SnapshotBusinessContentStore : décompte lu
    CompositionQueryService ..> CompositionStateView : rend
    AbsentChange ..> SnapshotBusinessContentStore : décompte lu
```

- `findArchivedChangesLeftOut` lit une colonne ; le store mémoire la déduit du contenu. Un snapshot sans contenu rend zéro.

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

### Qui dit le rangement d'un changement nommé, et qui le lit ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R6.

```mermaid
flowchart TB
    subgraph gouvernance["Gouvernance et portefeuille"]
        evaluation["PolicyEvaluationService"]
        resolver["DefaultPolicyFactResolver"]
        transitions["SnapshotTransitionEvaluations"]
    end
    subgraph requetes["Requêtes et analyse"]
        contraintes["ConstraintEvaluationQueryService"]
        resultat["ChangeConstraintEvaluations"]
    end
    subgraph socle["Socle applicatif"]
        rangement["NamedChangeStanding"]
        port{{"port SnapshotBusinessContentStore"}}
    end
    subgraph persistance["Persistance"]
        sqlite["SqliteSnapshotBusinessContentStore"]
        memoire["MemorySnapshotBusinessContentStore"]
    end
    evaluation --> resolver
    resolver -->|"CONSTRAINT_GUARD"| contraintes
    resolver -->|"LIFECYCLE_GUARD"| transitions
    contraintes -->|"findUnarchivedContent"| port
    transitions -->|"findUnarchivedContent"| port
    contraintes -->|"of(changement, contenu lu)"| rangement
    transitions -->|"of(changement, contenu lu)"| rangement
    rangement -.->|"standingOf, si non trouvé"| port
    contraintes -->|"rend"| resultat
    resultat --> rangement
    sqlite -->|"implémente"| port
    memoire -->|"implémente"| port
```

- Le contenu complet n'a pas de nouveau lecteur hors du port.

### Que lit une garde, du pack au rapport ?

Type : sequenceDiagram · Existant vérifié · Exigences R6, R7.

```mermaid
sequenceDiagram
    autonumber
    actor A as CLI, MCP ou HTTP
    participant E as PolicyEvaluationService
    participant R as DefaultPolicyFactResolver
    participant C as ConstraintEvaluationQueryService
    participant T as SnapshotTransitionEvaluations
    participant S as SnapshotBusinessContentStore
    A->>E: evaluate(portée)
    loop chaque règle de chaque pack
        E->>R: resolve(portée, règle)
        alt CONSTRAINT_GUARD
            R->>C: evaluations(snapshot de l'évaluation, changement, cible, page)
            C->>S: findUnarchivedContent(snapshot)
            opt changement non trouvé
                C->>S: standingOf(même snapshot, changement)
                S-->>C: ARCHIVED ou ABSENT
            end
            C-->>R: rangement et page
        else LIFECYCLE_GUARD
            R->>T: standingOf(changement)
            opt première garde sur ce changement
                T->>S: findUnarchivedContent, si pas encore lu
                T->>S: standingOf, si non trouvé
            end
            T-->>R: rangement gardé
        end
        alt ARCHIVED ou ABSENT
            R-->>E: Fact.unknown(raison), aucune preuve
        else UNARCHIVED
            R-->>E: fait évalué
        end
    end
    E-->>A: rapport complet, décision agrégée
```

- La branche `ARCHIVED` ou `ABSENT` rend un fait, pas une exception : la boucle continue. Une panne du store termine l'évaluation.

### Comment une garde de contraintes conclut-elle ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigence R6.

```mermaid
flowchart TD
    debut(["Garde de contraintes sur un projet"]) --> actif{"Snapshot ACTIVE ?"}
    actif -->|"non"| u1["UNKNOWN : aucun snapshot"]
    actif -->|"oui, gardé pour l'évaluation"| page["Lire une page de ce snapshot"]
    page --> rang{"NamedChangeStanding"}
    rang -->|"ABSENT"| u2["UNKNOWN : changement absent"]
    rang -->|"ARCHIVED"| u3["UNKNOWN : changement archivé"]
    rang -->|"UNARCHIVED"| bloquante{"Contrainte BLOCKING<br/>dans le budget ?"}
    bloquante -->|"oui"| echec["FAIL"]
    bloquante -->|"non"| budget{"Budget dépassé ?"}
    budget -->|"oui"| u4["UNKNOWN : EVALUATION_BUDGET_REACHED"]
    budget -->|"non"| suite{"Autre page ?"}
    suite -->|"oui"| page
    suite -->|"non"| inconnue{"Évaluation UNKNOWN vue ?"}
    inconnue -->|"oui"| u5["UNKNOWN : sémantique inconnue"]
    inconnue -->|"non"| pass["PASS, preuves des contraintes lues"]
```

- `PASS` n'est atteint qu'après avoir vu le changement en cours et toutes ses contraintes dans un même snapshot.

### Quel type porte le rangement d'un changement nommé, et avec quel invariant ?

Type : classDiagram · Existant vérifié · Exigence R6.

```mermaid
classDiagram
    class NamedChangeStanding {
        <<enumeration>>
        UNARCHIVED
        ARCHIVED
        ABSENT
        +of(ChangeId, SnapshotBusinessContent, SnapshotBusinessContentStore)$ NamedChangeStanding
    }
    class SnapshotBusinessContentStore {
        <<interface>>
        +findSnapshotContent(KnowledgeSnapshotId) Optional~SnapshotBusinessContent~
        +findUnarchivedContent(KnowledgeSnapshotId) Optional~SnapshotBusinessContent~
        +standingOf(KnowledgeSnapshotId, ChangeId) NamedChangeStanding
    }
    class SqliteSnapshotBusinessContentStore {
        +standingOf(KnowledgeSnapshotId, ChangeId) NamedChangeStanding
    }
    class MemorySnapshotBusinessContentStore
    class ChangeConstraintEvaluations {
        <<record>>
        +NamedChangeStanding change
        +int archivedChangesLeftOut
        +SnapshotPage~ConstraintEvaluation~ page
    }
    class ConstraintEvaluationQueryService {
        +activeEvaluations(projectId, changeId, targetState, pageRequest) Optional~ChangeConstraintEvaluations~
        +evaluations(snapshot, changeId, targetState, pageRequest) ChangeConstraintEvaluations
    }
    class SnapshotTransitionEvaluations {
        +standingOf(ChangeId) NamedChangeStanding
        +archivedChangesLeftOut() int
    }
    NamedChangeStanding ..> SnapshotBusinessContentStore : demande si non trouvé
    SnapshotBusinessContentStore <|.. SqliteSnapshotBusinessContentStore
    SnapshotBusinessContentStore <|.. MemorySnapshotBusinessContentStore
    ChangeConstraintEvaluations --> "1" NamedChangeStanding
    ConstraintEvaluationQueryService ..> ChangeConstraintEvaluations : rend
    ConstraintEvaluationQueryService --> SnapshotBusinessContentStore
    SnapshotTransitionEvaluations --> SnapshotBusinessContentStore
    SnapshotTransitionEvaluations --> "0..*" NamedChangeStanding : gardé par changement
```

- Une page qui compte au moins une contrainte implique `UNARCHIVED` : le constructeur de `ChangeConstraintEvaluations` refuse
  le contraire.

### Qui traduit le rangement en réponse ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R8.

```mermaid
flowchart LR
    cli["MorpheusConstraintSemanticsCli"]
    http["MorpheusDiagnosticsApiService"]
    mcp["MorpheusChangeMcpTools"]
    cons["ConstraintEvaluationQueryService"]
    comp["ChangeCompletenessService"]
    rang["NamedChangeStanding"]
    port{{"port SnapshotBusinessContentStore"}}
    cli -->|"page et rangement"| cons
    http -->|"assessActiveChange"| comp
    mcp -->|"assessActiveChange"| comp
    cons -->|"findUnarchivedContent"| port
    comp -->|"findUnarchivedContent"| port
    cons -->|"of"| rang
    comp -->|"of, puis requireUnarchived"| rang
    cli -->|"requireUnarchived"| rang
    rang -.->|"standingOf, si non trouvé"| port
```

- HTTP et MCP n'ont aucune décision à prendre : le service refuse pour eux.

### Que reçoit l'appelant selon le rangement ?

Type : sequenceDiagram · Existant vérifié · Exigence R8.

```mermaid
sequenceDiagram
    autonumber
    actor A as Script, client HTTP ou agent
    participant F as MorpheusConstraintSemanticsCli, MorpheusDiagnosticsApiService ou MorpheusChangeMcpTools
    participant L as ConstraintEvaluationQueryService ou ChangeCompletenessService
    participant S as SnapshotBusinessContentStore
    A->>F: contraintes, état ou conditions bloquantes du changement C
    F->>L: lire C dans le snapshot ACTIVE
    L->>S: findUnarchivedContent(snapshot)
    alt C présent
        L-->>F: résultat, page vide permise
        F-->>A: succès
    else C non trouvé
        L->>S: standingOf(même snapshot, C)
        alt ARCHIVED
            S-->>L: ARCHIVED
            Note over F,L: requireUnarchived lève ArchivedChangeException
            F-->>A: 4, 409 ou erreur d'outil, change is archived
        else ABSENT
            S-->>L: ABSENT
            Note over F,L: requireUnarchived lève ProjectEntityNotFoundException
            F-->>A: 3, 404 ou erreur d'outil, change not found
        end
    end
```

### Quel refus naît de quel rangement ?

Type : classDiagram · Existant vérifié · Exigence R8.

```mermaid
classDiagram
    class NamedChangeStanding {
        <<enumeration>>
        UNARCHIVED
        ARCHIVED
        ABSENT
        +requireUnarchived(ChangeId, int archivedChangesLeftOut) void
    }
    class KnowledgeStoreException {
        CLI 4, HTTP 409
    }
    class ArchivedChangeException
    class ProjectEntityNotFoundException {
        CLI 3, HTTP 404
    }
    KnowledgeStoreException <|-- ArchivedChangeException
    NamedChangeStanding ..> ArchivedChangeException : ARCHIVED
    NamedChangeStanding ..> ProjectEntityNotFoundException : ABSENT
```

### Où le rangement et le décompte sont-ils enregistrés ?

Type : erDiagram · Existant vérifié · Exigences R1, R4.

```mermaid
erDiagram
    knowledge_snapshots ||--o| snapshot_business_content : "contenu"
    snapshot_business_content ||--o{ snapshot_changes : "changements publiés"
    snapshot_business_content {
        TEXT snapshot_id PK
        TEXT specification_version_id FK
        INTEGER archived_changes_left_out "NOT NULL DEFAULT 0, positif ou nul (V030)"
    }
    snapshot_changes {
        TEXT snapshot_id PK
        TEXT change_id PK
        INTEGER archived_in_source "NOT NULL DEFAULT 0 (V029)"
        TEXT archived_on "facultatif, seulement si archivé (V029)"
    }
```

- `V029__change_source_filing.sql` ajoute les deux colonnes par `ALTER TABLE` : aucune table n'est reconstruite, et une
  ligne écrite avant elle se lit comme non archivée. Un projet dont les sources n'ont pas changé ne publie son archive
  qu'à la prochaine publication ; `sync --force` la provoque, ou `composition sync` pour un projet composé.
- `V030__archived_changes_left_out.sql` ajoute le décompte de la même façon. Les lignes existantes reçoivent
  zéro. Il est exact pour un snapshot publié par 1.2.5, où une archive au-delà d'une borne empêchait la publication. Une version
  antérieure ne lisait pas l'archive : pour un snapshot qu'elle a publié, zéro ne dit pas que l'historique est complet.
  `sync --force`, ou `composition sync` pour un projet composé, publie un snapshot dont le décompte est exact.

## Écarts connus

- Un snapshot publié par 1.2.4 ou avant, et encore `ACTIVE`, annonce zéro alors qu'aucun changement archivé n'y est (V030,
  ci-dessus).
- Un refus d'un changement introuvable ne dit pas que l'historique est tronqué : `UnknownChangeException`, levée par
  `analyze-change`, parle du workspace et non d'un snapshot (« change not found in the workspace »).
- Une règle `QUERY_ASSERTION` peut filtrer sur `changeId`, qui est un champ de requête. Elle ne lit que les changements en cours et ne
  dit pas où en est celui qu'elle nomme : « contraintes de X, total = 0 » rend `PASS` quand X est absent ou archivé.
- De même, une requête DSL, une vue enregistrée ou un export filtré par `changeId` rend une page vide pour un changement archivé ou
  absent, sans le dire (`QueryExecutionService`). Le filtre est une condition sur les lignes : il ne désigne pas un changement à lire.
- La lecture partielle d'un changement ensuite laissé de côté peut avoir créé des liaisons d'identité sans contenu. Elles
  sont reprises telles quelles si le changement est lu plus tard.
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

| Exigence | Scénario | Preuve |
|---|---|---|
| R4 | Reçu d'une publication | `TruncatedHistoryIsSaidOnEverySurfaceTest#theReceiptOfEverySurfaceCountsTheArchivedChangesLeftOutWhetherOrNotItPublished`, `SyncReceiptSaysWhatRanOnEverySurfaceTest` |
| R4 | Reçu d'une synchronisation sans changement | le même, et `ProjectSynchronizationTest#theReceiptSaysHowManyArchivedChangesTheSnapshotLacksWhetherOrNotItPublished` |
| R4 | Liste des changements archivés | `TruncatedHistoryIsSaidOnEverySurfaceTest#theListOfTheArchivedChangesCarriesTheCountAndThatOfTheCurrentOnesDoesNot`, `SnapshotBusinessContentPersistenceTest#theCountOfTheArchivedChangesLeftOutIsReadBackAlikeFromMemoryAndFromAReopenedDatabase` |
| R4 | État de composition | `TruncatedHistoryIsSaidOnEverySurfaceTest#theCompositionStateOfATruncatedHistoryCarriesTheCountWhereverItIsRead` |
| R4 | Changement laissé de côté demandé par son identifiant | `TruncatedHistoryIsSaidOnEverySurfaceTest#anArchivedChangeLeftOutIsNotFoundAndTheRefusalSaysTheHistoryIsTruncated`, `AugmentedContextServiceTest`, `ChangeOrchestrationStateServiceTest` |
| R4 | Snapshot publié par une version antérieure | `ReleasedSchemaUpgradeTest` |
| R4 | (copies internes) | `ProjectContentIngestionTest#namingAnUnsupportedCategoryKeepsTheCountOfTheArchivedChangesLeftOut`, `MultiProviderCompositionDuplicationTest#theArchivedChangesEachSourceLeftOutAreAddedUp`, `ArchivedChangesStayOutOfCurrentWorkTest#theContentWithoutArchivedChangesKeepsTheCountOfThoseTheSnapshotLacks` |
| R5 | Sortie puis retour dans la fenêtre | `ArchivedChangeKeepsItsIdentityOutsideTheWindowTest` |
| R6 | Garde de contraintes sur un changement absent | `DefaultPolicyFactResolverEvaluationTest#aConstraintGuardOnAnAbsentChangeIsUnknownWithoutEvidence` ; code 4 et audit inchangé : `MorpheusPolicyCliTest#aGuardWhoseChangeIsArchivedAfterThePackWasActivatedTurnsUnknownAndIsNotASuccess` ; `MorpheusPolicyApiContractTest#aGuardOnAnAbsentOrArchivedChangeIsAReportThatSaysUnknown` ; `MorpheusPolicyMcpToolsTest#aGuardOnAnAbsentChangeIsAReportThatSaysUnknownAndNotAToolError` |
| R6 | Garde de contraintes sur un changement archivé | `DefaultPolicyFactResolverEvaluationTest#aConstraintGuardOnAnArchivedChangeIsUnknownWhateverItsConstraints` ; deux stores : `BusinessContentQueryBackendParityTest#memoryAndSqliteKeepWhetherAndWhenTheSourceArchivedAChange` et `#aGuardOnAnArchivedChangeThatHoldsAConstraintIsUnknownOnSqlite` ; HTTP : `MorpheusPolicyApiContractTest#aGuardOnAnAbsentOrArchivedChangeIsAReportThatSaysUnknown` |
| R6 | Changement archivé après la création du pack | `MorpheusPolicyCliTest#aGuardWhoseChangeIsArchivedAfterThePackWasActivatedTurnsUnknownAndIsNotASuccess` |
| R6 | Garde de cycle de vie sur un changement absent ou archivé | `DefaultPolicyFactResolverEvaluationTest#aLifecycleGuardOnAnAbsentChangeIsUnknownWithoutEvidence` et `#aLifecycleGuardOnAnArchivedChangeIsUnknownWithoutEvidence` ; SQLite : `BusinessContentQueryBackendParityTest#aGuardOnAnArchivedChangeThatHoldsAConstraintIsUnknownOnSqlite` ; HTTP : `MorpheusPolicyApiContractTest#aGuardOnAnAbsentOrArchivedChangeIsAReportThatSaysUnknown` |
| R6 | Changement en cours sans contrainte | `DefaultPolicyFactResolverEvaluationTest#aConstraintGuardOnACurrentChangeWithoutConstraintStillPasses` |
| R6 | Override explicite sur une garde inconnue | `DefaultPolicyFactResolverEvaluationTest#anOverrideOnAGuardWhoseChangeIsArchivedKeepsUnknownAsTheOriginalDecision`, `PolicyEvaluationServiceTest#anOverrideOnAnUnknownGuardKeepsUnknownAsTheOriginalDecision` |
| R6 | Publication pendant le parcours des contraintes | `ConstraintEvaluationPageTest#theStandingComesFromTheSnapshotThatGaveTheConstraints`, `ConstraintGuardBudgetTest#aPublicationThatShortensThePagesDuringTheWalkHidesNoBlockingConstraint` et `#aChangeThatLeavesTheActiveSnapshotDuringTheWalkIsDecidedOnTheSnapshotTheWalkStartedOn` |
| R6 | Changement absent d'un historique tronqué | `DefaultPolicyFactResolverEvaluationTest#aConstraintGuardOnAnAbsentChangeSaysHowManyArchivedChangesTheSnapshotLacks` et `#aLifecycleGuardOnAnAbsentChangeSaysHowManyArchivedChangesTheSnapshotLacks` ; sans décompte : `#aConstraintGuardOnAnAbsentChangeIsUnknownWithoutEvidence` |
| R6 | (store qui se contredit, snapshot sans contenu) | `DefaultPolicyFactResolverEvaluationTest#aStoreThatHoldsAsCurrentAChangeItsContentLacksIsAnErrorForBothGuards`, `BusinessContentQueryBackendParityTest#memoryAndSqliteKeepWhetherAndWhenTheSourceArchivedAChange` |
| R6 | (store fermé ou illisible) | `SqliteClosedStoreRefusalTest#theSnapshotBusinessContentStoreRefusesEveryOperationAfterClose`, `SqliteSnapshotBusinessContentReadCostTest#anUnreadableStoreRefusesTheStandingInsteadOfAnsweringAbsent`, `DefaultPolicyFactResolverEvaluationTest#aStandingThatCannotBeReadIsAnErrorForBothGuards` |
| R6 | (coût de la lecture) | `SqliteSnapshotBusinessContentReadCostTest#theStandingOfAChangeIsOneReadByPrimaryKey`, `PolicyEvaluationCostTest#lifecycleGuardsOnOneAbsentChangeReadItsStandingOnce` |
| R7 | Pack mixte | `DefaultPolicyFactResolverEvaluationTest#aGuardWhoseChangeIsAbsentLeavesEveryOtherRuleOfEveryPackItsDecision` |
| R7 | Garde inconnue et règles tenues | `DefaultPolicyFactResolverEvaluationTest#anUnknownGuardAmongRulesThatHoldMakesTheWholeUnknown` |
| R8 | Évaluation des contraintes d'un changement archivé | `ArchivedChangeRefusalCliTest#theEvaluationOfAnArchivedChangeIsAStateRefusalThatWritesNoPage`, `NamedChangeStandingTest#anArchivedChangeIsAStateRefusalWhateverTheSnapshotLacks` |
| R8 | État et conditions bloquantes par MCP | transcriptions `get_change_status-archived-change` et `get_blocking_conditions-archived-change` de `McpToolTranscriptTest` |
| R8 | État et conditions bloquantes par HTTP | `ArchivedChangeRefusalHttpTest#theAssessmentOfAnArchivedChangeIsAStateConflictThatSaysItIsArchived`, `ActiveChangeCompletenessTest#anArchivedChangeIsRefusedAsArchivedAndNotAsAbsent` |
| R8 | Changement absent | `ArchivedChangeRefusalCliTest#theEvaluationOfAnAbsentChangeIsStillNotFound`, `ArchivedChangeRefusalHttpTest#theAssessmentOfAnAbsentChangeIsStillNotFound`, transcriptions `…-absent-change` de `McpToolTranscriptTest`, `NamedChangeStandingTest#anAbsentChangeIsNotFoundAndTheRefusalSaysWhatTheSnapshotLacks` |
| R8 | Orchestration et transition d'un changement archivé | `ArchivedChangeRefusalCliTest#theOrchestrationAndTheTransitionOfAnArchivedChangeAreStillNotFound`, `ArchivedChangeRefusalHttpTest#theOrchestrationAndTheTransitionOfAnArchivedChangeAreStillNotFound`, transcriptions `get_change_orchestration_state-archived-change` et `evaluate_change_transition-archived-change` |
| R8 | Changement en cours sans contrainte | `ArchivedChangeRefusalCliTest#theEvaluationOfACurrentChangeWithoutConstraintIsAnEmptyPage` |
| R8 | Descriptions des outils | `MorpheusMcpServerContractTest#theToolsThatAssessAChangeInProgressSayThatAnArchivedOneIsRefused` |
| R8 | (coût de la lecture) | `ActiveChangeCompletenessTest#theStandingIsReadOnceAndOnlyForAChangeTheCurrentContentLacks` |
| R9 | Lecture transmise en référence de méthode | `ArchivedChangesReaderArchitectureTest#onlyTheNamedReadersSeeTheArchivedChangesOfASnapshot` (violation plantée, consignée dans sa Javadoc) |
| R9 | Lecture appelée directement | la même méthode |
| R9 | Lecteur nommé qui emploie une référence | `ArchivedChangesReaderArchitectureTest#everyNamedReaderStillReadsTheWholeContent` (même prédicat d'accès que l'interdit) |
| R9 | Lecteur nommé devenu inutile | la même méthode |

Références : [`openspec-provider-reading`](openspec-provider-reading.md),
[`policy-evaluation-cost`](policy-evaluation-cost.md), [`project-ingestion-port`](project-ingestion-port.md), [`released-schema-upgrade`](released-schema-upgrade.md) ; ADR-0121,
ADR-0093, ADR-0136, ADR-0141, ADR-0184.
