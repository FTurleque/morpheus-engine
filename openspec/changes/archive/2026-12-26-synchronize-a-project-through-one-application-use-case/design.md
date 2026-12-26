# Conception : synchroniser un projet par un seul cas d'usage applicatif

**Profil :** complet — un comportement exécutable change (clôture du plan, reçu) et une frontière est déplacée
(la séquence quitte deux adaptateurs pour l'application).

## Contexte

Les deux premiers constats décrivent le code avant ce changement.

- [EXISTANT VÉRIFIÉ] `MorpheusProjectCli#sync` enchaîne `LocalSourceInventoryScanner#scan`,
  `IncrementalSyncService#prepare`, `ProjectContentIngestion#read`, `ObservedProjectSnapshotPublisher#publishFull`,
  `IncrementalSyncService#complete` ou `#fail`.
- [EXISTANT VÉRIFIÉ] `MorpheusProjectSyncApiService#sync` enchaîne les mêmes appels, avec `Trigger.manual().forced()`.
- [EXISTANT VÉRIFIÉ] `ProjectRegistration` (`morpheus-application`) est déjà appelé par `MorpheusProjectCli` et
  `MorpheusProjectRegistryApiService` : c'est la forme visée.
- [EXISTANT VÉRIFIÉ] `project-ingestion-port` interdit à un transport de construire un provider ; il ne dit rien de la
  séquence elle-même.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `project-synchronization` | Une synchronisation est exécutée par un seul cas d'usage applicatif | §Composants, D1, D4 |
| `project-synchronization` | Un scan incomplet clôt le plan en échec sur toute surface | §Traitements, D2 |
| `project-synchronization` | Le reçu d'une synchronisation qui ne publie rien décrit le snapshot en vigueur | §Contrats, D3 |

## Composants et frontières

- **Cible** : `com.morpheus.application.sync.ProjectSynchronization`, construit avec les ports qu'il
  consomme (`SpecificationKnowledgeStore`, `VersionedRequirementStore`, store de contenu, de traçabilité, d'identités,
  `SyncStateStore`), l'`OperationalRecorder` et une `java.time.Clock` (ADR-0150 : l'application ne lit pas l'horloge
  murale). `synchronize` reçoit le projet, son `PublishableProvider`, le workspace autorisé, la révision et le déclencheur,
  et rend un record `ProjectSynchronizationReceipt`. Rien n'y est propre à la CLI ni à HTTP.
