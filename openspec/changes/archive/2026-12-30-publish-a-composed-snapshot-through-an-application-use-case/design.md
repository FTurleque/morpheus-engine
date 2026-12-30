# Conception : publier un snapshot composé par un cas d'usage de l'application

**Profil :** complet — une frontière est déplacée, un ordre d'écriture change et trois surfaces gagnent un refus.

## Contexte

- [EXISTANT VÉRIFIÉ] `MorpheusCompositionCli#sync` sonde, lit par `MultiProviderReadService`, appelle
  `ObservedProjectSnapshotPublisher#publishFull`, puis `CompositionStateStore#save`. Ni scan, ni `SyncStateStore`.
- [EXISTANT VÉRIFIÉ] `publishFull` active en dernier. L'état de composition n'exige qu'un snapshot existant, quel que soit son
  état (`composition-state-snapshot-integrity`) : il peut être écrit avant l'activation.
- [EXISTANT VÉRIFIÉ] `ProjectSynchronization` est appelé par `MorpheusProjectCli`, `MorpheusProjectMcpTools` et
  `MorpheusProjectSyncApiService`. Aucun ne regarde l'état de composition ; les trois runtimes l'exposent déjà.
- [EXISTANT VÉRIFIÉ] `SynchronizationHasOneUseCaseArchitectureTest` n'interdit que `IncrementalSyncService`.
- [EXISTANT VÉRIFIÉ] Le paquet `sync` de l'application dépend d'`ingestion`, `provider`, `store` ; `composition` dépend
  d'`foundation`, `operability`, `read`, `store`, et de `sync` par un seul appel : `MultiProviderCompositionService` y prend
  `SourceFingerprint` pour une empreinte de texte. Il passe à `TextDigest` (`foundation`), qui rend la même valeur, sans quoi
  l'arête `sync` → `composition` fermerait un cycle. `SourceFingerprint.ofBytes`, sans autre appelant de production,
  est retirée ; les tests construisent l'empreinte par `TextDigest`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `composed-snapshot-publication` | Une publication composée est exécutée par un seul cas d'usage applicatif | §Composants, D1 |
| `composed-snapshot-publication` | Un snapshot composé n'est jamais ACTIVE sans son état de composition | §Transactions, D4 |
| `composed-snapshot-publication` | Une composition ne publie que des lectures complètes | §Traitements, D5 |
| `composed-snapshot-publication` | Un provider ne quitte pas une composition tant que ses sources sont là | §Traitements, D5 |
| `project-synchronization` | Une synchronisation simple ne remplace pas une composition sans demande explicite | §Traitements, §Contrats, D2, D3 |

## Composants et frontières

- `ProjectCompositionSynchronization` (à créer), dans le paquet `sync` de l'application, à côté de `ProjectSynchronization`. Le
  placer dans `composition` créerait un cycle : `sync` lit l'état de composition pour refuser.
- `ComposedSnapshotGuard` (à créer, visibilité de paquet) : seul endroit qui dit si un `ACTIVE` est protégé.
- `ProjectSnapshotImportService#publishFull` reçoit une étape facultative, exécutée sur le candidat encore `BUILDING`, après ses liens et avant sa validation ; une garde facultative est relue juste avant
  l'activation. Le paquet `ingestion` ne connaît pas ce qu'elle fait.
- `SnapshotPublicationSteps` (à créer, paquet `ingestion`) porte ces deux étapes ; `SyncPlanClosure` (à créer, visibilité de
  paquet) porte la clôture en échec, commune aux deux cas d'usage.
- `MultiProviderReadService` et `MultiProviderCompositionService` restent les seuls à lire et à fusionner.
- Frontière tenue par ArchUnit, seul mécanisme qui voit une dépendance compilée : aucun transport ne dépend de
  `ProjectSnapshotImportService` ni d'`ObservedProjectSnapshotPublisher`. Ces types n'ont pas de constante de compilation, donc
  une assertion textuelle n'apporte rien.
- Recherché avant d'écrire : le planificateur, le scan, la fermeture d'un plan et le retour d'échec existent ; aucun n'est recopié.

## Modèle de domaine et invariants

- **Protégé** : l'`ACTIVE` a un état de composition où figure un provider disponible autre que `ProjectStoreEntry#providerId`.
- Une composition du seul provider du projet n'est pas protégée : une synchronisation simple n'en retire rien.
- Un `ACTIVE` publié par ce cas d'usage a toujours son état de composition.

