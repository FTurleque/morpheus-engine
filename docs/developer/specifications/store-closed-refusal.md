# Refus d'un store SQLite fermé (`store-closed-refusal`)

Spec de référence : [`openspec/specs/store-closed-refusal/spec.md`](../../../openspec/specs/store-closed-refusal/spec.md)
· Relevé du 2026-11-04 sur `2913fc30` · Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Un store SQLite utilisé après sa fermeture refuse toute opération de la même façon, pour qu'un appelant traite un
store fermé par une seule règle.

- **Acteurs** : les douze stores de `com.morpheus.store.sqlite.adapter` ; les appelants des transports, qui
  rattrapent `KnowledgeStoreException` (`MorpheusHttpFailureResponses`, `McpCatalogTool`, `CliCommandRun`).
- **Inclus** : le type du refus, son message, l'absence de cause, l'ordre (avant tout accès à la base et avant la
  validation des arguments), l'idempotence de `close()`.
- **Exclus** : les stores mémoire (sans `close()`), le runtime d'opération fermé (voir la section Écarts).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A closed SQLite store refuses every operation as a storage failure | `KnowledgeStoreException` nommant le store fermé, sans cause, avant la base ; même refus pour tous les stores ; double fermeture sans effet | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Chacun des douze stores déclare une méthode privée `ensureOpen()` qui lève
`new KnowledgeStoreException("SQLite <nom> store is closed")` (message sans cause). Messages relevés dans les sources :

| Store | Message |
|---|---|
| `SqliteChangeLifecycleMutationStore` | `SQLite lifecycle mutation store is closed` |
| `SqliteCompositionStateStore` | `SQLite composition state store is closed` |
| `SqliteEntityIdentityStore` | `SQLite entity identity store is closed` |
| `SqliteExternalReferenceStore` | `SQLite external reference store is closed` |
| `SqlitePolicyPackStore` | `SQLite policy-pack store is closed` |
| `SqlitePortfolioStore` | `SQLite portfolio store is closed` |
| `SqliteSavedViewStore` | `SQLite saved-view store is closed` |
| `SqliteSnapshotBusinessContentStore` | `SQLite snapshot business content store is closed` |
| `SqliteSpecificationKnowledgeStore` | `SQLite knowledge store is closed` |
| `SqliteSyncStateStore` | `SQLite synchronization state store is closed` |
| `SqliteTraceabilityStore` | `SQLite traceability store is closed` |
| `SqliteVersionedRequirementStore` | `SQLite versioned requirement store is closed` |

`[EXISTANT VÉRIFIÉ]` Le test appelle les opérations avec des arguments `null` : la garde passe avant la validation,
sinon un `NullPointerException` ferait échouer le test. `close()` appelé deux fois ne lève rien.

`[EXISTANT VÉRIFIÉ]` Les transports rattrapent `KnowledgeStoreException` comme échec de stockage :
`MorpheusHttpFailureResponses` (`409 STATE_CONFLICT`, table unique des échecs HTTP que `MorpheusHttpServer` appelle),
`McpCatalogTool` (`catch (IllegalArgumentException | KnowledgeStoreException …)`) et `CliCommandRun` (code de sortie
`STATE_ERROR`).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart | Qui lève le refus, et qui le traduit pour l'appelant ? | Persistance ; Socle applicatif ; CLI et câblage ; Serveur MCP ; API HTTP locale et distante | R1 | ci-dessous |
| Séquence | sequenceDiagram | Que traverse un appel, store ouvert puis store fermé ? | Persistance | R1 | ci-dessous |
| États | stateDiagram-v2 | Que devient un appel fait après `close()` ? | Persistance | R1 | ci-dessous |

Non applicables : activité (aucun gate ni script propre : le recensement est une boucle de test) ; classes (chaque store porte sa
propre garde privée, aucun type commun ne la déclare) ; persistance (le refus précède tout accès à une table) ; paquets
(voir [`sqlite-store-packages`](sqlite-store-packages.md)) ; cas d'utilisation, contexte et déploiement (aucun acteur
externe ni nœud).

### Qui lève le refus, et qui le traduit pour l'appelant ?

Type : diagramme de composants (flowchart) · Existant vérifié dans les stores de `com.morpheus.store.sqlite.adapter`,
`MorpheusHttpFailureResponses`, `McpCatalogTool` et `CliCommandRun` · Exigence R1.

```mermaid
flowchart LR
    subgraph persistance["Persistance"]
        runtime["SqliteOperationRuntime"]
        stores["douze stores Sqlite…Store, garde ensureOpen()"]
    end
    subgraph socle["Socle applicatif"]
        ports{{"ports de l'application"}}
        refus["KnowledgeStoreException"]
    end
    http["MorpheusHttpFailureResponses : 409 STATE_CONFLICT"]
    mcp["McpCatalogTool : erreur d'outil"]
    cli["CliCommandRun : STATE_ERROR"]
    runtime -->|"close(), du dernier store au premier"| stores
    stores -->|"implémentent"| ports
    stores -->|"lèvent, sans cause"| refus
    refus --> http
    refus --> mcp
    refus --> cli
```

