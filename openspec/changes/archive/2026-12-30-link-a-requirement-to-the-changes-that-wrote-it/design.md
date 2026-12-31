# Conception : relier une exigence aux changements qui l'ont écrite

**Profil :** complet — domaine, format persisté, lecture d'un provider et trois surfaces changent.

## Contexte

- [EXISTANT VÉRIFIÉ] `OpenSpecSpecificationContentReader#readAvailableGroups` lit les métadonnées des racines actives puis archivées, et
  ne remet que les racines actives à `OpenSpecRequirementDeltaReader`.
- [EXISTANT VÉRIFIÉ] L'identité d'une exigence vient de `requirement:<capacité>/<StableKey du titre>`, pour le provider `openspec`. Un delta
  archivé de même capacité et de même titre désigne donc déjà la même `DomainIdentity`.
- [EXISTANT VÉRIFIÉ] L'identité d'un changement archivé est celle de son répertoire (`OpenSpecChangeRoot#identityKey`) ; sa date est
  `ChangeSourceFiling.archivedOn`, au jour près, facultative.
- [EXISTANT VÉRIFIÉ] `NormalizedProjectContent` refuse un `RequirementDelta` dont le changement est archivé ;
  `ArchivedChangesReaderArchitectureTest` réserve le contenu complet à des lecteurs nommés.
- [EXISTANT VÉRIFIÉ] ARCH-0183 : un lien dérivé naît d'une référence structurelle, jamais d'un titre. ARCH-0192 : les exigences affectées par
  un changement viennent des seuls liens `AFFECTS`. ARCH-0121 : l'exigence d'un delta se résout par la clé de l'exigence courante.
- [CONTRAINTE] `give-the-archive-its-own-ingestion-budget` borne l'archive par une session propre, lit chaque changement archivé en entier ou pas du tout,
  et enregistre le nombre de changements laissés de côté.

**Relevé du 2026-12-27**, par clé exacte, sur trois dépôts OpenSpec réels (lignes de métadonnées de ce dépôt : AUD-PRF-33) :

| Dépôt | Archives | Lignes de métadonnées | Lignes de deltas | Exigences courantes nommées | Plus long historique | Plusieurs ajouts |
|---|---|---|---|---|---|---|
| ce dépôt | 185 | 48 147 | 12 599 | 500 sur 516 | 3 | 3 |
| dépôt B | 264 | 59 438 | 15 419 | 684 sur 684 | 5 | non relevé |
| dépôt C | 53 | 13 555 | 5 676 | 304 sur 304 | 9 | non relevé |

Trois exigences d'ici et huit du dépôt B ont plusieurs écritures le même jour. Trois renommages sont déclarés au total. Lignes de
métadonnées et de deltas ensemble tiennent sous la borne de 100 000 lignes d'une session dans les trois cas.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `requirement-change-history` | Une publication enregistre ce que chaque changement archivé déclare avoir écrit | §Modèle, §Persistance, D1, D2 |
| `requirement-change-history` | Un changement rejoint une exigence par sa clé exacte ou par un renommage déclaré | §Traitements, D3 |
| `requirement-change-history` | L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée | §Modèle, §Traitements, D4 |
| `requirement-change-history` | L'historique d'une exigence se lit de la même façon sur chaque surface | §Contrats, §Sécurité, D5 |
| `requirement-change-history` | Lire les écritures archivées ne juge ni les énoncés ni les scénarios | §Traitements, §Gestion des erreurs, D6 |

## Composants et frontières

- **Domaine**, `com.morpheus.domain.requirement` : `RequirementWriting`, `RequirementWritingKind`, `RequirementHistoryCoverage`,
  `RequirementHistory` (tous à créer).
- **Providers et plugins** : `OpenSpecArchivedRequirementReader` (à créer) lit les fichiers de delta des racines archivées. Il partage avec
  `OpenSpecRequirementDeltaReader` les motifs de section, les blocs de code et la construction de la clé, extraits en un seul endroit.
- **Ingestion et publication** : `NormalizedProjectContent` et `SnapshotBusinessContent` portent `RequirementHistory` ;
  `MultiProviderCompositionService` réunit les écritures et les couvertures par provider ; `ProjectSnapshotImportService` les transmet.