## Traitements et interactions

**Publication composée** : sonde de tous les providers. Refus qui les nomme, avant toute écriture, pour une sonde `INVALID` ou
`AMBIGUOUS`, `UNSUPPORTED` avec un diagnostic d'erreur, ou `UNSUPPORTED` muette d'un contributeur de l'`ACTIVE` composé dont un
répertoire de sources existe ; les autres `UNSUPPORTED` sont écartés. Ensuite : providers qui supportent le workspace (aucun : refus
existant) ; scan de l'union de leurs
`sourceDirectories` ; plan forcé, comme aujourd'hui où chaque appel publie ; lecture et contrôle de chaque provider ; fusion ;
publication avec enregistrement de l'état avant la validation du candidat ; clôture du plan.

**Synchronisation simple** : garde au début, avant tout scan ; puis, juste avant l'activation, même garde sur l'`ACTIVE` du
moment. L'activation exige déjà que l'`ACTIVE` soit le prédécesseur lu par la publication ; la seconde garde couvre donc une
composition apparue entre le début et la publication. La même garde est relue avant de décrire un `ACTIVE` sans publier. Un candidat
qu'elle écarte au dernier moment reste `READY`, jamais actif : un candidat validé ne peut plus devenir `FAILED`.

**Remplacement** : `--replace-composition` lève la garde et force la publication, par une méthode distincte du cas d'usage que seule
la CLI appelle. Sur un `ACTIVE` non protégé, l'option n'a que l'effet de forcer.

## États et transitions

Les états du snapshot et du plan ne changent pas. Seul change le moment où l'état de composition existe : dès le candidat
en `BUILDING`. Un candidat `FAILED` peut en porter un ; aucune lecture ne le voit, `CompositionQueryService#findActive` partant de l'`ACTIVE`.

## Contrats d'interface

| Surface | Refus d'un `ACTIVE` protégé |
|---|---|
| CLI `sync` | code 4 `STATE_ERROR` ; le message nomme les providers, `composition sync` et `--replace-composition` |
| MCP `sync_project` | échec d'outil ; nomme `morpheus composition sync --project <id>`, à lancer par l'utilisateur |
| HTTP `POST …/sync`, local et distant | 409 `STATE_CONFLICT`, sans chemin ; même indication |

L'exception nommée étend `IllegalStateException`, que les trois transports traduisent déjà ainsi. La description de
`sync_project` et les instructions du serveur MCP (`MorpheusMcpServer`) disent qu'un projet composé se rafraîchit par la CLI,
pour qu'un agent ne boucle pas sur le refus. La sortie de `composition sync` est inchangée.

## Persistance et intégrité

Aucune table ne change. Après une composition, l'inventaire enregistré est celui de l'union des sources ; un `sync` de
remplacement y voit supprimées celles des autres providers et en garde l'archive de sources (`SourceArchiveRecord`), bien que
les fichiers existent : aucune surface ne lit cette archive aujourd'hui.

## Transactions, concurrence et idempotence

| Interruption | État laissé | Reprise |
|---|---|---|
| avant l'état de composition | `ACTIVE` précédent, candidat inachevé | reprise existante des publications interrompues |
| entre l'état et la validation | idem ; un état sur un candidat jamais actif | idem |
| entre la validation et l'activation | `ACTIVE` précédent ; un état sur un candidat `READY` | aucune : le candidat reste `READY`, jamais lu ; `composition sync` en crée un autre |
| entre l'activation et la clôture | `ACTIVE` composé avec son état ; raison en attente dans l'état de synchronisation | `REBUILD_REQUIRED`, puis `composition sync` |

Les trois écritures restent trois transactions : l'ordre rend chaque état intermédiaire vrai. La révision attendue de
`SyncStateStore` arbitre deux publications concurrentes, comme pour `sync`.

## Sécurité et isolation

Sources non fiables (SEC-0157), mêmes bornes. Le message distant ne porte que des identifiants de provider. Le répertoire lu
reste celui du projet enregistré.

## Gestion des erreurs et reprise

Toute exception après la préparation du plan le clôt en échec ; un échec de clôture est ajouté en exception supprimée. Le refus
de la garde précède le plan : il n'écrit rien.

## Observabilité

L'enregistreur opérationnel reçu en paramètre compte scan, lectures et publication comme pour `sync`.

## Performance et stratégie de mesure

