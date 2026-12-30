# Conception : classer une seule fois les refus nommés d'une synchronisation

**Profil :** complet — trois refus changent de statut HTTP et la hiérarchie de six exceptions publiques change.

## Contexte

| Refus | Parent actuel | CLI | HTTP `sync` | MCP `sync_project` |
|---|---|---|---|---|
| `IncompleteSourceScanException`, `IncompleteProjectReadException` | `IllegalStateException` | 4 | 409 | refus |
| `ProviderNotPackagedException`, `SyncBaselineInconsistentException` | `IllegalStateException` | 4 | 409 | refus |
| `SyncStateConflictException` | `RuntimeException` | 4, énumérée | 409, énumérée | refus, énumérée |
| `IdentityCollisionException`, `IdentityContinuityException`, `SnapshotValidationException` | `RuntimeException` | 4, énumérées | **500** | refus, énumérées |
| `PublishedHistoryException`, `PolicyConflictException` (hors synchronisation) | `RuntimeException` | 4, énumérées | 409, énumérées | non atteinte ; refus, énumérée |

- [EXISTANT VÉRIFIÉ] `CliCommandRun#refuse`, `MorpheusHttpFailureResponses#answer` et `MorpheusProjectMcpTools#synchronize` classent
  déjà `IllegalStateException` comme état.
- [EXISTANT VÉRIFIÉ] Dans l'application et les stores, le seul `catch (IllegalStateException)` est celui de
  `SqliteOperationRuntime#open`, autour de l'ouverture : il ne peut recevoir aucun de ces refus.
- [EXISTANT VÉRIFIÉ] Dans les providers, `OpenSpecSourceAttribution#attribute` attrape `IllegalStateException` autour de la lecture d'un
  fichier, qui résout des identités : un refus d'identité devenu une `IllegalStateException` y serait attribué au fichier lu et rendu
  comme une lecture incomplète.
- [EXISTANT VÉRIFIÉ] En MCP, un gestionnaire n'attrape `IllegalStateException` que si son service peut refuser un état
  (ADR-0102, point 2) ; `McpCatalogTool#answer`, commun aux lectures, ne l'attrape pas. Un tel refus ne doit donc pas naître d'une
  lecture du catalogue : une lecture refuse par `KnowledgeStoreException`.
- [EXISTANT VÉRIFIÉ] `IncrementalSyncService` attrape `SyncStateConflictException` par son type, avant `RuntimeException`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `project-synchronization` | Un refus nommé d'une synchronisation est un refus d'état sur chaque surface | §Gestion des erreurs, D1 |
| `http-failure-status-mapping` | Un refus nommé par l'application appartient à une famille que les transports classent déjà | §Modèle, D1, D2 |

## Composants et frontières

Aucun composant nouveau. `CliCommandRun#isNamedApplicationRefusal` disparaît ; le `catch` de `SyncStateConflictException` et celui de
`ProviderNotPackagedException` dans `MorpheusProjectSyncApiService` aussi ; `MorpheusHttpFailureResponses` ne nomme plus
`PublishedHistoryException` ; `MorpheusProjectMcpTools` et `MorpheusPolicyMcpTools` n'attrapent plus que les familles.
`IncompleteSourceScanException` garde son interception en HTTP et en MCP : elle choisit la projection publique des échecs.
`OpenSpecSourceAttribution` laisse passer par leur type `IdentityCollisionException` et `IdentityContinuityException`, comme il laisse déjà
passer un refus de budget.

## Modèle de domaine et invariants

Trois familles : l'appelant a mal demandé (`IllegalArgumentException`), l'état refuse (`IllegalStateException`), le store a échoué ou
refuse (`KnowledgeStoreException`). Sept exceptions restent hors famille, nommées avec leur raison par la règle :
`OperationalExecution.OperationalExecutionException`, `OperationalLogFileException`,
`LocalWritePermissionHardener.LocalWritePermissionException` et son sous-type `UnusableAccountException`,
`Utf8BoundedTextBuilder.LimitExceededException`, `StagedCopyUnavailableException` et `WorkspaceBoundaryEscapeException`. Aucune n'est un
refus d'état : leur composant les intercepte, ou elles disent une panne de la machine. Constructeurs, accesseurs et messages sont inchangés.

## Traitements et interactions

Voir la séquence : le cas d'usage clôt le plan en échec, comme aujourd'hui, puis laisse sortir le refus. La plupart des refus précèdent
la publication et laissent l'`ACTIVE` en place. Deux naissent après elle, quand l'état s'écrit : l'état dépassé par un autre écrivain
et la baseline incohérente. Le snapshot de l'appel est alors déjà `ACTIVE` et le reste.

## États et transitions

Sans objet : `IncrementalSyncService#fail` et l'état laissé après un refus ne changent pas.

## Contrats d'interface

OpenAPI : 409 `StateConflict` est déjà déclaré pour `syncProject`. Codes CLI et textes MCP de `sync_project` inchangés.

## Persistance et intégrité

Sans objet : rien de nouveau n'est écrit.

## Transactions, concurrence et idempotence

