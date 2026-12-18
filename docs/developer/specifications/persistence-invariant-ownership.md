# Propriété des invariants de persistance (`persistence-invariant-ownership`)

Spec de référence : changement `decide-each-persistence-invariant-once-outside-the-stores` (spec principale à
l'archivage ;
[`openspec/changes/decide-each-persistence-invariant-once-outside-the-stores/specs/persistence-invariant-ownership/spec.md`](../../../openspec/changes/decide-each-persistence-invariant-once-outside-the-stores/specs/persistence-invariant-ownership/spec.md))
· Relevé du 2026-12-18.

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

### Qui décide une règle, et qui la demande ?

Exigences R1, R2.

```mermaid
flowchart LR
    T[type qui porte la donnée<br/>décide la règle] --> MS[store mémoire<br/>appelle]
    T --> SS[store SQLite<br/>appelle]
    MS --> E1[existence, révision, collision<br/>propres au stockage]
    SS --> E2[existence, révision, collision<br/>propres au stockage]
    G[PersistenceInvariantOwnershipTest] -.lit les littéraux des deux.-> MS
    G -.-> SS
```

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
| R1 | Une observation de fraîcheur qui recule | D1, D3 | 5.1, 5.2 | [`PortfolioObservationRefusalTest`](../../../morpheus-domain/src/test/java/com/morpheus/domain/portfolio/PortfolioObservationRefusalTest.java)`#anObservationOlderThanThePreviousOneIsRefusedAndAnEqualOrNewerOneIsAccepted` |
| R1 | Un remplacement de vue qui saute une révision | D1, D3 | 4.1, 4.2 | [`SavedViewPersistenceInvariantsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/query/saved/SavedViewPersistenceInvariantsTest.java), `SavedViewPersistenceParityTest` |
| R1 | Une complétion de synchronisation avant sa tentative | D1, D3 | 5.1, 5.2 | [`SyncPersistenceInvariantsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/SyncPersistenceInvariantsTest.java), [`SyncStatePersistenceParityTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SyncStatePersistenceParityTest.java) |
| R1 | Les contrôles de politiques | D1, D3 | 3.1, 3.2 | [`PolicyPersistenceInvariantsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/policy/PolicyPersistenceInvariantsTest.java), `PolicyPersistenceParityTest` |
| R1 | Les contrôles de connaissance de spécification | D1, D3 | 7.2, 7.3 | [`KnowledgeStorePersistenceInvariantsTest`](../../../morpheus-application/src/test/java/com/morpheus/application/store/KnowledgeStorePersistenceInvariantsTest.java) |
| R1 | Les deux textes de résultat de cycle de vie | D3 | 6.1, 6.2 | [`ControlledChangeLifecycleMutationServiceTest`](../../../morpheus-application/src/test/java/com/morpheus/application/lifecycle/mutation/ControlledChangeLifecycleMutationServiceTest.java)`#theTwoSuccessReasonsOfAPersistenceResultAreWrittenByItsType` |
| R2 | Une règle copiée dans les deux stores | D2 | 2.1 | `PersistenceInvariantOwnershipTest#everyMessageBothStoresWriteIsStorageOwnedOrAwaitingItsMove`, `#aMessageCopiedIntoAMemoryStoreAndItsTwinIsRefusedByNamingBothFiles` |
| R2 | Un refus que seul le stockage décide | D2, D3 | 2.1 | `PersistenceInvariantOwnershipTest#everyStorageOwnedRefusalIsStillWrittenByBothStores` |
| R3 | Un refus remonté sort de la liste | D2 | 2.1 | `PersistenceInvariantOwnershipTest#theRefusalsAwaitingTheirMoveAreExactlyThoseBothStoresStillWrite` |
| R3 | Une liste plus longue que son plafond | D2 | 2.1 | `PersistenceInvariantOwnershipTest#theListOfRefusalsAwaitingTheirMoveEqualsItsCeiling` |

## Sources

- Changement OpenSpec : `decide-each-persistence-invariant-once-outside-the-stores` (constat `AUD-QUA-33` de l'audit du
  17/11/2026).
- Précédent : [`policy-store-refusals.md`](policy-store-refusals.md) (ordre des contrôles d'un store) et
  [`requirement-page-reads.md`](requirement-page-reads.md) (validation portée par le port).
- Règle : `.claude/rules/architecture.md`, section « Les contrôles de persistance ont un propriétaire ».