`composition sync` paie un scan de plus ; `sync` paie une lecture d'état de composition, deux quand il publie. Aucun budget M19
ne porte ces commandes et aucun n'est ajouté ; un test compte les lectures de store du refus.

## Compatibilité, migration et retour arrière

- Un script ou un client qui synchronise un projet composé reçoit un refus. Le guide de mise à niveau le dit, avec les deux remèdes.
- Un snapshot composé publié avant ce changement est protégé dès l'ouverture : son état existe.
- Retour arrière du code sans effet sur les données.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui publie, pour une synchronisation simple et pour une composition ? | surfaces, Ingestion et publication | `composed-snapshot-publication` › Une publication composée est exécutée par un seul cas d'usage applicatif | page durable `composed-snapshot-publication` |
| Séquence nominale et refus | sequenceDiagram (UML) | Dans quel ordre une composition écrit-elle ses états ? | CLI, cas d'usage, stores | `composed-snapshot-publication` › Un snapshot composé n'est jamais ACTIVE sans son état de composition | page durable `composed-snapshot-publication` |
| Activité ou décision | flowchart (activité) | Une synchronisation simple peut-elle s'exécuter ? | Ingestion et publication | `project-synchronization` › Une synchronisation simple ne remplace pas une composition sans demande explicite | page durable `project-synchronization` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun port ni record nouveau, une étape facultative s'ajoute à une méthode | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état de snapshot ni de plan ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Quelle dépendance de paquet s'ajoute, et reste-t-on sans cycle ? | paquets de l'application | `composed-snapshot-publication` › Une publication composée est exécutée par un seul cas d'usage applicatif | page durable `composed-snapshot-publication` |
| Cas d'utilisation | flowchart (cas d'utilisation) | Qui peut rafraîchir ou remplacer une composition ? | acteurs, CLI, MCP, HTTP | `project-synchronization` › Une synchronisation simple ne remplace pas une composition sans demande explicite | page durable `project-synchronization` |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui publie, pour une synchronisation simple et pour une composition ?

Type : flowchart (composants, adaptation UML) · Portée : existant et cible · Exigences : `composed-snapshot-publication` › Une publication composée est exécutée par un seul cas d'usage applicatif

```mermaid
flowchart LR
    cliSync["MorpheusProjectCli"] --> simple["ProjectSynchronization"]
    mcp["MorpheusProjectMcpTools"] --> simple
    api["MorpheusProjectSyncApiService"] --> simple
    cliComp["MorpheusCompositionCli"] -.-> composed["ProjectCompositionSynchronization (cible)"]
    simple -.-> guard["ComposedSnapshotGuard (cible)"]
    composed -.-> multi["MultiProviderReadService"]
    simple --> planner["IncrementalSyncService"]
    composed -.-> planner
    simple --> publisher["ProjectSnapshotImportService"]
    composed -.-> publisher
    guard -.-> state{{"port CompositionStateStore"}}
    composed -.-> state
```

Les flèches directes de `MorpheusCompositionCli` vers la lecture, la publication et le store disparaissent.

### Dans quel ordre une composition écrit-elle ses états ?

Type : sequenceDiagram (UML) · Portée : cible · Exigences : `composed-snapshot-publication` › Un snapshot composé n'est jamais ACTIVE sans son état de composition

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant C as MorpheusCompositionCli
    participant S as ProjectCompositionSynchronization
    participant Y as SyncStateStore
    participant P as ProjectSnapshotImportService
    participant K as CompositionStateStore
    U->>C: composition sync
    C->>S: projet, providers, workspace, révision
    S->>S: sonde des providers
    opt un provider indécis, ou un contributeur perdu dont le répertoire existe
        S-->>C: refus nommé, rien n'est écrit
    end
    S->>S: scan de l'union des sources
    S->>Y: tentative enregistrée
    alt scan ou lecture incomplète
        S->>Y: échec enregistré
        S-->>C: refus nommé, ACTIVE inchangé
    else lectures complètes
        S->>P: contenu fusionné et étape d'avant validation
        P->>K: état du candidat
        alt écriture de l'état refusée
            P-->>S: candidat FAILED
            S->>Y: échec enregistré
            S-->>C: échec, ACTIVE inchangé
        else état écrit
            P->>P: activation
            S->>Y: succès, inventaire de l'union
            S-->>C: état de composition
        end
    end
