# Conception : lire les changements OpenSpec archivés comme historique

**Profil :** complet — un comportement exécutable, un format persisté et trois surfaces changent.

## Contexte

- [EXISTANT VÉRIFIÉ] `OpenSpecWorkspaceListing#changeRoots` filtre `archive` ; son Javadoc dit « archive is history, not a
  change ».
- [EXISTANT VÉRIFIÉ] `OpenSpecSpecificationProvider` déclare déjà les capacités `READ_HISTORY` et `READ_ARCHIVES` quand le
  répertoire d'archive existe, alors que le lecteur rapporte la catégorie non supportée.
- [EXISTANT VÉRIFIÉ] Les exigences portent leur état temporel dans le store (`requirement_versions.temporal_state`) ;
  `snapshot_changes` n'a pas de colonne équivalente.
- [EXISTANT VÉRIFIÉ] Sur ce dépôt, 150 des 169 répertoires d'archive portent proposition, conception, specs et tâches.

### Relevé de cadrage

- [EXISTANT VÉRIFIÉ] Aucune exigence de `openspec-provider-reading` ni de `provider-ingestion-budget` ne dit que l'archive
  n'est pas lue : aucun MODIFIED n'est nécessaire à ce titre.
- [CONTRADICTION] `provider-ingestion-budget` › « The default evidence budget is qualified on measured corpora » veut que ce
  dépôt soit lu avec la marge déclarée, la moitié de la borne d'évidence. Archive comprise, il occupe 54 % d'une borne de
  4 Mio : résolu par D8.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `historical-change-reading` | Un changement archivé est publié comme historique | D1, D2, §Persistance |
| `historical-change-reading` | Une lecture de changements ne rend l'historique que sur demande | D3, §Contrats |
| `historical-change-reading` | Un changement historique ne compte pas comme travail en cours | D4 |
| `provider-ingestion-budget` | The default evidence budget is qualified on measured corpora | D8 |

## Composants et frontières

- `morpheus-provider-openspec` : `OpenSpecWorkspaceListing` gagne la liste des racines archivées ;
  `OpenSpecChangeMetadataReader` les lit comme les actives ; `OpenSpecRequirementDeltaReader` ne les lit pas.
- `morpheus-domain` : `ChangeProposal` porte son rangement dans la source ; `morpheus-application` : le filtre des lectures.
- Stores : parité `store-memory` et `store-sqlite`.
- Surfaces : `MorpheusChangeCli`, `MorpheusChangeMcpTools`, routes des changements de `morpheus-api`.
- Frontières : neutralité provider (un consommateur de port ne sait pas que l'historique vient d'un répertoire) ;
  `provider-ingestion-budget`.

## Modèle de domaine et invariants

`ChangeSourceFiling` dit si la source range le changement parmi les archivés et, si elle la donne, à quelle date. Invariants
au constructeur : une date n'existe que pour un changement archivé. `NormalizedProjectContent` refuse un delta d'exigence
dont le changement est archivé. Ni `TemporalState` ni `ChangeLifecycleState` n'en est déduit.

## Traitements et interactions

Voir la séquence.

## États et transitions

Un changement est lu archivé ou non à chaque publication ; il n'y a pas de transition persistée entre les deux : le
snapshot suivant le relit.

## Contrats d'interface

Filtre booléen « archivés » sur `changes list` (CLI, `--archived`), `list_changes` (MCP, `archived`) et la route de liste des
changements (HTTP, `archived`) ; rangement et date d'archivage dans la forme publique d'un changement, par `PublicPayloads`. Manifeste et OpenAPI
bougent ensemble (skill `public-capability`).

## Persistance et intégrité

[DÉCISION] Une migration nouvelle ajoute à `snapshot_changes` le rangement dans la source et la date d'archivage. Aucune
migration publiée n'est modifiée (DATA-0184). Les snapshots existants se lisent comme entièrement non archivés. Le niveau 28
publié par 1.2.4 est d'abord déclaré dans l'historique des schémas publiés.

## Transactions, concurrence et idempotence

Inchangé : publication complète et atomique (DATA-0143, DATA-0193).

## Sécurité et isolation

L'archive est un contenu de workspace, non fiable (SEC-0157) : mêmes bornes de traversée et mêmes refus
que pour les changements actifs.

## Gestion des erreurs et reprise

Un changement archivé illisible suit la règle des changements actifs (`project-ingestion-port` › An incomplete read SHALL
NOT be published) : la publication est refusée et nomme le fichier.

## Observabilité

Le reçu de synchronisation compte les sources de l'archive dans `sources`.

## Performance et stratégie de mesure

L'archive multiplie les fichiers lus. Stratégie : mesurer la synchronisation de ce dépôt avant et après (13 s et
973 sources le 25/12/2026), et confronter le nombre de fichiers au budget d'ingestion. Aucun seuil n'est proposé.