- **Persistance** : écriture et lecture dans les deux stores ; `SnapshotBusinessContentStore#requirementWritings`, qui rend chaque écriture
  avec la clé, le titre et la date de son changement (`FiledRequirementWriting`), et `findRequirementHistoryCoverage`, lectures ciblées.
- **Requêtes et analyse** : `RequirementHistoryQueryService` (à créer, `com.morpheus.application.query`) suit les renommages et juge l'origine.
- **Surfaces** : `MorpheusRequirementCli`, `MorpheusRequirementMcpTools`, `MorpheusRequirementQueryApiService`, et la projection
  `RequirementHistoryPublicView` à côté du résultat de la requête.

Cherché avant de créer : `RequirementDelta` exige un énoncé et des scénarios et veut dire « proposé » ; un lien de traçabilité demanderait
des preuves et entrerait dans la trace ; `ReadCategory.ARCHIVES` ne porte que des changements.

## Modèle de domaine et invariants

- `RequirementWriting(changeId, ordinal, kind, requirementId, previousRequirementId, previousTitle, title, source)`. Les deux
  valeurs `previous…` sont présentes
  si et seulement si `kind` est `RENAMED`, et l'ancienne identité diffère de `requirementId`. `source` est un `SourceLocator` relatif au workspace. C'est une
  valeur du changement, sans identité propre : sa provenance est celle du changement.
- `RequirementWritingKind` : `ADDED`, `MODIFIED`, `REMOVED`, `RENAMED`. `RequirementDeltaKind` garde ses trois valeurs, que l'analyse lit.
- `RequirementHistory(writings, coverageByProvider)`. `RequirementHistoryCoverage` vaut `COMPLETE` ou `PARTIAL` ; un provider absent de la
  carte n'a pas lu d'historique. `RequirementHistory.none()` est la valeur sans historique.
- `NormalizedProjectContent` refuse une écriture dont le changement est inconnu ou n'est pas archivé. `withoutArchivedChanges` rend un contenu
  sans historique.
  `SnapshotBusinessContent#withoutArchivedChanges` n'en garde aucune écriture et garde la couverture, qui dit ce que la publication a lu.
- Une identité d'exigence retirée ou renommée peut n'exister que dans des écritures : le snapshot ne la présente pas comme courante.

## Traitements et interactions

**Lecture.** Pour chaque changement archivé que le budget admet, le lecteur parcourt `specs/**/spec.md`, hors blocs de code. Sous une section
d'ajout, de modification ou de retrait, il ne lit que les titres d'exigence. Sous une section de renommage, il lit des paires `FROM:` puis `TO:`,
dans la forme d'OpenSpec. Les lignes comptent dans la session de l'archive. Tout élément non attribué rend la couverture `PARTIAL`, comme un changement
laissé de côté par le budget.

**Suivi des renommages.** Pour l'exigence R, le service lit les écritures dont `requirementId` est R. Pour chaque renommage, il ajoute celles de
l'ancienne identité qui ne suivent pas ce renommage avec certitude (une écriture du changement qui renomme ne le suit que si elle ajoute de
nouveau l'ancien titre), et recommence, sur au plus 20
renommages : la profondeur maximale des autres parcours (`MorpheusApiService.MAX_DEPTH`), déclarée par le service. Les identités déjà vues sont ignorées. Une borne
atteinte donne la raison `RENAMING_DEPTH_REACHED`.

**Ordre.** Date d'archivage croissante, puis clé du changement, puis `ordinal` ; les changements sans date viennent à la fin. La position d'un
changement est `UNKNOWN` s'il n'a pas de date ou partage la sienne avec un autre changement du même historique.