```

### Une synchronisation simple peut-elle s'exécuter ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `project-synchronization` › Une synchronisation simple ne remplace pas une composition sans demande explicite

```mermaid
flowchart TD
    a(["sync demandé"]) --> b{"L'ACTIVE a un état de composition ?"}
    b -->|non| ok(["Synchronisation existante"])
    b -->|oui| c{"Un autre provider que celui du projet y a contribué ?"}
    c -->|non| ok
    c -->|oui| d{"Option --replace-composition ?"}
    d -->|non| r(["Refus nommé : composition sync"])
    d -->|oui| f(["Publication forcée du seul provider du projet"])
```

### Quelle dépendance de paquet s'ajoute, et reste-t-on sans cycle ?

Type : flowchart (paquets, adaptation UML) · Portée : existant et cible · Exigences : `composed-snapshot-publication` › Une publication composée est exécutée par un seul cas d'usage applicatif

```mermaid
flowchart TB
    sync["application.sync"] --> ingestion["application.ingestion"]
    sync --> provider["application.provider"]
    sync -.-> composition["application.composition"]
    composition --> read["application.read"]
    composition --> store["application.store"]
    ingestion --> read
    ingestion --> store
```

`composition` n'atteint plus `sync` : l'arête ajoutée ne ferme aucun cycle, ce que `application-package-cycles` contrôle.

### Qui peut rafraîchir ou remplacer une composition ?

Type : flowchart (cas d'utilisation, adaptation UML) · Portée : cible · Exigences : `project-synchronization` › Une synchronisation simple ne remplace pas une composition sans demande explicite

```mermaid
flowchart LR
    user(["Utilisateur de la CLI"]) --> refresh(["composition sync : rafraîchir"])
    user -.-> replace(["sync --replace-composition : remplacer"])
    agent(["Client MCP"]) -.-> refused(["Refus qui renvoie à la CLI"])
    http(["Client HTTP local ou distant"]) -.-> refused
```

## Décisions

### D1 — Un cas d'usage frère, pas un paramètre

- **Nature :** [PROPOSITION], action de l'audit.
- **Exigences servies :** Une publication composée est exécutée par un seul cas d'usage applicatif.
- **Choix :** `ProjectCompositionSynchronization`, qui partage planificateur, scan et publication.
- **Alternatives écartées :** étendre `ProjectSynchronization` à une liste de providers (deux reçus et deux politiques dans une
  classe) ; laisser l'enchaînement en CLI et y ajouter le scan (seconde copie).
- **Compromis :** deux classes à garder parallèles ; la garde et l'étape d'avant validation sont communes.
- **ADR :** ADR-0194, consolidé, remplace DATA-0193 (archivé).

### D2 — Refuser, et une option de remplacement distincte de `--force`

- **Nature :** [DÉCISION] mainteneur, 2026-12-27, pour le refus et l'option explicite ; [PROPOSITION] pour son nom.
- **Exigences servies :** Une synchronisation simple ne remplace pas une composition sans demande explicite.
- **Choix :** `--replace-composition`, sur la CLI seule.
- **Alternatives écartées :** `--force` (il est dans des scripts qui veulent republier, pas perdre un provider) ; un champ de
  requête HTTP ou un argument MCP (un agent l'enverrait pour lever le refus).
- **Compromis :** un client sans CLI ne rafraîchit plus un projet composé.
- **ADR :** le même.

### D3 — Protéger dès qu'un autre provider a contribué

- **Nature :** [PROPOSITION].
- **Exigences servies :** Une synchronisation simple ne remplace pas une composition sans demande explicite.
- **Choix :** comparer les providers de l'état au provider du projet.
- **Alternatives écartées :** tout état de composition (refuserait sans rien protéger un projet Markdown publié par
  `composition sync`) ; compter deux providers (manque la composition d'un seul provider étranger).
- **Compromis :** le critère dépend du provider enregistré.
- **ADR :** aucun.

### D4 — L'ordre plutôt qu'une transaction commune

- **Nature :** [PROPOSITION].
- **Exigences servies :** Un snapshot composé n'est jamais ACTIVE sans son état de composition.
- **Choix :** état de composition, activation, puis état de synchronisation.
- **Alternatives écartées :** une transaction sur trois stores (chaque store ouvre la sienne ; le port n'exprime pas de
  transaction) ; enregistrer l'état après et réparer au démarrage (rien ne permet de reconnaître l'oubli).
- **Compromis :** un état peut rester sur un candidat `FAILED`.
- **ADR :** le même.

### D5 — La règle de publication existante, appliquée par provider

- **Nature :** [PROPOSITION].
- **Exigences servies :** Une composition ne publie que des lectures complètes.
- **Choix :** extraire de `ProjectContentIngestion` le jugement d'un résultat de lecture et l'appliquer à chaque provider. Les
  catégories demandées par une composition ne changent pas ; seules les catégories publiées sont jugées.
- **Alternatives écartées :** publier avec un avertissement (contredit `project-ingestion-port`).
- **Provider indécis ou perdu :** [DÉCISION] pilote de la campagne, 2026-12-30 : un provider ne quitte pas la composition en silence
  quand ses sources sont là. Une sonde qui dit pourquoi elle refuse suffit. Une sonde muette ne distingue pas « retiré » de
  « configuration supprimée » : l'`ACTIVE` composé dit alors qui a contribué, et le répertoire déclaré s'il reste des sources. Ni la
  sonde ni le port ne changent. Écarté : juger tout répertoire présent, qui refuserait un projet sans rapport avec ce provider.
- **Compromis :** une composition qui passait en perdant un provider mal configuré est refusée. Un changement mal formé l'était
  déjà, par le diagnostic `ERROR` que le service de publication refuse ; le refus est plus précoce et plus précis. Un
  répertoire resté vide refuse aussi : le supprimer retire le provider.
- **ADR :** aucun.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Une composition ne juge pas ses lectures avant de publier : seul un diagnostic `ERROR` l'arrête, sans nommer provider ni catégorie | `project-ingestion-port` | `MultiProviderReadService`, `ProjectSnapshotImportService` | corrigé par D5 ; l'audit ne le relevait pas |
| Un provider qui ne prend plus en charge le workspace quitte une composition sans avertissement, ses sources encore là | ADR-0194 | `MorpheusCompositionCli#sync` | corrigé par D5 |
| Après une composition, un `sync` sans changement depuis le `sync` précédent décrit l'`ACTIVE` composé sans le dire | AUD-ARC-36 (« autre effet ») | `ProjectSynchronization#describeActive` | couvert : le refus précède le scan |
| La page durable justifie l'absence d'exception par « `MorpheusCompositionCli` publie sans ce planificateur » | `docs/developer/specifications/project-synchronization.md` | comportement cible | page à corriger |

