# Conception : donner à l'archive OpenSpec son propre budget de lecture

**Profil :** complet — le comportement d'une lecture, un format persisté et trois surfaces changent.

## Contexte

- [EXISTANT VÉRIFIÉ] `OpenSpecSpecificationContentReader#readAvailableGroups` lit les changements actifs, l'archive et les
  deltas sur la session reçue ; une `ProviderIngestionLimitException` levée n'importe où met toutes les catégories en `FAILED`.
- [EXISTANT VÉRIFIÉ] `OpenSpecWorkspaceListing#changeDirectories` prend les premiers répertoires dans l'ordre du système de
  fichiers, puis refuse si la borne de fichiers est dépassée, et ne trie qu'ensuite.
- [EXISTANT VÉRIFIÉ] `ProjectContentIngestion` ne demande pas `ARCHIVES` : un statut `PARTIAL` de cette catégorie est
  invisible d'une publication. Elle publie un `PARTIAL` sans `INVALID_SOURCE` et refuse un `PARTIAL` qui le porte.
- [EXISTANT VÉRIFIÉ] `ProjectSnapshotImportService#publishFull` n'est arrêté que par un diagnostic `ERROR` : un avertissement
  laisse activer le snapshot.
- [EXISTANT VÉRIFIÉ] Les diagnostics ne sont pas enregistrés avec le snapshot, et le reçu d'une synchronisation sans
  changement en porte une liste vide (`ProjectSynchronization#describeActive`). Un avertissement seul serait donc perdu dès le
  second `sync` : l'historique tronqué passerait pour complet.
- [EXISTANT VÉRIFIÉ] `ProviderIngestionBudget.DEFAULT` déclare les sept bornes ; `OpenSpecIngestionBudgets` l'emploie toujours.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `provider-ingestion-budget` | The default evidence budget is qualified on measured corpora | §Performance, D1 |
| `provider-ingestion-budget` | The archive is read under a budget of its own | §Traitements, D1, D2 |
| `provider-ingestion-budget` | A budget session past half of a bound SHALL be announced before it is exhausted | §Observabilité, D4 |
| `historical-change-reading` | Un changement archivé est publié comme historique | §Traitements, D2 |
| `historical-change-reading` | Un historique laissé de côté est annoncé partout où il se lit | §Contrats, §Persistance, D3 |
| `historical-change-reading` | Un changement archivé garde son identité hors de la fenêtre lue | §États et transitions |

## Composants et frontières

- `morpheus-provider-openspec` : `OpenSpecIngestionBudgets` ouvre une session pour l'archive ; `OpenSpecWorkspaceListing` choisit
  les répertoires archivés ; une classe `OpenSpecArchiveReader` (à créer, visibilité de paquet) lit la fenêtre, changement par
  changement, par `OpenSpecChangeMetadataReader`. La sonde et `config.yaml` restent comptés sur la session du courant.
- `morpheus-application` : `ProviderIngestionBudget.Session` dit quelles bornes sont à moitié consommées ;
  `NormalizedProjectContent`, `SnapshotBusinessContent` et `ProjectSynchronizationReceipt` portent le décompte.
- Stores : le port `SnapshotBusinessContentStore` gagne la lecture du seul décompte d'un snapshot.
- Mécanismes cherchés avant d'en écrire un : `ProviderIngestionBudget` ouvre déjà autant de sessions que voulu ;
  `ChangeSourceFiling` porte déjà la date d'archivage ; `BoundedDiagnostics` borne et filtre déjà les diagnostics. Le JDK fournit
  `PriorityQueue` pour garder les plus récents sans tout trier. Aucun mécanisme nouveau n'est nécessaire.
- Frontières inchangées : aucun module ni sens de dépendance nouveau (`LayerDependencyTest`).

## Modèle de domaine et invariants

- `archivedChangesLeftOut` : entier positif ou nul, nombre de répertoires archivés présents et non publiés. Il ne dit pas
  pourquoi ; le diagnostic le dit.
