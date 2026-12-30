# Lire la qualité et l'impact d'un changement par MCP (`mcp-quality-and-analysis`)

Spec de référence : [`openspec/specs/mcp-quality-and-analysis/spec.md`](../../../openspec/specs/mcp-quality-and-analysis/spec.md)
· Changement archivé `2026-12-26-serve-the-quality-report-and-change-analysis-to-mcp-clients`
· Relevé du 2026-12-26.

## Objet et périmètre

Ce qu'un client MCP lit de la qualité d'un snapshot publié et de l'impact d'un changement proposé, avec le contenu que la
CLI imprime.

- **Acteurs** : client MCP et le modèle qu'il sert ; une personne ou un script qui lance `quality` ou `analyze-change`.
- **Inclus** : les outils `get_quality_report` et `analyze_change` ; l'assembleur unique de chacune des deux lectures.
- **Exclus** : le calcul du rapport ([`quality-report-traceability-cost.md`](quality-report-traceability-cost.md)) et
  celui de l'analyse ([`../CHANGE_ANALYSIS.md`](../CHANGE_ANALYSIS.md)) ; l'analyse servie en HTTP
  ([`http-change-analysis`](http-change-analysis.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Le serveur MCP rend le rapport qualité du snapshot en vigueur | `get_quality_report` : métriques entières, constats par page, sans lire le workspace | `[EXIGENCE]` |
| R2 | Le serveur MCP analyse l'impact d'un changement sans rien publier | `analyze_change` : le document de `analyze-change --json`, sans chemin et sans écriture | `[EXIGENCE]` |
| R3 | Le rapport qualité et l'analyse ont chacun un seul assembleur | `QualityReportService.fromStores` et `WorkspaceChangeAnalysis`, dans l'application | `[EXIGENCE]` |

## Comportement détaillé

### `get_quality_report` (R1)

| Argument | Obligatoire | Sens |
|---|---|---|
| `projectId` | oui | le projet, tel que `list_projects` le rend |
| `offset`, `limit` | non | la page de constats : 50 par défaut, 100 au plus |

`[EXISTANT VÉRIFIÉ]` La réponse a les membres de `quality --json` : `query`, `snapshot`, `metrics` et `findings`. Les trois
premiers sont entiers dans chaque page ; `metrics` porte donc le compte de **tous** les constats, par code et par gravité.
`findings` est la seule différence : la CLI imprime le tableau entier, MCP rend une page à cinq champs
([ADR-0151](../../architecture/adr/BE-0151-pagination-des-collections-et-journaux.md)), dans le même ordre.
Les pages mises bout à bout redonnent le tableau de la CLI. La page borne la réponse, pas le calcul : chaque appel évalue
le rapport entier.

HTTP sert le même rapport, entier, sous le nom `project.diagnostics` du manifeste.

### `analyze_change` (R2)

| Argument | Obligatoire | Sens |
|---|---|---|
| `projectId` | oui | le projet, tel que `list_projects` le rend |
| `changeId` | oui | le changement, tel que `list_changes` le rend |
| `depth` | non | liens suivis depuis les exigences touchées : 2 par défaut, 20 au plus |

`[EXISTANT VÉRIFIÉ]` L'outil lit le workspace enregistré par le provider enregistré, dans son état du moment, et rend le JSON
de `CompactChangeAnalysisViewService`, celui de la CLI. L'archive du workspace n'est pas lue
([`current-workspace-read`](current-workspace-read.md)).

**L'analyse n'écrit rien.** Les identités passent par `ReadOnlyEntityIdentityResolver` : une entité que la base connaît
garde son identité ; une entité inconnue reçoit une identité propre à l'appel, stable pendant la lecture, jamais
enregistrée. Cette identité change donc d'un appel à l'autre : l'exigence se reconnaît à sa clé (`key`). La
synchronisation suivante attribue l'identité persistée, et les identités déjà connues sont les mêmes avec ou sans analyse
préalable.

### Refus (R1, R2)

Chacun est un résultat d'outil `isError: true`, sans effet persisté, et laisse la session ouverte.

| Outil | Cas | Ce que dit le texte |
|---|---|---|
| les deux | projet inconnu | `project not found:` et l'identifiant |
| les deux | projet jamais synchronisé | `project has no ACTIVE snapshot:` et l'identifiant ; le workspace n'est pas lu |
| les deux | argument hors bornes ou inconnu | l'argument ; la base n'est pas ouverte |
| `analyze_change` | changement absent du workspace, ou archivé | l'identifiant du changement |
| `analyze_change` | exigence écrite sous deux sections du changement | le changement, l'exigence et les sections qui l'écrivent |
| `analyze_change` | provider que le lanceur n'embarque pas | le provider enregistré et ceux qui sont disponibles |
| `analyze_change` | racine absente, ou qui n'est pas un répertoire local | le projet, sans son chemin |
| `analyze_change` | lecture refusée par le provider | la raison et ses diagnostics d'erreur, sans chemin du serveur |

Le partage est celui de `sync_project` ([`mcp-project-bootstrap.md`](mcp-project-bootstrap.md)) : aucun texte ne nomme un
chemin que l'appelant n'a pas fourni.

### Taille des réponses

Relevé du 2026-12-26, sur ce dépôt synchronisé dans une base jetable (474 exigences, 291 constats, 12 changements) : une
session `mcp --stdio` du jar compilé, trame JSON-RPC entière, en octets.

| Réponse | Octets | Part de la trame |
|---|---|---|
| `get_quality_report`, page par défaut (50 constats) | 29 739 | 3 % |
| `get_quality_report`, `limit=100` | 57 240 | 5 % |
| `analyze_change`, le plus gros des 12 changements | 63 330 | 6 % |

La trame est bornée à 1 Mio (`BoundedStdioServerTransportProvider.DEFAULT_MAX_FRAME_BYTES`). Le rapport entier pèse
153 416 octets par la CLI, environ 527 par constat : sans page, un projet d'environ 2 000 constats dépasserait la trame.
`analyze_change` n'est pas paginé : c'est le changement qui en fixe la taille, pas le projet. Aucune borne en nombre n'est
établie pour un changement ; `GrowingCollectionToolsArePageableTest` le consigne.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui assemble le rapport et l'analyse ? | surfaces, application | R1, R2, R3 | [ci-dessous](#qui-assemble-le-rapport-et-lanalyse-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que fait `analyze_change`, et que ne fait-il pas ? | Serveur MCP, application, workspace | R2 | [ci-dessous](#que-fait-analyze_change-et-que-ne-fait-il-pas-) |
| Cas d'utilisation | flowchart (cas d'utilisation, adaptation UML) | Que fait un assistant seul ? | Serveur MCP | R1, R2 | [arc42 §6.3](../../architecture/arc42/06-vue-execution.md#63-démarrage-mcp-natif) |

Non applicables : activité (aucune règle au-delà de l'`alt` de la séquence) ; classes, états et persistance (aucun port,
cycle de vie ni table) ; paquets, déploiement et contexte (aucune dépendance de module, processus ni système externe
nouveaux).

### Qui assemble le rapport et l'analyse ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2, R3.

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        qcli["MorpheusQualityCli"]
        api["MorpheusDiagnosticsApiService"]
        qmcp["MorpheusQualityMcpTools"]
        amcp["MorpheusChangeAnalysisMcpTools"]
        ccli["MorpheusChangeCli"]
    end
    subgraph app["Application"]
        policy["PolicyRuntimeServices"]
        qsvc["QualityReportService.fromStores"]
        ause["WorkspaceChangeAnalysis"]
        ids["ReadOnlyEntityIdentityResolver"]
        asvc["ChangeAnalysisService"]
    end
    qcli --> qsvc
    api --> qsvc
    qmcp --> qsvc
    policy --> qsvc
    ccli --> ause
    amcp --> ause
    ause --> ids
    ause --> asvc
```

Aucun transport ne construit `QualityReportService` ni `ChangeAnalysisService` : une règle ArchUnit le refuse.

### Que fait `analyze_change`, et que ne fait-il pas ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R2.

```mermaid
sequenceDiagram
    autonumber
    actor C as Client MCP
    participant T as MorpheusChangeAnalysisMcpTools
    participant U as WorkspaceChangeAnalysis
    participant R as ProjectContentIngestion
    participant A as ChangeAnalysisService
    C->>T: tools/call analyze_change
    alt argument hors bornes
        T-->>C: échec d'outil, base non ouverte
    else projet, provider ou répertoire introuvable
        T-->>C: échec d'outil qui le nomme
    else pas de snapshot ACTIVE
        T->>U: analyze
        U-->>T: aucune analyse, workspace non lu
        T-->>C: échec d'outil
    else lecture refusée ou changement absent
        T->>U: analyze
        U->>R: lire le workspace enregistré
        U-->>T: refus nommé
        T-->>C: échec d'outil
    else nominal
        T->>U: analyze
        U->>R: lire sans l'archive, identités en lecture seule
        U->>A: comparer au snapshot ACTIVE
        A-->>U: résultat
        U-->>T: résultat
        T-->>C: JSON compact
    end
    Note over U,A: aucune publication, aucune liaison d'identité enregistrée
```

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le manifeste garde deux capacités, `quality.report` et `project.diagnostics`, pour un seul rapport ;
  leurs notes le disent.
- `[EXISTANT VÉRIFIÉ]` Deux analyses du même état ne diffèrent que par les identités des entités que la base ne connaît pas,
  `evidenceId` compris : celles d'une entité déjà synchronisée sont relues.

## Traçabilité

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Projet synchronisé | composants | `2026-12-26-serve-the-quality-report-and-change-analysis-to-mcp-clients` | [`QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/cli/QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest.java)`#thePagesOfTheReportHoldTheReportTheCommandPrints` ; [`QualityAndChangeAnalysisMcpToolsTest`](../../../morpheus-mcp/src/test/java/com/morpheus/mcp/QualityAndChangeAnalysisMcpToolsTest.java)`#theReportIsReadFromTheSnapshotWithoutTheWorkspaceAndWritesNothing` |
| R1 | Projet dont les constats dépassent une page | composants | idem | `QualityAndChangeAnalysisMcpToolsTest#theReportCarriesItsMetricsWholeAndItsFindingsByPage` |
| R1 | Projet sans snapshot | séquence | idem | `QualityAndChangeAnalysisMcpToolsTest#aProjectWithoutASnapshotIsToldSoByBothTools`, `#anUnknownProjectIsNamedByBothTools` |
| R2 | Analyse d'un changement proposé | séquence | idem | `QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest#theAnalysisIsTheDocumentTheCommandPrints` |
| R2 | Changement qui propose une exigence nouvelle | séquence | idem | `QualityAndChangeAnalysisMcpToolsTest#aRequirementTheDatabaseDoesNotKnowIsAnalyzedUnderItsKeyAndNothingIsWritten` ; [`AnalyzeChangeWritesNothingTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/AnalyzeChangeWritesNothingTest.java) ; [`ReadOnlyEntityIdentityResolverTest`](../../../morpheus-application/src/test/java/com/morpheus/application/identity/ReadOnlyEntityIdentityResolverTest.java) |
| R2 | Synchronisation après une analyse | — | idem | `AnalyzeChangeWritesNothingTest#theSynchronizationThatFollowsAnAnalysisKeepsEveryIdentityAndBindsTheNewRequirement` |
| R2 | Changement inconnu | séquence | idem | `QualityAndChangeAnalysisMcpToolsTest#aChangeTheWorkspaceDoesNotHoldIsNamed` ; [`WorkspaceChangeAnalysisTest`](../../../morpheus-application/src/test/java/com/morpheus/application/analysis/WorkspaceChangeAnalysisTest.java)`#aChangeTheWorkspaceDoesNotHoldIsRefusedByName` |
| R2 | Profondeur hors bornes | séquence | idem | `QualityAndChangeAnalysisMcpToolsTest#aDepthOrAPageOutOfBoundsIsRefusedBeforeTheDatabaseIsOpened` |
| R3 | Un transport construit le rapport | composants | idem | [`QualityAndAnalysisHaveOneAssemblerArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/QualityAndAnalysisHaveOneAssemblerArchitectureTest.java) (deux violations plantées vues rouges, puis retirées) |
| R3 | Sorties inchangées | — | idem | [`CliCommandTranscriptTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandTranscriptTest.java) |

## Sources

- Décisions : [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md),
  [ARCH-0179](../../architecture/adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md), BE-0151 (page commune),
  SEC-0187 (lecture sans écriture).
- Pages développeur : [`../MCP.md`](../MCP.md), [`../CHANGE_ANALYSIS.md`](../CHANGE_ANALYSIS.md).