## Stratégie de vérification

| Exigence | Scénario | Preuve (test, validateur, relecture, mesure) | État |
|---|---|---|---|
| Une publication composée est exécutée par un seul cas d'usage applicatif | composition par la CLI | `MorpheusCompositionCliTest#syncsTwoRealProvidersAndQueriesPersistedConflicts`, complété de `sync-status` | complété |
| Une publication composée est exécutée par un seul cas d'usage applicatif | un transport publie lui-même | `SynchronizationHasOneUseCaseArchitectureTest`, violation plantée | complété |
| Un snapshot composé n'est jamais ACTIVE sans son état de composition | les deux | nouveau test `ProjectCompositionSynchronizationTest` | écrit |
| Une composition ne publie que des lectures complètes | les trois | `ProjectCompositionSynchronizationTest` | écrit |
| Un provider ne quitte pas une composition tant que ses sources sont là | les cinq | `ProjectCompositionSynchronizationTest` ; vrais providers : `MorpheusCompositionCliTest` | écrit |
| Une synchronisation simple ne remplace pas une composition sans demande explicite | trois surfaces, sans changement, remplacement | nouveau test `ComposedSnapshotRefusalOnEverySurfaceTest` ; serveur distant : `RemoteSynchronizationOfAComposedProjectTest` | écrit |
| Une synchronisation simple ne remplace pas une composition sans demande explicite | seul provider, concurrence | `ProjectSynchronizationTest` | complété |

## Documentation durable et diagrammes à mettre à jour

- Créer `docs/developer/specifications/composed-snapshot-publication.md` et l'indexer : composants, séquence, paquets.
- `docs/developer/specifications/project-synchronization.md` : exigence, activité, cas d'utilisation, exclusion corrigée.
- `docs/developer/specifications/mcp-project-bootstrap.md`, `docs/user/CLI.md` §6 et §7, `docs/user/QUICKSTART.md`,
  `docs/user/MCP_CLIENTS.md`, guide de mise à niveau de la version qui le portera, arc42 §6.1.

## Questions ouvertes

Aucune.
