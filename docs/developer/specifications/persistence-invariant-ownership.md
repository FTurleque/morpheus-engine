# Propriété des invariants de persistance (`persistence-invariant-ownership`)

Spec de référence : changement `decide-each-persistence-invariant-once-outside-the-stores` (spec principale à
l'archivage ;
[`openspec/changes/decide-each-persistence-invariant-once-outside-the-stores/specs/persistence-invariant-ownership/spec.md`](../../../openspec/changes/decide-each-persistence-invariant-once-outside-the-stores/specs/persistence-invariant-ownership/spec.md))
· Relevé du 2026-12-18.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Une règle de persistance qu'on peut décider sans le stockage est écrite une fois, par le type qui porte la donnée, et
demandée par les deux stores ; un store ne garde que ce que seul le stockage sait : une ligne absente, une révision
périmée ou un état concurrent, une collision d'identité ou d'unicité, une séquence épuisée. Un test d'architecture
refuse qu'un message de refus soit écrit à l'identique dans un store mémoire et dans son jumeau SQLite sans que le
stockage en soit la raison.

- **Acteurs** : le mainteneur qui fait évoluer une règle de persistance ; l'auteur d'un store tiers ; les stores
  `MemoryPolicyPackStore`, `MemorySavedViewStore`, `MemoryPortfolioStore`, `MemorySyncStateStore`,
  `MemoryChangeLifecycleMutationStore`, `MemorySnapshotBusinessContentStore`, `MemorySpecificationKnowledgeStore` et leurs
  jumeaux SQLite.
- **Inclus** : les contrôles remontés (politiques, vues enregistrées, fraîcheur de portfolio, état de synchronisation,
  résultat de cycle de vie, contenu métier, connaissance de spécification), le gate textuel et ses deux listes.
- **Exclus** : l'ordre des contrôles d'un store (inchangé, voir `policy-store-refusals.md`), les messages propres au
  stockage, tout changement de message, de type d'exception ou de surface publique.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A storage-independent invariant SHALL give the same refusal in both stores | même type d'exception et même message dans les deux stores, rien d'écrit | `[EXIGENCE]` |