Chaque store porte sa propre garde ; le type du refus, déclaré par l'application, est commun. Un transport le traite donc
par la branche qui traite déjà un échec de stockage, sans connaître SQLite.

### Que traverse un appel, store ouvert puis store fermé ?

Type : diagramme de séquence · Existant vérifié dans `SqliteSavedViewStore`, dont la garde a la même forme dans les
douze stores · Exigence R1.

```mermaid
sequenceDiagram
    participant A as Appelant
    participant S as Store SQLite
    participant C as Connexion logique
    A->>S: opération(arguments)
    S->>S: ensureOpen()
    S->>S: valider les arguments
    S->>C: préparer et exécuter
    C-->>S: lignes
    S-->>A: résultat
    A->>S: close()
    S->>C: close()
    A->>S: opération(arguments)
    S->>S: ensureOpen()
    S-->>A: KnowledgeStoreException, le store nommé est fermé, sans cause
    Note over S,C: ni validation des arguments ni accès à la connexion
    A->>S: close()
    S-->>A: sans effet
```

La garde est la première instruction de l'opération : le même refus revient quels que soient les arguments, valides ou
non.

### Que devient un appel fait après `close()` ?

Type : machine à états · Existant vérifié dans les douze stores et par `SqliteClosedStoreRefusalTest` · Exigence R1.

```mermaid
stateDiagram-v2
    [*] --> Ouvert
    Ouvert --> Ouvert: opération exécutée
    Ouvert --> Ouvert: close en échec, KnowledgeStoreException, réessayable
    Ouvert --> Ferme: close
    Ferme --> Ferme: second close sans effet
    Ferme --> Ferme: opération refusée par KnowledgeStoreException, sans cause
    Ferme --> [*]
```

L'état fermé est définitif : aucun store ne se rouvre. Une fermeture dont la connexion échoue laisse le store ouvert
(`closed` n'est posé qu'après), donc une seconde fermeture est retentée et non ignorée.

## Écarts et questions ouvertes

- **Preuve partielle de « every operation »** : le test exerce toutes les opérations pour deux stores seulement
  (`SqliteSavedViewStore`, sept opérations ; `SqliteCompositionStateStore`, deux). Pour les dix autres, le
  recensement `everySqliteStoreRefusesAnOperationAfterCloseTheSameWay` n'appelle **qu'une** opération par store. Un
  appel ajouté à un de ces stores sans `ensureOpen()` passerait ce test. Le compte des appels à `ensureOpen()` dans
  chaque source est cohérent avec le nombre d'opérations publiques pour le store des mutations de cycle de vie
  (quatre opérations, quatre gardes), relevé à la main, sans test qui le tienne.
- **Preuve de « before touching the database »** : l'ordre garde-puis-arguments est prouvé par les arguments `null` ;
  l'absence d'accès à la base n'est pas observée séparément.
- **Hors périmètre de la spec, vérifié** : le runtime d'opération fermé refuse de construire un store par un
  `IllegalStateException` (« the SQLite operation runtime is closed »), non par `KnowledgeStoreException`
  ([`SqliteOperationRuntimeConnectionTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/runtime/SqliteOperationRuntimeConnectionTest.java)`#aStoreAskedForAfterCloseIsRefusedRatherThanOpenedOnAConnectionOfItsOwn`).
  La spec parle des stores, pas du runtime.
- **Fermeture en échec, absente de la spec** : `close()` lève `KnowledgeStoreException` (« Cannot close SQLite … store »)
  et laisse le store ouvert. Aucun test ne lit ce message : preuve manquante.
- **Vocabulaire** : la spec dit « the storage-failure refusal the transports already map » ; le type du code est
  `KnowledgeStoreException` (`com.morpheus.application.store`), dont le nom ne dit pas « storage failure ».

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Any operation after close | machine à états, séquence | archive `2026-10-09-align-store-refusal-parity` | [`SqliteClosedStoreRefusalTest`](../../../morpheus-store-sqlite/src/test/java/com/morpheus/store/sqlite/adapter/SqliteClosedStoreRefusalTest.java)`#theSavedViewStoreRefusesEveryOperationAfterClose`, `#theCompositionStateStoreRefusesEveryOperationAfterClose` (toutes les opérations) ; preuve partielle pour les dix autres stores (une opération chacun) |
| R1 | The same refusal for every store | composants | idem | même classe, `#everySqliteStoreRefusesAnOperationAfterCloseTheSameWay` (recensement des messages lus dans les sources, type, absence de cause) |
| R1 | Closing twice | machine à états, séquence | idem | même classe, aide `closed(...)` appelée par `#everySqliteStoreRefusesAnOperationAfterCloseTheSameWay` (deux `close()` sans exception) |

## Sources

- Archive OpenSpec : `openspec/changes/archive/2026-10-09-align-store-refusal-parity/`.
- Page liée : [`sqlite-connection-policy.md`](sqlite-connection-policy.md) (cycle de vie du runtime d'opération).
