# Enregistrement des identités d'une lecture (`entity-identity-persistence`)

Contrat : [`openspec/specs/entity-identity-persistence/spec.md`](../../../openspec/specs/entity-identity-persistence/spec.md) · Changement `2026-12-30-resolve-new-identities-in-one-transaction` · Relevé du 2026-12-30.

## Objet et périmètre

Quand une publication enregistre les identités que la lecture d'un provider attribue, ce que cet enregistrement coûte et ce
qui arrive quand deux processus attribuent la même clé.

- **Acteurs** : `sync` (CLI, MCP, HTTP) et `composition sync`, par `ProjectSynchronization` et
  `ProjectCompositionSynchronization`.
- **Inclus** : la retenue des identités neuves, leur enregistrement groupé, la course entre deux écrivains.
- **Exclus** : la forme et l'ordre des identités ([`domain-identity-generation`](domain-identity-generation.md)) ; la
  lecture qui n'écrit rien (`ReadOnlyEntityIdentityResolver`) ; la purge des liaisons.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Les identités neuves d'une lecture sont enregistrées en une transaction | un lot avant la publication ; le nombre de transactions ne dépend pas du nombre d'identités | `[EXIGENCE]` |
| R2 | Une lecture refusée n'enregistre aucune identité | refus de lecture ou échec du lot : aucune liaison, `ACTIVE` en place | `[EXIGENCE]` |
| R3 | La liaison enregistrée la première fait autorité | rien du lot n'est écrit, la lecture est refaite une fois, puis refusée | `[EXIGENCE]` |

## Comportement détaillé

### La lecture et son lot (R1, R2)

`[EXISTANT VÉRIFIÉ]` `PersistentEntityIdentityResolver.readAndRecord(store, lecture)` remet à la lecture un résolveur neuf, confiné au fil qui exécute la lecture.
Pour chaque clé, il rend l'identité que la lecture retient déjà, sinon celle du store, sinon une identité générée qu'il
retient. Une continuité déclarée (`continueIdentity`) est retenue de la même façon. La lecture faite et jugée
publiable, `EntityIdentityStore#putAll` enregistre les identités retenues, dans l'ordre de leur génération ; sans identité
neuve, le store n'est pas appelé. `putAll` est tout ou rien : le store SQLite l'écrit en une transaction
(`SqliteTransactionRunner`), le store mémoire contrôle tout le lot avant d'écrire. Le lot précède `publishFull` : un contenu
n'est publié que si chacune de ses identités est enregistrée.

| Interruption | Identités | Snapshot |
|---|---|---|
| lecture refusée | aucune | `ACTIVE` précédent |
| enregistrement en échec | aucune | `ACTIVE` précédent, plan clos en échec |
| après l'enregistrement, avant ou pendant la publication | toutes, reprises à l'essai suivant | `ACTIVE` précédent |

C'est la seule écriture : le port ne porte que `find` et `putAll`, et seul le résolveur d'une lecture appelle `putAll` en
production (`IdentityBatchArchitectureTest`).

### La course entre deux écrivains (R3)