Mesure du 2026-12-26 avant le changement, sous Windows, jar construit sur `ad52f10d2`, base jetable : 1 052 sources,
493 exigences, 1 977 liens, 7 changements listés ; première synchronisation 20,8 s à froid, puis 7,4 s et 6,7 s avec
`--force` ; `quality` 1,2 s ; base de 16 568 320 octets. La mesure après le changement est dans la page durable.

## Compatibilité, migration et retour arrière

Les lectures par défaut rendent ce qu'elles rendaient. Retour arrière après migration : la colonne reste, inutilisée.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quelles parties voient passer l'historique ? | Providers et plugins, Ingestion et publication, Persistance, surfaces | les trois | page durable ; arc42 §5.4 |
| Séquence nominale et refus | sequenceDiagram (UML) | Comment une liste demande-t-elle l'historique ? | surfaces, Requêtes et analyse, Persistance | Une lecture de changements ne rend l'historique que sur demande | page durable |
| Activité ou décision | flowchart (activité) | Comment un répertoire de changement est-il classé à la lecture ? | Providers et plugins | Un changement archivé est publié comme historique | `docs/developer/OPENSPEC_PROVIDER.md` |
| Domaine et ports | classDiagram (UML) | Quel type porte le rangement, et avec quel invariant ? | Domaine | Un changement archivé est publié comme historique | page durable |
| États | stateDiagram-v2 (UML) | Non applicable : deux états sans transition persistée | | | |
| Persistance | erDiagram (entité-relation) | Que porte de plus la ligne d'un changement ? | Persistance | Un changement archivé est publié comme historique | page durable |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande ni outil nouveau, un filtre | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Quelles parties voient passer l'historique ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les trois exigences de `historical-change-reading`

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
    subgraph app["Ingestion et publication"]
        ingestion["ProjectContentIngestion"]
    end
    subgraph store["Persistance"]
        changes[("snapshot_changes")]
    end
    actifs --> listing
    archive -.->|"cible"| listing
    listing --> meta
    listing --> delta
    meta --> ingestion
    delta --> ingestion
    ingestion --> changes
```

Le lecteur de deltas ne reçoit que les racines actives : c'est ce qui tient l'exclusion des deltas archivés.

### Comment une liste demande-t-elle l'historique ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `historical-change-reading` › Une lecture de changements ne rend l'historique que sur demande

```mermaid
sequenceDiagram
    autonumber
    actor A as CLI, MCP ou HTTP
    participant S as Surface des changements
    participant Q as BusinessContentQueryService
    participant St as Store de contenu
    A->>S: liste des changements, filtre facultatif
    alt filtre invalide
        S-->>A: entrée invalide, aucune lecture
    else sans filtre
        S->>Q: page des changements non archivés
        Q->>St: lire
        St-->>A: changements actifs seulement
    else filtre archived
        S->>Q: page des changements archivés
        Q->>St: lire
        St-->>A: changements archivés, rangement et date
    end
```

### Comment un répertoire de changement est-il classé à la lecture ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `historical-change-reading` › Un changement archivé est publié comme historique

```mermaid
flowchart TD
    d(["Répertoire sous openspec/changes"]) --> a{"Sous archive ?"}
    a -->|"non"| actif["Changement actif : métadonnées et deltas lus"]
    a -->|"oui"| date{"Préfixe de date lisible ?"}
    date -->|"oui"| hist["Changement archivé daté : métadonnées seules"]
    date -->|"non"| q["Changement archivé sans date : métadonnées seules"]
```

### Quel type porte le rangement, et avec quel invariant ?

Type : classDiagram (UML, classes) · Portée : cible · Exigences : `historical-change-reading` › Un changement archivé est publié comme historique

```mermaid
classDiagram
    class ChangeProposal {
        <<record>>
        +ChangeId id
        +ChangeSourceFiling filing
    }
    class ChangeSourceFiling {
        <<record>>
        +boolean archived
        +Optional~LocalDate~ archivedOn
    }
    class RequirementDelta {
        <<record>>
        +ChangeId changeId
    }
    ChangeProposal --> "1" ChangeSourceFiling
    RequirementDelta ..> ChangeProposal : jamais archivé
```

`archivedOn` n'est présent que si `archived` est vrai.

### Que porte de plus la ligne d'un changement ?

Type : erDiagram (entité-relation) · Portée : cible · Exigences : `historical-change-reading` › Un changement archivé est publié comme historique

```mermaid
erDiagram
    snapshot_changes {
        text snapshot_id PK
        text change_id PK
        integer archived_in_source "défaut 0"
        text archived_on "facultatif"
    }