- Un changement archivé est publié en entier ou pas du tout : changement, décisions, tâches, contraintes et preuves.
- Un décompte non nul suppose un provider qui lit une archive ; les autres rendent zéro.
- Une composition de providers additionne les décomptes.

## Traitements et interactions

1. Le contenu courant (spécifications, changements actifs, deltas) est lu sur la première session. Un dépassement y garde
   exactement son refus actuel.
2. Les noms des répertoires archivés sont parcourus. Le parcours compte tout et ne garde que les plus récents, au plus autant
   que la borne de fichiers. Il est borné par le nombre maximal de répertoires de `SourceScanPolicy`, que le scan de la
   synchronisation a déjà fait respecter ; au-delà, la lecture est refusée.
3. Ordre : date du nom décroissante, nom croissant à date égale, puis les répertoires sans date par nom croissant. L'ordre
   publié du contenu ne change pas (`SnapshotBusinessContent` trie par identité).
4. Chaque changement est lu dans un tampon à lui. S'il tient, le tampon rejoint le contenu ; blocs et entités sont comptés par
   changement, et non plus en une fois à la fin.
5. Borne **cumulative** atteinte : le tampon est jeté, la lecture de l'archive s'arrête, ce changement et tous les suivants
   sont comptés. Borne dépassée **à lui seul** (un document trop grand ou plus long que la borne de lignes, plus de blocs ou
   d'entités que l'archive n'en admet) : seul ce changement est laissé de côté, la lecture continue. Un changement dont
   plusieurs documents dépassent ensemble une borne arrête la lecture : au document où elle s'arrête, rien ne le distingue
   d'une archive pleine.
6. Un document mal formé d'un changement lu garde son traitement : `INVALID_SOURCE`, publication refusée. Celui d'un
   changement laissé de côté n'est pas vu.

## États et transitions

Aucun état ni transition nouveau. Un changement archivé qui sort de la fenêtre n'est pas dans le nouveau snapshot, comme s'il
avait quitté le workspace. Ce qui reste :

- sa liaison dans `entity_identity_bindings`, que rien ne purge ([EXISTANT VÉRIFIÉ], clé `archive/<répertoire>`) : il revient
  sous la même identité ;
- les snapshots antérieurs, que la rétention garde en entier (ADR-0176) ;
- les références externes et de portefeuille vers lui : elles se comportent comme pour un changement retiré du workspace.

Une lecture partielle d'un changement ensuite jeté peut laisser des liaisons d'identité sans contenu. Elles sont inoffensives
(reprises telles quelles si le changement est lu plus tard); elles restent après `resolve-new-identities-in-one-transaction`.

## Contrats d'interface

| Surface | Ajout |
|---|---|
| CLI `sync` | ligne `archivedChangesLeftOut=<n>` ; même clé en JSON |
| MCP `sync_project`, HTTP `POST /api/v1/projects/{projectId}/sync` | clé `archivedChangesLeftOut`, par `ProjectSynchronizationPublicView` |
| CLI `composition sync` ; état de composition, trois surfaces | clé `archivedChangesLeftOut` de `CompositionStateView`, lue du contenu du snapshot |
| CLI `changes list --archived` | décompte dans la ligne d'en-tête et clé JSON de la page |
| MCP `list_changes`, HTTP `GET /api/v1/projects/{projectId}/changes`, filtre `archived` | clé `archivedChangesLeftOut` à côté de `snapshotId`, par la forme `following` de `PagedEnvelope` ; le vocabulaire de page ne change pas |
| Changement introuvable, trois surfaces | phrase ajoutée au message quand le décompte n'est pas nul ; code de sortie 3, statut 404 et erreur MCP inchangés |
| `DiagnosticCode` | `INGESTION_BUDGET_HALF_USED` ; l'archive tronquée réemploie `PARTIAL_INGESTION` |

Le champ de reçu est toujours présent, zéro compris. Dans une liste, il n'est présent qu'avec le filtre `archived`, seule
lecture qu'il qualifie. `SyncResult`, `CompositionStatus` et l'énumération des codes sont fermés dans `morpheus-v1.yaml` : tous
y sont complétés. `NormalizedProjectContent` est exposé aux plugins : son composant de plus fait passer `ProviderSdk.API_VERSION` à 2.

## Persistance et intégrité

La migration suivante de `SqliteSchemaManager` ajoute à `snapshot_business_content` la colonne `archived_changes_left_out`,
entière, non nulle, zéro par défaut, avec une contrainte de positivité. Zéro est exact pour les snapshots
publiés par 1.2.5, où une archive trop grande empêchait la publication. Une version antérieure ne lisait pas l'archive : pour ses
snapshots, zéro ne dit rien, et `sync --force` publie un décompte exact ; le guide de mise à niveau le dit. Aucune migration publiée n'est modifiée (ADR-0184). Le
décompte est écrit avec le contenu, dans la même transaction ; republier un contenu qui n'en diffère que par ce nombre est
une collision, comme pour toute autre différence.

## Transactions, concurrence et idempotence

Le décompte suit le contenu du snapshot : visible au moment de l'activation, jamais avant. À workspace égal, deux lectures
choisissent la même fenêtre quel que soit le système de fichiers. Aucun verrou nouveau.

## Sécurité et isolation

Le contenu de l'archive reste non fiable (SEC-0157) : mêmes résolveur de chemins, bornes et refus des liens. Les messages
nouveaux ne citent aucun chemin ; leurs détails se limitent aux clés que `BoundedDiagnostics` relaie à distance (`provider`,
`category`, `group`, `change`). Le nom d'un changement archivé est déjà rendu par ces surfaces.

## Gestion des erreurs et reprise

| Situation | Résultat |
|---|---|
| courant au-delà d'une borne | refus en bloc, `ACTIVE` en place, inchangé |
| archive au-delà d'une borne | publication, avertissement `PARTIAL_INGESTION`, décompte |
| archive de plus de répertoires que le scan n'en admet | refus en bloc : le décompte serait inconnu |
| document archivé mal formé, dans la fenêtre | refus qui nomme le fichier, inchangé |
| aucun changement archivé ne tient | publication, décompte égal au nombre d'archives, `ARCHIVES` en `PARTIAL` avec un compte nul |

`OpenSpecSpecificationContentReader#archiveReport` distingue donc « laissé de côté » de « rejeté » : seul le second porte
`INVALID_SOURCE`, donc seul le second refuse.

## Observabilité

L'avertissement à mi-borne est émis pour chaque borne cumulative d'une session dépassée de plus de moitié. Une archive
dont une borne cumulative a arrêté la lecture émet à la place l'avertissement de troncature, placé avant tous les autres, car un
reçu n'en relaie que 32. `diagnosticCount` et la liste bornée les portent sans traitement propre.

## Performance et stratégie de mesure

La borne de mémoire et de lecture double au pire : deux sessions au lieu d'une. À 260 lignes par archive (audit), la borne de
lignes est atteinte vers 384 archives, avant celle de fichiers. Aucun budget M19 nouveau : la lecture reste linéaire et
bornée. Le reçu sans changement fait une lecture de store de plus ; `ProjectSynchronizationTest` en tient le nombre.

## Compatibilité, migration et retour arrière

- Le contenu publié d'un workspace sous les bornes est identique à celui d'avant.
- Un client HTTP qui valide contre l'ancien `SyncResult` fermé refuse le champ ajouté : rupture à annoncer.
- Un plugin d'API 1 est refusé avant chargement (`SDK_API_VERSION_MISMATCH`) et se reconstruit contre 1.2.6.
- Retour arrière du code : la colonne reste, une version antérieure refuse une base plus récente (règle existante), donc le
  retour passe par la copie faite avant migration.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui compte l'archive, et qui dit qu'elle est tronquée ? | Providers et plugins, Ingestion et publication, Persistance, surfaces | `provider-ingestion-budget` › The archive is read under a budget of its own | page durable `provider-ingestion-budget` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il quand l'archive, puis le courant, dépasse une borne ? | surface, cas d'usage, provider, publication, store | `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit | page durable `historical-change-reading` |
| Activité ou décision | flowchart (activité) | Quel changement archivé est lu, laissé de côté ou refusé ? | Providers et plugins | `provider-ingestion-budget` › The archive is read under a budget of its own | page durable `provider-ingestion-budget` |
| Domaine et ports | classDiagram (UML) | Quels types portent le décompte ? | Ingestion et publication, Persistance | `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit | page durable `historical-change-reading` |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie ne change | | | |
| Persistance | erDiagram (entité-relation) | Où le décompte est-il enregistré ? | Persistance | `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit | page durable `historical-change-reading` |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance de module n'est ajoutée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, option ni aucun acteur nouveau | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ni port réseau ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui compte l'archive, et qui dit qu'elle est tronquée ?

Type : flowchart (composants, adaptation UML) · Portée : existant et cible · Exigences : `provider-ingestion-budget` › The archive is read under a budget of its own

```mermaid
flowchart LR
    subgraph provider["Providers et plugins"]
        reader["OpenSpecSpecificationContentReader"]
        archive["OpenSpecArchiveReader (cible)"]
        s1["Session du courant"]
        s2["Session de l'archive (cible)"]
    end
    subgraph application["Ingestion et publication"]
        ingestion["ProjectContentIngestion"]
        importer["ProjectSnapshotImportService"]
        sync["ProjectSynchronization"]
    end
    port{{"port SnapshotBusinessContentStore"}}
    surfaces["CLI, serveur MCP, API HTTP"]
    sync --> ingestion --> reader
    reader --> s1
    reader -.-> archive -.-> s2
    sync --> importer --> port
    sync -. "décompte de l'ACTIVE" .-> port
    surfaces --> sync
    surfaces -. "décompte de la liste" .-> port
```

En pointillé, ce que le changement ajoute. La seconde session n'est jamais vue hors du provider : seuls le décompte et le
diagnostic en sortent.

### Que se passe-t-il quand l'archive, puis le courant, dépasse une borne ?

Type : sequenceDiagram (UML) · Portée : cible · Exigences : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit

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
            S->>B: contenu et n, avant activation
            S-->>A: published=true, archivedChangesLeftOut=n, avertissement
        end
    end
```

Le décompte est écrit avant l'activation : aucun lecteur ne voit un historique tronqué sans son décompte.

### Quel changement archivé est lu, laissé de côté ou refusé ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `provider-ingestion-budget` › The archive is read under a budget of its own

```mermaid
flowchart TD
    start(["Répertoire archivé suivant, du plus récent au plus ancien"]) --> doc{"Le changement dépasse une borne à lui seul ?"}
    doc -->|oui| skip["Laissé de côté et compté"] --> start
    doc -->|non| total{"Une borne cumulative de l'archive est dépassée ?"}
    total -->|oui| stop(["Lui et les suivants laissés de côté et comptés"])
    total -->|non| form{"Document mal formé ?"}
    form -->|oui| refuse(["INVALID_SOURCE : publication refusée"])
    form -->|non| keep["Ajouté au contenu en entier"] --> start
```

La borne cumulative arrête la lecture : essayer des archives plus anciennes et plus petites rendrait un historique troué dont
le trou dépendrait des tailles.

### Quels types portent le décompte ?

Type : classDiagram (UML) · Portée : existant et cible · Exigences : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit

```mermaid
classDiagram
    class NormalizedProjectContent {
        +int archivedChangesLeftOut
        +withDiagnostics(List) NormalizedProjectContent
    }
    class SnapshotBusinessContent {
        +int archivedChangesLeftOut
        +withoutArchivedChanges() SnapshotBusinessContent
    }
    class SnapshotBusinessContentStore {
        <<interface>>
        +putSnapshotContent(SnapshotBusinessContent)
        +findArchivedChangesLeftOut(KnowledgeSnapshotId) int
    }
    class ProjectSynchronizationReceipt {
        +int archivedChangesLeftOut
    }
    NormalizedProjectContent ..> SnapshotBusinessContent : publié en
    SnapshotBusinessContentStore --> SnapshotBusinessContent
    ProjectSynchronizationReceipt ..> SnapshotBusinessContentStore : décompte lu
```

Seuls les membres ajoutés ou touchés sont montrés.

### Où le décompte est-il enregistré ?

Type : erDiagram (entité-relation) · Portée : existant et cible · Exigences : `historical-change-reading` › Un historique laissé de côté est annoncé partout où il se lit

```mermaid
erDiagram
    knowledge_snapshots ||--o| snapshot_business_content : "contenu"
    snapshot_business_content ||--o{ snapshot_changes : "changements publiés"
    snapshot_business_content {
        TEXT snapshot_id PK
        TEXT specification_version_id FK
        INTEGER archived_changes_left_out "cible, zéro par défaut"
    }
    snapshot_changes {
        TEXT snapshot_id PK
        TEXT change_id PK
        INTEGER archived_in_source
        TEXT archived_on
    }
```

## Décisions

### D1 — Une seconde session, aux valeurs déclarées

- **Nature :** [DÉCISION] mainteneur, 2026-12-27, pour le budget propre ; [PROPOSITION] pour les valeurs.
- **Exigences servies :** The archive is read under a budget of its own.
- **Choix :** `ProviderIngestionBudget.DEFAULT` ouvert une seconde fois.
- **Alternatives écartées :** relever la borne de lignes (repousse l'échéance) ; une part réservée dans une session commune
  (seuil nouveau à justifier) ; un réglage par l'opérateur (hors du périmètre de la capacité).
- **Compromis :** le volume maximal d'une lecture double.
- **ADR :** aucun ; réversible sans perte.

### D2 — Du plus récent au plus ancien, arrêt à la première borne cumulative

- **Nature :** [PROPOSITION].
- **Exigences servies :** The archive is read under a budget of its own ; Un changement archivé est publié comme historique.
- **Choix :** ordre par date du nom ; arrêt sur borne cumulative ; saut du seul changement qui dépasse une borne à lui seul.
- **Alternatives écartées :** l'ordre alphabétique croissant (garde les plus anciens) ; continuer après une borne cumulative
  (historique troué) ; s'arrêter aussi sur un changement trop grand à lui seul (une archive récente masquerait toutes les autres).
- **Compromis :** un répertoire sans date passe pour le plus ancien.
- **ADR :** aucun.

### D3 — Un décompte enregistré, pas seulement un diagnostic

- **Nature :** [PROPOSITION], imposée par l'exigence qu'un historique tronqué ne passe jamais pour complet.
- **Exigences servies :** Un historique laissé de côté est annoncé partout où il se lit.
- **Choix :** un entier sur le contenu du snapshot. Les records gardent leur constructeur actuel, qui vaut zéro, et les
  copies internes passent par une méthode qui conserve le décompte.
- **Alternatives écartées :** un diagnostic seul (perdu au `sync` suivant) ; enregistrer tous les diagnostics (nouveau format
  pour un seul besoin) ; recompter les répertoires à la lecture (une lecture d'`ACTIVE` ne lit pas le workspace).
- **Compromis :** un constructeur secondaire peut masquer un oubli de recopie : `ProjectContentIngestion#namingUnsupported`,
  `MultiProviderCompositionService` et `withoutArchivedChanges` ont chacun un test.
- **ADR :** aucun.

### D4 — Avertir dès la moitié d'une borne

- **Nature :** [PROPOSITION] ; la moitié est la marge que déclare déjà la borne de preuves.
- **Exigences servies :** A budget session past half of a bound SHALL be announced before it is exhausted.
- **Choix :** un code dédié, les deux sessions, tous les providers qui ouvrent un budget.
- **Alternatives écartées :** réemployer `PARTIAL_INGESTION` (rien n'est partiel) ; une métrique seule (invisible d'un
  utilisateur de la CLI).
- **Compromis :** un projet durablement au-dessus de la moitié reçoit l'avertissement à chaque publication.
- **ADR :** aucun.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| « laisse ARCHIVES en PARTIAL » ne suffit pas : la publication ne demande pas cette catégorie | AUD-PRF-33, action | `ProjectContentIngestion#PUBLISHED_CATEGORIES` | décompte typé et diagnostic émis quelles que soient les catégories demandées |
| Le conseil d'archiver pour réduire la lecture est faux | `docs/user/CLI.md` §6 | `OpenSpecSpecificationContentReader` | corrigé ici (AUD-DOC-13) |
| « L'archive compte dans les bornes de lecture d'un projet » | `docs/user/UPGRADE_1_2_5.md` | comportement cible | le guide de la version livrée reste ; celui de la version qui portera le changement dit la nouvelle règle |
| La sélection des répertoires dépend de l'ordre du système de fichiers | `OpenSpecWorkspaceListing#changeDirectories` | règle « toute sortie est ordonnée » | corrigé pour l'archive ; pour les actifs, le dépassement refuse, donc l'ordre n'a pas d'effet |

## Stratégie de vérification

| Exigence | Scénario | Preuve (test, validateur, relecture, mesure) | État |
|---|---|---|---|
| The archive is read under a budget of its own | les six | nouveau test `OpenSpecArchiveBudgetTest` | à écrire |
| The default evidence budget is qualified on measured corpora | corpus plus grand ; corpus au-delà | `OpenSpecEvidenceBudgetQualificationTest` | existant, à compléter |
| The default evidence budget is qualified on measured corpora | corpus de ce dépôt | `RepositorySpecificationCorpusFitsTheDefaultBudgetTest` | existant |
| A budget session past half of a bound SHALL be announced before it is exhausted | les trois | `ProviderIngestionBudgetTest`, `OpenSpecArchiveBudgetTest` | à écrire |
| Un changement archivé est publié comme historique | les quatre | `OpenSpecArchivedChangesTest`, `BusinessContentQueryBackendParityTest` | existant |
| Un historique laissé de côté est annoncé partout où il se lit | reçus | `ProjectSynchronizationTest`, `SyncReceiptSaysWhatRanOnEverySurfaceTest` | existant, à compléter |
| Un historique laissé de côté est annoncé partout où il se lit | liste, introuvable | nouveau test `TruncatedHistoryIsSaidOnEverySurfaceTest` | à écrire |
| Un historique laissé de côté est annoncé partout où il se lit | version antérieure | `ReleasedSchemaUpgradeTest` | existant, à compléter |
| Un changement archivé garde son identité hors de la fenêtre lue | sortie puis retour | nouveau test, base SQLite réelle, dans `morpheus-architecture-tests` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/provider-ingestion-budget.md` : deux sessions, avertissement, vues Composants et Activité ;
  la question ouverte sur la borne de lignes est fermée.
- `docs/developer/specifications/historical-change-reading.md` : fenêtre, décompte, vues Séquence, Domaine et Persistance.
- `docs/developer/OPENSPEC_PROVIDER.md` (règle `ARCHIVES`), `docs/user/CLI.md` §6 et liste des changements, guide de mise à
  niveau de la version qui le portera, `docs/architecture/arc42/08-concepts-transverses.md` si la vue de persistance y change.

## Questions ouvertes

Aucune.