Sans objet : un écrivain dépassé reçoit toujours `SyncStateConflictException`, avec ses deux révisions.

## Sécurité et isolation

Trois messages nouveaux peuvent atteindre un client HTTP. Ils passent par `BoundaryFailureMessage`, qui remplace par le nom du type un
message qui nomme un emplacement ou dépasse 512 caractères. Ils portent une clé externe, une identité ou un identifiant de snapshot,
jamais une racine. `SnapshotValidationException` ne relaie pas le texte de sa cause, et l'événement n'en donne que le type.

## Gestion des erreurs et reprise

Après une validation en échec, le client relance, puis consulte le journal si l'échec se répète ; après un refus d'identité, il corrige
la source ; après un état dépassé, il relit et relance. Un 500 ne disait aucune de ces conduites.

## Observabilité

Les trois refus ne sont plus comptés dans la famille de trace des erreurs internes HTTP. Une hausse antérieure de ce compteur
pouvait venir d'eux. `ObservedProjectSnapshotPublisher` ajoute à `SNAPSHOT_PUBLISH_FAILED` l'attribut `causeType`, nom simple du type
de la cause quand elle existe : un défaut emballé par `SnapshotValidationException` se distingue ainsi d'une panne du store.

## Performance et stratégie de mesure

Sans objet : aucun appel n'est ajouté.

## Compatibilité, migration et retour arrière

Aucune donnée à migrer. Un client qui réessayait sur 500 doit traiter 409. Retour arrière : revenir au code précédent.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui classe un refus, avant et après ? | Application, CLI, HTTP, MCP | `http-failure-status-mapping` › Un refus nommé par l'application appartient à une famille que les transports classent déjà | `docs/developer/specifications/http-failure-status-mapping.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que devient une collision d'identité pendant une synchronisation ? | Surface, Application, Persistance | `project-synchronization` › Un refus nommé d'une synchronisation est un refus d'état sur chaque surface | `docs/developer/specifications/project-synchronization.md` |
| Activité ou décision | flowchart (activité) | Non applicable : la décision est l'appartenance à une famille, montrée par la vue des classes | | | |
| Domaine et ports | classDiagram (UML) | À quelle famille appartient chaque refus ? | Socle applicatif, Ingestion et publication | `http-failure-status-mapping` › Un refus nommé par l'application appartient à une famille que les transports classent déjà | `docs/developer/specifications/http-failure-status-mapping.md` |
| États | stateDiagram-v2 (UML) | Non applicable : l'état du plan après un refus ne change pas | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : des arêtes des transports vers `identity` et `snapshot` disparaissent, aucune n'apparaît | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun acteur ni commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui classe un refus, avant et après ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant (traits pleins) et cible (pointillés) · Exigences : `http-failure-status-mapping` › Un refus nommé par l'application appartient à une famille que les transports classent déjà

```mermaid
flowchart LR
    six["six refus nommés de l'application"]
    fam["famille IllegalStateException"]
    cli["CliCommandRun : liste de six types"]
    api["MorpheusProjectSyncApiService : liste d'un type"]
    mcp["MorpheusProjectMcpTools : liste de quatre types"]
    e500["500 pour trois types"]
    st["4, 409 ou refus d'outil"]
    six --> cli --> st
    six --> api --> st
    api --> e500
    six --> mcp --> st
    six -.->|"étend"| fam
    fam -.->|"branche déjà écrite de chaque transport"| st
```

Les trois listes et la sortie 500 disparaissent.

### Que devient une collision d'identité pendant une synchronisation ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `project-synchronization` › Un refus nommé d'une synchronisation est un refus d'état sur chaque surface

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client HTTP, script ou agent
    participant Surface as MorpheusProjectSyncApiService, MorpheusProjectCli ou MorpheusProjectMcpTools
    participant UC as ProjectSynchronization
    participant Ident as PersistentEntityIdentityResolver
    participant Store as EntityIdentityStore et SyncStateStore
    participant Classe as MorpheusHttpFailureResponses, CliCommandRun ou McpToolFailure
    Client->>Surface: synchroniser P
    Surface->>UC: synchronize
    UC->>Ident: identités des entités lues
    Ident->>Store: enregistrer une clé
    alt clé déjà revendiquée par une autre identité
        Store-->>Ident: IdentityCollisionException
        Ident-->>UC: refus
        UC->>Store: plan clos en échec
        UC-->>Surface: IdentityCollisionException, une IllegalStateException
        Surface->>Classe: refus
        Classe-->>Client: 409, 4 ou refus d'outil, ACTIVE inchangé
    else identités résolues
        UC-->>Surface: reçu
        Surface-->>Client: reçu
    end
