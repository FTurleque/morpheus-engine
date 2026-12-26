# Conception : servir le rapport qualité et l'analyse d'un changement aux clients MCP

**Profil :** complet — deux outils MCP ajoutés, deux frontières déplacées.

## Contexte

- [EXISTANT VÉRIFIÉ] `new QualityReportService(...)` figure dans `MorpheusQualityCli`, `MorpheusDiagnosticsApiService` et
  `PolicyRuntimeServices`, avec les cinq mêmes collaborateurs.
- [EXISTANT VÉRIFIÉ] `MorpheusChangeCli#analyzeChange` : `ProjectContentIngestion#read`, `ProposedChangeSet#from`,
  `ChangeAnalysisService#analyzeActive`, puis `CompactChangeAnalysisViewService#toJson`.
- [EXISTANT VÉRIFIÉ] `CompactQualityReportService` produit le JSON du rapport pour la CLI et la vue de l'API.
- Motivation : voir `proposal.md`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `mcp-quality-and-analysis` | Le serveur MCP rend le rapport qualité du snapshot en vigueur | D1, D3 |
| `mcp-quality-and-analysis` | Le serveur MCP analyse l'impact d'un changement sans rien publier | D2, D3 |
| `mcp-quality-and-analysis` | Le rapport qualité et l'analyse ont chacun un seul assembleur | D1, D2, D4 |

## Composants et frontières

- **Cible** : une fabrique du rapport dans `com.morpheus.application.quality` (à partir des ports, comme le fait déjà
  `PolicyRuntimeServices`) ; un cas d'usage d'analyse dans `com.morpheus.application.analysis`.
- **Cible** : une classe de capacité MCP par outil (ADR-0149), dans `com.morpheus.mcp` (D3).
- Frontières : `AdapterCompositionRootArchitectureTest` ; `project-ingestion-port` › No transport class SHALL construct a
  specification provider ; `change-analysis-traversal-cost`.

## Modèle de domaine et invariants

Sans objet.

## Traitements et interactions

Voir la séquence.

## États et transitions

Sans objet.

## Contrats d'interface

`get_quality_report` : `projectId`, `offset` et `limit` facultatifs (D6). `analyze_change` : `projectId`, `changeId`, `depth` facultatif aux bornes de
`MorpheusMcpToolCatalog` (`DEFAULT_DEPTH`, `MAX_DEPTH`). Réponses : les JSON compacts existants, `findings` en page pour le rapport. Manifeste : deux colonnes.

## Persistance et intégrité

Sans objet.

## Transactions, concurrence et idempotence

Lectures. [EXISTANT VÉRIFIÉ] `PersistentEntityIdentityResolver` enregistre une liaison (`EntityIdentityBinding`) pour toute
identité inconnue, et `MorpheusChangeCli#analyzeChange` l'emploie : l'analyse, déclarée `READ`, écrit dans la base. Le cas
d'usage emploie un résolveur en lecture seule (D5).

## Sécurité et isolation

`analyze_change` ne reçoit aucun chemin ; il lit le workspace enregistré, non fiable (SEC-0157), sous les bornes
d'ingestion existantes.

## Gestion des erreurs et reprise

Échecs d'outil (`mcp-tool-failure-contract`), session ouverte, rien de persisté.

## Observabilité

Les deux outils comptent sur l'`OperationalRecorder` du processus.

## Performance et stratégie de mesure

Budgets existants : `quality-report-traceability-cost`, `change-analysis-traversal-cost`. Aucun seuil nouveau.

## Compatibilité, migration et retour arrière