`[EXISTANT VÉRIFIÉ]` Une clé est faite du provider, du type et de l'identifiant externe, sans projet : deux projets peuvent la
partager. La clé primaire de `entity_identity_bindings` arbitre. Quand `putAll` trouve une clé du lot liée à une autre
identité, il lève `IdentityCollisionException` et n'écrit rien ; le contenu construit, qui porte l'identité perdante, est
jeté et la lecture refaite avec les liaisons enregistrées. Une seconde course perdue refuse la publication par une
`IdentityCollisionException` qui nomme la clé : un refus d'état sur chaque surface
([`project-synchronization`](project-synchronization.md), R5).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Qui retient et qui écrit les identités ? | Ingestion et publication, Providers et plugins, Persistance | R1 | [ci-dessous](#qui-retient-et-qui-écrit-les-identités-) |
| Séquence nominale et refus | sequenceDiagram (UML) | Que se passe-t-il de la lecture à l'enregistrement, et sur une course perdue ? | cas d'usage, résolveur, provider, store | R3 | [ci-dessous](#que-se-passe-t-il-de-la-lecture-à-lenregistrement-et-sur-une-course-perdue-) |
| Domaine et ports | classDiagram (UML) | Quelle opération le port porte-t-il ? | Ingestion et publication, Persistance | R2 | [ci-dessous](#quelle-opération-le-port-porte-t-il-) |

Non applicables : activité (les branches sont celles de la séquence) ; états (une liaison n'a pas de cycle de vie) ;
persistance (aucun schéma propre à cette capacité) ; paquets, cas d'utilisation, déploiement et contexte (aucune dépendance,
commande, processus ni système externe en jeu).

### Qui retient et qui écrit les identités ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R1.

```mermaid
flowchart LR
    uc["ProjectSynchronization et ProjectCompositionSynchronization"] -->|"readAndRecord"| entry["PersistentEntityIdentityResolver"]
    entry -->|"remet au provider"| reading["résolveur d'une lecture"]
    provider["SpecificationContentReader du provider"] -->|"resolve, continueIdentity"| reading
    reading -->|"find, par clé"| port{{"port EntityIdentityStore"}}
    reading -.->|"putAll, une fois"| port
    port --> sqlite["SqliteEntityIdentityStore"]
    port --> memory["store mémoire"]
    sqlite -.-> runner["SqliteTransactionRunner"]
```

Trait plein : pendant la lecture. Trait pointillé vers le port : après la lecture.

### Que se passe-t-il de la lecture à l'enregistrement, et sur une course perdue ?

Type : sequenceDiagram (UML) · Existant vérifié · Exigence R3.

```mermaid
sequenceDiagram
    autonumber
    participant S as Cas d'usage de synchronisation
    participant R as PersistentEntityIdentityResolver
    participant P as Provider
    participant I as EntityIdentityStore
    S->>R: readAndRecord(store, lecture)
    loop une lecture, puis une relecture au plus
        R->>P: lecture, avec le résolveur d'une lecture
        P->>R: résolution de chaque clé
        R->>I: find
        break lecture refusée
            P-->>R: refus nommé, rien d'enregistré
            R-->>S: le même refus
        end
        P-->>R: contenu lu
        R->>I: putAll des identités neuves
        break lot accepté
            R-->>S: contenu lu, puis publication
        end
        I-->>R: IdentityCollisionException, lot annulé
    end
    opt les deux lots refusés
        R-->>S: IdentityCollisionException, rien publié
    end
```

### Quelle opération le port porte-t-il ?

Type : classDiagram (UML) · Existant vérifié · Exigence R2.

```mermaid
classDiagram
    class EntityIdentityResolver {
        <<interface>>
        +resolve(ProviderId, String, String) DomainIdentity
        +continueIdentity(ProviderId, String, String, String) DomainIdentity
    }
    class EntityIdentityStore {
        <<interface>>
        +find(EntityIdentityKey) Optional
        +putAll(Collection)
    }
    class PersistentEntityIdentityResolver {
        +readAndRecord(EntityIdentityStore, Function) T$
    }
    class PendingIdentities {
        résolveur d'une lecture
    }
    PersistentEntityIdentityResolver ..> PendingIdentities
    PendingIdentities ..|> EntityIdentityResolver
    PendingIdentities --> EntityIdentityStore
    SqliteEntityIdentityStore ..|> EntityIdentityStore
    MemorySpecificationKnowledgeStore ..|> EntityIdentityStore
```

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Les identités neuves tiennent en mémoire jusqu'à la fin de la lecture, dans la limite des budgets de
  lecture du provider.
- `[EXISTANT VÉRIFIÉ]` Seule l'écriture est groupée : le résolveur d'une lecture publiée, comme
  `ReadOnlyEntityIdentityResolver`, cherche chaque clé par une requête `find` séparée.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Preuve |
|---|---|---|---|
| R1 | Première synchronisation | composants | `SqliteEntityIdentityBatchCostTest#aFirstSynchronizationRecordsItsIdentitiesInOneTransactionWhateverTheirNumber`, `ProjectCompositionSynchronizationTest#theIdentitiesOfEveryProviderAreRecordedInOneBatch` |
| R1 | Seconde synchronisation avec un élément neuf | composants | `SqliteEntityIdentityBatchCostTest#aSecondSynchronizationWritesOnlyTheNewBindingAndKeepsEveryIdentity` |
| R1 | Aucune identité neuve | composants | `SqliteEntityIdentityBatchCostTest#aForcedSynchronizationWithoutANewIdentityOpensNoIdentityTransaction` |
| R1 | Une même clé demandée deux fois | séquence | `PersistentEntityIdentityResolverTest#aKeyAskedTwiceByAReadGetsOneIdentityAndOneBinding` |
| R2 | Source rejetée | séquence | `SqliteEntityIdentityBatchCostTest#aRejectedSourceRecordsNoIdentityInSqliteOrInMemory` |
| R2 | Échec au milieu de l'enregistrement | classes | `SqliteEntityIdentityStoreTest#aBatchThatFailsOnItsLastBindingLeavesNone`, `ProjectSynchronizationTest#aBatchThatCannotBeRecordedPublishesNothingAndClosesThePlanInFailure` |
| R3 | Course perdue une fois | séquence | `PersistentEntityIdentityResolverTest#aRaceLostOnceReadsAgainWithTheRecordedBinding`, `SqliteEntityIdentityStoreTest#theSecondOfTwoConnectionsReadsAgainAndKeepsTheFirstBinding` |
| R3 | Course perdue deux fois | séquence | `PersistentEntityIdentityResolverTest#aRaceLostTwiceIsRefusedWithoutAThirdRead`, `ProjectSynchronizationTest#aRaceLostTwicePublishesNothing` |

## Sources

- ADR : [DATA-0168](../../architecture/adr/DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) (clé scopée, un lot par
  publication), [DATA-0194](../../architecture/adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md).
- Budget : « première publication avec identités persistantes »,
  [M19](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md).