```

### À quelle famille appartient chaque refus ?

Type : classDiagram (UML, classes) · Portée : cible · Exigences : `http-failure-status-mapping` › Un refus nommé par l'application appartient à une famille que les transports classent déjà

```mermaid
classDiagram
    class IllegalStateException {
        état refusé : 4, 409, refus d'outil
    }
    class KnowledgeStoreException {
        store : 4, 409, refus d'outil
    }
    class SyncStateConflictException {
        +expectedRevision() long
        +currentRevision() long
    }
    class IdentityCollisionException
    class IdentityContinuityException
    class SnapshotValidationException
    class PublishedHistoryException
    class PolicyConflictException
    class IncompleteSourceScanException
    IllegalStateException <|-- IncompleteSourceScanException
    IllegalStateException <|.. SyncStateConflictException : cible
    IllegalStateException <|.. IdentityCollisionException : cible
    IllegalStateException <|.. IdentityContinuityException : cible
    IllegalStateException <|.. SnapshotValidationException : cible
    IllegalStateException <|.. PublishedHistoryException : cible
    IllegalStateException <|.. PolicyConflictException : cible
    RuntimeException <|-- KnowledgeStoreException
    RuntimeException <|-- IllegalStateException
```

Les flèches pointillées sont des héritages cibles. `IncompleteSourceScanException` représente les refus déjà rattachés.

## Décisions

### D1 : une famille du JDK, pas un super-type du projet
- **Nature** : [PROPOSITION]
- **Exigences servies** : les deux exigences
- **Choix** : étendre `IllegalStateException`, comme le font déjà `IncompleteSourceScanException`, `ProviderNotPackagedException` et
  `IncompleteProjectReadException`.
- **Alternatives écartées** : un super-type `ApplicationRefusalException` (une branche de plus par transport, et deux façons de dire
  « état refusé ») ; étendre `KnowledgeStoreException` (une collision d'identité n'est pas une panne du store, et `McpCatalogTool`
  la rendrait sans le filtre de frontière) ; compléter la liste HTTP (la prochaine exception referait l'écart).
- **Compromis** : un `catch (IllegalStateException)` futur attraperait ces refus. Un seul est sur leur chemin, celui
  d'`OpenSpecSourceAttribution` : il les laisse passer, et un test le tient.
- **ADR** : non concerné.

### D2 : règle ArchUnit sur la hiérarchie
- **Nature** : [PROPOSITION]
- **Exigences servies** : `http-failure-status-mapping` › Un refus nommé par l'application appartient à une famille que les transports classent déjà
- **Choix** : toute classe de `com.morpheus.application..` assignable à `Throwable`, donc aussi une exception contrôlée, l'est à l'une des
  trois familles, hors liste nommée exacte. L'intention est un héritage compilé : ArchUnit, pas une assertion textuelle.
- **Alternatives écartées** : un test qui instancie chaque refus sur chaque transport seul (il ne voit pas un refus ajouté) ; il est
  écrit aussi, pour les réponses.
- **Compromis** : la règle ne prouve pas que la famille choisie est la bonne ; la revue le lit.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| L'audit compte trois refus rendus en 500 ; avec les providers embarqués, seule la validation du snapshot l'est | `PersistentEntityIdentityResolver` : une collision ou une continuité non établie ne naît que d'une demande de continuité, que ne fait aucun provider embarqué | AUD-ARC-38 | les trois changent de famille ; les documents ne promettent que la validation |
| `SnapshotLifecycleService#validate` emballe tout échec, défaut de code compris, dans `SnapshotValidationException` : il sort en 4 et en 409, sans être compté | `SnapshotLifecycleService`, DATA-0143 | `cli-argument-base`, erreur interne | emballage conservé ; `causeType` le rend visible dans le journal |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un refus nommé d'une synchronisation est un refus d'état sur chaque surface | Collision d'identité par HTTP | `MorpheusApiProjectSyncIntegrationTest#aSyncRefusedForAnIdentityCollisionIsTheDeclaredConflictAndLeavesTheActiveSnapshot` | écrit |
| idem | Chaque refus sur les trois surfaces | `SynchronizationRefusalOnEverySurfaceTest` (`morpheus-architecture-tests`) ; `OpenSpecSpecificationContentReaderTest#aRefusalOfTheIdentityStoreAccusesNoFileOfTheWorkspace` | écrit |
| idem | Refus après la publication | `SynchronizationRefusalOnEverySurfaceTest#aRefusalThatComesAfterThePublicationDoesNotUndoIt` | écrit |
| idem | Échec imprévu | `CliInternalErrorCountTest`, `MorpheusHttpFailureResponsesTest` ; par la synchronisation : `SynchronizationRefusalOnEverySurfaceTest` | existant, complété |
| Un refus nommé par l'application appartient à une famille que les transports classent déjà | Un refus ajouté hors famille | `ApplicationRefusalFamilyArchitectureTest`, violation plantée | écrit |
| idem | Un refus ajouté dans sa famille | `MorpheusHttpFailureResponsesTest`, `CliInternalErrorCountTest` ; `sync_project` : `SynchronizationRefusalOnEverySurfaceTest` | écrit |
| idem | Un code propre garde sa priorité | `OwnContextFailureMappingTest#thePolicyRoutersKeepTheirOwnCodeForAStaleRevision`, `ExtensionRoutesResponseWritingParityTest` | écrit, existant |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/project-synchronization.md` et `docs/developer/specifications/http-failure-status-mapping.md` (vues,
exigence, traçabilité) ; `docs/developer/API.md` §16 ; notes de version.

## Questions ouvertes

Aucune.