Ajout pur côté MCP ; aucune sortie CLI ou HTTP ne change.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui assemble le rapport et l'analyse, avant et après ? | surfaces, Requêtes et analyse | les trois | page durable ; `docs/developer/CHANGE_ANALYSIS.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que fait `analyze_change`, et que ne fait-il pas ? | Serveur MCP, application, workspace | Le serveur MCP analyse l'impact d'un changement sans rien publier | page durable |
| Activité ou décision | flowchart (activité) | Non applicable : aucune règle de décision nouvelle | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type ni port nouveau | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête de module nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : la vue de `mcp-project-bootstrap` porte déjà ce que l'assistant peut faire ; elle y gagne deux lectures | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Qui assemble le rapport et l'analyse, avant et après ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les trois exigences de `mcp-quality-and-analysis`

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        qcli["MorpheusQualityCli"]
        ccli["MorpheusChangeCli"]
        api["MorpheusDiagnosticsApiService"]
        qmcp["MorpheusQualityMcpTools (cible)"]
        amcp["MorpheusChangeAnalysisMcpTools (cible)"]
    end
    subgraph app["Application"]
        policy["PolicyRuntimeServices"]
        qfab["Fabrique du rapport (cible)"]
        ause["Cas d'usage d'analyse (cible)"]
        qsvc["QualityReportService"]
        asvc["ChangeAnalysisService"]
    end
    qcli --> qsvc
    api --> qsvc
    policy --> qsvc
    ccli --> asvc
    qcli -.->|"cible"| qfab
    api -.->|"cible"| qfab
    policy -.->|"cible"| qfab
    qmcp -.-> qfab
    ccli -.->|"cible"| ause
    amcp -.-> ause
    qfab -.-> qsvc
    ause -.-> asvc
```

### Que fait `analyze_change`, et que ne fait-il pas ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `mcp-quality-and-analysis` › Le serveur MCP analyse l'impact d'un changement sans rien publier

```mermaid
sequenceDiagram
    autonumber
    actor C as Client MCP
    participant T as Classe de capacité MCP
    participant U as Cas d'usage d'analyse
    participant R as ProjectContentIngestion
    participant A as ChangeAnalysisService
    C->>T: tools/call analyze_change
    alt argument hors bornes
        T-->>C: entrée invalide, aucune lecture
    else nominal
        T->>U: analyser(projet, changement, profondeur)
        U->>R: lire le workspace enregistré
        U->>A: analyzeActive(jeu proposé, profondeur)
        A-->>U: résultat
        U-->>T: résultat
        T-->>C: JSON compact
    else changement absent ou pas de snapshot ACTIVE
        U-->>T: refus nommé
        T-->>C: échec d'outil
    end
    Note over U,A: aucun appel de publication ni de clôture de plan