| R2 | A storage-independent refusal SHALL NOT be written in a store | le build échoue sur un message commun aux deux stores qui n'est ni propre au stockage ni en attente | `[EXIGENCE]` |
| R3 | The refusals awaiting their move SHALL only decrease | la liste en attente égale la mesure, dans les deux sens, et sa taille égale son plafond | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Où vit un contrôle remonté : dans une méthode du type qui porte la donnée. Quand le store lit la
donnée, il la passe en argument (la ligne courante en `Optional`, le compte d'une portée) : le store lit, le type décide.

| Famille | Type qui décide | Contrôles remontés |
|---|---|---|
| politiques | `PolicyPack.Definition`, `PolicyBudgets`, `PolicyConfiguration` (`Activation`, `Override`, cible et version d'audit) | pas de révision et de version, budgets de paquets actifs et de surcharges, identité d'un remplacement, paquet actif avant une surcharge |
| vues enregistrées | `SavedViewDefinition`, `QueryBudgets` | budget, identité de la version, pas de révision, portée immuable |
| portfolio | `PortfolioFreshness` (domaine) | une observation ne recule pas |
| synchronisation | `ProjectSyncState`, `SourceArchiveRecord` | bornes `completedAt`, `attemptedAt`, `lastObservedChangeAt`, archive du même projet |
| cycle de vie | `ChangeLifecycleMutationPersistenceResult` | les deux textes de résultat |
| contenu métier | `SnapshotBusinessContent`, `SnapshotSpecificationVersionBinding` | liaison à une version de spécification, appartenance au projet |
| connaissance | `SpecificationKnowledgeStore`, `VersionedRequirementStore` (méthodes statiques du port) | états réservés à l'activation, prédécesseur du même projet, version liée au snapshot |

- **Le gate** : `PersistenceInvariantOwnershipTest`
  ([source](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PersistenceInvariantOwnershipTest.java))
  lit les littéraux d'au moins 25 caractères des sources principales de `com.morpheus.store.memory` et de
  `com.morpheus.store.sqlite.adapter` (commentaires et blocs de texte écartés ; un fragment de concaténation est trop
  court pour compter) et retient ceux que les deux côtés écrivent. Chacun doit être dans `STORAGE_OWNED`, table de
  faits des refus propres au stockage avec leur catégorie, ou dans `AWAITING_A_MOVE`, liste de dette exacte.
- **La liste de dette** : vide. `AWAITING_A_MOVE_CEILING` vaut 0 et le test le compare à la taille de la liste. Les
  listes nomment des messages, pas des classes : `ProductionClassListsArchitectureTest` ne les régit pas.
- **Ce que le gate ne voit pas** : une règle réécrite avec un message différent dans chaque store, ou un message de moins
  de 25 caractères. Les tests de parité (`SyncStatePersistenceParityTest`, `PortfolioPersistenceParityTest`,
  `SavedViewPersistenceParityTest`, `PolicyPersistenceParityTest`) comparent ce que chaque store répond.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui décide une règle, et qui la demande ? | Domaine ; Gouvernance et portefeuille ; Requêtes et analyse ; Ingestion et publication ; Socle applicatif ; Persistance ; Gates et preuves | R1, R2 | [ci-dessous](#qui-décide-une-règle-et-qui-la-demande-) |
| Séquence | sequenceDiagram | Que répond le store SQLite au remplacement d'une vue enregistrée ? | Requêtes et analyse ; Persistance | R1 | [ci-dessous](#que-répond-le-store-sqlite-au-remplacement-dune-vue-enregistrée-) |
| Classes | classDiagram | Quelle valeur lue le store remet-il au type qui décide ? | Domaine ; Gouvernance et portefeuille ; Requêtes et analyse ; Ingestion et publication ; Persistance | R1 | [ci-dessous](#quelle-valeur-lue-le-store-remet-il-au-type-qui-décide-) |
| Activité | flowchart (activité, adaptation UML) | Quand le gate refuse-t-il un message de refus ? | Gates et preuves ; Persistance | R2, R3 | [ci-dessous](#quand-le-gate-refuse-t-il-un-message-de-refus-) |

Non applicables : états (la règle porte sur une écriture, aucun cycle de vie n'est défini ici) ; persistance (aucune table ni
colonne ne porte la règle) ; paquets (les stores dépendent déjà de l'application et du domaine, `LayerDependencyTest` le
tient) ; cas d'utilisation (aucune surface publique) ; déploiement et contexte (aucun nœud ni système externe).

### Qui décide une règle, et qui la demande ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph STO["Persistance (adaptateurs)"]
        MS["stores com.morpheus.store.memory"]
        SS["stores com.morpheus.store.sqlite.adapter"]
    end
    subgraph DOM["Domaine"]
        PF["PortfolioFreshness"]
    end
    subgraph APP["Application"]
        POL["PolicyPack.Definition, PolicyBudgets,<br/>PolicyConfiguration"]
        VUE["SavedViewDefinition, QueryBudgets"]
        SYN["ProjectSyncState, SourceArchiveRecord"]
        SBC["SnapshotBusinessContent,<br/>SnapshotSpecificationVersionBinding"]
        PRT["ports SpecificationKnowledgeStore,<br/>VersionedRequirementStore<br/>(méthodes statiques)"]
        LIF["ChangeLifecycleMutationPersistenceResult"]
    end
    G["PersistenceInvariantOwnershipTest"]
    MS -->|demande la règle| DOM
    MS -->|demande la règle| APP
    SS -->|demande la règle| DOM
    SS -->|demande la règle| APP
    G -.->|lit les littéraux| MS
    G -.->|lit les littéraux| SS
```

- Un trait plein est un appel de production : les deux stores demandent la même méthode au même type, qui lève
  l'exception et porte le message.
- Un trait pointillé est une lecture de source par le gate, qui ne dépend pas des stores.
- Chaque store garde la ligne absente, la révision périmée, la collision et la séquence épuisée : ces refus restent écrits
  des deux côtés et sont déclarés dans `STORAGE_OWNED`.

### Que répond le store SQLite au remplacement d'une vue enregistrée ?

Type : sequenceDiagram · Existant vérifié · Exigence R1.

```mermaid
sequenceDiagram
    participant A as SavedViewService
    participant S as SqliteSavedViewStore
    participant D as SavedViewDefinition
    participant B as saved_views, saved_view_versions
    A->>S: compareAndSet(id, expectedRevision, replacement, version)
    S->>D: replacement.requireReplacementOf(id, version)
    S->>D: replacement.requireNextRevision(expectedRevision, version)
    alt identité différente, ou révision qui n'avance pas d'un
        D-->>A: IllegalArgumentException, rien écrit
    else remplacement cohérent
        S->>B: find(id)
        alt ligne absente
            S-->>A: EntityNotFoundException (propre au stockage)
        else ligne lue
            S->>D: before.requireSameScopeAs(replacement)
            alt portée changée
                D-->>A: IllegalArgumentException, rien écrit
            else même portée
                S->>B: UPDATE ... WHERE id = ? AND revision = ?
                alt aucune ligne modifiée
                    S-->>A: SavedViewConflictException (propre au stockage)
                else une ligne modifiée
                    S->>B: INSERT de la version, même transaction
                    S-->>A: replacement
                end
            end
        end
    end
```

- Les trois refus `IllegalArgumentException` viennent de `SavedViewDefinition` ; les deux autres ne peuvent venir que du
  stockage.
- `MemorySavedViewStore` demande les mêmes trois méthodes, mais après avoir contrôlé la présence de la ligne et sa
  révision : une écriture qui enfreint plusieurs règles à la fois peut donc recevoir un refus différent des deux stores.
- `SavedViewService` construit lui-même la révision suivante : ces refus protègent le port contre un autre appelant.

### Quelle valeur lue le store remet-il au type qui décide ?

Type : classDiagram · Existant vérifié · Exigence R1.

```mermaid
classDiagram
    class PortfolioFreshness {
        <<record>>
        +requireNotBefore(Optional~PortfolioFreshness~ previous)
    }
    class SavedViewDefinition {
        <<record>>
        +requireReplacementOf(SavedViewId, SavedViewVersion)
        +requireNextRevision(long expectedRevision, SavedViewVersion)
        +requireSameScopeAs(SavedViewDefinition replacement)
    }
    class QueryBudgets {
        +requireRoomForSavedView(long savedViewsInScope)$
        +savedViewBudgetExceeded()$ IllegalStateException
    }
    class PolicyBudgets {
        +requireRoomForActivation(long activationsInScope)$
        +requireRoomForOverride(long overridesInScope)$
        +activePackBudgetExceeded()$ IllegalArgumentException
        +overrideBudgetExceeded()$ IllegalArgumentException
    }
    class ProjectSyncState {
        <<record>>
        +requireCompletionBounds(Instant attemptedAt, Instant completedAt, Optional~Instant~ lastObservedChangeAt)$
    }
    class MemoryPortfolioStore
    class SqlitePortfolioStore
    class MemorySavedViewStore
    class SqliteSavedViewStore
    class MemoryPolicyPackStore
    class SqlitePolicyPackStore
    class MemorySyncStateStore
    class SqliteSyncStateStore
    MemoryPortfolioStore ..> PortfolioFreshness : observation stockée
    SqlitePortfolioStore ..> PortfolioFreshness : observation stockée
    MemorySavedViewStore ..> SavedViewDefinition : ligne courante
    SqliteSavedViewStore ..> SavedViewDefinition : ligne courante
    MemorySavedViewStore ..> QueryBudgets : compte de la portée
    SqliteSavedViewStore ..> QueryBudgets : refus constaté après l'INSERT
    MemoryPolicyPackStore ..> PolicyBudgets : compte de la portée
    SqlitePolicyPackStore ..> PolicyBudgets : refus constaté après l'écriture
    MemorySyncStateStore ..> ProjectSyncState : instants reçus
    SqliteSyncStateStore ..> ProjectSyncState : instants reçus
```

- La vue montre quatre familles sur sept ; le tableau de « Comportement détaillé » les donne toutes.
- Une méthode `require…` reçoit la valeur déjà lue et refuse avant l'écriture.
- Un budget a deux entrées pour un seul message : le store mémoire compte puis demande, le store SQLite borne le compte
  dans son écriture et demande seulement l'exception à lever.

### Quand le gate refuse-t-il un message de refus ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R2, R3.

```mermaid
flowchart TD
    A["littéraux d'au moins 25 caractères<br/>des sources des deux stores"] --> B{"écrit des deux côtés ?"}
    B -- non --> C{"nommé par STORAGE_OWNED<br/>ou AWAITING_A_MOVE ?"}
    C -- oui --> X1["échec : entrée périmée à retirer"]
    C -- non --> OK["admis"]
    B -- oui --> D{"dans STORAGE_OWNED ?"}
    D -- oui --> E{"aussi dans AWAITING_A_MOVE ?"}
    E -- oui --> X2["échec : une seule des deux listes"]
    E -- non --> OK
    D -- non --> F{"dans AWAITING_A_MOVE ?"}
    F -- non --> X3["échec : message et fichiers nommés"]
    F -- oui --> H{"taille de la liste égale<br/>à AWAITING_A_MOVE_CEILING ?"}
    H -- non --> X4["échec : liste et plafond nommés"]
    H -- oui --> OK
```

- La liste `AWAITING_A_MOVE` est vide et son plafond nul : un message commun est donc soit propre au stockage, soit refusé.
- Le contrôle du plafond est un test à part, qui s'exécute même quand la liste est vide.
- Une entrée périmée échoue dans les deux listes, avec un message distinct pour chacune.

## Écarts et questions ouvertes

- Écart avec la décision du mainteneur : le plafond de la liste de dette devait entrer dans
  `config/debt-counter-ratchets.properties`. Le gate `ProductionClassListsArchitectureTest` exige que les clés de ce
  fichier soient exactement les compteurs de dette déclarés dans `KINDS`, chacun nommé par un ADR accepté ; une liste de
  messages sans ADR (décision Q4) n'y entre pas. Le plafond est donc la constante `AWAITING_A_MOVE_CEILING` du test,
  qui vaut 0.
- `[EXISTANT VÉRIFIÉ]` Les deux stores contrôlent encore dans des ordres différents pour une même opération (la
  comparaison-et-remplacement d'une vue enregistrée, par exemple) : hors périmètre, chaque store garde son ordre.
- Preuve manquante : la vérification de tout le réacteur (`./mvnw clean verify`) n'est pas relancée par ce lot ; elle
  relève de la phase suivante.

## Traçabilité

Tests sous `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/` sauf mention.

| Exigence | Scénario | Conception ou diagramme | Tâche | Preuve |
|---|---|---|---|---|
| R1 | Une observation de fraîcheur qui recule | D1, D3 ; vue de classes | 5.1, 5.2 | [`PortfolioObservationRefusalTest`](../../../morpheus-domain/src/test/java/com/morpheus/domain/portfolio/PortfolioObservationRefusalTest.java)`#anObservationOlderThanThePreviousOneIsRefusedAndAnEqualOrNewerOneIsAccepted` |
| R1 | Un remplacement de vue qui saute une révision | D1, D3 ; séquence, vue de classes | 4.1, 4.2 | [`SavedViewPersistenceInvariantsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/query/saved/SavedViewPersistenceInvariantsTest.java), `SavedViewPersistenceParityTest` |
| R1 | Une complétion de synchronisation avant sa tentative | D1, D3 ; vue de classes | 5.1, 5.2 | [`SyncPersistenceInvariantsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/SyncPersistenceInvariantsTest.java), [`SyncStatePersistenceParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SyncStatePersistenceParityTest.java) |
| R1 | Les contrôles de politiques | D1, D3 ; vue de classes | 3.1, 3.2 | [`PolicyPersistenceInvariantsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/policy/PolicyPersistenceInvariantsTest.java), `PolicyPersistenceParityTest` |
| R1 | Les contrôles de connaissance de spécification | D1, D3 ; vue de composants | 7.2, 7.3 | [`KnowledgeStorePersistenceInvariantsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/store/KnowledgeStorePersistenceInvariantsTest.java) |
| R1 | Les deux textes de résultat de cycle de vie | D3 ; vue de composants | 6.1, 6.2 | [`ControlledChangeLifecycleMutationServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/lifecycle/mutation/ControlledChangeLifecycleMutationServiceTest.java)`#theTwoSuccessReasonsOfAPersistenceResultAreWrittenByItsType` |
| R2 | Une règle copiée dans les deux stores | D2 ; vue d'activité | 2.1 | `PersistenceInvariantOwnershipTest#everyMessageBothStoresWriteIsStorageOwnedOrAwaitingItsMove`, `#aMessageCopiedIntoAMemoryStoreAndItsTwinIsRefusedByNamingBothFiles` |
| R2 | Un refus que seul le stockage décide | D2, D3 ; vue d'activité | 2.1 | `PersistenceInvariantOwnershipTest#everyStorageOwnedRefusalIsStillWrittenByBothStores` |
| R3 | Un refus remonté sort de la liste | D2 ; vue d'activité | 2.1 | `PersistenceInvariantOwnershipTest#theRefusalsAwaitingTheirMoveAreExactlyThoseBothStoresStillWrite` |
| R3 | Une liste plus longue que son plafond | D2 ; vue d'activité | 2.1 | `PersistenceInvariantOwnershipTest#theListOfRefusalsAwaitingTheirMoveEqualsItsCeiling` |

## Sources

- Changement OpenSpec : `decide-each-persistence-invariant-once-outside-the-stores` (constat `AUD-QUA-33` de l'audit du
  17/11/2026).
- Précédent : [`policy-store-refusals.md`](policy-store-refusals.md) (ordre des contrôles d'un store) et
  [`requirement-page-reads.md`](requirement-page-reads.md) (validation portée par le port).
- Règle : `.claude/rules/architecture.md`, section « Les contrôles de persistance ont un propriétaire ».