```

Les deux colonnes sont ajoutées ; une ligne antérieure à la migration vaut « non archivé ».

## Décisions

### D1 : l'archive se lit par les lecteurs existants
- **Nature** : [DÉCISION]
- **Exigences servies** : Un changement archivé est publié comme historique
- **Choix** : mêmes lecteurs de métadonnées, racines différentes.
- **Alternatives écartées** : un lecteur d'archive distinct (deux lecteurs du même format ont déjà divergé, constat AUD-QUA-29).
- **Compromis** : une archive écrite sous un ancien schéma est lue par les règles actuelles.
- **ADR** : non concerné.

### D2 : les deltas archivés ne sont pas publiés
- **Nature** : [DÉCISION]
- **Exigences servies** : Un changement archivé est publié comme historique
- **Choix** : le lecteur de deltas ne reçoit pas les racines archivées.
- **Alternatives écartées** : les publier comme deltas archivés (volume, et rapprochement avec les exigences courantes non défini).
- **Compromis** : le lien exigence → changement d'origine reste à faire.
- **ADR** : non concerné.

### D3 : l'historique est un filtre, pas une liste à part
- **Nature** : [DÉCISION]
- **Exigences servies** : Une lecture de changements ne rend l'historique que sur demande
- **Choix** : un paramètre sur les lectures existantes.
- **Alternatives écartées** : commande et outil dédiés (une ligne de manifeste et un outil MCP de plus).
- **Compromis** : un paramètre de plus sur trois surfaces.
- **ADR** : non concerné.

### D4 : le rangement dans la source est un fait du changement, persisté
- **Nature** : [DÉCISION]
- **Exigences servies** : les trois
- **Choix** : `ChangeSourceFiling` sur `ChangeProposal`, deux colonnes par une migration nouvelle. Le provider déclare ce que
  son format range ; le cœur ne lit aucun chemin.
- **Alternatives écartées** : un `TemporalState.HISTORICAL` sur le changement ou son occurrence (ADR-0121 et ADR-0136
  interdisent de déduire l'état temporel d'un dossier `archive`, ADR-0141 d'en inventer un) ; déduire l'archivage du chemin
  source à chaque lecture (un consommateur de port dépendrait du format OpenSpec).
- **Compromis** : migration, version produit, guide UPGRADE.
- **ADR** : ADR-0121, ADR-0136, ADR-0141 et ADR-0184 respectés.

### D5 : l'exclusion par défaut se tient en un seul endroit
- **Nature** : [DÉCISION]
- **Exigences servies** : Une lecture de changements ne rend l'historique que sur demande ; Un changement historique ne compte pas comme travail en cours
- **Choix** : l'application fournit la vue « non archivée » du contenu d'un snapshot (changements, contraintes, décisions,
  tâches et critères de changements non archivés) ; toute lecture, toute mesure et toute transition part d'elle, sauf la
  lecture filtrée. Chaque appelant de `findSnapshotContent` est relevé et classé.
- **Alternatives écartées** : un filtre par service (un service oublié ferait remonter 169 changements archivés).
- **Relevé des appelants de `findSnapshotContent`** au 2026-12-26 ; `ArchivedChangesReaderArchitectureTest` le tient :

  | Classe | Appelants | Ce qu'ils lisent |
  |---|---|---|
  | Vue non archivée | `ChangeAnalysisService`, `ChangeOrchestrationStateService`, `SnapshotTransitionEvaluations`, `AcceptanceQualityService`, `ChangeCompletenessService`, `DecisionReferenceQualityService`, `TaskQualityService`, `ConstraintEvaluationQueryService`, `SpecificationContextQueryService`, `QueryExecutionService`, `MorpheusSpecificationQueryApiService`, `MorpheusSpecificationMcpTools`, et `BusinessContentQueryService` pour ses listes par défaut | `findUnarchivedContent` |
  | Lecture filtrée ou désignée | `BusinessContentQueryService` (filtre `archived`, contenu d'un changement nommé), `ChangeContextQueryService`, `CompactQueryViewService` (preuves de la réponse) | `findSnapshotContent` |
  | Publication | `ProjectSnapshotImportService` écrit le contenu entier par `putSnapshotContent` | aucune lecture |
  | Lecture indirecte | politiques (évaluation des contraintes, requêtes, qualité), portfolio (requêtes), mutation du cycle de vie (évaluation des transitions), `WorkspaceChangeAnalysis` et `ReadOnlyEntityIdentityResolver` (par `ChangeAnalysisService` et `ProposedChangeSet`), recherche d'exigences (ne lit aucun changement) | la vue de leur service |

- **Hors du port** : `ProposedChangeSet` traite un changement archivé de l'espace de travail comme inconnu, et la dérivation
  de traçabilité ne crée aucun lien depuis ce qu'il possède.
- **Lecture désignée** : `changes get`, `change-context` et les listes d'un changement nommé répondent aussi pour un changement
  archivé, sinon la liste filtrée rendrait des identifiants qu'aucune lecture n'ouvre.
- **Compromis** : une lecture de plus à expliquer dans la page durable.
- **ADR** : non concerné.

### D6 : un changement archivé a l'identité de son répertoire d'archive
- **Nature** : [DÉCISION]
- **Exigences servies** : Un changement archivé est publié comme historique
- **Choix** : l'identité est tirée de `archive/<répertoire>`, la clé affichée reste le nom du répertoire.
- **Alternatives écartées** : tirer l'identité du nom sans date (deux archives du même nom, ou un actif et un archivé de même
  nom, se confondraient).
- **Compromis** : un changement qu'on archive reçoit une identité nouvelle.
- **ADR** : non concerné.

### D7 : les catégories qu'une publication exige ne changent pas
- **Nature** : [DÉCISION]
- **Exigences servies** : Un changement archivé est publié comme historique
- **Choix** : l'archive est lue avec les catégories de changements ; `ProjectContentIngestion` ne demande pas `ARCHIVES`.
- **Alternatives écartées** : la demander à tous (les providers qui n'ont pas d'archive la rapporteraient non supportée).
- **Compromis** : une archive illisible se voit dans l'état des catégories de changements, qui refuse la publication.
- **ADR** : non concerné.

### D8 : la borne d'évidence passe de 4 à 12 Mio
- **Nature** : [DÉCISION] Tranché par le mainteneur le 2026-12-26 : 12 Mio.
- **Exigences servies** : The default evidence budget is qualified on measured corpora (MODIFIED)
- **Choix** : `ProviderIngestionBudget.DEFAULT` porte 12 Mio d'évidence ; la marge déclarée reste la moitié. Relevé du
  2026-12-26, archives comprises :

  | Espace de travail | Archivés | Évidence (octets) | Part de 4 Mio | Part de 12 Mio |
  |---|---|---|---|---|
  | ce dépôt | 183 | 2 277 806 | 54 % | 18 % |
  | `nexus-context-engine` | 52 | 1 376 688 | 33 % | 11 % |
  | `minos-code-intelligence` | 258 | 5 201 825 | 124 % | 41 % |

- **Alternatives écartées** : garder 4 Mio (l'exigence n'est plus tenue pour ce dépôt, et un projet à grande archive est
  refusé) ; ne pas compter l'archive (une lecture de provider ne serait plus bornée par ce qu'elle cite).
- **Compromis** : une lecture peut citer trois fois plus de texte avant d'être refusée.
- **Reste ouvert** : [QUESTION] la borne de 100 000 lignes n'est pas changée ; `minos-code-intelligence` en occupe 72 % et ce
  dépôt 60 %. Elle devient la première qu'un projet qui grandit atteindra.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le provider déclare `READ_ARCHIVES` et le lecteur rapporte `ARCHIVES` non supportée | `OpenSpecSpecificationProvider` | `OpenSpecSpecificationContentReader#report` | résolu par ce changement |