**Origine.** Première raison applicable, dans cet ordre : `HISTORY_NOT_READ`, `HISTORY_PARTIALLY_READ`, `RENAMING_DEPTH_REACHED`,
`NO_WRITING_FOUND`, `ADDITION_NOT_FOUND`, `SEVERAL_ADDITIONS`, `ADDITION_NOT_FIRST` (une écriture d'un autre changement n'est pas datée
après l'ajout, ADR-0195). Sinon l'origine est le changement de l'unique ajout. L'origine
porte sur l'historique entier, jamais sur la page.

## États et transitions

Sans objet : aucun cycle de vie. ARCH-0136 est tenu : l'historique ne crée aucun `TemporalState`.

## Contrats d'interface

Ligne `requirement.history` (à créer) de `contracts/public-surfaces.tsv` : `READ`, `requirements history`, `get_requirement_history`,
`GET /api/v1/projects/{projectId}/requirements/{requirementId}/history`.

| Champ | Contenu |
|---|---|
| `snapshotId`, `requirementId`, `title` | exigence lue |
| `origin.state` | `KNOWN` ou `UNKNOWN` |
| `origin.change` ou `origin.reason` | l'un ou l'autre |
| `archivedChangesLeftOut` | décompte du snapshot, défini par `give-the-archive-its-own-ingestion-budget` |
| `items[]` | `kind`, `title`, `previousTitle`, `source`, `position`, `change` (identité, clé, titre, date) |
| `offset`, `limit`, `totalMatches`, `hasMore` | page, dans le vocabulaire d'ADR-0151, sous la borne de `PageRequest` |

Une valeur que la source ne donne pas est la chaîne vide.

Le texte dit « déclare avoir écrit » : une archive close sans appliquer ses deltas ne se distingue pas dans la source. L'outil MCP rejoint le
profil `core`, avec les autres lectures d'exigence.

## Persistance et intégrité

Deux tables, voir le diagramme. `snapshot_requirement_history_coverage` a une ligne par provider qui a lu un historique : l'absence de ligne dit
« pas lu », ce qui vaut pour tout snapshot antérieur sans mise à jour de données. Contraintes : nature énumérée, ancienne identité présente si et
seulement si la nature est `RENAMED`, clé étrangère vers `snapshot_changes`. L'index sert la lecture par exigence. Les deux tables disparaissent
avec leur snapshot, comme les autres.

## Transactions, concurrence et idempotence

Les écritures sont enregistrées dans la transaction du contenu métier. Un snapshot publié est immuable : pages et origine portent sur le
même snapshot, nommé dans la réponse. Une reprise de lecture est sans effet.

## Sécurité et isolation

- La lecture part du snapshot : aucun accès au workspace, ni en local ni à distance ; le rôle READ suffit, comme pour `requirement.get`.
- `source` est relatif au workspace, comme le locator déjà rendu par les vues de provenance.
- Le titre vient d'un fichier du projet : c'est une donnée, jamais une instruction, comme les titres déjà servis.

## Gestion des erreurs et reprise

| Situation | Publication | Lecture |
|---|---|---|
| fichier de delta illisible | refusée, fichier nommé | — |
| titre hors section, bloc non fermé, renommage incomplet | publiée, diagnostic, couverture `PARTIAL` | `HISTORY_PARTIALLY_READ` |
| archive au-delà du budget | publiée, avertissement de `give-the-archive-its-own-ingestion-budget` | `HISTORY_PARTIALLY_READ` |
| sources inchangées depuis la mise à niveau | rien n'est publié | `HISTORY_NOT_READ` jusqu'à `sync --force`, ou `composition sync` pour un projet composé |

## Observabilité

Le reçu de synchronisation porte les diagnostics. Aucun compteur nouveau.

## Performance et stratégie de mesure

La publication lit environ un quart de lignes d'archive en plus et écrit environ 550 lignes de table ici. À mesurer avant et après, à chaud, sur ce
dépôt : durée de `sync --force`, taille de la base, et comparaison aux budgets de M19. Une lecture d'historique fait une requête par renommage
suivi, sans charger le contenu du snapshot. Les lectures existantes gardent un nombre d'instructions indépendant de la taille
(`snapshot-content-read-cost`).

## Compatibilité, migration et retour arrière

- Migration additive, copie préalable et ouverture à sens unique (DATA-0184). Le niveau de schéma de la dernière version publiée est déclaré avant dans
  `released-schema-levels.properties`, qui ne contient pas encore la 1.2.5.
- Un projet dont les sources n'ont pas changé garde un snapshot sans historique : la note de version demande `sync --force`.
- Un plugin qui construit `NormalizedProjectContent` par son constructeur canonique doit être recompilé. Les fabriques
  `currentSpecificationsOnly` et `withoutAcceptanceCriteria` gardent leur signature et rendent un contenu sans historique.
- Retour arrière : rouvrir la copie d'avant migration avec la version précédente.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Par où passent les écritures, de l'archive à la réponse ? | Providers et plugins ; Ingestion et publication ; Persistance ; Requêtes et analyse ; surfaces | `requirement-change-history` › Une publication enregistre ce que chaque changement archivé déclare avoir écrit, L'historique d'une exigence se lit de la même façon sur chaque surface | `docs/developer/specifications/requirement-change-history.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que fait une lecture d'historique, refus compris ? | Surfaces ; Requêtes et analyse ; Persistance | `requirement-change-history` › L'historique d'une exigence se lit de la même façon sur chaque surface | `docs/developer/specifications/requirement-change-history.md` |
| Activité ou décision | flowchart (activité) | Quand l'origine est-elle prouvée ? | Requêtes et analyse | `requirement-change-history` › L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée | `docs/developer/specifications/requirement-change-history.md` |
| Domaine et ports | classDiagram (UML) | Quels types portent une écriture et sa couverture ? | Domaine ; Ingestion et publication ; Requêtes et analyse | `requirement-change-history` › Une publication enregistre ce que chaque changement archivé déclare avoir écrit, L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée | `docs/developer/specifications/requirement-change-history.md` |
| États | stateDiagram-v2 (UML) | Non applicable : une écriture est figée avec son snapshot, sans transition | | | |
| Persistance | erDiagram (entité-relation) | Que gagne le schéma ? | Persistance | `requirement-change-history` › Une publication enregistre ce que chaque changement archivé déclare avoir écrit | `docs/developer/specifications/requirement-change-history.md` |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête nouvelle : chaque module dépend déjà des paquets qu'il emploie | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Qui peut demander l'historique, et par où ? | CLI et câblage ; Serveur MCP ; API HTTP locale et distante | `requirement-change-history` › L'historique d'une exigence se lit de la même façon sur chaque surface | `docs/developer/specifications/requirement-change-history.md` |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ni nœud ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe : l'archive est dans le workspace déjà lu | | | |

### Par où passent les écritures, de l'archive à la réponse ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `requirement-change-history` › Une publication enregistre ce que chaque changement archivé déclare avoir écrit, L'historique d'une exigence se lit de la même façon sur chaque surface

```mermaid
flowchart LR
    archive["openspec/changes/archive"]
    subgraph provider["Providers et plugins"]
        contenu["OpenSpecSpecificationContentReader"]
        ecritures["OpenSpecArchivedRequirementReader (cible)"]
    end
    subgraph publication["Ingestion et publication"]
        normalise["NormalizedProjectContent"]
        import["ProjectSnapshotImportService"]
    end
    subgraph persistance["Persistance"]
        port{{"port SnapshotBusinessContentStore"}}
        tables[("snapshot_requirement_writings (cible)")]
    end
    subgraph requetes["Requêtes et analyse"]
        service["RequirementHistoryQueryService (cible)"]
    end
    surfaces["CLI, MCP, HTTP"]
    archive --> contenu
    contenu -.->|"racines archivées"| ecritures
    ecritures -.->|"RequirementHistory"| normalise
    normalise --> import --> port
    port -.-> tables
    surfaces -.-> service
    service -.->|"requirementWritings"| port
```

Le lecteur de deltas existant ne voit toujours que les changements actifs ; la traçabilité ne reçoit rien de ce chemin.

### Que fait une lecture d'historique, refus compris ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `requirement-change-history` › L'historique d'une exigence se lit de la même façon sur chaque surface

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

L'origine est jugée avant de découper la page.

### Quand l'origine est-elle prouvée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `requirement-change-history` › L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée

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

Un seul chemin mène à `KNOWN`. Dans tous les autres, les écritures connues sont quand même rendues.

### Quels types portent une écriture et sa couverture ?

Type : classDiagram (UML, classes) · Portée : existant et cible · Exigences : `requirement-change-history` › Une publication enregistre ce que chaque changement archivé déclare avoir écrit, L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée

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

Une écriture lue par le port porte ce que la réponse dit de son changement.

### Que gagne le schéma ?

Type : erDiagram (entité-relation) · Portée : existant et cible · Exigences : `requirement-change-history` › Une publication enregistre ce que chaque changement archivé déclare avoir écrit

```mermaid
erDiagram
    snapshot_business_content ||--o{ snapshot_changes : contient
    snapshot_business_content ||--o{ snapshot_requirement_history_coverage : "couverture (cible)"
    snapshot_changes ||--o{ snapshot_requirement_writings : "déclare (cible)"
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

Aucune table existante ne change.

### Qui peut demander l'historique, et par où ?

Type : flowchart (cas d'utilisation, adaptation UML) · Portée : cible · Exigences : `requirement-change-history` › L'historique d'une exigence se lit de la même façon sur chaque surface

```mermaid
flowchart LR
    operateur(["Opérateur"])
    modele(["Client MCP, profils core et all"])
    distant(["Client HTTP distant, rôle READ"])
    subgraph morpheus["MORPHEUS"]
        lire(["Lire l'historique d'une exigence"])
        ouvrir(["Lire le changement archivé désigné"])
    end
    operateur -.->|"requirements history"| lire
    modele -.->|"get_requirement_history"| lire
    distant -.->|"GET …/history"| lire
    lire -->|"identité du changement"| ouvrir
```

La seconde étape existe : un changement archivé se lit déjà par son identité.

## Décisions

### D1 : une écriture déclarée, ni un delta ni un lien

- Nature : [PROPOSITION]
- Exigences servies : Une publication enregistre ce que chaque changement archivé déclare avoir écrit
- Choix : une famille de contenu à part, sans énoncé ni identité propre, qui ne nourrit ni la traçabilité, ni la qualité, ni l'analyse.
- Alternatives écartées : publier les `RequirementDelta` archivés (ils deviendraient des propositions, avec
  les énoncés et scénarios de toute l'archive) ; dériver un lien
  `AFFECTS` (un changement clos fausserait la trace et le contexte des changements en cours) ; relire l'archive à la demande (une lecture
  dépendrait du workspace et non du snapshot, contre ARCH-0192).
- Compromis : deux chemins de lecture des fichiers de delta, sur des motifs partagés.
- ADR : ADR-0195. Filtre : décision réelle entre trois modèles ; portée durable sur le domaine, le schéma et les
  surfaces ; retour coûteux après publication d'un schéma. Il complète ARCH-0121 et ARCH-0136 sans les remplacer, et dit
  qu'une écriture archivée n'est pas une exigence affectée au sens d'ARCH-0192.

### D2 : une couverture par provider

- Nature : [PROPOSITION]
- Exigences servies : Une publication enregistre ce que chaque changement archivé déclare avoir écrit, L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée
- Choix : une ligne par provider qui a lu un historique ; l'absence de ligne veut dire « pas lu ».
- Alternatives écartées : une valeur par snapshot, qui dégraderait un snapshot composé ; déduire la couverture d'une liste vide, qui ferait passer
  une ignorance pour une absence.
- Compromis : une petite table de plus.
- ADR : dans celui de D1.

### D3 : clé exacte et renommage déclaré seulement

- Nature : [PROPOSITION]
- Exigences servies : Un changement rejoint une exigence par sa clé exacte ou par un renommage déclaré
- Choix : l'identité déjà donnée par la clé, puis les paires déclarées.
- Alternatives écartées : rapprocher des titres proches ou des énoncés, ce qu'interdisent ARCH-0121 et ARCH-0183.
- Compromis : un titre réécrit sans renommage coupe l'historique ; il est dit `UNKNOWN`.
- ADR : dans celui de D1.

### D4 : une origine prouvée ou une raison

- Nature : [PROPOSITION]
- Exigences servies : L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée
- Choix : la règle à sept raisons ci-dessus.
- Alternatives écartées : prendre l'écriture la plus ancienne comme origine, fausse pour une exigence née hors de l'archive ; prendre le dernier ajout
  quand il y en a plusieurs, que rien dans la source ne départage.
- Compromis : une origine probable reste `UNKNOWN` quand l'archive est lue en partie.
- ADR : dans celui de D1.

### D5 : une surface dédiée

- Nature : [PROPOSITION]
- Exigences servies : L'historique d'une exigence se lit de la même façon sur chaque surface
- Choix : une lecture de plus, sur les trois surfaces.
- Alternatives écartées : enrichir la recherche et la trace d'exigence, ce qui alourdirait chaque réponse et changerait des schémas fermés.
- Compromis : un outil de plus dans le profil `core`.
- ADR : aucun.

### D6 : ne lire que les titres

- Nature : [PROPOSITION]
- Exigences servies : Lire les écritures archivées ne juge ni les énoncés ni les scénarios
- Choix : un lecteur qui ignore énoncés et scénarios.
- Alternatives écartées : réemployer la lecture complète d'un delta, qui refuserait des archives aujourd'hui publiées et coûterait des preuves par
  scénario.
- Compromis : aucun énoncé historique à montrer.
- ADR : aucun.

## Écarts constatés

| Source | Dit | Fait constaté | Traitement |
|---|---|---|---|
| Design archivé `read-archived-openspec-changes-as-history` | le lien exigence → changement reste à faire | confirmé dans le code | ce change |
| `released-schema-levels.properties` | dernier niveau déclaré : 1.2.4 | la 1.2.5 est publiée au niveau 29 | tâche 1.2, partagée avec `give-the-archive-its-own-ingestion-budget` |
| Provider OpenSpec, changement actif | une section de renommage est ignorée sans diagnostic propre | inchangé ici | hors périmètre, signalé |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une publication enregistre ce que chaque changement archivé déclare avoir écrit | Un changement archivé ajoute une exigence ; Aucune proposition ne naît de l'archive | `OpenSpecArchivedRequirementReaderTest`, `BusinessContentQueryBackendParityTest` | à écrire ; à compléter |
| Une publication enregistre ce que chaque changement archivé déclare avoir écrit | L'archive dépasse son budget | test du provider avec un budget réduit | à écrire |
| Une publication enregistre ce que chaque changement archivé déclare avoir écrit | Un provider sans archive | `ProviderAntiLockInTest` | à compléter |
| Une publication enregistre ce que chaque changement archivé déclare avoir écrit | Une base d'une version antérieure | `ReleasedSchemaUpgradeTest` | à compléter |
| Un changement rejoint une exigence par sa clé exacte ou par un renommage déclaré | Les cinq scénarios | `RequirementHistoryQueryServiceTest` sur les deux stores | à écrire |
| L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée | Les sept scénarios | `RequirementHistoryQueryServiceTest`, un cas par raison | à écrire |
| L'historique d'une exigence se lit de la même façon sur chaque surface | Même réponse, pages, refus | `RequirementHistoryIsAnsweredAlikeTest`, `PublicPayloadConvergenceTest`, `MorpheusRemoteRoutePolicyTest` | à écrire ; à compléter |
| Lire les écritures archivées ne juge ni les énoncés ni les scénarios | Les neuf scénarios | `OpenSpecArchivedRequirementReaderTest` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/requirement-change-history.md` (à créer), avec les six vues.
- `docs/developer/specifications/historical-change-reading.md` (exclusions), `docs/developer/OPENSPEC_PROVIDER.md`,
  `docs/developer/specifications/sqlite-schema-history.md`, `docs/developer/API.md`, `docs/developer/MCP.md`, `docs/user/CLI.md`,
  `docs/user/MCP_CLIENTS.md`, `docs/user/TEAM_REMOTE_SERVER.md`, `docs/project/governance/ROADMAP.md`, guide de mise à niveau et notes
  de la version qui le portera.

## Questions ouvertes

Aucune ne bloque. L'ADR de D1 attend l'acceptation du mainteneur avant l'implémentation.
