# Lecture courante d'un workspace (`current-workspace-read`)

Spec de référence : [`openspec/specs/current-workspace-read/spec.md`](../../../openspec/specs/current-workspace-read/spec.md) · Changement
`2026-12-30-read-current-work-without-loading-the-archive` · Relevé du 2026-12-30.

## Objet et périmètre

Une lecture de workspace qui n'emploie pas l'archive la laisse de côté, sur demande explicite. L'analyse d'un changement est
la seule à le demander ; une publication lit tout.

- **Acteurs** : `ProviderReadRequest` et `ProjectContentIngestion` (`morpheus-application`) ; `WorkspaceChangeAnalysis`, que
  servent la commande `analyze-change`, la route HTTP `analysis` et l'outil MCP `analyze_change` ; les providers, dont `OpenSpecSpecificationContentReader`.
- **Inclus** : la demande et ses refus, ce que lit le provider OpenSpec, ce que rend l'analyse.
- **Exclus** : la lecture d'un snapshot publié ([`snapshot-content-read-cost`](snapshot-content-read-cost.md)) ; ce qu'une
  publication fait de l'archive ([`historical-change-reading`](historical-change-reading.md)) ; le calcul de l'analyse
  ([`CHANGE_ANALYSIS.md`](../CHANGE_ANALYSIS.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'analyse d'un changement ne lit pas l'archive du workspace | aucun fichier de l'archive énuméré ni ouvert ; même réponse qu'une lecture complète | `[EXIGENCE]` |
| R2 | Une lecture sans archive est une demande explicite | archive comprise par défaut ; un provider qui ignore la demande ne trompe pas l'analyse ; `ARCHIVES` contradictoire refusée | `[EXIGENCE]` |

## Comportement détaillé

### La demande (R2)

- `new ProviderReadRequest(racine, projet, catégories)` comprend l'archive. `withoutArchivedChanges()` rend la même demande sans
  elle, et `includesArchivedChanges()` dit laquelle des deux on tient. Une demande sans archive qui porte la catégorie `ARCHIVES`
  est refusée par une `IllegalArgumentException`, avant toute lecture.
- `ProjectContentIngestion.read` demande l'archive : c'est la lecture d'une publication. `readWithoutArchivedChanges` demande les
  mêmes catégories sans elle, sous les mêmes refus. Son résultat ne se publie pas : il ne compte pas les changements qui lui manquent.
- Un provider peut ignorer la demande et rendre des changements archivés, marqués comme tels. `ProposedChangeSet` les écarte : un
  changement archivé n'est pas analysable, et le résultat pour un changement en cours est le même.

### Ce que lit le provider OpenSpec (R1)

- Sans archive demandée, il ne liste pas `openspec/changes/archive/`, n'en ouvre aucun fichier et ne cherche l'identité d'aucun
  changement archivé. La sonde du provider constate seulement que le répertoire existe.
- Le rapport d'une catégorie du groupe `changes` ne compte alors que les changements actifs. S'il est `READ` ou `ABSENT`, son détail le dit :
  `the request excludes the archived changes, which were not read`. Un rapport `PARTIAL` ou `FAILED` garde le détail de son refus et ne
  signale pas l'exclusion.

### Ce que rend l'analyse (R1)

- Un défaut de l'archive, comme un document mal formé, ne refuse pas l'analyse d'un changement en cours ; il refuse la
  synchronisation, qui nomme le fichier.
- Un changement archivé est refusé comme un changement que le workspace ne propose pas : `change not found in the workspace: <id>`,
  code de sortie 3. Rien n'est publié.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Qui lit l'archive, et qui s'en passe ? | Requêtes et analyse ; Ingestion et publication ; Persistance ; Providers et plugins | R1, R2 | ci-dessous |
| Séquence nominale et refus | sequenceDiagram | Que lit l'analyse d'un changement, et que refuse-t-elle ? | surface, analyse, ingestion, provider, store | R1 | ci-dessous |

Non applicables : classes (les deux ports sont dans
[`snapshot-content-read-cost`](snapshot-content-read-cost.md#que-gagnent-les-lecteurs-des-deux-ports-)) ; états, persistance, paquets, cas
d'utilisation, déploiement et contexte (aucun cycle de vie, schéma, module, commande, processus ni système externe n'est en jeu).

### Qui lit l'archive, et qui s'en passe ?

Type : diagramme de composants (flowchart) · Existant vérifié dans les appelants de `ProjectContentIngestion` et du port · Exigences
R1, R2.

```mermaid
flowchart LR
    sync["ProjectSynchronization"] -->|"archive comprise"| ingestion["ProjectContentIngestion"]
    analysis["WorkspaceChangeAnalysis"] -.->|"sans archive"| ingestion
    ingestion --> provider["OpenSpecSpecificationContentReader"]
    current["Lectures courantes : qualité, DSL, orchestration"] -->|"findUnarchivedContent"| port{{"port SnapshotBusinessContentStore"}}
    analysis -->|"findUnarchivedContent"| port
    compact["CompactQueryViewService"] -.->|"findEvidence"| port
    named["Changement désigné ou filtre archived"] -->|"findSnapshotContent"| port
    port -.->|"filtre en SQL"| sqlite["store SQLite"]
```

Les flèches pointillées sont les lectures qui laissent l'archive de côté au lieu de la charger.

### Que lit l'analyse d'un changement, et que refuse-t-elle ?

Type : sequenceDiagram (UML) · Existant vérifié dans `WorkspaceChangeAnalysis` et `ProjectContentIngestion` · Exigence R1.

```mermaid
sequenceDiagram
    autonumber
    actor A as Utilisateur CLI, client HTTP ou MCP
    participant W as WorkspaceChangeAnalysis
    participant I as ProjectContentIngestion
    participant P as Provider OpenSpec
    participant B as SnapshotBusinessContentStore
    A->>W: analyse du changement
    W->>I: lecture sans archive
    I->>P: catégories publiées, archive exclue
    alt contenu courant illisible
        P-->>I: catégorie refusée
        I-->>A: refus nommé
    else changement absent ou archivé
        W-->>A: changement inconnu
    else
        P-->>W: contenu courant
        W->>B: contenu courant de l'ACTIVE
        W-->>A: analyse, rien publié
    end
```

## Mesures

Relevé du 2026-12-30 : Windows 10, JDK 21, machine partagée avec d'autres builds. Workspace : copie du répertoire `openspec/` de MORPHEUS à
`87d4a5019`, 23 changements actifs et 201 archivés, dans une base jetable. Commande, un processus neuf par passe, entrée et sortie du
processus comprises :

```text
java -jar morpheus-cli-1.2.6-all.jar --db <base> --json analyze-change --project <projet> --change <changement> --depth 2
```

Les deux JAR alternent ; 2 paires de chauffe, puis 11 passes, triées, en millisecondes.

| JAR | Médiane | Passes |
|---|---|---|
| avec l'archive, `87d4a5019` | 37401 | 26697 31812 32856 33352 36521 37401 38977 39505 45555 46271 51792 |
| sans l'archive, ce changement | 13765 | 9647 9866 10771 11574 12803 13765 13963 14157 14512 20630 22898 |

**Résultat retenu : l'analyse sans l'archive est environ 2,7 fois plus rapide, dans les mêmes conditions.** Les durées absolues ne valent que
pour ce poste chargé : le JAR `87d4a5019` seul, à un autre moment, a une médiane de 18 449. Ce n'est pas une borne. Les deux JAR rendent le
même document, octet pour octet, pour cette commande et pour `requirements find`, `trace-requirement`, `change-context` (en cours et
archivé) et `quality`.

L'audit du 2026-12-27 (AUD-PRF-35) donne 65 à 83 ms sans l'archive, contre environ 300 ms avec : il mesure la seule lecture du workspace, à
chaud, sous Linux, avec des identités en mémoire. En processus neuf, il relève 1,5 à 1,9 s avec l'archive et 1,1 à 1,2 s sans. Le relevé ci-dessus compte le
processus entier, sous Windows, sur une base SQLite.

Ce qui reste payé sans l'archive, déduit du code et non profilé : le démarrage du processus et l'ouverture de la base ; la lecture de tous
les changements en cours, et pas du seul changement demandé ; une requête par identité cherchée ; les contrôles de chemin de chaque fichier,
exigés par SEC-0157.

## Écarts et questions ouvertes

- `[ÉCART]` Le refus d'un changement archivé dit qu'il n'est pas trouvé dans le workspace, alors qu'il y est archivé.
  L'analyse ne lit pas l'archive, donc ne peut pas les distinguer. Dans le snapshot, l'évaluation des contraintes, l'état et les conditions
  bloquantes le disent
  ([`historical-change-reading`](historical-change-reading.md#une-lecture-du-travail-en-cours-qui-désigne-un-changement-archivé-r8)).
- `[EXISTANT VÉRIFIÉ]` L'hôte de plugin isolé ne fait que sonder un provider : aucune lecture n'y passe, donc aucune demande non plus.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Workspace avec archive | composants, séquence | `2026-12-30-read-current-work-without-loading-the-archive` | [`OpenSpecArchivedChangesTest`](../../../morpheus-provider-openspec/src/test/java/com/morpheus/provider/openspec/OpenSpecArchivedChangesTest.java)`#aRequestWithoutArchivedChangesNeitherEnumeratesNorReadsTheArchive`, `#aReportWithoutArchivedChangesSaysTheArchiveWasNotRead`, `#theProposalOfACurrentChangeIsTheSameWithAndWithoutTheArchive`, `#aLinkedArchiveRefusesThePublicationAndIsNotFollowedForTheAnalysisOfACurrentChange`, `#aLinkedArchivedChangeRefusesThePublicationAndIsNotFollowedForTheAnalysisOfACurrentChange` ; [`WorkspaceChangeAnalysisTest`](../../../morpheus-application/src/test/java/com/morpheus/application/analysis/WorkspaceChangeAnalysisTest.java)`#theAnalysisAsksForNoArchivedChangeAndItsResultIsTheOneOfAWholeRead` |
| R1 | Archive mal formée | séquence | idem | [`AnalysisLeavesTheArchiveUnreadTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/AnalysisLeavesTheArchiveUnreadTest.java)`#anUnreadableArchivedChangeRefusesASynchronizationAndNotTheAnalysisOfACurrentChange` (CLI et MCP) ; `WorkspaceChangeAnalysisTest#anUnreadableArchiveRefusesAPublicationAndNotTheAnalysisOfACurrentChange` |
| R1 | Changement archivé demandé | séquence | idem | `AnalysisLeavesTheArchiveUnreadTest#theAnalysisOfAnArchivedChangeIsRefusedAsUnknownAndPublishesNothing` |
| R2 | Publication | composants | idem | `OpenSpecArchivedChangesTest`, lectures par défaut ; `WorkspaceChangeAnalysisTest#theAnalysisAsksForNoArchivedChangeAndItsResultIsTheOneOfAWholeRead` (la publication demande l'archive) |
| R2 | Provider qui ignore la demande | — | idem | `WorkspaceChangeAnalysisTest#anArchivedChangeIsUnknownToTheAnalysisEvenFromAProviderThatReturnsIt` |
| R2 | Demande contradictoire | — | idem | [`ProviderReadRequestTest`](../../../morpheus-application/src/test/java/com/morpheus/application/read/ProviderReadRequestTest.java) |

## Sources

- Décisions : [ADR-0028](../../architecture/adr/BE-0028-unified-provider-read-contract.md) (contrat de lecture),
  [ADR-0157](../../architecture/adr/SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md) (contrôles de chemin, inchangés).
- Pages liées : [`OPENSPEC_PROVIDER.md`](../OPENSPEC_PROVIDER.md), [`PROVIDER_SDK.md`](../PROVIDER_SDK.md),
  [`mcp-quality-and-analysis.md`](mcp-quality-and-analysis.md).