| Le message de report cite le jalon M3, livré depuis longtemps | `OpenSpecSpecificationContentReader#report` | `docs/project/governance/ROADMAP.md` | message retiré avec le support |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un changement archivé est publié comme historique | les quatre | `OpenSpecArchivedChangesTest`, `NormalizedProjectContentTest`, `MorpheusApiProjectSyncIntegrationTest`, `BusinessContentQueryBackendParityTest`, `ProviderAntiLockInTest` | écrit |
| Une lecture … que sur demande | les quatre | `ArchivedChangesStayOutOfCurrentWorkTest`, `ArchivedChangesReaderArchitectureTest`, transcriptions de la CLI et de MCP, `MorpheusChangesHttpRoutesContractTest`, `PublicPayloadConvergenceTest` | écrit |
| The default evidence budget is qualified … | les trois | `OpenSpecEvidenceBudgetQualificationTest`, `RepositorySpecificationCorpusFitsTheDefaultBudgetTest` | écrit |
| Un changement historique ne compte pas … | les deux | `ArchivedChangesStayOutOfCurrentWorkTest`, `ControlledChangeLifecycleMutationServiceTest` | écrit |

## Documentation durable et diagrammes à mettre à jour

Page durable `historical-change-reading.md` ; `docs/developer/OPENSPEC_PROVIDER.md` ; arc42 §5.4 ; `docs/user/CLI.md` ;
guide UPGRADE de la version qui porte la migration.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Modèle : le rangement dans la source est un fait structurel de `ChangeProposal`, sans état temporel (D4).
- Budget : celui par défaut, les deltas archivés n'étant pas lus. Révisé le 2026-12-26 après mesure : la borne d'évidence
  par défaut passe à 12 Mio (D8).
- Date : un répertoire sans préfixe de date est lu, sa date est absente.
- Archive mal formée : même règle qu'un changement actif, la publication est refusée et nomme le fichier.
- Version : la migration part avec 1.2.5.