```

## Décisions

### D1 : une fabrique du rapport dans l'application
- **Nature** : [DÉCISION]
- **Exigences servies** : Le rapport qualité et l'analyse ont chacun un seul assembleur
- **Choix** : une méthode de fabrique à côté de `QualityReportService`, prenant les ports.
- **Alternatives écartées** : laisser trois copies et en ajouter une quatrième.
- **Compromis** : `PolicyRuntimeServices` est touché.
- **ADR** : non concerné.

### D2 : l'analyse devient un cas d'usage
- **Nature** : [DÉCISION]
- **Exigences servies** : Le serveur MCP analyse l'impact d'un changement sans rien publier
- **Choix** : classe de `com.morpheus.application.analysis`, construite avec le `PublishableProvider` du projet.
- **Alternatives écartées** : appeler la classe CLI depuis MCP (adaptateurs frères).
- **Compromis** : aucun.
- **ADR** : non concerné.

### D3 : une classe de capacité MCP par outil
- **Nature** : [DÉCISION]
- **Exigences servies** : les deux premières
- **Choix** : `MorpheusQualityMcpTools` et `MorpheusChangeAnalysisMcpTools`, parce que le manifeste range les deux lectures
  dans deux familles (`quality.report`, `change.analysis`), comme la CLI.
- **Alternatives écartées** : une classe « diagnostics » pour les deux ; les ajouter à `MorpheusChangeMcpTools` (qui n'a pas
  de provider).
- **Compromis** : deux classes d'un outil.
- **ADR** : ADR-0149 couvre.

### D4 : règle ArchUnit
- **Nature** : [DÉCISION]
- **Exigences servies** : Le rapport qualité et l'analyse ont chacun un seul assembleur
- **Choix** : aucun transport n'appelle les constructeurs de `QualityReportService` ni de `ChangeAnalysisService` ;
  intention : un assembleur par lecture (skill `enforcement-choice`).
- **Alternatives écartées** : assertion textuelle.
- **Compromis** : aucun.
- **ADR** : non concerné.

### D5 : l'analyse résout les identités sans en enregistrer
- **Nature** : [DÉCISION]
- **Exigences servies** : Le serveur MCP analyse l'impact d'un changement sans rien publier
- **Choix** : une réalisation d'`EntityIdentityResolver` qui lit les liaisons existantes et donne à une entité inconnue une
  identité propre à l'appel, jamais persistée. La CLI et MCP passent par elle.
- **Alternatives écartées** : déclarer `analyze_change` `WRITE` (une analyse n'a pas à écrire) ; annuler la transaction après
  coup (le port ne le dit pas à l'appelant).
- **Compromis** : l'identité d'une entité encore inconnue change d'un appel à l'autre ; la réponse la désigne par sa clé
  externe.
- **ADR** : ADR-0187, point 1, et ADR-0179, point 7.

### D6 : les constats du rapport sont paginés, l'analyse ne l'est pas
- **Nature** : [DÉCISION]
- **Exigences servies** : les deux premières
- **Choix** : `findings` est une page commune (`PagedEnvelope`), les autres membres sont entiers. `analyze_change` a une
  exemption motivée dans `GrowingCollectionToolsArePageableTest` : sa taille suit le changement, pas le projet.
- **Alternatives écartées** : rendre le rapport entier (153 416 octets sur ce dépôt pour 291 constats, soit la trame de
  1 Mio atteinte vers 2 000 constats) ; tronquer la liste sans la paginer.
- **Compromis** : la forme de `findings` diffère de celle de la CLI ; chaque page recalcule le rapport.
- **ADR** : ADR-0151 couvre.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| L'analyse de la CLI, déclarée `READ`, enregistre des liaisons d'identité | `contracts/public-surfaces.tsv`, ligne `change.analysis` | `PersistentEntityIdentityResolver`, `MorpheusChangeCli` | résolu par D5 |
| `change.analysis` n'a ni route HTTP ni outil MCP | `contracts/public-surfaces.tsv` | `quality.report`, servi en HTTP sous `project.diagnostics` | MCP ici ; HTTP en exclusion |
| Le manifeste dit `quality.report` « distinct from project.diagnostics » alors que les deux appellent le même service | `contracts/public-surfaces.tsv` | `MorpheusDiagnosticsApiService#diagnostics` | clarifié dans les notes des deux lignes |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Le serveur MCP rend le rapport qualité … | Projet synchronisé | `QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest`, `QualityAndChangeAnalysisMcpToolsTest` | vert |
| idem | Projet dont les constats dépassent une page ; Projet sans snapshot | `QualityAndChangeAnalysisMcpToolsTest` | vert |
| Le serveur MCP analyse l'impact … | Analyse d'un changement proposé | `QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest`, `QualityAndChangeAnalysisMcpToolsTest` | vert |
| idem | Changement qui propose une exigence nouvelle ; Synchronisation après une analyse | `AnalyzeChangeWritesNothingTest`, `QualityAndChangeAnalysisMcpToolsTest`, `WorkspaceChangeAnalysisTest` | vert |
| idem | Changement inconnu ; Profondeur hors bornes | `QualityAndChangeAnalysisMcpToolsTest` | vert |
| … un seul assembleur | Un transport construit le rapport | `QualityAndAnalysisHaveOneAssemblerArchitectureTest`, deux violations plantées | vert |
| idem | Sorties inchangées | `CliCommandTranscriptTest` | vert |

## Documentation durable et diagrammes à mettre à jour

Page durable `mcp-quality-and-analysis.md` ; `docs/developer/MCP.md` ; `docs/developer/CHANGE_ANALYSIS.md` ; manifeste.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Durée : aucune borne propre ; `DEFAULT_HANDLER_DEADLINE` borne tout handler (ADR-0106).