- `MorpheusProjectCli` et `MorpheusProjectSyncApiService` gardent : lecture des arguments, résolution du workspace et du
  provider (déjà propres à chaque transport : `ProjectWorkspace`, racines autorisées de l'API), mise en forme.
- Frontières : `LayerDependencyTest` (application ne connaît aucun adaptateur) ; `ApplicationTechnologyBoundaryArchitectureTest`
  (le scanner accède déjà aux fichiers par une classe nommée ; le cas d'usage n'ajoute aucun accès).

## Modèle de domaine et invariants

`ProjectSynchronizationReceipt` : `projectId`, `snapshotId`, `mode`, `fullRebuildReason`, `sourceCount`,
`requirementCount`, `traceabilityLinkCount`, `diagnostics`, `published`. Invariant tenu au constructeur compact :
`published` équivaut à `mode == FULL_REBUILD` avec une raison, et un reçu non publié ne porte aucun diagnostic. Que
`snapshotId` soit celui du snapshot `ACTIVE` lu, jamais un identifiant candidat, est tenu par `ProjectSynchronization` et
ses tests : un record ne peut pas le vérifier.

## Traitements et interactions

Voir la séquence. Le déclencheur (`forced` ou non) est un paramètre : la CLI passe `force || aucun ACTIVE`, l'API passe
toujours `forced`, comme aujourd'hui. Le cas d'usage déclare lui-même l'absence d'exécuteur incrémental, et refuse avant
toute écriture un déclencheur non forcé sur un projet sans `ACTIVE`.

## États et transitions

Sans objet : les états du plan (`prepare`, `complete`, `fail`) sont ceux d'`IncrementalSyncService`, inchangés ; seul
l'appelant de `fail` est unifié.

## Contrats d'interface

- CLI : `sync [--project ID] [--revision REV] [--force]`, lignes `clé=valeur` du reçu, inchangées de forme.
- HTTP : `POST /api/v1/projects/{projectId}/sync`, `docs/developer/reference/openapi/` inchangé.
- Manifeste : ligne `project.sync` inchangée par ce changement.

## Persistance et intégrité

Sans objet : aucune table ni colonne ne change. Les décomptes du snapshot `ACTIVE` sont lus par les ports existants
(ceux que sert déjà `get_current_specification`).

## Transactions, concurrence et idempotence

Inchangé : `SyncStateConflictException` (plan dépassé par un autre écrivain) reste traduite par chaque transport.
Le cas d'usage ne retient aucun état entre deux appels.

## Sécurité et isolation

Le message d'un scan incomplet reste propre au transport : `scan.failures()` pour la CLI locale, `scan.publicFailures()`
pour l'API (pas de chemin du serveur vers un client distant). Le cas d'usage expose les deux projections ; il n'en choisit
aucune. Le contenu du workspace reste non fiable (SEC-0157).

## Gestion des erreurs et reprise

Toute sortie par exception après `prepare` passe par `fail`, y compris le scan incomplet. Le snapshot `ACTIVE` reste en
place (DATA-0143, DATA-0193). Un échec de `fail` est ajouté en exception supprimée à l'échec d'origine, qui reste celui
que reçoit l'appelant ; les deux copies laissaient l'échec de `fail` le remplacer.

## Observabilité

Inchangé : l'`OperationalRecorder` reçu en paramètre compte ce que comptaient les deux copies.

## Performance et stratégie de mesure

Un reçu sans changement lit en plus les décomptes du snapshot `ACTIVE`. Un test de coût compte les appels de port de ce reçu : quatre. Le
décompte des liens les charge tous, `TraceabilityStore` n'ayant pas de lecture qui compte ; l'ajouter est une proposition
séparée.

## Compatibilité, migration et retour arrière

Aucune donnée à migrer. Retour arrière : réintroduire les deux séquences. Seul le reçu sans changement change de valeurs.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui enchaîne la synchronisation, avant et après ? | CLI, API, Ingestion et publication, Persistance | `project-synchronization` › Une synchronisation est exécutée par un seul cas d'usage applicatif | page durable de la capacité ; arc42 §6.1 |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il du déclenchement au reçu, et sur un scan incomplet ? | CLI ou HTTP, cas d'usage, ports | les trois exigences | page durable de la capacité |
| Activité ou décision | flowchart (activité) | Non applicable : la seule décision (publier ou non) est portée par l'`alt` de la séquence | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : un record de reçu sans relation ni port nouveau | | | |
| États | stateDiagram-v2 (UML) | Non applicable : les états du plan ne changent pas | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance de module n'est ajoutée, `cli` et `api` dépendent déjà d'`application` | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun acteur ni commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ni port réseau ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui enchaîne la synchronisation, avant et après ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `project-synchronization` › Une synchronisation est exécutée par un seul cas d'usage applicatif

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        cli["morpheus-cli : MorpheusProjectCli"]
        api["morpheus-api : MorpheusProjectSyncApiService"]
    end
    subgraph application["Application : Ingestion et publication"]
        usecase["ProjectSynchronization (cible)"]
        scanner["LocalSourceInventoryScanner"]
        planner["IncrementalSyncService"]
        ingestion["ProjectContentIngestion"]
        publisher["ObservedProjectSnapshotPublisher"]
        syncPort{{"port SyncStateStore"}}
    end
    cli --> scanner
    cli --> planner
    cli --> ingestion
    cli --> publisher
    api --> scanner
    api --> planner
    api --> ingestion
    api --> publisher
    cli -.->|"cible"| usecase
    api -.->|"cible"| usecase
    usecase -.-> scanner
    usecase -.-> planner
    usecase -.-> ingestion
    usecase -.-> publisher
    planner --> syncPort
```

Les huit flèches pleines des transports vers les quatre classes disparaissent ; il reste deux flèches vers le cas d'usage.

### Que se passe-t-il du déclenchement au reçu, et sur un scan incomplet ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : les trois exigences de `project-synchronization`

```mermaid
sequenceDiagram
    autonumber
    actor Appelant as Utilisateur CLI ou client HTTP
    participant Surface as MorpheusProjectCli ou MorpheusProjectSyncApiService
    participant UC as ProjectSynchronization
    participant Plan as IncrementalSyncService
    participant Pub as ObservedProjectSnapshotPublisher
    Appelant->>Surface: sync du projet
    Surface->>UC: synchronize(projet, provider, workspace, déclencheur)
    UC->>Plan: prepare(scan, déclencheur)
    alt scan incomplet
        UC->>Plan: fail(plan)
        UC-->>Surface: refus, projections locale et publique des échecs
        Surface-->>Appelant: état incompatible, ACTIVE inchangé
    else aucune source changée et ACTIVE présent
        UC->>Plan: complete(plan)
        UC-->>Surface: reçu published=false, décomptes du snapshot ACTIVE
        Surface-->>Appelant: reçu
    else publication
        UC->>Pub: publishFull(contenu lu)
        UC->>Plan: complete(plan)
        UC-->>Surface: reçu published=true
        Surface-->>Appelant: reçu
    end
```

La deuxième branche n'est empruntée que si le déclencheur n'est pas forcé : l'API, qui force, n'y passe pas.

## Décisions

### D1 : un cas d'usage dans `morpheus-application`
- **Nature** : [DÉCISION]
- **Exigences servies** : `project-synchronization` › Une synchronisation est exécutée par un seul cas d'usage applicatif
- **Choix** : une classe finale construite avec ses ports, sans port nouveau.
- **Alternatives écartées** : une classe partagée dans `morpheus-cli` (l'API dépendrait d'un adaptateur frère, interdit) ;
  un port `ProjectSynchronizer` (aucune entrée-sortie nouvelle ni remplacement probable : ports examinés,
  `SyncStateStore`, `SpecificationKnowledgeStore`, `SpecificationContentReader`).
- **Compromis** : le constructeur porte six stores, l'enregistreur et l'horloge, comme en employaient les deux copies.
- **ADR** : non concerné.

### D2 : `fail` est appelé par le cas d'usage, pas par le transport
- **Nature** : [DÉCISION]
- **Exigences servies** : `project-synchronization` › Un scan incomplet clôt le plan en échec sur toute surface
- **Choix** : toute sortie anormale après `prepare` clôt le plan.
- **Alternatives écartées** : aligner la CLI à la main (la divergence reviendrait à la prochaine copie).
- **Compromis** : l'état persisté d'un scan incomplet change pour la CLI. `prepare` écrivait déjà `SCAN_INCOMPLETE` ; la
  clôture ajoute sa propre écriture, donc la révision de l'état avance de deux au lieu d'un.
- **ADR** : non concerné.

### D3 : décomptes du snapshot `ACTIVE` dans le reçu sans changement
- **Nature** : [DÉCISION] du mainteneur (voir les questions ouvertes ; ADR-0193, point 6)
- **Exigences servies** : `project-synchronization` › Le reçu d'une synchronisation qui ne publie rien décrit le snapshot en vigueur
- **Choix** : lire les décomptes du snapshot `ACTIVE`.
- **Alternatives écartées** : zéros et ligne `unchanged=true` (ne rompt rien, garde un chiffre faux) ; omettre les deux
  lignes (rompt les lecteurs positionnels).
- **Compromis** : une lecture de plus ; valeurs différentes pour un script qui comparait à zéro.
- **ADR** : DATA-0193, dont le point 6 fixe ces décomptes.

### D4 : règle ArchUnit, pas assertion textuelle
- **Nature** : [DÉCISION]
- **Exigences servies** : `project-synchronization` › Une synchronisation est exécutée par un seul cas d'usage applicatif
- **Choix** : aucune classe de `com.morpheus.cli..`, `com.morpheus.api..`, `com.morpheus.mcp..` ne dépend
  d'`IncrementalSyncService` ; intention : la séquence a un seul propriétaire (skill `enforcement-choice`).
- **Alternatives écartées** : assertion sur le texte des sources (fragile au renommage).
- **Compromis** : aucun. `MorpheusCompositionCli`, hors périmètre, ne dépend pas du planificateur : la règle n'a pas
  d'exception, donc pas de liste nommée.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Scan incomplet : plan non clos par la CLI | `MorpheusProjectCli#sync` | `MorpheusProjectSyncApiService#sync` | D2 |
| Déclencheur : l'API force toujours, la CLI non | `MorpheusProjectSyncApiService#sync` | `MorpheusProjectCli#sync` | conservé, rendu explicite comme paramètre |
| Reçu sans changement à zéro | `MorpheusProjectCli#sync` | snapshot `ACTIVE` | D3 |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une synchronisation est exécutée par un seul cas d'usage applicatif | Deux surfaces, un même reçu | `SyncReceiptSaysWhatRanOnEverySurfaceTest` | existant |
| idem | Une classe de transport enchaîne les étapes | `SynchronizationHasOneUseCaseArchitectureTest` et sa violation plantée | écrit |
| Un scan incomplet clôt le plan en échec sur toute surface | Scan incomplet par la CLI | `MorpheusCliTest`, état persisté | écrit |
| idem | Scan incomplet par HTTP | `MorpheusApiProjectSyncIntegrationTest` | complété |
| Le reçu … décrit le snapshot en vigueur | Second appel sans changement | `MorpheusCliTest`, transcription | écrit |
| idem | Premier appel sur un projet sans snapshot | `MorpheusCliTest` | existant |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/project-synchronization.md` (nouvelle page, indexée) ; arc42 §6.1 ; `docs/user/CLI.md`
(reçu de `sync`).

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Reçu sans changement : les décomptes sont ceux du snapshot `ACTIVE`, sur la CLI comme sur MCP (ADR-0193, point 6).
- Coût : un test compte les appels de port d'un reçu sans changement ; aucun budget M19 ne porte la synchronisation.
